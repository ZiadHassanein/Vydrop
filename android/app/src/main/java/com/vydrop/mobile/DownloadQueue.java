package com.vydrop.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Uri;
import androidx.work.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

final class DownloadQueue {
    private DownloadQueue() {}

    private static final String TRANSFER = "transfer=";
    private static final java.util.concurrent.Executor CLEANUP = Executors.newSingleThreadExecutor();

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("download-queue", Context.MODE_PRIVATE);
    }

    static int limit(Context context) {
        return preferences(context).getBoolean("oneAtATime", false) ? 1 : 2;
    }

    static boolean unmeteredOnly(Context context) {
        return preferences(context).getBoolean("unmetered", false);
    }

    static void settings(Context context, boolean unmetered, boolean serial) {
        preferences(context).edit().putBoolean("unmetered", unmetered).putBoolean("oneAtATime", serial).apply();
    }

    static boolean networkAllowed(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        return manager != null && manager.getActiveNetwork() != null
                && (!unmeteredOnly(context) || !manager.isActiveNetworkMetered());
    }

    record Submission(String name, UUID id, Operation operation) {
        // KEEP reports success even when it retained an older live request.
        WorkInfo accepted(java.util.List<WorkInfo> jobs) {
            for (WorkInfo job : jobs) if (job.getId().equals(id)) return job;
            for (WorkInfo job : jobs) if (!job.getState().isFinished()) return job;
            return null;
        }
    }

    static String name(String url, DownloadOption option) {
        return name(url, option, DownloadSpec.DEFAULT);
    }

    static String name(String url, DownloadOption option, DownloadSpec spec) {
        // Include the output choice so saving a soundtrack doesn't suppress the video.
        String key = option == DownloadOption.BEST ? url : option.name() + "\n" + url;
        String profile = spec.key();
        if (!profile.isEmpty()) key += "\n" + profile;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    static DownloadSpec spec(Context context, WorkInfo info) {
        if (info == null) return DownloadSpec.DEFAULT;
        TransferJournal.Entry entry = TransferJournal.entries(context).get(info.getId());
        return entry != null ? entry.spec() : DownloadSpec.decode(info.getOutputData().getString("spec"));
    }

    static Submission enqueue(Context context, String url, DownloadOption option, WorkInfo previous) {
        return enqueue(context, url, option, previous, spec(context, previous));
    }

    static Submission enqueue(Context context, String url, DownloadOption option, WorkInfo previous, DownloadSpec spec) {
        String name = name(url, option, spec);
        Context app = context.getApplicationContext();
        TransferJournal.Entry retained = TransferJournal.find(app, name);
        long time = System.currentTimeMillis();
        // Only acquisition requires the network. Constraining the whole request would
        // stop local conversion and MediaStore publication on network loss.
        OneTimeWorkRequest.Builder request = new OneTimeWorkRequest.Builder(VideoWorker.class)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .setInputData(new Data.Builder().putString("url", url).putString("option", option.name())
                        .putString("spec", spec.encode()).build())
                .addTag(VideoWorker.TAG).addTag("site=" + Uri.parse(url).getHost())
                .addTag("option=" + option.name()).addTag("time=" + time);
        if (DirectTransfer.supports(url, DownloadOption.QUICK)) request.addTag("direct-video");
        if (!spec.key().isEmpty()) request.addTag("output=" + spec.encode());
        // WorkManager assigns a fresh UUID to manual retries. Keep their storage and
        // publication receipt tied to the original transfer, including repeated retries.
        if (retained != null) request.addTag(TRANSFER + retained.transfer());
        else if (previous != null && previous.getState().isFinished()
                && option == option(previous) && spec.equals(spec(app, previous))
                && url.equals(previous.getOutputData().getString("url")))
            request.addTag(TRANSFER + transfer(previous));
        OneTimeWorkRequest work = request.build();
        WorkManager manager = WorkManager.getInstance(app);
        Operation operation = manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, work);
        var result = operation.getResult();
        result.addListener(() -> {
            // An active duplicate was kept if this attempt never entered the database.
            var lookup = manager.getWorkInfoById(work.getId());
            lookup.addListener(() -> {
                try {
                    WorkInfo info = lookup.get();
                    if (info != null && !info.getState().isFinished())
                        TransferJournal.begin(app, url, option, work.getId(), transfer(info), time, spec);
                } catch (java.util.concurrent.ExecutionException ignored) {
                    // The worker also records its ID before staging any media.
                } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            }, Runnable::run);
        }, Runnable::run);
        return new Submission(name, work.getId(), operation);
    }

    static UUID transfer(WorkInfo info) { return transfer(info.getId(), info.getTags()); }

    static UUID transfer(UUID id, java.util.Set<String> tags) {
        for (String tag : tags) if (tag.startsWith(TRANSFER)) {
            try { return UUID.fromString(tag.substring(TRANSFER.length())); }
            catch (IllegalArgumentException invalid) { break; }
        }
        return id;
    }

    static void cleanup(Context context, WorkInfo info, boolean discard) {
        Context app = context.getApplicationContext();
        if (!TransferJournal.forget(app, info, discard)) return;
        UUID id = transfer(info);
        CLEANUP.execute(() -> DownloadFiles.cleanup(app, id));
    }

    static boolean pause(Context context, WorkInfo info) {
        if (!TransferJournal.pause(context, info)) return false;
        WorkManager.getInstance(context).cancelWorkById(info.getId());
        return true;
    }

    // WorkManager drops terminal rows during pruning. Rebuild recoverable rows from
    // the journal and filter superseded attempts before rendering or cleaning them.
    static List<WorkInfo> visible(Context context, List<WorkInfo> jobs) {
        Map<UUID, TransferJournal.Entry> journal = TransferJournal.entries(context);
        Map<UUID, UUID> owners = new java.util.HashMap<>();
        for (TransferJournal.Entry entry : journal.values()) owners.put(entry.transfer(), entry.work());
        List<WorkInfo> result = new ArrayList<>();
        for (WorkInfo info : jobs) {
            TransferJournal.Entry entry = journal.remove(info.getId());
            // A force-stop between the durable pause commit and scheduler cancellation
            // must not silently restart the transfer or strand the user on "Waiting".
            if (entry != null && entry.paused() && !info.getState().isFinished()) {
                WorkManager.getInstance(context).cancelWorkById(info.getId());
                continue;
            }
            if (info.getState() == WorkInfo.State.CANCELLED) {
                if (entry != null && entry.paused()) result.add(entry.row());
                continue;
            }
            if (info.getState() == WorkInfo.State.FAILED) {
                UUID owner = owners.get(transfer(info));
                if (owner != null && !owner.equals(info.getId())) continue;
            }
            result.add(info);
        }
        for (TransferJournal.Entry entry : journal.values()) result.add(entry.row());
        return result;
    }

    static String tag(WorkInfo info, String prefix) {
        for (String tag : info.getTags()) if (tag.startsWith(prefix)) return tag.substring(prefix.length());
        return "";
    }

    static DownloadOption option(WorkInfo info) {
        String name = tag(info, "option=");
        return name.isEmpty() ? DownloadOption.BEST : DownloadOption.from(name);
    }
}
