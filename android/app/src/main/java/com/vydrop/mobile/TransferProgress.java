package com.vydrop.mobile;

import android.content.Context;
import android.text.format.Formatter;
import androidx.work.Data;
import java.util.Locale;

final class TransferProgress {
    private TransferProgress() {}

    static Data stage(String stage) {
        return new Data.Builder().putString("stage", stage).build();
    }

    static Data bytes(String stage, long downloaded, long total, long speed, long eta) {
        int percent = total > 0 ? (int) Math.min(99, 100d * downloaded / total) : -1;
        return new Data.Builder().putString("stage", stage).putInt("percent", percent)
                .putLong("bytes", downloaded).putLong("total", total)
                .putLong("speed", speed).putLong("eta", eta).build();
    }

    static Data parse(String line) {
        if (line.startsWith("[download] Sleeping ")) return stage("source_wait");
        if (line.startsWith("[info]") && line.contains("Downloading ") && line.contains("format"))
            return stage("starting");
        if (line.startsWith("[") && !line.startsWith("[download]") && (line.contains("Extracting URL:")
                || line.contains("Downloading webpage") || line.contains("player API JSON")
                || line.contains("Downloading MPD manifest") || line.contains("Downloading m3u8")))
            return stage("finding");
        if (line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]") || line.startsWith("[Fixup"))
            return stage("processing");
        if (!line.startsWith("VYD|")) return null;
        String[] fields = line.split("\\|", 8);
        if (fields.length < 7) return null;
        String stage = "none".equals(fields[5]) ? "audio" : "none".equals(fields[6]) ? "video" : "transfer";
        Data data = bytes(stage, number(fields[1]), number(fields[2]), number(fields[3]), number(fields[4]));
        if (fields.length == 7 || fields[7].isEmpty() || fields[7].equals("NA")) return data;
        return new Data.Builder().putAll(data).putString("title", fields[7]).build();
    }

    private static long number(String text) {
        try { return (long) Double.parseDouble(text); }
        catch (NumberFormatException missing) { return -1; }
    }

    static String describe(Context context, Data data) {
        String stage = data.getString("stage");
        int text = switch (stage == null ? "connecting" : stage) {
            case "preparing" -> R.string.preparing;
            case "finding" -> R.string.finding;
            case "photo" -> R.string.finding_photo;
            case "source_wait" -> R.string.source_wait;
            case "starting" -> R.string.starting;
            case "converting" -> R.string.converting;
            case "video" -> R.string.video_track;
            case "audio" -> R.string.audio_track;
            case "transfer" -> R.string.working;
            case "processing" -> R.string.processing;
            case "saving" -> R.string.saving;
            case "verifying" -> R.string.verifying;
            default -> R.string.connecting;
        };
        int percent = data.getInt("percent", -1);
        String label = context.getString(text);
        if ("audio".equals(stage) && data.getBoolean("videoReceived", false))
            label = context.getString(R.string.video_received, label);
        return label + (percent < 0 ? "" : " · " + percent + "%");
    }

    static String details(Context context, Data data) {
        long count = data.getLong("bytes", -1), total = data.getLong("total", -1);
        long speed = data.getLong("speed", -1), eta = data.getLong("eta", -1);
        if (count < 0) return "";
        String text = Formatter.formatShortFileSize(context, count);
        if (total > 0) text += " / " + Formatter.formatShortFileSize(context, total);
        if (speed > 0) text += " · " + context.getString(R.string.per_second, Formatter.formatShortFileSize(context, speed));
        if (eta > 0) text += " · " + context.getString(R.string.remaining,
                String.format(Locale.ROOT, "%d:%02d", eta / 60, eta % 60));
        return text;
    }
}
