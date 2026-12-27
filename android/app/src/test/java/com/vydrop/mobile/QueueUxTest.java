package com.vydrop.mobile;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.app.Application;
import android.app.Notification;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.work.*;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;
import java.net.SocketTimeoutException;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class QueueUxTest {
    private static final String URL = "https://example.org/sample.mp4";
    private Application app;

    @Before public void setup() {
        app = RuntimeEnvironment.getApplication();
        WorkManagerTestInitHelper.initializeTestWorkManager(app,
                new Configuration.Builder().setExecutor(new java.util.ArrayDeque<Runnable>()::addLast).build());
    }

    @After public void closeDatabase() { WorkManagerTestInitHelper.closeWorkDatabase(); }

    private static final String POST = "https://www.instagram.com/p/Test1_Ph0t0/";

    @Test public void instagramShareCanSaveAPhotoWithoutChangingTheVideoPreference() throws Exception {
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, POST + "?utm_source=ig_web_copy_link&img_index=2");
        try (var screen = Robolectric.buildActivity(MainActivity.class, share).setup()) {
            View root = screen.get().getWindow().getDecorView();
            TextView save = label(root, app.getString(R.string.save_photo));
            assertTrue(save.isShown());
            assertTrue(label(root, app.getString(R.string.download)).isShown());
            assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get().isEmpty());
            save.performClick();
            Shadows.shadowOf(app.getMainLooper()).idle();
            List<WorkInfo> jobs = WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get();
            assertEquals(1, jobs.size());
            assertEquals(DownloadOption.PHOTO, DownloadQueue.option(jobs.get(0)));
            String url = POST + "?img_index=2";
            String key = DownloadQueue.name(url, DownloadOption.PHOTO);
            assertNotEquals(key, DownloadQueue.name(url,DownloadOption.QUICK));
            assertEquals(url, TransferJournal.find(app,key).url());
            assertEquals("Photos", SaveRule.MEDIA.resolve(url,DownloadOption.PHOTO,DownloadSpec.DEFAULT).folder());
            screen.newIntent(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, URL));
            Shadows.shadowOf(app.getMainLooper()).idle();
            assertFalse(save.isShown());
            assertTrue(label(root, app.getString(R.string.download)).isShown());
        }
    }

    @Test @Config(qualifiers = "ar-w320dp-h640dp-night")
    public void failedInstagramPostCanBeReplacedWithAnImageJob() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            String error = "ERROR: [Instagram] Test1_Ph0t0: There is no video in this post";
            Data old = new Data.Builder().putString("url", POST).putString("error", error).build();
            ViewGroup card = row(screen.get(), WorkInfo.State.FAILED, old, Data.EMPTY);
            assertNull(label(card, error));
            assertNull(label(card, app.getString(R.string.retry)));
            assertNotNull(label(card, app.getString(R.string.photo_available)));
            assertNotNull(label(card, app.getString(R.string.instagram_image_only)));
            assertEquals(DownloadIssue.INSTAGRAM_PHOTO,
                    DownloadIssue.classify(app, new Exception("ERROR: [Instagram] VYDROP_INSTAGRAM_PHOTO")));
            assertEquals(DownloadIssue.NO_PHOTO, DownloadIssue.classify(app, new Exception("VYDROP_INSTAGRAM_NO_PHOTO")));
            label(card, "حفظ الصورة").performClick();
            Shadows.shadowOf(app.getMainLooper()).idle();
            List<WorkInfo> jobs = WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get();
            assertEquals(1,jobs.size());
            assertEquals(DownloadOption.PHOTO,DownloadQueue.option(jobs.get(0)));
        }
    }

    private WorkInfo enqueue(String url, WorkInfo previous) throws Exception {
        var submission = DownloadQueue.enqueue(app, url, DownloadOption.QUICK, previous);
        submission.operation().getResult().get();
        return WorkManager.getInstance(app).getWorkInfoById(submission.id()).get();
    }

    @Test public void pauseSurvivesPruningAndResumesWithTheSameTransfer() throws Exception {
        WorkManager manager = WorkManager.getInstance(app);
        WorkInfo first = enqueue(URL, null);
        UUID id = DownloadQueue.transfer(first);
        File folder = DownloadFiles.prepare(app, id);
        try {
            File partial = new File(folder, "direct.part");
            Files.write(partial.toPath(), new byte[]{1, 2, 3});
            assertTrue(DownloadQueue.pause(app, first));
            WorkInfo stopped = manager.getWorkInfoById(first.getId()).get();
            assertEquals(WorkInfo.State.CANCELLED, stopped.getState());
            assertFalse(TransferJournal.forget(app, stopped, false));
            manager.pruneWork().getResult().get();
            assertNull(manager.getWorkInfoById(first.getId()).get());
            WorkInfo paused = DownloadQueue.visible(app, List.of()).get(0);
            assertEquals(URL, paused.getOutputData().getString("url"));
            assertEquals(id, DownloadQueue.transfer(paused));
            assertEquals(WorkInfo.State.CANCELLED, paused.getState());
            WorkInfo resumed = enqueue(URL, paused);
            assertNotEquals(first.getId(), resumed.getId());
            assertEquals(id, DownloadQueue.transfer(resumed));
            assertFalse(TransferJournal.forget(app, stopped, true));
            assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(partial.toPath()));
            assertEquals(1, DownloadQueue.visible(app, List.of(resumed)).size());
        } finally { DownloadFiles.discard(folder); }
    }

    @Test public void resharingAfterFailureReusesPartialAndNeverAnotherProfile() throws Exception {
        UUID id = UUID.randomUUID();
        String key = DownloadQueue.name(URL, DownloadOption.QUICK);
        assertTrue(TransferJournal.begin(app, URL, DownloadOption.QUICK, id, id, 10));
        TransferJournal.failure(app, id, key, TransferProgress.bytes("transfer", 120, 240, 0, -1), "CONNECTION");
        WorkInfo failed = DownloadQueue.visible(app, List.of()).get(0);
        assertEquals(WorkInfo.State.FAILED, failed.getState());
        assertEquals(120, failed.getProgress().getLong("bytes", 0));
        assertEquals("CONNECTION", failed.getOutputData().getString("issue"));
        assertNull(TransferJournal.find(app, DownloadQueue.name(URL, DownloadOption.MP3)));
        WorkInfo retry = enqueue(URL, null);
        assertEquals(id, DownloadQueue.transfer(retry));
        assertEquals(retry.getId(), TransferJournal.find(app, key).work());
        assertFalse(TransferJournal.forget(app, failed, true));
        assertTrue(TransferJournal.forget(app, retry, true));
        assertNull(TransferJournal.find(app, key));
    }

    @Test public void interruptedPauseFinishesCancellationAndShowsLastBytes() throws Exception {
        WorkInfo running = enqueue(URL, null);
        WorkInfo progress = new WorkInfo(running.getId(), WorkInfo.State.RUNNING, running.getTags(), Data.EMPTY,
                TransferProgress.bytes("transfer", 24, 32, 4, 2));
        assertTrue(TransferJournal.pause(app, progress));
        // Simulate a force stop before cancelWorkById reached WorkManager.
        DownloadQueue.visible(app, List.of(running));
        WorkInfo cancelled = WorkManager.getInstance(app).getWorkInfoById(running.getId()).get();
        assertEquals(WorkInfo.State.CANCELLED, cancelled.getState());
        WorkInfo recovered = DownloadQueue.visible(app, List.of(cancelled)).get(0);
        assertEquals(24, recovered.getProgress().getLong("bytes", -1));
        assertEquals(75, recovered.getProgress().getInt("percent", -1));
    }

    @Test @Config(qualifiers = "ar-w320dp-h640dp-night")
    public void arabicPauseAndResumeAreDistinctFromCancelAndDiscard() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            ViewGroup active = row(screen.get(), WorkInfo.State.RUNNING, Data.EMPTY, Data.EMPTY);
            assertNotNull(label(active, "إيقاف مؤقت"));
            assertNotNull(label(active, app.getString(R.string.cancel_download)));
            ViewGroup paused = row(screen.get(), WorkInfo.State.CANCELLED,
                    new Data.Builder().putString("url", URL).build(), TransferProgress.bytes("transfer", 100, 200, 0, -1));
            assertNotNull(label(paused, "استئناف"));
            assertNotNull(label(paused, app.getString(R.string.discard)));
            assertEquals(50, bar(paused).getProgress());
        }
    }

    @Test public void duplicateResolutionUsesTheAcceptedWorkIdAndKeepsAudioSeparate() throws Exception {
        DownloadQueue.Submission first = DownloadQueue.enqueue(app, URL, DownloadOption.QUICK, null);
        first.operation().getResult().get();
        DownloadQueue.Submission second = DownloadQueue.enqueue(app, URL, DownloadOption.QUICK, null);
        second.operation().getResult().get();
        DownloadQueue.Submission audio = DownloadQueue.enqueue(app, URL, DownloadOption.MP3, null);
        audio.operation().getResult().get();
        assertNotEquals(first.id(), second.id());
        assertEquals(first.name(), second.name());
        assertNotEquals(first.name(), audio.name());
        List<WorkInfo> accepted = WorkManager.getInstance(app).getWorkInfosForUniqueWork(second.name()).get();
        assertEquals(1, accepted.size());
        assertEquals(first.id(), second.accepted(accepted).getId());
        assertEquals(2, WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get().size());
    }

    @Test public void notificationCancelOpensConfirmationForTheRightJobAndKeepPreservesIt() throws Exception {
        DownloadQueue.Submission first = DownloadQueue.enqueue(app, URL, DownloadOption.QUICK, null);
        first.operation().getResult().get();
        VideoWorker worker = TestListenableWorkerBuilder.from(app, VideoWorker.class).setId(first.id()).build();
        Notification notification = worker.getForegroundInfo().getNotification();
        assertNotEquals(notification.contentIntent, notification.actions[0].actionIntent);
        assertNotEquals(notification.contentIntent, CancelDownload.notificationAction(app, UUID.randomUUID(), false));
        Intent tap = Shadows.shadowOf(notification.actions[0].actionIntent).getSavedIntent();
        assertEquals(first.id().toString(), tap.getStringExtra("workId"));
        assertTrue(tap.getBooleanExtra("confirmCancel", false));
        try (var screen = Robolectric.buildActivity(MainActivity.class, tap).setup()) {
            Shadows.shadowOf(app.getMainLooper()).idle();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(dialog);
            assertEquals(app.getString(R.string.cancel_title), Shadows.shadowOf(dialog).getTitle().toString());
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            Shadows.shadowOf(app.getMainLooper()).idle();
            assertFalse(dialog.isShowing());
            WorkInfo kept = WorkManager.getInstance(app).getWorkInfoById(first.id()).get();
            assertFalse(kept.toString(), kept.getState().isFinished());
        }
    }

    @Test public void localizedFailureActionsNeverPrintExtractorDetails() throws Exception {
        assertEquals(DownloadIssue.CONNECTION, DownloadIssue.classify(app, new SocketTimeoutException()));
        assertEquals(DownloadIssue.BUSY, DownloadIssue.classify(app, new Exception("HTTP 429")));
        assertEquals(DownloadIssue.STORAGE, DownloadIssue.classify(app, new DownloadFiles.LowStorageException()));
        assertEquals(DownloadIssue.FORMAT, DownloadIssue.classify(app, new MediaValidation.InvalidMediaException()));
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            Data failed = new Data.Builder().putString("url", URL).putString("error",
                    "ERROR requested format is not available https://example.org/?secret=private").build();
            ViewGroup row = row(screen.get(), WorkInfo.State.FAILED, failed, Data.EMPTY);
            assertNotNull(label(row, app.getString(R.string.queue_format_error)));
            assertNull(label(row, failed.getString("error")));
            TextView change = label(row, app.getString(R.string.change_format));
            assertEquals(app.getColor(R.color.ink), change.getCurrentTextColor());
            change.performClick();
            TextView input = screen.get().findViewById(android.R.id.input);
            assertEquals(URL, input.getText().toString());
            assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get().isEmpty());
        }
    }

    @Test @Config(qualifiers = "ar-w320dp-h640dp-night")
    public void separateTracksAndVerificationKeepAnHonestProgressBar() throws Exception {
        Data audio = TransferProgress.bytes("audio", 1, 4, 1, 3);
        Data second = new Data.Builder().putAll(audio).putBoolean("videoReceived", true).build();
        assertFalse(TransferProgress.describe(app, audio).contains("✓"));
        assertTrue(TransferProgress.describe(app, second).contains("اكتمل تنزيل الفيديو"));
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            ViewGroup downloading = row(screen.get(), WorkInfo.State.RUNNING, Data.EMPTY, second);
            assertNotNull(label(downloading, TransferProgress.describe(app, second)));
            assertEquals(25, bar(downloading).getProgress());
            ViewGroup checking = row(screen.get(), WorkInfo.State.RUNNING, Data.EMPTY,
                    TransferProgress.stage("verifying"));
            assertTrue(bar(checking).isIndeterminate());
            ViewGroup done = row(screen.get(), WorkInfo.State.SUCCEEDED, Data.EMPTY, Data.EMPTY);
            assertEquals(100, bar(done).getProgress());
        }
    }

    private ViewGroup row(MainActivity activity, WorkInfo.State state, Data output, Data progress) throws Exception {
        var method = MainActivity.class.getDeclaredMethod("jobRow", WorkInfo.class);
        method.setAccessible(true);
        return (ViewGroup) method.invoke(activity, new WorkInfo(UUID.randomUUID(), state,
                Set.of("option=QUICK", "site=example.org"), output, progress));
    }

    private static TextView label(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return label;
        if (view instanceof ViewGroup parent) for (int i = 0; i < parent.getChildCount(); i++) {
            TextView match = label(parent.getChildAt(i), text);
            if (match != null) return match;
        }
        return null;
    }

    private static ProgressBar bar(ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++)
            if (parent.getChildAt(i) instanceof ProgressBar progress) return progress;
        throw new AssertionError("Missing transfer progress");
    }
}
