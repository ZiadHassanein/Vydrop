package com.vydrop.mobile;

import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A single, explicitly selected post photo. Signed image URLs never enter the transfer journal. */
final class InstagramPhoto {
    private static final String SHORTCODE = "[A-Za-z0-9_-]{1,64}";
    private static final Pattern POST = Pattern.compile("/p/(" + SHORTCODE + ")/?");
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private final Source source;
    private volatile HttpURLConnection connection;
    private volatile boolean stopped;

    interface Source { HttpURLConnection open(URI uri) throws IOException; }

    InstagramPhoto() { this(InstagramPhoto::open); }
    InstagramPhoto(Source source) { this.source = source; }

    private static URI https(String url) {
        if (url == null || url.length() > 8192) return null;
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getRawFragment() != null
                    || !(host.equalsIgnoreCase(uri.getRawAuthority())
                    || (host + ":443").equalsIgnoreCase(uri.getRawAuthority()))) return null;
            return uri;
        } catch (IllegalArgumentException invalid) { return null; }
    }

    static String postId(String url) {
        URI uri = https(url);
        if (uri == null) return null;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (!host.equals("instagram.com") && !host.equals("www.instagram.com") && !host.equals("m.instagram.com"))
            return null;
        Matcher match = POST.matcher(uri.getRawPath());
        return match.matches() ? match.group(1) : null;
    }

    static boolean validCdn(String url) {
        URI uri = https(url);
        if (uri == null || uri.getRawPath().length() <= 1) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".cdninstagram.com") || host.endsWith(".fbcdn.net");
    }

    // Keep the selected slide, but exclude tracking parameters from the saved job.
    static String postLink(String url) {
        String id = postId(url);
        if (id == null) throw new IllegalArgumentException("Invalid Instagram post");
        String index = android.net.Uri.parse(url).getQueryParameter("img_index");
        String link = "https://www.instagram.com/p/" + id + "/";
        if (index == null) return link;
        if (!index.matches("[1-9][0-9]{0,3}")) throw new IllegalArgumentException("Invalid slide");
        return link + "?img_index=" + index;
    }

    private static HttpURLConnection open(URI uri) throws IOException {
        for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
            if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress() || address.isMulticastAddress()
                    || (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc))
                throw new IOException("Invalid photo server");
        }
        return (HttpURLConnection) uri.toURL().openConnection();
    }

    void stop() {
        stopped = true;
        HttpURLConnection current = connection;
        if (current != null) current.disconnect();
    }

    private void check() throws InterruptedException {
        if (stopped || Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private static File target(File folder, String id, String ext) throws IOException {
        File parent = folder.getAbsoluteFile().getParentFile();
        if (id == null || !id.matches(SHORTCODE) || !Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS)
                || parent == null || Files.isSymbolicLink(parent.toPath()))
            throw new IOException("Unexpected photo destination");
        File file = new File(folder, "Instagram [" + id + "]." + ext);
        if (Files.isSymbolicLink(file.toPath())) throw new IOException("Unexpected photo destination");
        return file;
    }

    static File finished(File staging, String postId) throws IOException {
        for (String ext : new String[]{"jpg", "png", "webp"}) {
            File file = target(staging, postId, ext);
            if (!file.exists()) continue;
            verify(file, ext);
            return file;
        }
        return null;
    }

    File download(String imageUrl, File staging, String postId) throws IOException, InterruptedException {
        check();
        if (!validCdn(imageUrl)) throw new IOException("Invalid photo address");
        File saved = finished(staging, postId);
        if (saved != null) return saved;
        HttpURLConnection http = source.open(URI.create(imageUrl));
        connection = http;
        try {
            check();
            http.setInstanceFollowRedirects(false);
            http.setUseCaches(false);
            http.setConnectTimeout(8000);
            http.setReadTimeout(10000);
            http.setRequestProperty("Accept", "image/jpeg,image/png,image/webp");
            http.setRequestProperty("Accept-Encoding", "identity");
            int status = http.getResponseCode();
            if (status != 200) throw new IOException("HTTP Error " + status);
            String type = String.valueOf(http.getContentType()).split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            String ext = extension(type);
            long length = http.getContentLengthLong();
            if (length == 0 || length > MAX_BYTES || (http.getContentEncoding() != null
                    && !"identity".equalsIgnoreCase(http.getContentEncoding())))
                throw new IOException("Invalid photo response");
            DownloadFiles.requireSpace(staging, length < 0 ? MAX_BYTES : length, 2);
            File dest = target(staging, postId, ext);
            File part = File.createTempFile("photo-", ".part", staging);
            try {
                try (InputStream input = http.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                    long start = System.nanoTime();
                    int size = 0;
                    byte[] buffer = new byte[32768];
                    for (int n; (n = input.read(buffer)) != -1; ) {
                        check();
                        if (System.nanoTime() - start > TimeUnit.SECONDS.toNanos(45))
                            throw new SocketTimeoutException("Photo transfer timed out");
                        size += n;
                        if (size > MAX_BYTES || length >= 0 && size > length) throw new IOException("Oversized photo");
                        out.write(buffer, 0, n);
                    }
                    if (length >= 0 && size != length) throw new EOFException("Incomplete photo");
                    out.getFD().sync();
                }
                check();
                verify(part, ext);
                check();
                if (Files.exists(dest.toPath(), LinkOption.NOFOLLOW_LINKS)) throw new IOException("Duplicate photo");
                Files.move(part.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE);
                return dest;
            } finally {
                Files.deleteIfExists(part.toPath());
            }
        } catch (IOException error) {
            check();
            throw error;
        } finally {
            connection = null;
            http.disconnect();
        }
    }

    private static String extension(String mime) throws IOException {
        return switch (mime) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> throw new IOException("Unsupported photo type");
        };
    }

    private static void verify(File file, String ext) throws IOException {
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                || file.length() < 12 || file.length() > MAX_BYTES || !complete(file, ext))
            throw new IOException("Invalid photo");
        try {
            Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), (decoder, info, source) -> {
                int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                String mime = ext.equals("jpg") ? "image/jpeg" : "image/" + ext;
                if (!mime.equals(info.getMimeType()) || info.isAnimated() || width < 1 || height < 1
                        || width > 8192 || height > 8192 || (long) width * height > 24_000_000)
                    throw new IllegalArgumentException();
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetSampleSize((Math.max(width, height) + 511) / 512);
            });
            bitmap.recycle();
        } catch (RuntimeException invalid) { throw new IOException("Invalid photo", invalid); }
    }

    // Some decoders tolerate truncated images or show only the first frame of an animated PNG.
    private static boolean complete(File file, String ext) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long end = input.length();
            if (ext.equals("jpg")) {
                if (input.readUnsignedShort() != 0xffd8) return false;
                input.seek(end - 2);
                return input.readUnsignedShort() == 0xffd9;
            }
            if (ext.equals("webp")) {
                if (input.readInt() != 0x52494646 || Integer.reverseBytes(input.readInt()) != end - 8
                        || input.readInt() != 0x57454250) return false; // RIFF, WEBP
                if (input.readInt() != 0x56503858) return true; // VP8X extended header
                return Integer.reverseBytes(input.readInt()) == 10 && (input.readUnsignedByte() & 2) == 0;
            }
            if (input.readLong() != 0x89504e470d0a1a0aL) return false;
            for (int chunk = 0; chunk < 4096 && input.getFilePointer() + 12 <= end; chunk++) {
                int size = input.readInt(), type = input.readInt();
                if (size < 0 || type == 0x6163544c) return false; // acTL
                long next = input.getFilePointer() + size + 4;
                if (type == 0x49454e44) return size == 0 && next == end; // IEND
                input.seek(next);
            }
            return false;
        }
    }
}
