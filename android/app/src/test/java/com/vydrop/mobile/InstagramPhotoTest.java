package com.vydrop.mobile;

import android.graphics.Bitmap;
import android.graphics.Color;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class InstagramPhotoTest {
    private static final String ID = "Test1_Ph0t0";
    private static final String CDN = "https://scontent.cdninstagram.com/pic.jpg?token=temporary";
    private File folder;

    @Before public void prepare() throws IOException {
        folder = DownloadFiles.prepare(RuntimeEnvironment.getApplication(), UUID.randomUUID());
    }

    @After public void cleanup() { DownloadFiles.discard(folder); }

    @Test public void acceptsOnlyPostPermalinksAndKnownCdnHosts() {
        assertEquals(ID, InstagramPhoto.postId("https://www.instagram.com/p/" + ID + "/?utm_source=ig_web_copy_link&knvt=x=="));
        assertEquals(ID, InstagramPhoto.postId("https://instagram.com/p/" + ID));
        assertTrue(InstagramPhoto.validCdn(CDN));
        assertTrue(InstagramPhoto.validCdn("https://ig.example.fbcdn.net/avatar.png"));
        for (String url : List.of("http://www.instagram.com/p/a/", "https://instagram.com.evil.org/p/a/",
                "https://example.com@instagram.com/p/a/", "https://instagram.com/p/../",
                "https://instagram.com/p/a%2Fb", "https://instagram.com/reel/a/",
                "https://instagram.com/p/a/embed/", "https://instagram.com:444/p/a/"))
            assertNull(InstagramPhoto.postId(url));
        for (String url : List.of("http://scontent.cdninstagram.com/a", "https://test.fbcdn.net@other.org/a",
                "https://cdninstagram.com.example.org/a", "https://test.fbcdn.net:8443/a", "https://notfbcdn.net/a",
                "https://u:p@test.fbcdn.net/a", "https://127.0.0.1/a", CDN + "#secret", " "))
            assertFalse(InstagramPhoto.validCdn(url));
    }

    @Test public void validatedStillImagesSurviveRestartWithoutSavingSignedUrls() throws Exception {
        for (String ext : List.of("jpg", "png", "webp")) {
            Bitmap.CompressFormat format = switch (ext) {
                case "jpg" -> Bitmap.CompressFormat.JPEG;
                case "png" -> Bitmap.CompressFormat.PNG;
                default -> Bitmap.CompressFormat.WEBP;
            };
            byte[] body = image(format);
            Reply reply = new Reply(body, ext.equals("jpg") ? "image/jpeg" : "image/" + ext);
            if (ext.equals("png")) reply.size = -1;
            File photo = new InstagramPhoto(uri -> reply).download(CDN, folder, ID);
            assertEquals("Instagram [" + ID + "]." + ext, photo.getName());
            assertArrayEquals(body, Files.readAllBytes(photo.toPath()));
            assertEquals(photo, InstagramPhoto.finished(folder, ID));
            assertNull(InstagramPhoto.finished(folder, ID + "x"));
            assertArrayEquals(new String[]{photo.getName()}, folder.list());
            assertTrue(reply.closed);
            assertFalse(reply.getInstanceFollowRedirects());
            assertFalse(reply.getUseCaches());
            assertEquals(photo, new InstagramPhoto(uri -> { throw new AssertionError(); }).download(CDN, folder, ID));
            Files.delete(photo.toPath());
        }
    }

    @Test public void invalidTruncatedAnimatedOrRedirectedBodiesCannotBecomePhotos() throws Exception {
        byte[] png = image(Bitmap.CompressFormat.PNG);
        byte[] animation = png.clone();
        // Replace the first chunk type with the animation control marker.
        System.arraycopy(new byte[]{'a','c','T','L'}, 0, animation, 12, 4);
        Reply redirect = new Reply(png, "image/png");
        redirect.status = 302;
        Reply large = new Reply(png, "image/png");
        large.size = 20 * 1024 * 1024;
        Reply shortStream = new Reply(png, "image/png");
        shortStream.size++;
        for (Reply reply : List.of(redirect, large, shortStream, new Reply(png, "image/jpeg"),
                new Reply(animation, "image/png"), new Reply(png, "text/html"),
                new Reply("<html>no image</html>".getBytes(), "image/jpeg"),
                new Reply(java.util.Arrays.copyOf(png, png.length - 1), "image/png"))) {
            assertThrows(IOException.class, () -> new InstagramPhoto(uri -> reply).download(CDN, folder, ID));
            assertTrue(reply.closed);
            assertEquals(0, folder.list().length);
        }
        assertFalse(redirect.read);
        assertFalse(large.read);
        File invalid = new File(folder, "Instagram [" + ID + "].jpg");
        Files.write(invalid.toPath(), png);
        assertThrows(IOException.class, () -> InstagramPhoto.finished(folder, ID));
        assertThrows(IOException.class, () -> InstagramPhoto.finished(folder, "../escape"));
    }

    @Test public void cancellationRejectsFurtherTrafficAndDropsOnlyItsOwnPart() throws Exception {
        File existing = new File(folder, "direct.part");
        Files.write(existing.toPath(), new byte[]{1, 2});
        Reply reply = new Reply(image(Bitmap.CompressFormat.JPEG), "image/jpeg");
        InstagramPhoto transfer = new InstagramPhoto(uri -> reply);
        reply.beforeRead = transfer::stop;
        assertThrows(InterruptedException.class, () -> transfer.download(CDN, folder, ID));
        assertTrue(reply.closed);
        assertTrue(reply.read);
        assertArrayEquals(new String[]{"direct.part"}, folder.list());
        assertThrows(InterruptedException.class, () -> transfer.download(CDN, folder, ID));
    }

    private static byte[] image(Bitmap.CompressFormat format) {
        Bitmap bitmap = Bitmap.createBitmap(32, 20, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.BLUE);
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        assertTrue(bitmap.compress(format, 90, stream));
        bitmap.recycle();
        return stream.toByteArray();
    }

    private static final class Reply extends HttpURLConnection {
        final byte[] data;
        final String type;
        int size, status = 200;
        boolean closed, read;
        Runnable beforeRead;

        Reply(byte[] data, String type) throws IOException {
            super(new URL(CDN));
            this.data = data;
            size = data.length;
            this.type = type;
        }
        @Override public void connect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() { closed = true; }
        @Override public int getResponseCode() { return status; }
        @Override public long getContentLengthLong() { return size; }
        @Override public String getContentType() { return type; }
        @Override public String getContentEncoding() { return null; }
        @Override public InputStream getInputStream() {
            read = true;
            if (beforeRead != null) beforeRead.run();
            return new ByteArrayInputStream(data);
        }
    }
}
