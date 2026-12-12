package com.vydrop.mobile;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.view.ViewGroup;
import android.widget.ImageView;
import androidx.work.*;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;
import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowMediaMetadataRetriever;
import org.robolectric.shadows.util.DataSource;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DownloadPreviewTest {
    @Test public void onlyValidPosterMetadataIsAccepted() {
        assertEquals(URI.create("https://cdn.example.org/cover.jpg?x=2&y=3"),
                DownloadPreview.source("VYD_IMAGE|\"https://cdn.example.org/cover.jpg?x=2&y=3\""));
        for (String invalid : List.of("NA", "null", "\"data:image/png,x\"", "\"file:///secret\"",
                "\"http://example.org/x\"", "\"https://user@example.org/x\"", "\"https://example.org:22/x\"",
                "\"https://example.org/" + "x".repeat(8192) + "\""))
            assertNull(DownloadPreview.source("VYD_IMAGE|" + invalid));
        assertNull(DownloadPreview.source("VYD|1234|5678|1000|5|avc|aac|VYD_IMAGE|title"));
    }

    @Test public void posterIsScaledAndUnusableDataPreservesTheIcon() throws Exception {
        Bitmap large = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
        large.eraseColor(Color.MAGENTA);
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        assertTrue(large.compress(Bitmap.CompressFormat.JPEG, 90, encoded));
        Bitmap result = DownloadPreview.decode(new ByteArrayInputStream(encoded.toByteArray()));
        assertEquals(320, result.getWidth());
        assertEquals(180, result.getHeight());
        assertTrue(Color.red(result.getPixel(20, 20)) > 230);
        assertNull(DownloadPreview.decode(new ByteArrayInputStream(new byte[2097153])));
        UUID id = UUID.randomUUID();
        DownloadPreview preview = new DownloadPreview(id, () -> fail("Unexpected preview"), Runnable::run);
        preview.load(() -> DownloadPreview.decode(new ByteArrayInputStream(new byte[]{1, 2, 3})));
        assertNull(DownloadPreview.get(id));
        preview.close();
    }

    @Test public void pendingAndCancelledWorkNeverCreatesDuplicateOrLateImages() {
        UUID id = UUID.randomUUID();
        Deque<Runnable> tasks = new ArrayDeque<>();
        DownloadPreview preview = new DownloadPreview(id, () -> fail("Closed download refreshed"), tasks::add);
        preview.metadata("VYD_IMAGE|\"https://example.org/image.jpg\"");
        preview.metadata("VYD_IMAGE|\"https://example.org/image.jpg\"");
        preview.frame(new File("missing"), 400000);
        assertEquals(1, tasks.size());
        preview.close();
        tasks.remove().run();
        assertNull(DownloadPreview.get(id));
        assertFalse(preview.load(() -> null));
    }

    @Test public void directFileRetriesAfterMoreBytesArriveWithoutChangingTheFile() throws Exception {
        UUID id = UUID.randomUUID();
        File folder = DownloadFiles.prepare(RuntimeEnvironment.getApplication(), id);
        File part = new File(folder, "direct.part");
        AtomicInteger refresh = new AtomicInteger();
        DownloadPreview preview = new DownloadPreview(id, refresh::incrementAndGet, Runnable::run);
        try (RandomAccessFile transfer = new RandomAccessFile(part, "rw")) {
            DataSource.setFileDescriptorTransform((fd, offset) -> "direct.part");
            transfer.setLength(300000);
            preview.frame(folder, transfer.length());
            assertNull(DownloadPreview.get(id));
            Bitmap frame = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
            ShadowMediaMetadataRetriever.addScaledFrame(DataSource.toDataSource(transfer.getFD()), 0, 320, 180, frame);
            transfer.setLength(2200000);
            preview.frame(folder, transfer.length());
            assertSame(frame, DownloadPreview.get(id));
            assertEquals(1, refresh.get());
            assertEquals(2200000, part.length());
        } finally {
            preview.close();
            DataSource.reset();
            DownloadFiles.discard(folder);
        }
    }

    @Test public void queueReusesTheCorrectImageThroughProgressAndSaving() throws Exception {
        var app = RuntimeEnvironment.getApplication();
        WorkManagerTestInitHelper.initializeTestWorkManager(app,
                new Configuration.Builder().setExecutor(Runnable::run).build());
        var screen = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            VideoWorker worker = TestListenableWorkerBuilder.from(app, VideoWorker.class).build();
            UUID first = worker.getId(), second = UUID.randomUUID();
            Bitmap poster = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
            Bitmap other = Bitmap.createBitmap(180, 320, Bitmap.Config.ARGB_8888);
            AtomicInteger refresh = new AtomicInteger();
            DownloadPreview preview = new DownloadPreview(first, refresh::incrementAndGet, Runnable::run);
            assertTrue(preview.load(() -> poster));
            assertFalse(preview.load(() -> other));
            assertEquals(1, refresh.get());
            new DownloadPreview(second, () -> {}, Runnable::run).load(() -> other);
            assertNotNull(worker.getForegroundInfo().getNotification().getLargeIcon());
            var row = MainActivity.class.getDeclaredMethod("jobRow", WorkInfo.class);
            row.setAccessible(true);
            for (Data data : List.of(TransferProgress.bytes("video", 5, 100, 1, 95),
                    TransferProgress.bytes("audio", 85, 100, 1, 15), TransferProgress.stage("saving"))) {
                for (UUID id : List.of(first, second)) {
                    var job = new WorkInfo(id, WorkInfo.State.RUNNING, Set.of("option=FULL_HD", "site=example.org"),
                            Data.EMPTY, data);
                    ViewGroup card = (ViewGroup) row.invoke(screen.get(), job);
                    ImageView image = (ImageView) ((ViewGroup) card.getChildAt(0)).getChildAt(0);
                    assertSame(id.equals(first) ? poster : other, ((BitmapDrawable) image.getDrawable()).getBitmap());
                    assertEquals(ImageView.ScaleType.CENTER_CROP, image.getScaleType());
                    assertTrue(image.getClipToOutline());
                }
            }
        } finally {
            screen.pause().stop().destroy();
            WorkManagerTestInitHelper.closeWorkDatabase();
        }
    }
}
