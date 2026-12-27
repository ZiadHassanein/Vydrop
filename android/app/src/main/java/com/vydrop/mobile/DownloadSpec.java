package com.vydrop.mobile;

import org.json.JSONException;
import org.json.JSONObject;

/** Persist only output choices. Extractor cookies, direct media URLs and headers stay out of WorkManager. */
record DownloadSpec(String folder, String format, int resolution, String language, int bitrate,
                    String subtitles, boolean automatic, boolean cover, int startMs, int endMs) {
    DownloadSpec(String folder, String format, int resolution, String language, int bitrate,
                 String subtitles, boolean automatic, boolean cover) {
        this(folder, format, resolution, language, bitrate, subtitles, automatic, cover, 0, 0);
    }
    static final DownloadSpec DEFAULT = new DownloadSpec("", "", 0, "", 0, "", false, true);
    private static final String ID = "[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,63}";

    DownloadSpec {
        if ((startMs != 0 || endMs != 0) && (startMs < 0 || endMs <= startMs || endMs > 86400000
                || !subtitles.isEmpty())) throw new IllegalArgumentException("Invalid clip");
        if (folder == null || folder.length() > 64 || !folder.equals(folder.trim()) || folder.endsWith(".")
                || folder.startsWith(".") || folder.matches("(?s).*[\\p{Cntrl}\\\\/:*?\"<>|].*"))
            throw new IllegalArgumentException("Invalid folder");
        if (!format.isEmpty() && !format.matches(ID + "(\\+" + ID + ")?")
                || resolution < 0 || resolution > 32768 || !language.isEmpty() && !code(language)
                || !subtitles.isEmpty() && !code(subtitles)
                || bitrate != 0 && bitrate != 96 && bitrate != 128 && bitrate != 192 && bitrate != 256 && bitrate != 320)
            throw new IllegalArgumentException("Invalid output choice");
    }

    static boolean code(String value) { return value.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,34}"); }
    static boolean validId(String value) { return value.matches(ID); }

    DownloadSpec withFolder(String name) {
        return new DownloadSpec(name, format, resolution, language, bitrate, subtitles, automatic, cover, startMs, endMs);
    }

    DownloadSpec withClip(int start, int end) {
        return new DownloadSpec(folder, format, resolution, language, bitrate, subtitles, automatic, cover, start, end);
    }

    String key() { return equals(DEFAULT) ? "" : encode(); }

    String encode() {
        try {
            JSONObject json = new JSONObject().put("folder", folder).put("format", format).put("resolution", resolution)
                    .put("language", language).put("bitrate", bitrate).put("subtitles", subtitles)
                    .put("automatic", automatic).put("cover", cover);
            if (endMs > 0) json.put("startMs", startMs).put("endMs", endMs);
            return json.toString();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    static DownloadSpec decode(String value) {
        if (value == null || value.isEmpty()) return DEFAULT;
        try {
            JSONObject json = new JSONObject(value);
            return new DownloadSpec(json.optString("folder"), json.optString("format"),
                    json.optInt("resolution"), json.optString("language"), json.optInt("bitrate"),
                    json.optString("subtitles"), json.optBoolean("automatic"), json.optBoolean("cover", true),
                    json.optInt("startMs"), json.optInt("endMs"));
        } catch (JSONException | IllegalArgumentException invalid) { return DEFAULT; }
    }
}
