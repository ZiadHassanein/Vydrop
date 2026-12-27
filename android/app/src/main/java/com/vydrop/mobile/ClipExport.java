package com.vydrop.mobile;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;

/** Trims a verified source in private staging. Retries never crop an already cropped file. */
final class ClipExport {
    private volatile Process encoder;

    private static String seconds(int milliseconds) {
        return String.format(Locale.ROOT, "%.3f", milliseconds / 1000.0);
    }

    static List<String> arguments(File source, File target, DownloadSpec spec) {
        if (spec.endMs() <= spec.startMs()) throw new IllegalArgumentException();
        return Arrays.asList("-nostdin","-v","error","-y","-protocol_whitelist","file",
                "-ss",seconds(spec.startMs()),"-i",source.getAbsolutePath(),
                "-t",seconds(spec.endMs()-spec.startMs()),"-map","0:V:0","-map","0:a:0?",
                "-map_metadata","-1","-map_chapters","-1","-c:v","libx264","-threads","2",
                "-vf","scale=trunc(iw/2)*2:trunc(ih/2)*2","-pix_fmt","yuv420p","-preset","veryfast",
                "-crf","20","-c:a","aac","-b:a","160k","-movflags","+faststart",target.getAbsolutePath());
    }

    static boolean validLength(DownloadSpec spec, long actual) {
        long expected = spec.endMs() - spec.startMs();
        return expected > 0 && actual > 0 && Math.abs(expected-actual) <= Math.min(500,Math.max(100,expected/20));
    }

    private static long length(File file) throws Exception {
        MediaMetadataRetriever meta = new MediaMetadataRetriever();
        try {
            meta.setDataSource(file.getAbsolutePath());
            String duration = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return duration == null ? -1 : Long.parseLong(duration);
        } finally { meta.release(); }
    }

    File export(Context app, File source, DownloadSpec spec) throws Exception {
        if (spec.endMs() == 0) return source;
        long duration = length(source);
        if (duration < spec.endMs()-100 || duration <= spec.startMs()) throw new IOException("Requested format is not available");
        File folder = source.getParentFile();
        String name = source.getName();
        String base = name.substring(0, name.lastIndexOf('.'));
        File target = new File(folder, base + " [" + spec.startMs() + "-" + spec.endMs() + "].mp4");
        if (java.nio.file.Files.isSymbolicLink(target.toPath())) throw new IOException();
        DownloadFiles.requireSpace(folder, (long)(source.length() * ((spec.endMs()-spec.startMs())/(double)duration)), 2);
        VideoWorker.prepareEngine(app).get();
        MediaTools tools = new MediaTools(app);
        List<String> args = new ArrayList<>(arguments(source,target,spec));
        args.add(0,tools.ffmpeg.toString());
        boolean ok = false;
        try {
            encoder = tools.process(args.toArray(new String[0])).start();
            String problem = "";
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(encoder.getInputStream()))) {
                for (String line; (line = reader.readLine()) != null;) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    if (line.toLowerCase(Locale.ROOT).contains("no space left")) problem = "No space left";
                }
            }
            if (encoder.waitFor() != 0 || !target.isFile() || !validLength(spec,length(target)))
                throw new IOException(problem.isEmpty() ? "Unsupported output format" : problem);
            MediaValidation.verify(app,target,DownloadOption.QUICK);
            ok = true;
            return target;
        } finally {
            stop();
            encoder = null;
            if (!ok) target.delete();
        }
    }

    void stop() {
        Process p = encoder;
        if (p != null && p.isAlive()) p.destroyForcibly();
    }
}
