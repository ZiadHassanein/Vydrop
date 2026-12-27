package com.vydrop.mobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fast path for single, known-length HTTPS media objects. Pages and adaptive streams use yt-dlp. */
final class DirectTransfer {
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
    private volatile HttpURLConnection connection;

    interface Progress {
        void update(long bytes, long length) throws InterruptedException;
    }

    void stop() {
        HttpURLConnection current = connection;
        if (current != null) current.disconnect();
    }

    static DownloadOption original(String url) {
        if (url == null) return null;
        URI uri = URI.create(url);
        String path = uri.getPath();
        if (path == null || !"https".equalsIgnoreCase(uri.getScheme())) return null;
        int dot = path.lastIndexOf('.');
        if (dot <= path.lastIndexOf('/') + 1) return null;
        return switch (path.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "mp4", "webm" -> DownloadOption.QUICK;
            case "mp3" -> DownloadOption.MP3;
            case "m4a" -> DownloadOption.M4A;
            default -> null;
        };
    }

    static boolean supports(String url, DownloadOption option) {
        if (option == DownloadOption.PHOTO) return false;
        DownloadOption original = original(url);
        return original != null && (option.audio == null ? original.audio == null : original == option);
    }

    private static File target(String url, File folder) {
        String path = URI.create(url).getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String base = name.substring(0, dot).replaceAll("[\\p{Cntrl}\\\\:*?\"<>|]", "_");
        if (base.codePointCount(0, base.length()) > 48) base = base.substring(0, base.offsetByCodePoints(0, 48));
        return new File(folder, base + "." + ext);
    }

    static File finished(String url, DownloadOption option, File folder) throws IOException {
        if (!supports(url, option)) return null;
        File target = target(url, folder);
        if (Files.isSymbolicLink(target.toPath())) throw new IOException("Unexpected download path");
        if (target.exists()) {
            String ext = target.getName().substring(target.getName().lastIndexOf('.') + 1);
            if (MediaValidation.hasHeader(target, ext)) return target;
            Files.delete(target.toPath());
        }
        return null;
    }

    File download(String url, DownloadOption option, File folder, Progress progress)
            throws IOException, InterruptedException {
        if (!supports(url, option)) return null;
        File target = target(url, folder);
        String ext = target.getName().substring(target.getName().lastIndexOf('.') + 1);
        connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            return transfer(connection, target, ext, progress);
        } finally {
            connection.disconnect();
            connection = null;
        }
    }

    static File transfer(HttpURLConnection http, File target, String ext, Progress progress)
            throws IOException, InterruptedException {
        File part = new File(target.getParentFile(), "direct.part");
        File validator = new File(target.getParentFile(), "direct.validator");
        if (Files.isSymbolicLink(part.toPath()) || Files.isSymbolicLink(validator.toPath()) ||
                validator.length() > 8192) throw new IOException("Unexpected transfer state");
        long offset = validator.isFile() ? part.length() : 0;
        String previous = offset > 0 ? new String(Files.readAllBytes(validator.toPath()), StandardCharsets.UTF_8) : "";
        http.setConnectTimeout(10000);
        http.setReadTimeout(15000);
        http.setRequestProperty("Accept-Encoding", "identity");
        if (offset > 0 && !previous.isEmpty()) {
            http.setRequestProperty("Range", "bytes=" + offset + "-");
            http.setRequestProperty("If-Range", previous);
        }
        int code = http.getResponseCode();
        if (code == 429 || code >= 500) throw new IOException("HTTP " + code);
        if (code != 200 && code != 206) return null;
        String type = http.getContentType();
        long length = http.getContentLengthLong();
        if (type == null || length <= 0 || http.getContentEncoding() != null &&
                !"identity".equalsIgnoreCase(http.getContentEncoding())) return null;
        String mime = type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!DownloadFiles.mime(ext).equals(mime) && !("m4a".equals(ext) && "audio/x-m4a".equals(mime))) return null;
        String tag = http.getHeaderField("ETag");
        if (tag == null || tag.startsWith("W/")) tag = http.getHeaderField("Last-Modified");
        if (code == 206) {
            Matcher range = RANGE.matcher(String.valueOf(http.getHeaderField("Content-Range")));
            if (offset <= 0 || !previous.equals(tag) || !range.matches()
                    || !Long.toString(offset).equals(range.group(1))
                    || !Long.toString(offset + length - 1).equals(range.group(2))
                    || !Long.toString(offset + length).equals(range.group(3))) return null;
        } else {
            offset = 0;
        }
        if (length > (Long.MAX_VALUE - offset) / 2) throw new DownloadFiles.LowStorageException();
        long total = offset + length;
        // A 200 reply replaces the old partial in this private transfer directory.
        // Reserve the remaining growth and a whole copy for publication on either path.
        long credit = code == 200 && Files.isRegularFile(part.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                ? Math.min(length, part.length()) : 0;
        DownloadFiles.requireSpace(target.getParentFile(), length - credit + total, 1);
        long bytes = offset;
        try (InputStream in = http.getInputStream()) {
            byte[] buffer = new byte[65536];
            progress.update(bytes, total);
            // Leave a resumable partial untouched if opening the body fails or it is empty.
            int count = in.read(buffer);
            if (count < 0) throw new EOFException("Incomplete download");
            try (OutputStream out = new FileOutputStream(part, offset > 0)) {
                if (offset == 0) {
                    Files.deleteIfExists(validator.toPath());
                    if (tag != null) Files.write(validator.toPath(), tag.getBytes(StandardCharsets.UTF_8));
                }
                do {
                    out.write(buffer, 0, count);
                    bytes += count;
                    progress.update(bytes, total);
                } while ((count = in.read(buffer)) != -1);
            }
        }
        if (bytes != total || part.length() != total) throw new EOFException("Incomplete download");
        if (!MediaValidation.hasHeader(part, ext)) {
            Files.deleteIfExists(part.toPath());
            Files.deleteIfExists(validator.toPath());
            throw new MediaValidation.InvalidMediaException();
        }
        Files.move(part.toPath(), target.toPath());
        return target;
    }
}
