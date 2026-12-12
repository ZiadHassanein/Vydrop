package com.vydrop.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** One idle, URL-free yt-dlp process. The download worker supplies all arguments after confirmation. */
final class ExtractorWarmup {
    private static CompletableFuture<Process> pending;
    private volatile Process running;

    static synchronized void start(Context context) {
        if (pending != null) return;
        Context app = context.getApplicationContext();
        if (app.getApplicationInfo().nativeLibraryDir == null) return;
        MediaTools tools = new MediaTools(app);
        if (!tools.python.isFile()) return;
        pending = VideoWorker.prepareEngine(app).thenApplyAsync(ignored -> {
            try {
                // yt-dlp finishes its Python imports and blocks reading options from stdin.
                return tools.process(tools.python.toString(), tools.extractor.toString(), "--ignore-config",
                        "--no-plugin-dirs", "--js-runtimes", "quickjs:" + tools.quickJs,
                        "--ffmpeg-location", tools.ffmpeg.toString(), "--config-locations", "-").start();
            } catch (IOException | SecurityException e) {
                return null; // Use the normal library path if preloading isn't available.
            }
        });
        CompletableFuture<Process> slot = pending;
        new Handler(Looper.getMainLooper()).postDelayed(() -> expire(slot), 45000);
    }

    private static synchronized void expire(CompletableFuture<Process> slot) {
        if (slot != pending) return;
        pending = null;
        slot.thenAccept(p -> { if (p != null) p.destroyForcibly(); });
    }

    private static synchronized CompletableFuture<Process> take() {
        CompletableFuture<Process> slot = pending;
        pending = null;
        return slot;
    }

    // yt-dlp reads this option stream using shlex. Never concatenate an unquoted shared URL.
    static String options(List<String> args) {
        StringBuilder input = new StringBuilder();
        for (String arg : args) input.append('\'').append(arg.replace("'", "'\"'\"'")).append("'\n");
        return input.toString();
    }

    boolean execute(List<String> args, Consumer<String> listener) throws Exception {
        CompletableFuture<Process> slot = take();
        if (slot == null) return false;
        Process process;
        try {
            process = slot.get();
        } catch (InterruptedException interrupted) {
            slot.thenAccept(p -> { if (p != null) p.destroyForcibly(); });
            throw interrupted;
        }
        if (process == null || !process.isAlive()) return false;
        running = process;
        try {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            try (OutputStream input = process.getOutputStream()) {
                input.write(options(args).getBytes(StandardCharsets.UTF_8));
            } catch (IOException unavailable) {
                return false;
            }
            String error = null;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null; ) {
                    if (line.startsWith("ERROR:")) error = line;
                    listener.accept(line);
                }
            }
            if (process.waitFor() == 0) return true;
            if (error == null) return false;
            throw new IOException(error);
        } finally {
            stop();
            running = null;
        }
    }

    void stop() {
        Process p = running;
        if (p != null && p.isAlive()) p.destroyForcibly();
    }
}
