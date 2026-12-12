package com.vydrop.mobile;

import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.MediaMetadataRetriever;
import android.util.LruCache;
import org.json.JSONException;
import org.json.JSONTokener;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.*;

/** Small in-memory previews shared by the download notification and the Queue. */
final class DownloadPreview {
    static final String PREFIX = "VYD_IMAGE|";
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int WIDTH = 320, HEIGHT = 180;
    private static final ExecutorService LOADERS = Executors.newFixedThreadPool(2);
    private static final LruCache<UUID, Bitmap> IMAGES = new LruCache<>(4 * 1024 * 1024) {
        @Override protected int sizeOf(UUID id, Bitmap image) { return image.getAllocationByteCount(); }
    };

    private final UUID id;
    private final Runnable ready;
    private final Executor executor;
    private volatile boolean closed;
    private volatile HttpURLConnection connection;
    private boolean requested, loading;
    private long nextFrame = 256 * 1024;

    DownloadPreview(UUID id, Runnable ready) { this(id, ready, LOADERS); }

    DownloadPreview(UUID id, Runnable ready, Executor executor) {
        this.id = id;
        this.ready = ready;
        this.executor = executor;
    }

    static Bitmap get(UUID id) { return IMAGES.get(id); }

    static URI source(String line) {
        if (!line.startsWith(PREFIX) || line.length() > 8192) return null;
        try {
            Object value = new JSONTokener(line.substring(PREFIX.length())).nextValue();
            if (!(value instanceof String text)) return null;
            URI uri = URI.create(text);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443) ? uri : null;
        } catch (JSONException | IllegalArgumentException ignored) { return null; }
    }

    void metadata(String line) {
        if (requested || closed || get(id) != null) return;
        URI image = source(line);
        if (image == null) return;
        requested = true;
        load(() -> fetch(image));
    }

    // Direct links and some pages lack a poster. Try a frame only as the local file grows.
    void frame(File folder, long bytes) {
        if (closed || bytes < nextFrame || get(id) != null) return;
        if (load(() -> readFrame(folder))) {
            nextFrame = nextFrame < 2 * 1024 * 1024 ? 2 * 1024 * 1024 : Long.MAX_VALUE;
        }
    }

    synchronized boolean load(Callable<Bitmap> read) {
        if (closed || loading || get(id) != null) return false;
        loading = true;
        executor.execute(() -> {
            try {
                if (closed) return;
                Bitmap image = read.call();
                if (image == null || closed) return;
                IMAGES.put(id, image);
                ready.run();
            } catch (Exception ignored) {
                // Missing artwork or an incomplete video must never interrupt a transfer.
            } finally {
                synchronized (this) { loading = false; }
            }
        });
        return true;
    }

    private Bitmap fetch(URI image) throws IOException {
        for (InetAddress address : InetAddress.getAllByName(image.getHost())) {
            if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress() || address.isMulticastAddress()
                    || (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc)) return null;
        }
        HttpURLConnection http = (HttpURLConnection) image.toURL().openConnection();
        http.setInstanceFollowRedirects(false);
        http.setUseCaches(false);
        http.setConnectTimeout(3000);
        http.setReadTimeout(3000);
        http.setRequestProperty("Accept", "image/webp,image/jpeg,image/png");
        connection = http;
        try {
            if (closed || http.getResponseCode() != 200 || http.getContentLengthLong() > MAX_BYTES) return null;
            try (InputStream input = http.getInputStream()) { return decode(input); }
        } finally {
            connection = null;
            http.disconnect();
        }
    }

    static Bitmap decode(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        for (int n; (n = input.read(buffer)) != -1; ) {
            if (bytes.size() + n > MAX_BYTES) return null;
            bytes.write(buffer, 0, n);
        }
        if (bytes.size() == 0) return null;
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes.toByteArray())),
                (decoder, info, source) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    if (w <= 0 || h <= 0 || (long) w * h > 24_000_000) throw new IllegalArgumentException();
                    double scale = Math.min(1, (double) WIDTH / Math.max(w, h));
                    decoder.setTargetSize(Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
    }

    private static Bitmap readFrame(File folder) throws IOException {
        File[] files = folder.listFiles((dir, name) -> name.equals("direct.part")
                || name.endsWith(".mp4.part") || name.endsWith(".webm.part") || name.endsWith(".mkv.part"));
        if (files == null) return null;
        for (File file : files) {
            if (file.length() == 0) continue;
            try (FileInputStream input = new FileInputStream(file);
                 MediaMetadataRetriever media = new MediaMetadataRetriever()) {
                media.setDataSource(input.getFD());
                Bitmap frame = media.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, WIDTH, HEIGHT);
                if (frame != null) return frame;
            } catch (IOException | RuntimeException incomplete) { /* Headers may arrive later. */ }
        }
        return null;
    }

    void close() {
        closed = true;
        HttpURLConnection current = connection;
        if (current != null) current.disconnect();
    }
}
