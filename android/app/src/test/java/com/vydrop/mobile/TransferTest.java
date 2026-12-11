package com.vydrop.mobile;

import android.app.Application;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import androidx.work.Data;
import androidx.work.testing.TestListenableWorkerBuilder;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.FutureTask;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class TransferTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private File directory;

    @Before public void createFolder() throws Exception {
        directory = DownloadFiles.prepare(app, UUID.randomUUID());
    }

    @After public void cleanup() { DownloadFiles.discard(directory); }

    @Test public void receiptSelectsOnlyTheFinalFile() throws Exception {
        File finalFile = new File(directory, "أغنية [123].m4a");
        File receipt = new File(directory, DownloadFiles.RECEIPT);
        Files.write(finalFile.toPath(), new byte[]{5, 4, 3});
        Files.write(new File(directory, "old.f137.mp4").toPath(), new byte[]{1});
        Files.write(new File(directory, "broken.part").toPath(), new byte[]{2});
        assertNull(DownloadFiles.finished(directory, DownloadOption.M4A));
        Files.writeString(receipt.toPath(), JSONObject.quote(finalFile.getAbsolutePath()) + "\n");
        assertEquals(finalFile, DownloadFiles.finished(directory, DownloadOption.M4A));
        assertThrows(IOException.class, () -> DownloadFiles.finished(directory, DownloadOption.QUICK));
        Files.writeString(receipt.toPath(), JSONObject.quote(new File(directory, "../escape.mp4").getAbsolutePath()));
        assertNull(DownloadFiles.finished(directory, DownloadOption.QUICK));
    }

    @Test public void truncatedResponseResumesOnlyTheMissingBytes() throws Exception {
        byte[] original = new byte[65536];
        new Random(24).nextBytes(original);
        try (ServerSocket server = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(8000);
            FutureTask<String> responses = new FutureTask<>(() -> {
                StringBuilder requests = new StringBuilder();
                for (int attempt = 0; attempt < 2; attempt++) {
                    try (Socket client = server.accept()) {
                        BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream()));
                        String line;
                        while ((line = reader.readLine()) != null && !line.isEmpty()) requests.append(line).append('\n');
                        String status = attempt == 0 ? "200 OK\r\nContent-Length: 65536"
                                : "206 Partial Content\r\nContent-Length: 49152\r\nContent-Range: bytes 16384-65535/65536";
                        OutputStream out = client.getOutputStream();
                        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: video/mp4\r\nETag: \"clip\"\r\nConnection: close\r\n\r\n").getBytes());
                        if (attempt == 0) out.write(original, 0, 16384);
                        else out.write(original, 16384, 49152);
                    }
                }
                return requests.toString();
            });
            new Thread(responses).start();
            URL link = new URL("http://127.0.0.1:" + server.getLocalPort() + "/clip.mp4");
            File file = new File(directory, "clip.mp4");
            HttpURLConnection first = (HttpURLConnection) link.openConnection();
            IOException failure = assertThrows(IOException.class, () ->
                    DirectTransfer.transfer(first, file, "mp4", (bytes, total) -> {}));
            first.disconnect();
            assertTrue(VideoWorker.recoverable(failure));
            assertFalse(file.exists());
            assertEquals(16384, new File(directory, "direct.part").length());
            HttpURLConnection next = (HttpURLConnection) link.openConnection();
            assertEquals(file, DirectTransfer.transfer(next, file, "mp4", (bytes, total) -> assertEquals(original.length, total)));
            next.disconnect();
            assertTrue(responses.get().contains("Range: bytes=16384-"));
            assertTrue(responses.get().contains("If-Range: \"clip\""));
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        }
    }

    @Test public void ignoresWrongRangesAndHtmlAndRestartsIfServerIgnoresRange() throws Exception {
        File file = new File(directory, "clip.mp4");
        Files.write(new File(directory, "direct.part").toPath(), new byte[]{1, 2});
        Files.writeString(new File(directory, "direct.validator").toPath(), "\"a\"");
        class Reply extends HttpURLConnection {
            int code = 206;
            String type = "video/mp4";
            Reply() throws Exception { super(new URL("https://example.org/clip.mp4")); }
            @Override public int getResponseCode() { return code; }
            @Override public String getContentType() { return type; }
            @Override public long getContentLengthLong() { return 3; }
            @Override public String getHeaderField(String name) {
                if ("Content-Range".equals(name)) return "bytes 0-2/5";
                if ("ETag".equals(name)) return "\"a\"";
                return null;
            }
            @Override public InputStream getInputStream() { return new ByteArrayInputStream(new byte[]{3,4,5}); }
            @Override public void connect() {}
            @Override public void disconnect() {}
            @Override public boolean usingProxy() { return false; }
        }
        Reply reply = new Reply();
        DirectTransfer.Progress listener = (bytes, total) -> {};
        assertNull(DirectTransfer.transfer(reply, file, "mp4", listener));
        reply.code = 200;
        reply.type = "text/html";
        assertNull(DirectTransfer.transfer(reply, file, "mp4", listener));
        assertFalse(file.exists());
        reply.type = "video/mp4";
        assertEquals(file, DirectTransfer.transfer(reply, file, "mp4", listener));
        assertArrayEquals(new byte[]{3,4,5}, Files.readAllBytes(file.toPath()));
    }

    @Test public void supportsUnknownLengthsAndSeparateTracks() {
        Data data = TransferProgress.parse("VYD|4096|8192|1050.4|4|none|aac|Artist | Song");
        assertEquals("Artist | Song", data.getString("title"));
        assertEquals(50, data.getInt("percent", -1));
        assertEquals("audio", data.getString("stage"));
        assertEquals(1050, data.getLong("speed", 0));
        assertEquals(-1, TransferProgress.parse("VYD|4096|NA|NA|NA|vp9|none").getInt("percent", 0));
        assertEquals(99, TransferProgress.parse("VYD|4096|4096|0|0|vp9|none").getInt("percent", 0));
        assertEquals("processing", TransferProgress.parse("[Merger] Merging formats").getString("stage"));
        assertTrue(VideoWorker.transientConnectionFailure("ERROR: HTTP Error 503: unavailable"));
        assertTrue(VideoWorker.transientConnectionFailure("content too short (expected 200 bytes and served 140)"));
        assertTrue(DirectTransfer.supports("https://example.org/clip.MP4?t=123", DownloadOption.QUICK));
        assertFalse(DirectTransfer.supports("https://example.org/clip.mp4", DownloadOption.MP3));
        assertFalse(DirectTransfer.supports("https://example.org/watch?file=clip.mp4", DownloadOption.QUICK));
        assertFalse(VideoWorker.transientConnectionFailure("ERROR: HTTP Error 404: not found"));
    }

    @Test public void optionsArePassedToTheBundledEngine() {
        for (DownloadOption option : DownloadOption.values()) {
            YoutubeDLRequest request = new YoutubeDLRequest("https://example.org/watch");
            option.configure(request, directory, app.getCacheDir());
            List<String> args = request.buildCommand();
            assertTrue(args.contains("--abort-on-unavailable-fragments"));
            assertTrue(args.contains("after_move:%(filepath)j"));
            assertTrue(args.contains("--continue"));
            assertEquals(option.audio != null, args.contains("-x"));
            if (option.height > 0) assertTrue(args.contains("res:" + option.height + ",ext:mp4:m4a"));
        }
    }

    @Test public void publishesCompleteBytesAndRollsBackFailedPublication() throws Exception {
        File original = new File(directory, "sample.mp4");
        File output = new File(directory, "published.mp4");
        Files.write(original.toPath(), new byte[]{1, 2, 3, 4, 5});
        Uri item = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, 85);
        class Store extends ContentProvider {
            boolean reject, deleted;
            @Override public boolean onCreate() { return true; }
            @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String sort) { return null; }
            @Override public String getType(Uri uri) { return "video/mp4"; }
            @Override public Uri insert(Uri uri, ContentValues values) {
                assertEquals(Integer.valueOf(1), values.getAsInteger("is_pending"));
                assertEquals("video/mp4", values.getAsString("mime_type"));
                assertEquals("Download/Vydrop", values.getAsString("relative_path"));
                return item;
            }
            @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
                return ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_CREATE |
                        ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_TRUNCATE);
            }
            @Override public int update(Uri uri, ContentValues values, String s, String[] a) {
                assertEquals(5, output.length());
                assertEquals(Integer.valueOf(0), values.getAsInteger("is_pending"));
                return reject ? 0 : 1;
            }
            @Override public int delete(Uri uri, String s, String[] a) {
                deleted = true;
                return 1;
            }
        }
        Store provider = new Store();
        android.content.pm.ProviderInfo providerInfo = new android.content.pm.ProviderInfo();
        providerInfo.authority = "media";
        provider.attachInfo(app, providerInfo);
        ShadowContentResolver.registerProviderInternal("media", provider);
        VideoWorker worker = TestListenableWorkerBuilder.from(app, VideoWorker.class).build();
        assertEquals(item, worker.publish(original, DownloadOption.QUICK));
        assertArrayEquals(Files.readAllBytes(original.toPath()), Files.readAllBytes(output.toPath()));
        assertFalse(provider.deleted);
        provider.reject = true;
        assertThrows(IOException.class, () -> worker.publish(original, DownloadOption.QUICK));
        assertTrue(provider.deleted);
    }
}
