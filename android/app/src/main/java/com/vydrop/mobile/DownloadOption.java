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
    MP3(R.string.mp3, 0, "mp3");

    final int label;
    final int height;
    final String audio;
    static final DownloadOption[] VIDEOS = {QUICK, BEST, FULL_HD, HD, SD};
    static final DownloadOption[] AUDIO = {M4A, MP3};

    DownloadOption(int label, int height, String audio) {
        this.label = label;
        this.height = height;
        this.audio = audio;
    }

    static DownloadOption from(String name) {
        for (DownloadOption option : values()) if (option.name().equals(name)) return option;
        return QUICK;
    }

    boolean acceptsDirect(String ext) {
        if (audio != null) return audio.equals(ext);
        return height == 0 && ("mp4".equals(ext) || "webm".equals(ext));
    }

    void configure(YoutubeDLRequest request, File staging, File cache) {
        request.addOption("--ignore-config");
        request.addOption("--cache-dir", cache.getAbsolutePath());
        request.addOption("--continue");
        request.addOption("--no-playlist");
        request.addOption("--playlist-end", "1");
        request.addOption("--match-filter", "!is_live");
        request.addOption("--socket-timeout", "15");
        request.addOption("--retries", "3");
        request.addOption("--fragment-retries", "3");
        request.addOption("--abort-on-unavailable-fragments");
        request.addOption("--concurrent-fragments", "3");
        request.addOption("--newline");
        request.addOption("--progress-delta", "0.5");
        request.addOption("--progress-template", "download:VYD|%(progress.downloaded_bytes)s|"
                + "%(progress.total_bytes,progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|"
                + "%(info.vcodec)s|%(info.acodec)s|%(info.title).120s");
        // The post-processor is the authority on the final name, including remuxes.
        request.addCommands(Arrays.asList("--print-to-file", "after_move:%(filepath)j",
                new File(staging, DownloadFiles.RECEIPT).getAbsolutePath()));
        request.addOption("-o", new File(staging, "%(title).100B [%(id).32B].%(ext)s").getAbsolutePath());
        if (audio != null) {
            request.addOption("-f", "ba[ext=" + audio + "]/ba/b");
            request.addOption("-x");
            request.addOption("--audio-format", audio);
            return;
        }
        if (this == QUICK) {
            // A combined stream needs one request and no merge on most sites.
            request.addOption("-f", "b[ext=mp4]/b/bv[ext=mp4]+ba[ext=m4a]/bv+ba/bv");
        } else {
            request.addOption("-f", "bv*+ba/b/bv");
            if (height > 0) request.addOption("-S", String.format(Locale.ROOT, "res:%d,ext:mp4:m4a", height));
        }
    }
}
