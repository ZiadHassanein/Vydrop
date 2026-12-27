package com.vydrop.mobile;

import static org.junit.Assert.*;
import android.app.*;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import androidx.work.*;
import androidx.work.testing.WorkManagerTestInitHelper;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PresetTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private static final String SITE = "https://www.example.org/watch?id=9";

    @Before public void start() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app, new Configuration.Builder()
                .setExecutor(new ArrayDeque<Runnable>()::addLast).build());
    }

    @After public void finish() { WorkManagerTestInitHelper.closeWorkDatabase(); }

    @Test public void presetRoundTripOmitsSourceBoundChoices() {
        DownloadSpec inspected = new DownloadSpec("Study","137+140",720,"en",0,"en",true,true);
        var saved = DownloadPreset.capture("  Study  ", DownloadOption.QUICK, inspected, SaveRule.SITE);
        saved.save(app);
        var restored = DownloadPreset.load(app).get(0);
        assertEquals("Study", restored.name());
        assertEquals(DownloadOption.HD, restored.option());
        assertEquals(SaveRule.SITE, restored.rule());
        assertEquals(DownloadSpec.DEFAULT.withFolder("Study"), restored.output());
        assertThrows(IllegalArgumentException.class, () ->
                DownloadPreset.capture("\n", DownloadOption.HD, inspected, SaveRule.SITE));
        var sound = new DownloadSpec("Podcasts","140",0,"ar",192,"",false,false);
        var changed = DownloadPreset.capture("study",DownloadOption.MP3,sound,SaveRule.MEDIA);
        assertTrue(changed.exists(app));
        changed.save(app);
        assertEquals(1,DownloadPreset.load(app).size());
        var audio = DownloadPreset.load(app).get(0);
        assertFalse(audio.output().cover());
        assertEquals(192,audio.output().bitrate());
        assertEquals("",audio.output().format());
        audio.delete(app);
        assertTrue(DownloadPreset.load(app).isEmpty());
    }

    @Test public void foldersStayInsideVydropAndManualNamesRemainIntact() {
        var original = DownloadSpec.DEFAULT.withFolder("English");
        assertEquals(original,SaveRule.MANUAL.resolve(SITE, DownloadOption.QUICK, original));
        assertEquals("example.org",SaveRule.SITE.resolve(SITE, DownloadOption.QUICK, original).folder());
        assertEquals("Audio", SaveRule.MEDIA.resolve(SITE, DownloadOption.MP3, original).folder());
        assertEquals("Videos", SaveRule.MEDIA.resolve(SITE, DownloadOption.QUICK, original).folder());
        String host = SaveRule.SITE.resolve("https://[::1]/../../abc", DownloadOption.QUICK, original).folder();
        assertFalse(host.contains(":"));
        assertFalse(host.contains("/"));
        assertEquals(SaveRule.MANUAL,SaveRule.from("unrecognized"));
    }

    @Test public void batchRoutingUsesEachItemsProfileAndKeepsItsDirectoryAfterPause() throws Exception {
        var audio = new DownloadSpec("", "",0,"",192,"",false,false);
        var jobs = List.of(new BatchDraft.Job(SITE,DownloadOption.QUICK), new BatchDraft.Job(SITE,DownloadOption.MP3));
        assertEquals(new BatchQueue.Result(2,0,0),BatchQueue.run(app,jobs,audio,SaveRule.MEDIA));
        assertEquals(new BatchQueue.Result(0,2,0),BatchQueue.run(app,jobs,audio,SaveRule.MEDIA));
        var manager = WorkManager.getInstance(app);
        String key = DownloadQueue.name(SITE,DownloadOption.MP3,audio.withFolder("Audio"));
        var request = manager.getWorkInfosForUniqueWork(key).get().get(0);
        assertTrue(DownloadQueue.pause(app,request));
        var previous = manager.getWorkInfoById(request.getId()).get();
        var resumed = DownloadQueue.enqueue(app,SITE,DownloadOption.MP3,previous);
        resumed.operation().getResult().get();
        assertEquals(key,resumed.name());
        assertEquals(audio.withFolder("Audio"),DownloadQueue.spec(app,manager.getWorkInfoById(resumed.id()).get()));
        String videoKey = DownloadQueue.name(SITE,DownloadOption.QUICK,DownloadSpec.DEFAULT.withFolder("Videos"));
        assertEquals(1,manager.getWorkInfosForUniqueWork(videoKey).get().size());
    }

    @Test public void applyingPresetChangesTheDraftWithoutStartingATransfer() throws Exception {
        DownloadSpec audio = new DownloadSpec("", "", 0, "", 192, "",false,false);
        DownloadPreset.capture("Podcasts",DownloadOption.MP3,audio,SaveRule.SITE).save(app);
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,SITE);
        try (var screen = Robolectric.buildActivity(MainActivity.class,share).setup()) {
            var current = screen.get();
            var menu = MainActivity.class.getDeclaredMethod("showPresets");
            menu.setAccessible(true);
            menu.invoke(current);
            var list = ShadowAlertDialog.getLatestAlertDialog().getListView();
            assertEquals(2,list.getCount());
            list.performItemClick(list.getAdapter().getView(1,null,list),1,1);
            var confirm = ShadowAlertDialog.getLatestAlertDialog();
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(current.getMainLooper()).idle();
            View root = current.findViewById(android.R.id.content);
            assertNotNull(label(root, "Downloads/Vydrop/example.org"));
            assertNotNull(label(root, "MP3 · 192 kbps"));
            assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get().isEmpty());
            label(root, "Download").performClick();
            String key = DownloadQueue.name(SITE,DownloadOption.MP3,audio.withFolder("example.org"));
            assertEquals(1,WorkManager.getInstance(app).getWorkInfosForUniqueWork(key).get().size());
        }
    }

    private static TextView label(View v, String text) {
        if (v instanceof TextView t && text.contentEquals(t.getText())) return t;
        if (v instanceof ViewGroup g) for(int i=0; i<g.getChildCount(); i++) {
            var t = label(g.getChildAt(i),text);
            if (t != null) return t;
        }
        return null;
    }
}
