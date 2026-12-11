package com.vydrop.mobile;

import android.app.Application;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.CursorLoader;
import android.database.MatrixCursor;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.ConnectivityManager;
import android.provider.MediaStore;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.os.Bundle;
import androidx.work.*;
import androidx.work.testing.WorkManagerTestInitHelper;
import androidx.work.testing.TestListenableWorkerBuilder;
import java.nio.file.Files;
import java.io.File;
import java.util.UUID;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ShareFlowTest {
    private Application app;
    private WorkManager work;

    @After public void closeDatabase() { WorkManagerTestInitHelper.closeWorkDatabase(); }

    @Before public void setup() {
        app = RuntimeEnvironment.getApplication();
        Configuration config = new Configuration.Builder().setExecutor(Runnable::run).build();
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config);
        work = WorkManager.getInstance(app);
    }

    private Intent share(String text) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
    }
    private List<WorkInfo> downloads() throws Exception {
        return work.getWorkInfosByTag(VideoWorker.TAG).get();
    }

    @Test public void sharesheetOpensVideoChoicesAndWaitsForConfirmation() throws Exception {
        Intent first = share("Watch this video\nhttps://example.org/clip?x=1&y=2");
        assertTrue(app.getPackageManager().queryIntentActivities(first, PackageManager.MATCH_DEFAULT_ONLY)
                .stream().anyMatch(r -> r.activityInfo.name.equals(MainActivity.class.getName())));
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class, first).setup();
        View content = screen.get().findViewById(android.R.id.content);
        TextView field = screen.get().findViewById(android.R.id.input);
        assertEquals("https://example.org/clip?x=1&y=2", field.getText().toString());
        assertTrue(findText(content, "Video").isSelected());
        for (String label : List.of("Audio", "Quick download", "Best available", "1080p", "720p", "480p"))
            assertTrue(label, findText(content, label).isShown());
        findText(content, "720p").performClick();
        assertTrue(findText(content, "720p").isSelected());
        assertTrue(downloads().isEmpty());
        Bundle saved = new Bundle();
        screen.pause().saveInstanceState(saved).stop().destroy();
        screen = Robolectric.buildActivity(MainActivity.class, first).create(saved).start()
                .restoreInstanceState(saved).resume().visible();
        content = screen.get().findViewById(android.R.id.content);
        field = screen.get().findViewById(android.R.id.input);
        assertEquals("https://example.org/clip?x=1&y=2", field.getText().toString());
        assertTrue(findText(content, "720p").isSelected());
        assertTrue(downloads().isEmpty());
        findText(content, "Download").performClick();
        assertEquals(1, downloads().size());
        assertEquals(DownloadOption.HD, DownloadQueue.option(downloads().get(0)));
        assertTrue(findText(content, "Download queue").isShown());
        screen.pause().stop().destroy();
    }

    @Test public void newShareFromLibraryOrQueueAllowsAudioAndAvoidsDuplicateWork() throws Exception {
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class).setup();
        View content = screen.get().findViewById(android.R.id.content);
        findText(content, "Library").performClick();
        Intent intent = share("https://example.org/one");
        screen.newIntent(intent);
        assertTrue(findText(content, "Audio").isShown());
        findText(content, "Audio").performClick();
        assertTrue(findText(content, "M4A").isSelected());
        findText(content, "MP3").performClick();
        assertTrue(findText(content, "MP3").isSelected());
        assertNull(findText(content, "720p"));
        assertTrue(downloads().isEmpty());
        findText(content, "Download").performClick();
        assertEquals(1, downloads().size());
        assertEquals(DownloadOption.MP3, DownloadQueue.option(downloads().get(0)));
        screen.newIntent(intent);
        assertTrue(findText(content, "MP3").isSelected());
        assertTrue(findText(content, "Download").isShown());
        findText(content, "Download").performClick();
        assertEquals(1, downloads().size());
        screen.newIntent(intent);
        findText(content, "Video").performClick();
        assertEquals(1, downloads().size());
        findText(content, "Download").performClick();
        assertEquals(2, downloads().size());
        assertTrue(downloads().stream().anyMatch(w -> DownloadQueue.option(w) == DownloadOption.QUICK));
        screen.pause().stop().destroy();
    }

    @Test @Config(qualifiers = "ar-w320dp-h640dp-night")
    public void secondShareReplacesDraftAndInvalidShareCannotQueueAnOldLink() throws Exception {
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class,
                share("https://example.org/first")).setup();
        View content = screen.get().findViewById(android.R.id.content);
        TextView field = screen.get().findViewById(android.R.id.input);
        assertTrue(findText(content, "فيديو").isShown());
        screen.newIntent(share("not a link"));
        assertEquals("", field.getText().toString());
        assertNotNull(field.getError());
        Intent second = new Intent(Intent.ACTION_SEND).setType("text/plain");
        second.setClipData(ClipData.newPlainText("link", "فيديو https://second.example.org/clip"));
        screen.newIntent(second);
        assertNull(field.getError());
        assertEquals("https://second.example.org/clip", field.getText().toString());
        findText(content, "صوت").performClick();
        assertTrue(findText(content, "M4A").isSelected());
        assertTrue(downloads().isEmpty());
        findText(content, "تنزيل").performClick();
        assertEquals(1, downloads().size());
        assertEquals(DownloadOption.M4A, DownloadQueue.option(downloads().get(0)));
        assertEquals("second.example.org", DownloadQueue.tag(downloads().get(0), "site="));
        screen.pause().stop().destroy();
    }

    @Test @Config(qualifiers = "ar-w320dp-h640dp-night")
    public void arabicDarkPhoneCanPasteAndQueue() throws Exception {
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = screen.get();
        View content = activity.findViewById(android.R.id.content);
        assertEquals(View.LAYOUT_DIRECTION_RTL, activity.getResources().getConfiguration().getLayoutDirection());
        assertEquals(0xff17191e, activity.getColor(R.color.page));
        activity.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("link", "فيديو https://example.org/clip"));
        findText(content, "لصق").performClick();
        TextView field = activity.findViewById(android.R.id.input);
        assertEquals("https://example.org/clip", field.getText().toString());
        findText(content, "تنزيل").performClick();
        assertEquals(1, downloads().size());
        assertTrue(findText(content, "قائمة التنزيل").isShown());
        screen.pause().stop().destroy();
    }

    @Test public void parsesCaptionsAndRejectsUnusableShares() {
        assertEquals("https://example.org/a_(b)?v=1", ShareLink.parse("Watch (https://example.org/a_(b)?v=1)."));
        assertEquals("https://example.org/a", ShareLink.parse("فيديو\nhttps://example.org/a"));
        assertNull(ShareLink.parse("file:///tmp/movie"));
        assertNull(ShareLink.parse("https://user:password@example.org/a"));
        assertNull(ShareLink.parse("https://example.org/a https://example.org/b"));
    }

    @Test public void interruptedWorkReusesPartialBytesAndCancellationRemovesOnlyThatJob() throws Exception {
        UUID id = UUID.randomUUID();
        File partial = new File(DownloadFiles.prepare(app, id), "clip.mp4.part");
        byte[] bytes = {1, 2, 3, 4};
        Files.write(partial.toPath(), bytes);
        VideoWorker worker = TestListenableWorkerBuilder.from(app, VideoWorker.class).setId(id)
                .setInputData(new Data.Builder().putString("url", "https://example.org/video").build()).build();
        Shadows.shadowOf(app.getSystemService(ConnectivityManager.class)).setActiveNetworkInfo(null);
        assertEquals(ListenableWorker.Result.retry(), worker.doWork());
        assertArrayEquals(bytes, Files.readAllBytes(new File(DownloadFiles.prepare(app, id), partial.getName()).toPath()));
        File other = DownloadFiles.prepare(app, UUID.randomUUID());
        DownloadFiles.discard(DownloadFiles.directory(app, id));
        assertFalse(partial.exists());
        assertTrue(other.isDirectory());
        assertTrue(VideoWorker.transientConnectionFailure("Connection reset by peer"));
        assertFalse(VideoWorker.transientConnectionFailure("No space left on device"));
    }

    @Test public void completedFileAppearsAndOpensWithNoWorkHistory() throws Exception {
        assertTrue(downloads().isEmpty());
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = screen.get();
        CursorLoader loader = (CursorLoader) activity.onCreateLoader(0, null);
        assertEquals(MediaStore.Downloads.EXTERNAL_CONTENT_URI, loader.getUri());
        assertArrayEquals(new String[]{"Download/Vydrop/", "video/%", "audio/%"}, loader.getSelectionArgs());
        assertTrue(loader.getSelection().contains("is_pending = 0"));
        SQLiteDatabase catalog = SQLiteDatabase.create(null);
        catalog.execSQL("CREATE TABLE downloads (_id INTEGER PRIMARY KEY, _display_name TEXT, relative_path TEXT, is_pending INTEGER, mime_type TEXT, date_added INTEGER, _size INTEGER)");
        catalog.execSQL("INSERT INTO downloads VALUES (42,'My saved clip.mp4','Download/Vydrop/',0,'video/mp4',1725000000,1400)," +
                "(43,'Pending','Download/Vydrop/',1,'video/mp4',20,100),(44,'Other folder','Download/',0,'video/mp4',30,300)," +
                "(45,'My saved song.mp3','Download/Vydrop/',0,'audio/mpeg',5,400)");
        ShadowContentResolver.registerProviderInternal("media", new ContentProvider() {
            @Override public boolean onCreate() { return true; }
            @Override public Cursor query(android.net.Uri uri, String[] projection, String selection, String[] args, String sort) {
                return catalog.query("downloads", projection, selection, args, null, null, sort);
            }
            @Override public String getType(android.net.Uri uri) { return "video/mp4"; }
            @Override public android.net.Uri insert(android.net.Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
            @Override public int update(android.net.Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
            @Override public int delete(android.net.Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
        });
        Cursor cursor = loader.loadInBackground();
        assertEquals(2, cursor.getCount());
        activity.onLoadFinished(loader, cursor);
        View content = activity.findViewById(android.R.id.content);
        assertNotNull(findText(content, "My saved clip.mp4"));
        assertTrue(findText(content, DateUtils.formatDateTime(activity, 1725000000000L,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR |
                DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME)).isShown());
        assertNotNull(findText(content, "My saved song.mp3"));
        View row = (View) findText(content, "My saved clip.mp4").getParent().getParent();
        assertTrue(row.performClick());
        assertEquals(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, 42),
                Shadows.shadowOf(activity).getNextStartedActivity().getData());
        findText(content, "View all").performClick();
        TextView search = activity.findViewById(android.R.id.edit);
        search.setText("SONG");
        assertTrue(findText(content, "Library").isShown());
        search.setText("no such song");
        assertTrue(findText(content, activity.getString(R.string.no_results)).isShown());
        findText(content, activity.getString(R.string.filter_clear)).performClick();
        assertEquals("", search.getText().toString());
        assertFalse(findText(content, activity.getString(R.string.empty)).isShown());
        activity.onLoadFinished(loader, new MatrixCursor(loader.getProjection()));
        assertNull(findText(content, "My saved clip.mp4"));
        findText(content, activity.getString(R.string.start_new)).performClick();
        assertTrue(findText(content, activity.getString(R.string.add_download)).isShown());
        screen.pause().stop().destroy();
        cursor.close();
        catalog.close();
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return label;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = findText(group.getChildAt(i), text);
                if (match != null) return match;
            }
        }
        return null;
    }
}
