package com.vydrop.mobile;

import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.File;
import java.util.Arrays;
import java.util.Locale;

enum DownloadOption {
    QUICK(R.string.quick, 0, null),
    BEST(R.string.best, 0, null),
    FULL_HD(R.string.full_hd, 1080, null),
    HD(R.string.hd, 720, null),
    SD(R.string.sd, 480, null),
    M4A(R.string.m4a, 0, "m4a"),
    MP3(R.string.mp3, 0, "mp3"),
    PHOTO(R.string.photo, 0, null);

    final int label;
    final int height;
    final String audio;

    DownloadOption(int label, int height, String audio) {
        this.label = label;
        this.height = height;
        this.audio = audio;
    }

    static DownloadOption from(String name) {
        for (DownloadOption option : values()) if (option.name().equals(name)) return option;
        return QUICK;
    }

    int labelFor(boolean directVideo) {
        if (directVideo && this == QUICK) return R.string.original_file;
        if (directVideo && this == BEST) return R.string.gallery_mp4;
        return label;
    }

    String description(android.content.Context context, boolean directVideo, int resolution) {
        String label = context.getString(labelFor(directVideo));
        if (audio != null || resolution <= 0) return label;
        if (height == resolution) return resolution + "p";
        if (height > 0)
            return context.getString(R.string.saved_requested, resolution + "p", height + "p");
        return context.getString(R.string.saved_resolution, resolution + "p", label);
    }

    void configure(YoutubeDLRequest request, File staging, File cache) {
        configure(request, staging, cache, DownloadSpec.DEFAULT);
    }

    void configure(YoutubeDLRequest request, File staging, File cache, DownloadSpec spec) {
        if (this == PHOTO) {
            // Only fetch metadata. InstagramPhoto validates and saves the selected still.
            request.addOption("--ignore-config");
            request.addOption("--no-plugin-dirs");
            request.addOption("--no-playlist");
            request.addOption("--no-warnings");
            request.addOption("--socket-timeout", "10");
            request.addOption("--extractor-retries", "1");
            request.addOption("--extractor-args", "instagram:vydrop_photo=1");
            request.addOption("--skip-download");
            request.addOption("--dump-single-json");
            return;
        }
        request.addOption("--ignore-config");
        request.addOption("--cache-dir", cache.getAbsolutePath());
        request.addOption("--continue");
        request.addOption("--no-mtime");
        request.addOption("--no-playlist");
        request.addOption("--playlist-end", "1");
        request.addOption("--match-filter", "!is_live");
        request.addOption("--no-plugin-dirs");
        request.addOption("--socket-timeout", "10");
        request.addOption("--extractor-retries", "1");
        request.addOption("--extractor-args", "youtube:player_skip=initial_data");
        request.addOption("--retries", "3");
        request.addOption("--fragment-retries", "3");
        request.addOption("--abort-on-unavailable-fragments");
        request.addOption("--concurrent-fragments", "3");
        request.addOption("--newline");
        // Reuse the extractor's metadata before the first byte, without a second page lookup.
        request.addOption("--print", "before_dl:" + DownloadPreview.PREFIX + "%(thumbnail)j");
        request.addOption("--no-quiet");
        request.addOption("--no-simulate");
        request.addOption("--progress-delta", "0.5");
        request.addOption("--progress-template", "download:VYD|%(progress.downloaded_bytes)s|"
                + "%(progress.total_bytes,progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|"
                + "%(info.vcodec)s|%(info.acodec)s|%(info.title).120s");
        // The post-processor is the authority on the final name, including remuxes.
        request.addCommands(Arrays.asList("--print-to-file", "after_move:%(filepath)j",
                new File(staging, DownloadFiles.RECEIPT).getAbsolutePath()));
        if (audio == null)
            request.addCommands(Arrays.asList("--print-to-file", "before_dl:%(acodec)s",
                    new File(staging, MediaValidation.EXPECTED).getAbsolutePath()));
        request.addOption("-o", new File(staging, "%(title).100B [%(id).32B].%(ext)s").getAbsolutePath());
        if (audio != null) {
            request.addOption("-f", spec.format().isEmpty() ? "ba[ext=" + audio + "]/ba/b" : spec.format());
            request.addOption("-x");
            request.addOption("--audio-format", audio);
            request.addOption("--embed-metadata");
            if (spec.bitrate() > 0) request.addOption("--audio-quality", spec.bitrate() + "K");
            return;
        }
        if (!spec.subtitles().isEmpty()) {
            request.addOption(spec.automatic() ? "--write-auto-subs" : "--write-subs");
            request.addOption("--sub-langs", "^" + spec.subtitles() + "$");
            request.addOption("--sub-format", "srt/vtt/ass/ttml");
            request.addOption("--embed-subs");
            request.addOption("--remux-video", "mkv");
            request.addOption("--merge-output-format", "mkv");
        }
        if (!spec.format().isEmpty()) {
            request.addOption("-f", spec.format());
        } else if (this == QUICK) {
            // A combined stream needs one request and no merge on most sites.
            request.addOption("-f", "b[ext=mp4]/b/bv[ext=mp4]+ba[ext=m4a]/bv+ba/bv");
        } else if (this == BEST) {
            // Avoid a large UHD transfer and a full transcode when a native AVC stream exists.
            request.addOption("-f", "bv*[vcodec~='^(avc|h264)'][height>=720]+ba[ext=m4a]"
                    + "/bv*+ba[ext=m4a]/bv*+ba/b/bv");
            request.addOption("--format-sort-force");
            request.addOption("-S", "res:" + GalleryVideo.maxResolution() + ",vcodec:h264,acodec:aac,ext:mp4:m4a");
        } else {
            request.addOption("-f", "bv*+ba/b/bv");
            if (height > 0) request.addOption("-S", String.format(Locale.ROOT, "res:%d,ext:mp4:m4a", height));
        }
    }
}
