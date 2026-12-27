package com.vydrop.mobile;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** Keep Best playable in the system gallery, including when the source only offers WebM or AV1. */
final class GalleryVideo {
    private static final String AVC = MediaFormat.MIMETYPE_VIDEO_AVC;
    private static final String AAC = MediaFormat.MIMETYPE_AUDIO_AAC;
    private volatile Process encoder;

    static int maxResolution() {
        // Only opt into UHD when the phone advertises hardware AVC playback at that size.
        try {
            for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (codec.isEncoder() || !codec.isHardwareAccelerated()
                        || !Arrays.asList(codec.getSupportedTypes()).contains(AVC)) continue;
                if (codec.getCapabilitiesForType(AVC).getVideoCapabilities().areSizeAndRateSupported(3840, 2160, 30))
                    return 2160;
            }
        } catch (RuntimeException ignored) { /* Fall back to Full HD on incomplete codec reports. */ }
        return 1080;
    }

    static boolean compatibleVideo(MediaFormat format, int limit) {
        if (format == null || !AVC.equals(format.getString(MediaFormat.KEY_MIME))) return false;
        int w = format.getInteger(MediaFormat.KEY_WIDTH, 0);
        int h = format.getInteger(MediaFormat.KEY_HEIGHT, 0);
        int profile = format.getInteger(MediaFormat.KEY_PROFILE, 0);
        if (w <= 0 || h <= 0 || Math.min(w, h) > limit || Math.max(w, h) > (limit == 2160 ? 3840 : 1920))
            return false;
        if (profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh422
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444) return false;
        Number fps = format.getNumber(MediaFormat.KEY_FRAME_RATE, 0);
        return fps.doubleValue() <= (Math.max(w, h) > 1920 ? 30 : 60);
    }

    private static final class Tracks {
        boolean copyVideo, copyAudio, hasAudio;

        static Tracks read(File source) {
            Tracks tracks = new Tracks();
            MediaExtractor extractor = new MediaExtractor();
            try (FileInputStream input = new FileInputStream(source)) {
                extractor.setDataSource(input.getFD());
                MediaFormat video = null;
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (mime.startsWith("video/") && video == null) video = format;
                    if (mime.startsWith("audio/") && !tracks.hasAudio) {
                        tracks.hasAudio = true;
                        tracks.copyAudio = AAC.equals(mime);
                    }
                }
                tracks.copyVideo = compatibleVideo(video, maxResolution())
                        && new MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(video) != null;
            } catch (IOException | RuntimeException ignored) {
                // The platform cannot read every container that the bundled converter can handle.
            } finally {
                extractor.release();
            }
            return tracks;
        }
    }

    static List<String> arguments(File source, File output, boolean copyVideo, boolean copyAudio) {
        List<String> args = new ArrayList<>(Arrays.asList("-nostdin", "-v", "error", "-y", "-protocol_whitelist",
                "file", "-threads", "2", "-i", source.getAbsolutePath(), "-map", "0:V:0", "-map", "0:a:0?",
                "-map_metadata", "-1"));
        if (copyVideo) Collections.addAll(args, "-c:v", "copy");
        else Collections.addAll(args, "-c:v", "libx264", "-threads", "2", "-preset", "veryfast", "-crf", "20",
                "-profile:v", "main", "-pix_fmt", "yuv420p", "-fpsmax", "30",
                "-vf", "scale='min(iw,if(gte(iw,ih),1920,1080))':'min(ih,if(gte(iw,ih),1080,1920))'"
                        + ":force_original_aspect_ratio=decrease:force_divisible_by=2");
        if (copyAudio) Collections.addAll(args, "-c:a", "copy");
        else Collections.addAll(args, "-c:a", "aac", "-b:a", "160k", "-ac", "2");
        Collections.addAll(args, "-movflags", "+faststart", output.getAbsolutePath());
        return args;
    }

    File prepare(Context context, File source, Runnable onConvert) throws Exception {
        Tracks input = Tracks.read(source);
        if (input.copyVideo && (!input.hasAudio || input.copyAudio) && source.getName().toLowerCase(Locale.ROOT).endsWith(".mp4"))
            return source;

        DownloadFiles.requireSpace(source.getParentFile(), source.length(), 2);
        onConvert.run();
        VideoWorker.prepareEngine(context).get();
        MediaTools tools = new MediaTools(context);
        File output = File.createTempFile("gallery-", ".mp4", source.getParentFile());
        try {
            List<String> args = arguments(source, output, input.copyVideo, input.copyAudio);
            args.add(0, tools.ffmpeg.toString());
            Process process = encoder = tools.process(args.toArray(new String[0]))
                    .redirectOutput(new File("/dev/null")).start();
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (process.waitFor() != 0) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                // A bad staged source must not send a manual retry back to the same broken file.
                // Keep valid sources when conversion itself failed (e.g. out of space).
                MediaValidation.verify(context, source, DownloadOption.BEST);
                throw new IOException(context.getString(R.string.incompatible));
            }
            Tracks result = Tracks.read(output);
            if (!result.copyVideo || (input.hasAudio && !result.copyAudio))
                throw new IOException(context.getString(R.string.incompatible));
            String name = source.getName();
            File finalFile = new File(source.getParentFile(), name.substring(0, name.lastIndexOf('.')) + ".mp4");
            Files.move(output.toPath(), finalFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return finalFile;
        } finally {
            stop();
            encoder = null;
            output.delete();
        }
    }

    void stop() {
        Process p = encoder;
        if (p != null && p.isAlive()) p.destroyForcibly();
    }
}
