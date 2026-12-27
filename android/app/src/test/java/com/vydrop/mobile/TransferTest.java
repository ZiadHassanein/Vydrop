package com.vydrop.mobile;

import android.app.Application;
import android.content.*;
import android.database.Cursor;
import android.media.MediaFormat;
import android.media.MediaCodecInfo;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import androidx.work.Data;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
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

    @Test public void rejectFiveByteVideoAndDisguisedHtmlBeforeSaving() throws Exception {
        File file = new File(directory, "clip.mp4");
        Files.write(file.toPath(), new byte[]{1, 2, 3, 4, 5});
        for (DownloadOption option : DownloadOption.values()) {
            if (option.audio == null) assertThrows(MediaValidation.InvalidMediaException.class,
                    () -> MediaValidation.verify(app, file, option));
        }
        Files.writeString(file.toPath(), "<html>not media</html>");
        assertFalse(MediaValidation.hasHeader(file, "mp4"));
        assertFalse(MediaValidation.hasHeader(file, "webm"));
    }

    @Test public void requireOnlyKnownAudioAndExcludeCoverPicturesFromVideo() throws Exception {
        File hint = new File(directory, MediaValidation.EXPECTED);
        assertFalse(MediaValidation.expectsAudio(directory));
        Files.writeString(hint.toPath(), "aac\nnone\n");
        assertFalse(MediaValidation.expectsAudio(directory));
        Files.writeString(hint.toPath(), "NA\n");
        assertFalse(MediaValidation.expectsAudio(directory));
        Files.writeString(hint.toPath(), "mp4a.40.2\n");
        assertTrue(MediaValidation.expectsAudio(directory));
        List<String> args = Arrays.asList(MediaValidation.decodeArgs(hint, true, true));
        assertTrue(args.contains("0:V:0") && args.contains("0:a:0"));
        assertFalse(Arrays.asList(MediaValidation.decodeArgs(hint, true, false)).contains("0:a:0"));
    }

    @Test public void encodedArabicLinkCanBeParsedAgainByWorker() {
        String url = ShareLink.parse("شاهد https://example.org/فيديو.mp4؟");
        assertNotNull(url);
        assertTrue(url.endsWith(".mp4"));
        assertEquals(url, ShareLink.parse(url));
    }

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
        ByteBuffer.wrap(original).putInt(24).putInt(0x66747970); // ftyp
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
            byte[] data = new byte[]{3,4,5};
            @Override public long getContentLengthLong() { return data.length; }
            @Override public String getHeaderField(String name) {
                if ("Content-Range".equals(name)) return "bytes 0-2/5";
                if ("ETag".equals(name)) return "\"a\"";
                return null;
            }
            @Override public InputStream getInputStream() { return new ByteArrayInputStream(data); }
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
        assertThrows(MediaValidation.InvalidMediaException.class, () -> DirectTransfer.transfer(reply, file, "mp4", listener));
        assertFalse(file.exists());
        assertFalse(new File(directory, "direct.part").exists());
        reply.data = ByteBuffer.allocate(24).putInt(24).putInt(0x66747970).array();
        assertEquals(file, DirectTransfer.transfer(reply, file, "mp4", listener));
        assertArrayEquals(reply.data, Files.readAllBytes(file.toPath()));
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
            if (option == DownloadOption.PHOTO) {
                assertTrue(args.contains("instagram:vydrop_photo=1"));
                assertTrue(args.contains("--skip-download"));
                assertTrue(args.contains("--dump-single-json"));
                assertFalse(args.contains("--no-simulate"));
                assertFalse(args.contains("-f"));
                continue;
            }
            assertTrue(args.contains("--abort-on-unavailable-fragments"));
            assertTrue(args.contains("after_move:%(filepath)j"));
            assertEquals(option.audio == null, args.contains("before_dl:%(acodec)s"));
            assertTrue(args.contains("before_dl:VYD_IMAGE|%(thumbnail)j"));
            assertTrue(args.contains("--no-quiet"));
            assertTrue(args.contains("--no-simulate"));
            assertTrue(args.contains("--continue"));
            assertTrue(args.contains("--no-mtime"));
            assertEquals("1", args.get(args.indexOf("--extractor-retries") + 1));
            assertFalse(args.contains("--check-formats"));
            assertEquals(option.audio != null, args.contains("-x"));
            if (option == DownloadOption.BEST) {
                assertTrue(args.contains("--format-sort-force"));
                assertTrue(args.contains("bv*[vcodec~='^(avc|h264)'][height>=720]+ba[ext=m4a]"
                        + "/bv*+ba[ext=m4a]/bv*+ba/b/bv"));
                assertEquals("res:1080,vcodec:h264,acodec:aac,ext:mp4:m4a", args.get(args.indexOf("-S") + 1));
            }
            if (option.height > 0) assertTrue(args.contains("res:" + option.height + ",ext:mp4:m4a"));
        }
    }

    @Test public void showMeasuredQualityWhenKnownWithoutClaimingThePreferenceWasReached() {
        assertEquals("Saved at 720p · Requested 1080p", DownloadOption.FULL_HD.description(app, false, 720));
        assertEquals("720p", DownloadOption.HD.description(app, false, 720));
        assertEquals("Prefer 720p", DownloadOption.HD.description(app, false, 0));
        assertEquals("Original file", DownloadOption.QUICK.description(app, true, 0));
    }

    @Test public void bestPrefersCompatibleVideoAndFallsBackForUnsupportedStreams() {
        assertFalse(GalleryVideo.compatibleVideo(null, 1080));
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", 1920, 1080);
        f.setFloat(MediaFormat.KEY_FRAME_RATE, 29.97f);
        assertTrue(GalleryVideo.compatibleVideo(f, 1080));
        f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10);
        assertFalse(GalleryVideo.compatibleVideo(f, 1080));
        assertFalse(GalleryVideo.compatibleVideo(MediaFormat.createVideoFormat("video/av01", 720, 1280), 1080));
        assertFalse(GalleryVideo.compatibleVideo(MediaFormat.createVideoFormat("video/x-vnd.on2.vp9", 1280, 720), 1080));
        MediaFormat uhd = MediaFormat.createVideoFormat("video/avc", 2160, 3840);
        assertFalse(GalleryVideo.compatibleVideo(uhd, 1080));
        assertTrue(GalleryVideo.compatibleVideo(uhd, 2160));
        uhd.setInteger(MediaFormat.KEY_FRAME_RATE, 60);
        assertFalse(GalleryVideo.compatibleVideo(uhd, 2160));
        File source = new File(directory, "test.webm");
        File result = new File(directory, "test.mp4");
        List<String> args = GalleryVideo.arguments(source, result, false, true);
        assertTrue(args.containsAll(List.of("libx264", "yuv420p", "0:V:0")));
        assertEquals("copy", args.get(args.indexOf("-c:a") + 1));
        args = GalleryVideo.arguments(source, result, true, false);
        assertEquals("copy", args.get(args.indexOf("-c:v") + 1));
        assertEquals("aac", args.get(args.indexOf("-c:a") + 1));
    }

    @Test public void startupStagesAndDirectLinksAreIndependentOfQualityPreference() {
        for (DownloadOption option : DownloadOption.values()) {
            assertEquals(option != DownloadOption.PHOTO && option.audio == null,
                    DirectTransfer.supports("https://example.org/clip.mp4?q=1", option));
            assertFalse(DirectTransfer.supports("https://example.org/video?id=clip.mp4", option));
        }
        assertEquals("finding", TransferProgress.parse("[generic] Extracting URL: https://example.org").getString("stage"));
        assertEquals("starting", TransferProgress.parse("[info] clip: Downloading 1 format(s): 137+140").getString("stage"));
        assertEquals("source_wait", TransferProgress.parse("[download] Sleeping 5 seconds ...").getString("stage"));
        assertNull(TransferProgress.parse("unrelated message"));
        String link = "https://example.org/a'b?x=1&b=2#part";
        assertEquals("'https://example.org/a'\"'\"'b?x=1&b=2#part'\n", ExtractorWarmup.options(List.of(link)));
    }

    @Test public void onlyAnUnavailableBootstrapMayLaunchTheAlternativeEngine() throws Exception {
        class Extractor extends Process {
            final ByteArrayOutputStream input = new ByteArrayOutputStream();
            final String log;
            final int code;
            Extractor(String log, int code) { this.log = log; this.code = code; }
            @Override public OutputStream getOutputStream() { return input; }
            @Override public InputStream getInputStream() { return new ByteArrayInputStream(log.getBytes()); }
            @Override public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }
            @Override public int waitFor() { return code; }
            @Override public int exitValue() { return code; }
            @Override public void destroy() {}
        }
        ExtractorWarmup engine = new ExtractorWarmup();
        List<String> args = List.of("--no-playlist", "https://example.org/a'b");
        List<String> events = new ArrayList<>();
        assertFalse(engine.run(new Extractor("Could not import yt_dlp", 1), args, events::add));
        Extractor ready = new Extractor("[generic] Extracting URL: test\nVYD|1|4|NA|NA|vp9|none\n", 0);
        assertTrue(engine.run(ready, args, events::add));
        assertEquals(ExtractorWarmup.options(args), ready.input.toString());
        assertEquals(3, events.size());
        for (String progress : List.of("[generic] Extracting URL: test", "VYD|1|4|NA|NA|vp9|none")) {
            EOFException stopped = assertThrows(EOFException.class,
                    () -> engine.run(new Extractor(progress, 1), args, events::add));
            assertTrue(VideoWorker.recoverable(stopped));
        }
        IOException unavailable = assertThrows(IOException.class,
                () -> engine.run(new Extractor("ERROR: HTTP Error 404", 1), args, events::add));
        assertFalse(VideoWorker.recoverable(unavailable));
        assertEquals(DownloadIssue.SOURCE, DownloadIssue.classify(app, unavailable));
    }

    @Test public void movieDateUsesDownloadTimeWithoutChangingMediaOrDuration() throws Exception {
        File video = new File(directory, "video.mp4");
        long now = 1_800_000_000_987L;
        long expected = 3_882_844_800L;
        for (int version : new int[]{0, 1}) {
            int payload = version == 0 ? 100 : 112;
            ByteBuffer data = ByteBuffer.allocate(16 + 16 + 8 + payload);
            data.putInt(16).putInt(0x6d646174).putLong(789L); // mdat
            data.putInt(1).putInt(0x6d6f6f76).putLong(24 + payload); // extended moov
            data.putInt(8 + payload).putInt(0x6d766864).putInt(version << 24); // mvhd
            int start = data.position();
            int end = start + (version == 0 ? 8 : 16);
            data.putInt(end, 1000);
            Files.write(video.toPath(), data.array());
            Mp4Date.stamp(video, now);
            if (version == 0) data.putInt((int) expected).putInt((int) expected);
            else data.putLong(expected).putLong(expected);
            assertArrayEquals(data.array(), Files.readAllBytes(video.toPath()));
        }
    }

    @Test public void unknownOrTruncatedMovieHeadersAreLeftAlone() throws Exception {
        File video = new File(directory, "broken.mp4");
        for (int size : new int[]{-1, 1, 7, 8, 20, 115, 160}) {
            ByteBuffer data = ByteBuffer.allocate(128);
            data.putInt(size).putInt(0x6d6f6f76).putInt(108).putInt(0x6d766864);
            Files.write(video.toPath(), data.array());
            Mp4Date.stamp(video, System.currentTimeMillis());
            assertArrayEquals(data.array(), Files.readAllBytes(video.toPath()));
        }
    }

    @Test public void publishesCompleteBytesAndRollsBackFailedPublication() throws Exception {
        File original = new File(directory, "sample.mp4");
        File output = new File(directory, "published.mp4");
        Files.write(original.toPath(), new byte[]{1, 2, 3, 4, 5});
        assertTrue(original.setLastModified(946684800000L));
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
        Publication publication = new Publication(app, directory, UUID.randomUUID());
        long started = System.currentTimeMillis();
        assertEquals(item, publication.publish(original, DownloadOption.QUICK, () -> {}));
        assertTrue(output.lastModified() >= started - 2000);
        assertArrayEquals(Files.readAllBytes(original.toPath()), Files.readAllBytes(output.toPath()));
        assertFalse(provider.deleted);
        provider.reject = true;
        File next = DownloadFiles.prepare(app, UUID.randomUUID());
        try {
            Publication failed = new Publication(app, next, UUID.randomUUID());
            assertThrows(IOException.class, () -> failed.publish(original, DownloadOption.QUICK, () -> {}));
        } finally { DownloadFiles.discard(next); }
        assertTrue(provider.deleted);
    }
}
