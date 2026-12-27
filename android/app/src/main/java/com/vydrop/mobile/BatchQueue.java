package com.vydrop.mobile;

import android.content.Context;
import androidx.work.WorkManager;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Serialize WorkManager commits for large submissions. WorkManager still owns all transfers. */
final class BatchQueue {
    private static final Executor SERIAL = Executors.newSingleThreadExecutor();
    record Result(int added, int skipped, int failed) {}

    static void submit(Context context, List<BatchDraft.Job> jobs, DownloadSpec spec, SaveRule rule, Consumer<Result> done) {
        if (jobs.isEmpty() || jobs.size() > BatchDraft.MAX_SELECTED) throw new IllegalArgumentException();
        Context app = context.getApplicationContext();
        SERIAL.execute(() -> {
            Result result = run(app, jobs, spec, rule);
            app.getMainExecutor().execute(() -> done.accept(result));
        });
    }

    static Result run(Context app, List<BatchDraft.Job> jobs, DownloadSpec spec) {
        return run(app, jobs, spec, SaveRule.MANUAL);
    }

    static Result run(Context app, List<BatchDraft.Job> jobs, DownloadSpec template, SaveRule rule) {
        int added = 0, skipped = 0;
        for (BatchDraft.Job job : jobs) {
            DownloadSpec base = job.option().audio == null ? DownloadSpec.DEFAULT.withFolder(template.folder()) : template;
            DownloadSpec spec = rule.resolve(job.url(), job.option(), base);
            String key = DownloadQueue.name(job.url(), job.option(), spec);
            try {
                if (CompletedFiles.lookup(app, key, spec) != null) {
                    skipped++;
                    continue;
                }
                DownloadQueue.Submission submission = DownloadQueue.enqueue(app, job.url(), job.option(), null, spec);
                submission.operation().getResult().get();
                if (WorkManager.getInstance(app).getWorkInfoById(submission.id()).get() == null) skipped++;
                else added++;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            } catch (ExecutionException | RuntimeException failed) {
                // Keep independent good requests if an individual admission fails.
            }
        }
        return new Result(added, skipped, jobs.size() - added - skipped);
    }
}
