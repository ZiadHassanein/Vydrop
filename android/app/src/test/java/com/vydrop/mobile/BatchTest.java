package com.vydrop.mobile;

import static org.junit.Assert.*;
import android.app.*;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import androidx.work.*;
import androidx.work.testing.WorkManagerTestInitHelper;
import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class BatchTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private static final String ONE = "https://example.org/first";
    private static final String TWO = "https://example.org/second.mp3";

    @Before public void start() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app, new Configuration.Builder()
                .setExecutor(new ArrayDeque<Runnable>()::addLast).build());
    }

    @After public void finish() { WorkManagerTestInitHelper.closeWorkDatabase(); }

    @Test public void multipleShareWaitsForSelectionAndHonorsDirectAudio() throws Exception {
        String batch = ONE + "\n" + TWO + "\n" + ONE;
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, batch);
        try (var screen = Robolectric.buildActivity(MainActivity.class, share).setup()) {
            var dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            var list = dialog.getListView();
            assertEquals(2, list.getCount());
            View second = list.getAdapter().getView(1, null, list);
            assertEquals("MP3", ((Button)((ViewGroup)second).getChildAt(1)).getText().toString());
            ((ViewGroup)second).getChildAt(0).performClick();
            assertEquals(screen.get().getString(R.string.batch_count, 1),
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get().isEmpty());
        }
    }

    @Test public void confirmationRespectsPerRowFormats() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            var app = screen.get();
            List<BatchDraft.Job> confirmed = new ArrayList<>();
            var dialog = BatchPicker.show(app, new Views(app), BatchDraft.pasted(ONE + " " + TWO),
                    DownloadOption.HD, false, confirmed::addAll);
            var list = dialog.getListView();
            var first = (ViewGroup)list.getAdapter().getView(0, null, list);
            first.getChildAt(1).performClick();
            var format = ShadowAlertDialog.getLatestAlertDialog().getListView();
            int mp3 = DownloadOption.MP3.ordinal();
            format.performItemClick(format.getAdapter().getView(mp3,null,format),mp3,mp3);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(app.getMainLooper()).idle();
            assertEquals(List.of(new BatchDraft.Job(ONE,DownloadOption.MP3),
                    new BatchDraft.Job(TWO,DownloadOption.MP3)), confirmed);
        }
    }

    @Test public void validRowsDedupeAndRejectOverflow() {
        assertEquals(2, BatchDraft.pasted(ONE + "\nhttp://a:b@example.org\n" + TWO + " " + ONE).size());
        StringBuilder rows = new StringBuilder();
        for (int i=0; i<101; i++) rows.append("https://example.org/").append(i).append('\n');
        assertThrows(IllegalArgumentException.class, () -> BatchDraft.pasted(rows));
        var direct = new BatchDraft.Source("https://example.org/movie.mp4", "movie");
        assertEquals(DownloadOption.QUICK, BatchDraft.choice(direct, DownloadOption.FULL_HD));
        assertEquals(DownloadOption.M4A, BatchDraft.choice(direct, DownloadOption.M4A));
    }

    @Test public void playlistDropsDuplicatesRestrictedAndLiveEntries() throws Exception {
        var data = new JSONObject("""
                {"entries":[null,{"title":"Episode one","url":"https://example.org/1"},
                {"url":"https://example.org/1"},{"url":"https://example.org/2","is_live":true},
                {"url":"https://example.org/3","availability":"private"},
                {"url":"https://example.org/4","has_drm":true},
                {"url":"https://example.org/5","live_status":"is_upcoming"},
                {"title":"Episode two","ie_key":"Youtube","id":"a1234567890"},
                {"url":"data:text/plain,secrets"}]}
                """);
        var items = BatchDraft.playlist(data);
        assertEquals(2, items.size());
        assertEquals("Episode one", items.get(0).title());
        assertEquals("https://www.youtube.com/watch?v=a1234567890", items.get(1).url());
    }

    @Test public void repeatedBatchKeepsJobsAndFoldersSeparate() throws Exception {
        List<BatchDraft.Job> jobs = List.of(new BatchDraft.Job(ONE,DownloadOption.HD), new BatchDraft.Job(TWO,DownloadOption.MP3));
        var selected = DownloadSpec.DEFAULT.withFolder("Lectures");
        assertEquals(new BatchQueue.Result(2,0,0), BatchQueue.run(app,jobs,selected));
        assertEquals(new BatchQueue.Result(0,2,0), BatchQueue.run(app,jobs,selected));
        assertEquals(new BatchQueue.Result(2,0,0), BatchQueue.run(app,jobs,DownloadSpec.DEFAULT));
        var work = WorkManager.getInstance(app);
        var item = work.getWorkInfosForUniqueWork(DownloadQueue.name(ONE, DownloadOption.HD, selected)).get().get(0);
        assertTrue(DownloadQueue.pause(app, item));
        var stopped = work.getWorkInfoById(item.getId()).get();
        var resumed = DownloadQueue.enqueue(app,ONE,DownloadOption.HD,stopped);
        resumed.operation().getResult().get();
        var retried = work.getWorkInfoById(resumed.id()).get();
        assertEquals(selected, DownloadQueue.spec(app,retried));
        assertEquals(DownloadQueue.transfer(item), DownloadQueue.transfer(retried));
    }

    @Test public void networkAndParallelPreferencesSurviveFreshReads() {
        assertEquals(2, DownloadQueue.limit(app));
        assertFalse(DownloadQueue.unmeteredOnly(app));
        DownloadQueue.settings(app, true, true);
        assertEquals(1, DownloadQueue.limit(app));
        assertTrue(DownloadQueue.unmeteredOnly(app));
        Shadows.shadowOf(app.getSystemService(android.net.ConnectivityManager.class)).setActiveNetworkInfo(null);
        assertFalse(DownloadQueue.networkAllowed(app));
    }
}
