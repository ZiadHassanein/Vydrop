package com.vydrop.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Finish audio locally. Missing artwork is optional and must not invalidate good audio. */
final class AudioFinish {
    private volatile Process running;

    static List<String> command(File input, File output, File cover, String codec, int rate) {
        List<String> args = new ArrayList<>(Arrays.asList("-nostdin", "-v", "error", "-y",
                "-protocol_whitelist", "file", "-i", input.getAbsolutePath()));
        if (cover != null) Collections.addAll(args, "-protocol_whitelist", "file", "-i", cover.getAbsolutePath());
        Collections.addAll(args, "-map", "0:a:0", "-map_metadata", "0");
        if (rate == 0) Collections.addAll(args, "-c:a", "copy");
        else Collections.addAll(args, "-c:a", codec.equals("mp3") ? "libmp3lame" : "aac", "-b:a", rate + "k");
        if (cover != null) Collections.addAll(args, "-map", "1:v:0", "-c:v", "copy", "-disposition:v:0", "attached_pic");
        else Collections.addAll(args, "-map", "0:v:0?", "-c:v", "copy");
        args.add(output.getAbsolutePath());
        return args;
    }

    void apply(Context app, File source, DownloadOption option, int rate, Bitmap image) throws Exception {
        if (rate == 0 && image == null) return;
        File folder = source.getParentFile();
        File picture = new File(folder, ".cover.jpg");
        File output = new File(folder, ".finished." + option.audio);
        try {
            DownloadFiles.requireSpace(folder, source.length(), 1);
            VideoWorker.prepareEngine(app).get();
            File cover = null;
            if (image != null) {
                try (OutputStream stream = new FileOutputStream(picture)) {
                    if (image.compress(Bitmap.CompressFormat.JPEG, 92, stream)) cover = picture;
                } catch (IOException | RuntimeException ignored) { cover = null; }
            }
            if (cover == null && rate == 0) return;
            MediaTools tools = new MediaTools(app);
            if (!convert(tools, command(source, output, cover, option.audio, rate))) {
                if (rate == 0) return;
                if (cover == null || !convert(tools,command(source, output, null, option.audio, rate)))
                    throw new IOException("Unsupported output format");
            }
            MediaValidation.verify(app, output, option);
            Files.move(output.toPath(), source.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            if (rate != 0) throw failure;
        } finally {
            stop();
            running = null;
            picture.delete();
            output.delete();
        }
    }

    private boolean convert(MediaTools tools, List<String> args) throws Exception {
        args.add(0, tools.ffmpeg.toString());
        running = tools.process(args.toArray(new String[0])).start();
        if (Thread.interrupted()) throw new InterruptedException();
        try (InputStream stream = running.getInputStream()) {
            byte[] buffer = new byte[4096];
            while (stream.read(buffer) >= 0) if (Thread.interrupted()) throw new InterruptedException();
        }
        return running.waitFor() == 0;
    }

    void stop() {
        Process p = running;
        if (p != null && p.isAlive()) p.destroyForcibly();
    }
}
