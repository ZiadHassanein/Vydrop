package com.vydrop.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Verify staged output before it becomes visible to other apps. Never inspect remote URLs. */
final class MediaValidation {
    private MediaValidation() {}
    static final String EXPECTED = "source-audio.txt";
    static final class InvalidMediaException extends IOException {
        InvalidMediaException() { super("Invalid media file"); }
    }

    // Only a cheap container check here. Track inspection below is authoritative.
    static boolean hasHeader(File file, String ext) throws IOException {
        if (!file.isFile() || Files.isSymbolicLink(file.toPath()) || file.length() < 12) return false;
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            int first = in.readInt();
            if ("webm".equals(ext)) return first == 0x1a45dfa3;
            if ("mp3".equals(ext)) return (first >>> 8) == 0x494433 || (first >>> 21) == 0x7ff;
            int atom = in.readInt();
            return atom == 0x66747970 || atom == 0x6d6f6f76 || atom == 0x6d646174
                    || atom == 0x66726565 || atom == 0x77696465 || atom == 0x73747970;
        }
    }

    static boolean expectsAudio(File folder) throws IOException {
        File hint = new File(folder, EXPECTED);
        if (!hint.isFile() || Files.isSymbolicLink(hint.toPath()) || hint.length() > 1024) return false;
        try (BufferedReader reader = new BufferedReader(new FileReader(hint))) {
            String codec, last = "";
            while ((codec = reader.readLine()) != null) last = codec.trim();
            return !last.isEmpty() && !last.equalsIgnoreCase("NA") && !last.equalsIgnoreCase("none")
                    && !last.equalsIgnoreCase("null");
        }
    }

    // Return the measured short edge, or zero when only FFmpeg could read the media.
    static int verify(Context context, File file, DownloadOption option) throws IOException, InterruptedException {
        // Still images are verified by InstagramPhoto before publication.
        if (option == DownloadOption.PHOTO) throw new InvalidMediaException();
        DownloadFiles.mediaType(file, option);
        boolean video = option.audio == null;
        boolean audio = !video || expectsAudio(file.getParentFile());
        if (file.length() < 12 || Files.isSymbolicLink(file.toPath())) throw new InvalidMediaException();
        if (!video && !file.getName().toLowerCase(Locale.ROOT).endsWith("." + option.audio))
            throw new InvalidMediaException();
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        int measured = measure(file, video, audio);
        if (measured >= 0) return measured;
        // Some otherwise valid formats lack a platform extractor. Require a decoded sample from
        // each expected stream. Uppercase V excludes album covers, thumbnails and attached pictures.
        if (!decode(context, file, video, audio)) throw new InvalidMediaException();
        return 0;
    }

    private static int measure(File file, boolean video, boolean audio) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try (FileInputStream input = new FileInputStream(file)) {
            extractor.setDataSource(input.getFD());
            boolean sound = false;
            int edge = 0;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || format.getLong(MediaFormat.KEY_DURATION, 0) <= 0) continue;
                boolean isAudio = mime.startsWith("audio/");
                boolean isVideo = mime.startsWith("video/") && format.getInteger(MediaFormat.KEY_WIDTH, 0) > 0
                        && format.getInteger(MediaFormat.KEY_HEIGHT, 0) > 0;
                if (!(isAudio && audio || isVideo && video)) continue;
                extractor.selectTrack(i);
                extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                if (extractor.getSampleSize() > 0 && extractor.getSampleTime() >= 0) {
                    if (isAudio) sound = true;
                    if (isVideo && edge == 0 && extractor.advance() && extractor.getSampleSize() > 0)
                        edge = Math.min(format.getInteger(MediaFormat.KEY_WIDTH), format.getInteger(MediaFormat.KEY_HEIGHT));
                }
                extractor.unselectTrack(i);
            }
            if (audio && !sound || video && edge == 0) return -1;
            if (!video) return 0;
            MediaMetadataRetriever reader = new MediaMetadataRetriever();
            try {
                reader.setDataSource(input.getFD());
                Bitmap sample = reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 90);
                if (sample == null) return -1;
                sample.recycle();
                return edge;
            } finally { reader.release(); }
        } catch (RuntimeException | IOException unreadable) {
            return -1;
        } finally { extractor.release(); }
    }

    static String[] decodeArgs(File file, boolean video, boolean audio) {
        java.util.List<String> args = new java.util.ArrayList<>(java.util.Arrays.asList(
                "-nostdin", "-v", "error", "-xerror", "-protocol_whitelist", "file",
                "-threads", "2", "-i", file.getAbsolutePath()));
        if (video) java.util.Collections.addAll(args, "-map", "0:V:0", "-vf", "scale=32:32");
        if (audio) java.util.Collections.addAll(args, "-map", "0:a:0");
        java.util.Collections.addAll(args, "-t", "1", "-abort_on", "empty_output_stream", "-f", "null", "-");
        return args.toArray(new String[0]);
    }

    private static boolean decode(Context context, File file, boolean video, boolean audio)
            throws IOException, InterruptedException {
        try { VideoWorker.prepareEngine(context).get(); }
        catch (java.util.concurrent.ExecutionException failure) { throw new IOException(failure); }
        MediaTools tools = new MediaTools(context);
        ProcessBuilder command = tools.process(tools.ffmpeg.getAbsolutePath());
        java.util.Collections.addAll(command.command(), decodeArgs(file, video, audio));
        Process probe = command.redirectOutput(new File("/dev/null")).start();
        try {
            if (!probe.waitFor(15, TimeUnit.SECONDS)) throw new IOException("Media check timed out");
            return probe.exitValue() == 0;
        } finally {
            if (probe.isAlive()) probe.destroyForcibly();
        }
    }
}
