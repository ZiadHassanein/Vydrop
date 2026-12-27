package com.vydrop.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** Portable preferences only. Stream IDs, captions, links, trim ranges and tokens never belong in a preset. */
record DownloadPreset(String name, DownloadOption option, int bitrate, boolean cover, String folder, SaveRule rule) {
    DownloadPreset {
        if (name == null || name.trim().isEmpty() || name.length() > 40 || name.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))
            throw new IllegalArgumentException("Invalid preset name");
        name = name.trim();
        // Validate the persisted output even when it is loaded on a newer build.
        new DownloadSpec(folder, "", 0, "", bitrate, "", false, cover);
    }

    static DownloadPreset capture(String name, DownloadOption option, DownloadSpec source, SaveRule rule) {
        if (option.audio == null && source.resolution() > 0) {
            int edge = source.resolution();
            option = edge >= 1080 ? DownloadOption.FULL_HD : edge >= 720 ? DownloadOption.HD : DownloadOption.SD;
        }
        return new DownloadPreset(name, option, source.bitrate(), source.cover(), source.folder(), rule);
    }

    DownloadSpec output() {
        return new DownloadSpec(folder, "", 0, "", bitrate, "", false, cover);
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("download-presets", Context.MODE_PRIVATE);
    }

    private String id() { return name.toLowerCase(Locale.ROOT); }

    boolean exists(Context context) { return store(context).contains(id()); }

    void save(Context context) {
        try {
            String record = new JSONObject().put("name", name).put("option", option.name())
                    .put("bitrate", bitrate).put("cover", cover).put("folder", folder)
                    .put("rule", rule.name()).toString();
            store(context).edit().putString(id(), record).apply();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    void delete(Context context) { store(context).edit().remove(id()).apply(); }

    static List<DownloadPreset> load(Context context) {
        List<DownloadPreset> result = new ArrayList<>();
        for (var entry : store(context).getAll().entrySet()) {
            if (!(entry.getValue() instanceof String record)) continue;
            try {
                var json = new JSONObject(record);
                var preset = new DownloadPreset(json.getString("name"), DownloadOption.valueOf(json.getString("option")),
                        json.getInt("bitrate"), json.getBoolean("cover"), json.getString("folder"),
                        SaveRule.from(json.getString("rule")));
                if (entry.getKey().equals(preset.id())) result.add(preset);
            } catch (JSONException | IllegalArgumentException invalid) {
                // Continue listing the other presets if one record is unreadable.
            }
        }
        result.sort(Comparator.comparing(DownloadPreset::id));
        return result;
    }
}
