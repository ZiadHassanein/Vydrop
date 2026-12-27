package com.vydrop.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import androidx.work.Data;
import androidx.work.WorkInfo;
import java.util.*;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * App-private recovery index. WorkManager owns scheduling, but can prune terminal
 * rows at any time. A transfer ID owns its bytes and publication receipt across
 * attempts. A work ID only owns the current attempt.
 */
final class TransferJournal {
    private TransferJournal() {}
    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("unfinished-transfers", Context.MODE_PRIVATE);
    }

    record Entry(String url, DownloadOption option, UUID transfer, UUID work, long time,
                 boolean paused, String title, String issue, long bytes, long total, DownloadSpec spec) {
        String key() { return DownloadQueue.name(url, option, spec); }

        String encode() {
            try {
                return new JSONObject().put("url", url).put("option", option.name())
                        .put("transfer", transfer.toString()).put("work", work.toString()).put("time", time)
                        .put("paused", paused).put("title", title).put("issue", issue)
                        .put("bytes", bytes).put("total", total).put("spec", spec.encode()).toString();
            } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        }

        static Entry parse(String key, String value) {
            if (value == null || value.length() > 32768) return null;
            try {
                JSONObject j = new JSONObject(value);
                Entry entry = new Entry(j.getString("url"), DownloadOption.valueOf(j.getString("option")),
                        UUID.fromString(j.getString("transfer")), UUID.fromString(j.getString("work")),
                        j.getLong("time"), j.getBoolean("paused"), j.optString("title", null),
                        j.optString("issue", null), j.optLong("bytes", -1), j.optLong("total", -1),
                        DownloadSpec.decode(j.optString("spec", null)));
                return entry.key().equals(key) && entry.url.equals(ShareLink.parse(entry.url)) ? entry : null;
            } catch (JSONException | IllegalArgumentException invalid) { return null; }
        }

        Entry snapshot(boolean pause, Data progress, String failure) {
            String name = progress.getString("title");
            return new Entry(url, option, transfer, work, time, pause,
                    name == null ? title : name, failure,
                    progress.getLong("bytes", bytes), progress.getLong("total", total), spec);
        }

        // A synthetic row is only presented to the adapter. It never enters WorkManager.
        WorkInfo row() {
            Set<String> tags = new HashSet<>(Arrays.asList("transfer=" + transfer,
                    "site=" + Uri.parse(url).getHost(), "option=" + option.name(), "time=" + time));
            if (DirectTransfer.supports(url, DownloadOption.QUICK)) tags.add("direct-video");
            Data out = new Data.Builder().putString("url", url).putString("title", title)
                    .putString("option", option.name()).putString("issue", issue).putString("spec", spec.encode()).build();
            return new WorkInfo(work, paused || issue == null ? WorkInfo.State.CANCELLED : WorkInfo.State.FAILED,
                    tags, out, TransferProgress.bytes("transfer", bytes, total, 0, -1));
        }
    }

    static synchronized Entry find(Context context, String key) {
        return Entry.parse(key, store(context).getString(key, null));
    }

    static synchronized Map<UUID, Entry> entries(Context context) {
        Map<UUID, Entry> result = new HashMap<>();
        for (var pair : store(context).getAll().entrySet()) {
            if (!(pair.getValue() instanceof String json)) continue;
            Entry entry = Entry.parse(pair.getKey(), json);
            if (entry != null) result.put(entry.work, entry);
        }
        return result;
    }

    static synchronized void put(Context context, Entry entry) {
        store(context).edit().putString(entry.key(), entry.encode()).apply();
    }

    static synchronized boolean begin(Context context, String url, DownloadOption option, UUID work, UUID transfer, long time) {
        return begin(context, url, option, work, transfer, time, DownloadSpec.DEFAULT);
    }

    static synchronized boolean begin(Context context, String url, DownloadOption option, UUID work,
                                      UUID transfer, long time, DownloadSpec spec) {
        Entry entry = find(context, DownloadQueue.name(url, option, spec));
        if (entry != null && work.equals(entry.work)) return !entry.paused;
        if (entry != null && entry.time > time) return false;
        put(context, new Entry(url, option, transfer, work, time, false,
                entry == null ? null : entry.title, null, -1, -1, spec));
        return true;
    }

    static synchronized void remove(Context context, Entry entry) {
        Entry current = find(context, entry.key());
        if (current != null && current.work.equals(entry.work))
            store(context).edit().remove(entry.key()).apply();
    }

    static synchronized boolean pause(Context context, WorkInfo info) {
        Entry entry = entries(context).get(info.getId());
        if (entry == null || info.getState().isFinished()) return false;
        Entry paused = entry.snapshot(true, info.getProgress(), null);
        // Commit the user's intent before WorkManager can report CANCELLED.
        if (store(context).edit().putString(entry.key(), paused.encode()).commit()) return true;
        put(context, entry);
        return false;
    }

    static synchronized void failure(Context context, UUID id, String key, Data progress, String issue) {
        Entry entry = find(context, key);
        if (entry != null && id.equals(entry.work) && !entry.paused)
            put(context, entry.snapshot(false, progress, issue));
    }

    static synchronized void adoptFailure(Context context, WorkInfo info) {
        // Upgrade a failure from a version that only used WorkManager records.
        Data out = info.getOutputData();
        String url = out.getString("url");
        if (url == null || !url.equals(ShareLink.parse(url))) return;
        DownloadOption option = DownloadQueue.option(info);
        DownloadSpec spec = DownloadSpec.decode(out.getString("spec"));
        String key = DownloadQueue.name(url, option, spec);
        if (find(context, key) != null) return;
        put(context, new Entry(url, option, DownloadQueue.transfer(info), info.getId(),
                System.currentTimeMillis(), false, out.getString("title"),
                DownloadIssue.from(context, out).name(), -1, -1, spec));
    }

    static synchronized boolean forget(Context context, WorkInfo info, boolean discard) {
        // A cancelled row from a paused or superseded attempt must never erase a resumed file.
        UUID transfer = DownloadQueue.transfer(info);
        for (Entry entry : entries(context).values()) {
            if (!entry.transfer.equals(transfer)) continue;
            if (!entry.work.equals(info.getId()) || entry.paused && !discard
                    && info.getState() != WorkInfo.State.SUCCEEDED) return false;
            remove(context, entry);
        }
        return true;
    }
}
