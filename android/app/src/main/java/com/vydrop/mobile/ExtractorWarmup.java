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
        // Creating the engine paths can touch storage. Both paste and share run on the UI thread.
        pending = CompletableFuture.supplyAsync(() -> {
            MediaTools tools = new MediaTools(app);
            return tools.python.isFile() ? tools : null;
        }).thenCompose(tools -> tools == null ? CompletableFuture.completedFuture(null) :
                VideoWorker.prepareEngine(app).thenApplyAsync(ignored -> launch(app, tools)));
        CompletableFuture<Process> slot = pending;
        new Handler(Looper.getMainLooper()).postDelayed(() -> expire(slot), 45000);
    }

    private static Process launch(Context app, MediaTools tools) {
        try {
            StringBuilder script = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    app.getResources().openRawResource(R.raw.prepare_extractor), StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null;) script.append(line).append('\n');
            }
            return tools.process(tools.python.toString(), "-B", "-u", "-c", script.toString(),
                    tools.extractor.toString(), "--ignore-config",
                    "--no-plugin-dirs", "--js-runtimes", "quickjs:" + tools.quickJs,
                    "--ffmpeg-location", tools.ffmpeg.toString(), "--config-locations", "-").start();
        } catch (IOException | SecurityException e) {
            return null; // Use the normal library path if preloading isn't available.
        }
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

    boolean execute(Context app, List<String> args, Consumer<String> listener) throws Exception {
        CompletableFuture<Process> slot = take();
        Process process;
        try {
            // Retries, parallel submissions and restored jobs can arrive without an idle process.
            // This worker has already prepared the runtime, so use the same fast dispatch path.
            process = slot == null ? launch(app, new MediaTools(app)) : slot.get();
        } catch (java.util.concurrent.ExecutionException unavailable) {
            return false;
        } catch (InterruptedException interrupted) {
            if (slot != null) slot.thenAccept(p -> { if (p != null) p.destroyForcibly(); });
            throw interrupted;
        }
        if (process == null || !process.isAlive()) return false;
        return run(process, args, listener);
    }

    boolean run(Process process, List<String> args, Consumer<String> listener) throws Exception {
        running = process;
        try {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            try (OutputStream input = process.getOutputStream()) {
                input.write(options(args).getBytes(StandardCharsets.UTF_8));
            } catch (IOException unavailable) {
                return false;
            }
            String error = null;
            boolean started = false;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null; ) {
                    if (line.startsWith("ERROR:")) error = line;
                    if (line.startsWith("[") || line.startsWith("VYD|") || line.startsWith(DownloadPreview.PREFIX))
                        started = true;
                    listener.accept(line);
                }
            }
            if (process.waitFor() == 0) return true;
            // Only fall back for a failed bootstrap. Never repeat an active transfer in a
            // second engine. WorkManager owns bounded retries and resumes the same job.
            if (error != null) throw new IOException(error);
            if (started) throw new EOFException("Media process interrupted");
            return false;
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
