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

    static boolean supports(String url, DownloadOption option) {
        URI uri = URI.create(url);
        String path = uri.getPath();
        int dot = path.lastIndexOf('.');
        return "https".equalsIgnoreCase(uri.getScheme()) && dot > path.lastIndexOf('/') + 1
                && option.acceptsDirect(path.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    File download(String url, DownloadOption option, File folder, Progress progress)
            throws IOException, InterruptedException {
        if (!supports(url, option)) return null;
        URI uri = URI.create(url);
        String path = uri.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String base = name.substring(0, dot).replaceAll("[\\p{Cntrl}\\\\:*?\"<>|]", "_");
        if (base.codePointCount(0, base.length()) > 48) base = base.substring(0, base.offsetByCodePoints(0, 48));
        File target = new File(folder, base + "." + ext);
        if (target.length() > 0) return target;
        connection = (HttpURLConnection) uri.toURL().openConnection();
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
        long total = offset + length;
        long bytes = offset;
        try (InputStream in = http.getInputStream(); OutputStream out = new FileOutputStream(part, offset > 0)) {
            if (offset == 0) {
                Files.deleteIfExists(validator.toPath());
                if (tag != null) Files.write(validator.toPath(), tag.getBytes(StandardCharsets.UTF_8));
            }
            byte[] buffer = new byte[65536];
            progress.update(bytes, total);
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                bytes += count;
                progress.update(bytes, total);
            }
        }
        if (bytes != total || part.length() != total) throw new EOFException("Incomplete download");
        Files.move(part.toPath(), target.toPath());
        return target;
    }
}
