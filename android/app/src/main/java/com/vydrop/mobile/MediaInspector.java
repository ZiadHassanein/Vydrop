package com.vydrop.mobile;

import android.content.Context;
import android.os.SystemClock;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Explicit source lookup, separate from the zero-lookup Quick path. */
final class MediaInspector {
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor();
    private static final AtomicReference<Snapshot> cache = new AtomicReference<>();
    private static final int MAX_JSON = 5 * 1024 * 1024;
    private record Snapshot(String url, long time, String json) {}

    static JSONObject run(Context app, String url, boolean playlist) throws Exception {
        if (url == null || !url.equals(ShareLink.parse(url)) || !DownloadQueue.networkAllowed(app))
            throw new IOException("Unavailable network or source");
        VideoWorker.prepareEngine(app).get(30, TimeUnit.SECONDS);
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        request.addOption("--ignore-config");
        request.addOption("--no-plugin-dirs");
        request.addOption("--no-warnings");
        request.addOption("--socket-timeout", "10");
        request.addOption("--extractor-retries", "1");
        request.addOption("--extractor-args", "youtube:player_skip=initial_data");
        request.addOption("--skip-download");
        request.addOption("--dump-single-json");
        request.addOption("--playlist-end", playlist ? "100" : "1");
        if (playlist) {
            request.addOption("--flat-playlist");
            request.addOption("--yes-playlist");
        } else request.addOption("--no-playlist");
        ExtractorWarmup process = new ExtractorWarmup();
        Thread caller = Thread.currentThread();
        long deadline = SystemClock.elapsedRealtime() + 45000;
        ScheduledFuture<?> guard = TIMER.scheduleWithFixedDelay(() -> {
            if (caller.isInterrupted() || SystemClock.elapsedRealtime() >= deadline) process.stop();
        }, 200, 200, TimeUnit.MILLISECONDS);
        try {
            String[] result = {null};
            if (!process.execute(app, request.buildCommand(), line -> {
                if (line.startsWith("{") && line.length() <= MAX_JSON) result[0] = line;
            }) || result[0] == null) throw new IOException("No formats");
            if (caller.isInterrupted()) throw new InterruptedException();
            JSONObject info = new JSONObject(result[0]);
            if (info.optBoolean("is_live") || info.optString("live_status").equals("is_live"))
                throw new IOException("Live video");
            if (!playlist && info.has("formats") && !info.has("entries")) remember(url, info);
            return info;
        } finally {
            guard.cancel(false);
            process.stop();
        }
    }

    // Keep signed URLs in process memory only until a confirmed transfer consumes them.
    static void remember(String url, JSONObject info) {
        for (String field : Arrays.asList("requested_formats", "requested_downloads", "requested_subtitles",
                "_filename", "filepath", "filename", "__files_to_move")) info.remove(field);
        Snapshot item = new Snapshot(url, SystemClock.elapsedRealtime(), info.toString());
        cache.set(item);
        TIMER.schedule(() -> cache.compareAndSet(item, null), 15, TimeUnit.SECONDS);
    }

    static String take(String url) {
        Snapshot item = cache.get();
        if (item == null || !item.url.equals(url) || !cache.compareAndSet(item, null)) return null;
        return SystemClock.elapsedRealtime() - item.time < 15000 ? item.json : null;
    }
}
