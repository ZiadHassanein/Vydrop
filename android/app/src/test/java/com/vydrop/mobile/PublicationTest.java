package com.vydrop.mobile;

import android.app.Application;
import android.content.*;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.*;
import java.nio.file.Files;
import java.util.Set;
import java.util.UUID;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PublicationTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private final UUID id = UUID.randomUUID();
    private final Store store = new Store();
    private final Uri item = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, 51);
    private File staging, source, target;

    @Before public void prepare() throws Exception {
        staging = DownloadFiles.prepare(app, id);
        source = new File(staging, "clip.mp4");
        Files.write(source.toPath(), new byte[262144]);
        target = File.createTempFile("saved", ".mp4", app.getCacheDir());
        ProviderInfo info = new ProviderInfo();
        info.authority = "media";
        store.attachInfo(app, info);
        ShadowContentResolver.registerProviderInternal("media", store);
    }

    @After public void teardown() {
        DownloadFiles.discard(staging);
        target.delete();
    }

    private Publication attempt() { return new Publication(app, staging, id); }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void verifiedPhotoCanFinishOfflineAndReopenWithoutDuplicating() throws Exception {
        String url = "https://www.instagram.com/p/Test1_Ph0t0/";
        File photo = new File(staging, "Instagram [Test1_Ph0t0].jpg");
        var bitmap = android.graphics.Bitmap.createBitmap(30, 40, android.graphics.Bitmap.Config.ARGB_8888);
        try (FileOutputStream out = new FileOutputStream(photo)) {
            assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out));
        }
        bitmap.recycle();
        assertThrows(IOException.class, () -> DownloadFiles.mediaType(photo, DownloadOption.QUICK));
        assertThrows(IOException.class, () -> DownloadFiles.mediaType(source, DownloadOption.PHOTO));
        byte[] bytes = Files.readAllBytes(photo.toPath());
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.net.ConnectivityManager.class))
                .setActiveNetworkInfo(null);
        for (int n = 0; n < 2; n++) {
            var worker = androidx.work.testing.TestListenableWorkerBuilder.from(app, VideoWorker.class).setId(id)
                    .setInputData(new androidx.work.Data.Builder().putString("url", url)
                            .putString("option", "PHOTO").build()).build();
            var saved = worker.doWork();
            assertTrue(saved.toString(), saved instanceof androidx.work.ListenableWorker.Result.Success);
            assertEquals(item.toString(),saved.getOutputData().getString("uri"));
            assertEquals(1, store.inserted);
            assertEquals("image/jpeg", store.mime);
            assertEquals(photo.getName(), store.name);
            assertArrayEquals(bytes,Files.readAllBytes(target.toPath()));
        }
    }

    @Test public void subfolderReceiptAndDuplicateCheckRequireTheOriginalFolderAndVisibleFile() throws Exception {
        var spec = DownloadSpec.DEFAULT.withFolder("دروس");
        String link = "https://example.org/lesson";
        String key = DownloadQueue.name(link, DownloadOption.HD, spec);
        assertTrue(TransferJournal.begin(app,link,DownloadOption.HD,id,id,1,spec));
        var entry = TransferJournal.find(app,key);
        var output = new Publication(app, staging, id, spec.folder());
        assertEquals(item, output.publish(source, DownloadOption.HD, () -> {}));
        assertEquals("Download/Vydrop/دروس/", store.path);
        assertThrows(IOException.class, () -> new Publication(app, staging, id, "Other").recover());
        CompletedFiles.record(app,entry,output.recover());
        assertTrue(CompletedFiles.known(app,key));
        assertEquals(item,CompletedFiles.lookup(app,key,spec).uri());
        assertFalse(CompletedFiles.known(app,DownloadQueue.name(link,DownloadOption.HD,DownloadSpec.DEFAULT)));
        assertEquals(new BatchQueue.Result(0,1,0), BatchQueue.run(app,
                java.util.List.of(new BatchDraft.Job(link,DownloadOption.HD)), spec));
        store.exists = false;
        assertNull(CompletedFiles.lookup(app,key,spec));
        assertFalse(CompletedFiles.known(app,key));
        assertThrows(IllegalArgumentException.class, () -> spec.withFolder("../escape"));
        assertThrows(IllegalArgumentException.class, () -> spec.withFolder("folder/more"));
    }

    @Test public void interruptionBeforeSavingRowIdFindsOnlyOurPendingName() throws Exception {
        store.interruptInsert = true;
        assertThrows(IllegalStateException.class, () -> attempt().publish(source, DownloadOption.QUICK, () -> {}));
        assertTrue(store.exists);
        assertNull(attempt().recover());
        assertFalse(store.exists);
        assertEquals(1, store.deleted);
        assertTrue(source.isFile());
        assertNull(attempt().recover());
    }

    @Test public void interruptedCopyCleansPendingAndCanBeRetried() throws Exception {
        store.refuseDelete = true;
        assertThrows(InterruptedException.class, () -> attempt().publish(source, DownloadOption.QUICK, () -> {
            if (target.length() > 0) throw new InterruptedException();
        }));
        assertTrue(store.pending);
        assertTrue(store.exists);
        store.refuseDelete = false;
        assertNull(attempt().recover());
        assertFalse(store.exists);
        assertEquals(item, attempt().publish(source, DownloadOption.QUICK, () -> {}));
        assertFalse(store.pending);
        assertEquals(source.length(), target.length());
    }

    @Test public void workerRestartAfterPublishDoesNotDuplicateOrDeleteVisibleVideo() throws Exception {
        assertEquals(item, attempt().publish(source, DownloadOption.QUICK, () -> {}));
        assertTrue(DownloadFiles.discardExcept(staging, Publication.RECORD));
        assertFalse(source.exists());
        assertEquals(item, attempt().recover().uri());
        assertEquals("clip.mp4", attempt().recover().title());
        DownloadFiles.cleanup(app, id);
        DownloadFiles.cleanup(app, id);
        assertFalse(staging.exists());
        assertEquals(1, store.inserted);
        assertTrue(store.exists);
        assertEquals(0, store.deleted);
    }

    @Test public void disconnectedWorkerAcknowledgesAlreadyPublishedFileWithoutAnotherTransfer() throws Exception {
        assertEquals(item, attempt().publish(source, DownloadOption.QUICK, () -> {}));
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.net.ConnectivityManager.class))
                .setActiveNetworkInfo(null);
        var worker = androidx.work.testing.TestListenableWorkerBuilder.from(app, VideoWorker.class).setId(id)
                .setInputData(new androidx.work.Data.Builder().putString("url", "https://example.org/clip.mp4")
                        .putString("option", "QUICK").build()).build();
        var result = worker.doWork();
        assertTrue(result instanceof androidx.work.ListenableWorker.Result.Success);
        assertEquals(item.toString(), result.getOutputData().getString("uri"));
        assertEquals(1, store.inserted);
        assertTrue(store.exists);
    }

    @Test public void neverTrustUnknownOwnerOrChangedPublishedLength() throws Exception {
        attempt().publish(source, DownloadOption.QUICK, () -> {});
        store.owner = "another.package";
        assertThrows(IOException.class, () -> attempt().recover());
        store.owner = app.getPackageName();
        Files.write(target.toPath(), new byte[]{0});
        assertThrows(IOException.class, () -> attempt().recover());
        assertEquals(0, store.deleted);
        assertTrue(source.isFile());
    }

    @Test public void missingPreviousRowCanBeRepublished() throws Exception {
        attempt().publish(source, DownloadOption.QUICK, () -> {});
        store.exists = false;
        assertNull(attempt().recover());
        assertEquals(item, attempt().publish(source, DownloadOption.QUICK, () -> {}));
        assertEquals(2, store.inserted);
    }

    @Test public void manualRetryKeepsTransferIdentityAndCancelWaitsForWorker() {
        UUID retry = UUID.randomUUID();
        assertEquals(id, DownloadQueue.transfer(retry, Set.of("transfer=" + id)));
        assertEquals(retry, DownloadQueue.transfer(retry, Set.of()));
        assertTrue(DownloadFiles.acquire(id));
        try {
            DownloadFiles.cleanup(app, id);
            assertTrue(source.exists());
        } finally { DownloadFiles.release(app, id); }
        assertFalse(staging.exists());
    }

    @Test public void preflightAccountsForCopiesAndOverflowWithoutTouchingTheSource() throws Exception {
        File space = new File("test") { @Override public long getUsableSpace() { return 9L << 20; } };
        DownloadFiles.requireSpace(space, 512L * 1024, 2);
        assertThrows(DownloadFiles.LowStorageException.class, () -> DownloadFiles.requireSpace(space, 512L * 1024 + 1, 2));
        assertThrows(DownloadFiles.LowStorageException.class, () -> DownloadFiles.requireSpace(space, Long.MAX_VALUE, 2));
        assertTrue(source.exists());
    }

    private final class Store extends ContentProvider {
        int inserted, deleted;
        boolean exists, pending, interruptInsert, refuseDelete;
        String owner = app.getPackageName(), name, path, mime;

        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return "video/mp4"; }

        @Override public Cursor query(Uri uri, String[] projection, String where, String[] args, String sort) {
            MatrixCursor cursor = new MatrixCursor(projection);
            if (exists && (args == null || name.equals(args[0])))
                cursor.addRow(new Object[]{51, owner, path, name, pending ? 1 : 0, target.length()});
            return cursor;
        }

        @Override public Uri insert(Uri uri, ContentValues values) {
            inserted++;
            pending = exists = true;
            path = values.getAsString("relative_path") + "/";
            mime = values.getAsString("mime_type");
            name = values.getAsString("_display_name");
            if (interruptInsert) throw new IllegalStateException("Interrupted");
            return item;
        }

        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_CREATE |
                    ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_TRUNCATE);
        }

        @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
            if (!pending || !exists) return 0;
            pending = false;
            name = values.getAsString("_display_name");
            return 1;
        }

        @Override public int delete(Uri uri, String where, String[] args) {
            assertTrue(where.contains("is_pending=1"));
            if (!exists || refuseDelete || !pending || !name.equals(args[0]) || !owner.equals(args[1])) return 0;
            deleted++;
            exists = false;
            return 1;
        }
    }
}
