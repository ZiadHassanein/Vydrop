package com.vydrop.mobile;

import java.net.URI;
import java.util.Locale;

/** Resolve the local directory before admission so queued jobs and retries never move. */
enum SaveRule {
    MANUAL(R.string.manual_destination), SITE(R.string.by_website), MEDIA(R.string.by_media);

    final int label;
    SaveRule(int label) { this.label = label; }

    static SaveRule from(String value) {
        for (SaveRule rule : values()) if (rule.name().equals(value)) return rule;
        return MANUAL;
    }

    DownloadSpec resolve(String url, DownloadOption option, DownloadSpec spec) {
        return switch (this) {
            case MANUAL -> spec;
            case MEDIA -> spec.withFolder(option == DownloadOption.PHOTO ? "Photos"
                    : option.audio == null ? "Videos" : "Audio");
            case SITE -> spec.withFolder(site(url));
        };
    }

    private static String site(String url) {
        String host = URI.create(url).getHost();
        if (host == null) throw new IllegalArgumentException("Missing host");
        String name = host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "")
                .replaceAll("[^a-z0-9.-]", "-").replaceAll("\\.+$", "");
        if (name.length() > 64) name = name.substring(name.length() - 64);
        name = name.replaceFirst("^\\.+", "");
        return name.isEmpty() ? "Other" : name;
    }
}
