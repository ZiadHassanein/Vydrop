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

    // WorkManager can acknowledge cancellation while the worker is still closing
    // its streams. Queue the cleanup rather than racing the last copy or conversion.
    private static final java.util.Set<UUID> active = new java.util.HashSet<>();
    private static final java.util.Set<UUID> deferred = new java.util.HashSet<>();

    static synchronized boolean acquire(UUID id) { return active.add(id); }

    static void release(Context context, UUID id) {
        synchronized (DownloadFiles.class) {
            active.remove(id);
            if (!deferred.remove(id)) return;
        }
        cleanup(context, id);
    }

    static void cleanup(Context context, UUID id) {
        synchronized (DownloadFiles.class) {
            if (!active.add(id)) {
                deferred.add(id);
                return;
            }
        }
        try {
            File folder = directory(context, id);
            if (!folder.isDirectory() || Files.isSymbolicLink(folder.toPath())
                    || Files.isSymbolicLink(folder.getParentFile().toPath())) return;
            new Publication(context, folder, id).recover();
            if (!discard(folder)) android.util.Log.w("Vydrop", "Transfer cleanup incomplete");
        } catch (IOException | RuntimeException uncertain) {
            android.util.Log.w("Vydrop", "Deferring transfer cleanup");
        } finally {
            synchronized (DownloadFiles.class) {
                active.remove(id);
                deferred.remove(id);
            }
        }
    }

    static String mime(String ext) {
        return switch (ext) {
            case "mp4", "m4v" -> "video/mp4";
            case "webm" -> "video/webm";
            case "mkv" -> "video/x-matroska";
            case "m4a" -> "audio/mp4";
            case "mp3" -> "audio/mpeg";
            case "jpg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        };
    }

    static String mediaType(File file, DownloadOption option) throws IOException {
        String name = file.getName();
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String type = mime(ext);
        if (option == DownloadOption.PHOTO) {
            if ("jpg".equals(ext) || "png".equals(ext) || "webp".equals(ext)) return type;
            throw new IOException("Unsupported photo type");
        }
        if (type == null || !type.startsWith(option.audio == null ? "video/" : "audio/"))
            throw new IOException("Unsupported output format.");
        return type;
    }

    static File finished(File folder, DownloadOption option) throws IOException {
        File receipt = new File(folder, RECEIPT);
        if (!receipt.isFile() || Files.isSymbolicLink(receipt.toPath()) || receipt.length() > 16384) return null;
        try {
            String json = new String(Files.readAllBytes(receipt.toPath()), StandardCharsets.UTF_8);
            Object value = new JSONTokener(json).nextValue();
            if (!(value instanceof String path)) return null;
            File requested = new File(path);
            if (Files.isSymbolicLink(requested.toPath())) return null;
            File file = requested.getCanonicalFile();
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
        if (Files.isSymbolicLink(folder.getParentFile().toPath()) || Files.isSymbolicLink(folder.toPath()))
            throw new IOException("Unexpected download storage.");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not prepare download storage.");
        return folder;
    }

    static final class LowStorageException extends IOException {}

    // Leave headroom for the save journal, filesystem metadata and other apps.
    private static final long RESERVE = 8L * 1024 * 1024;

    static void requireSpace(File folder, long bytes, int copies) throws LowStorageException {
        long usable = folder.getUsableSpace();
        if (bytes < 0 || copies < 1 || usable < RESERVE || bytes > (usable - RESERVE) / copies)
            throw new LowStorageException();
    }

    static boolean discard(File folder) {
        return discardExcept(folder, null);
    }

    static boolean discardExcept(File folder, String retained) {
        if (Files.isSymbolicLink(folder.toPath()) || Files.isSymbolicLink(folder.getParentFile().toPath()))
            return false;
        File[] files = folder.listFiles();
        if (files == null) return !folder.exists();
        boolean removed = true;
        for (File file : files) {
            if (file.getName().equals(retained)) continue;
            if (Files.isSymbolicLink(file.toPath()) || !file.isFile() || !file.delete()) removed = false;
        }
        return removed && (retained != null || folder.delete());
    }
}
