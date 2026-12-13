package com.vydrop.mobile;

import android.app.Application;
import android.app.AlertDialog;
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
import android.widget.ImageButton;
import android.widget.ScrollView;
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
import org.robolectric.shadows.ShadowAlertDialog;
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

    @Test public void contactRequiresExplicitChoiceAndUsesOnlyTheSelectedDestination() throws Exception {
        var screen = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = screen.get();
            View content = activity.findViewById(android.R.id.content);
            ImageButton contact = findAction(content, "Contact us");
            assertNotNull(contact);
            assertEquals("Contact us", contact.getTooltipText().toString());
            assertSame(findAction(content, "Check for updates").getParent(), contact.getParent());
            String[][] choices = {
                    {"ziadmuhammed501@gmail.com", "mailto:ziadmuhammed501@gmail.com"},
                    {"heba00537@gmail.com", "mailto:heba00537@gmail.com"},
                    {"@ZiadHassanein", "https://github.com/ZiadHassanein"},
                    {"@heba00537-web", "https://github.com/heba00537-web"},
                    {"in/ziad-hassanein", "https://www.linkedin.com/in/ziad-hassanein/"},
                    {"in/heba-hassan-69b15b350", "https://www.linkedin.com/in/heba-hassan-69b15b350/"}
            };
            for (String[] choice : choices) {
                contact.performClick();
                AlertDialog chooser = ShadowAlertDialog.getLatestAlertDialog();
                assertTrue(chooser.isShowing());
                assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
                findText(Shadows.shadowOf(chooser).getView(), choice[0]).performClick();
                Intent intent = Shadows.shadowOf(activity).getNextStartedActivity();
                boolean email = choice[1].startsWith("mailto:");
                assertEquals(email ? Intent.ACTION_SENDTO : Intent.ACTION_VIEW, intent.getAction());
                assertEquals(choice[1], intent.getDataString());
                assertEquals(!email, intent.hasCategory(Intent.CATEGORY_BROWSABLE));
                assertNull(intent.getExtras());
                assertFalse(chooser.isShowing());
            }
            assertTrue(downloads().isEmpty());
        } finally { screen.pause().stop().destroy(); }
    }

    @Test @Config(qualifiers = "ar-w320dp-h640dp-night")
    public void arabicContactListScrollsAndKeepsAddressesReadable() {
        var screen = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = screen.get();
            ImageButton contact = findAction(activity.findViewById(android.R.id.content), "تواصل معنا");
            Views ui = new Views(activity);
            assertTrue(contact.getMinimumWidth() >= ui.dp(48));
            assertTrue(contact.getMinimumHeight() >= ui.dp(48));
            contact.performClick();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            ScrollView list = (ScrollView) Shadows.shadowOf(dialog).getView();
            assertEquals("تواصل معنا", Shadows.shadowOf(dialog).getTitle().toString());
            assertTrue(findText(list, "البريد الإلكتروني").isAccessibilityHeading());
            assertTrue(findText(list, "GitHub").isAccessibilityHeading());
            assertTrue(findText(list, "LinkedIn").isAccessibilityHeading());
            list.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(264), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(ui.dp(180), View.MeasureSpec.EXACTLY));
            list.layout(0, 0, list.getMeasuredWidth(), list.getMeasuredHeight());
            assertTrue(list.getChildAt(0).getHeight() > list.getHeight());
            TextView address = findText(list, "ziadmuhammed501@gmail.com");
            assertEquals(View.TEXT_DIRECTION_LTR, address.getTextDirection());
            assertTrue(address.getHeight() >= ui.dp(48));
            assertNull(address.getEllipsize());
            TextView profile = findText(list, "in/heba-hassan-69b15b350");
            assertEquals(View.TEXT_DIRECTION_LTR, profile.getTextDirection());
            assertNull(profile.getEllipsize());
            assertTrue(profile.getHeight() >= ui.dp(48));
            screen.newIntent(share("https://example.org/another"));
            assertFalse(dialog.isShowing());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        } finally { screen.pause().stop().destroy(); }
    }

    @Test public void missingMailAppOffersCopyOnlyOnRequest() {
        var screen = Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity activity = screen.get();
            ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("test", "unchanged"));
            Shadows.shadowOf(app).checkActivities(true);
            findAction(activity.findViewById(android.R.id.content), "Contact us").performClick();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            findText(Shadows.shadowOf(dialog).getView(), "heba00537@gmail.com").performClick();
            AlertDialog fallback = ShadowAlertDialog.getLatestAlertDialog();
            assertNotSame(dialog, fallback);
            assertEquals("unchanged", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
            fallback.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(activity.getMainLooper()).idle();
            assertEquals("heba00537@gmail.com", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        } finally {
            Shadows.shadowOf(app).checkActivities(false);
            screen.pause().stop().destroy();
        }
    }

    private static ImageButton findAction(View view, String description) {
        if (view instanceof ImageButton button && description.equals(button.getContentDescription())) return button;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageButton found = findAction(group.getChildAt(i), description);
                if (found != null) return found;
            }
        }
        return null;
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
