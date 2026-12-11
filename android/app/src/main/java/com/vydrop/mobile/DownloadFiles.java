package com.vydrop.mobile;

import android.content.Context;
import android.webkit.MimeTypeMap;
import org.json.JSONException;
import org.json.JSONTokener;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.UUID;

final class DownloadFiles {
    static final String RECEIPT = "finished.json";
    private DownloadFiles() {}

    static String mime(String ext) {
        return switch (ext) {
            case "mp4", "m4v" -> "video/mp4";
            case "webm" -> "video/webm";
            case "mkv" -> "video/x-matroska";
            case "m4a" -> "audio/mp4";
            case "mp3" -> "audio/mpeg";
            default -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        };
    }

    static String mediaType(File file, DownloadOption option) throws IOException {
        String name = file.getName();
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String type = mime(ext);
        if (type == null || !type.startsWith(option.audio == null ? "video/" : "audio/"))
            throw new IOException("Unsupported output format.");
        return type;
    }

    static File finished(File folder, DownloadOption option) throws IOException {
        File receipt = new File(folder, RECEIPT);
        if (!receipt.isFile()) return null;
        try {
            String json = new String(Files.readAllBytes(receipt.toPath()), StandardCharsets.UTF_8);
            Object value = new JSONTokener(json).nextValue();
            if (!(value instanceof String path)) return null;
            File file = new File(path).getCanonicalFile();
            if (!folder.getCanonicalFile().equals(file.getParentFile()) || !file.isFile() || file.length() == 0)
                return null;
            mediaType(file, option);
            return file;
        } catch (JSONException invalid) {
            return null;
        }
    }

    static File directory(Context context, UUID id) {
        return new File(new File(context.getNoBackupFilesDir(), "transfers"), id.toString());
    }

    static File prepare(Context context, UUID id) throws IOException {
        File folder = directory(context, id);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not prepare download storage.");
        return folder;
    }

    static void discard(File folder) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) file.delete();
        folder.delete();
    }
}
