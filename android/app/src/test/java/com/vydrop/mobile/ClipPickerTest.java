package com.vydrop.mobile;

import static org.junit.Assert.*;
import android.app.*;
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

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ClipPickerTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private static final String URL = "https://example.org/clip.mp4";

    @Test public void localizedTimesKeepMillisecondPrecisionAndRejectInvalidValues() {
        assertEquals(90500, ClipPicker.parse(" 1:30.500 "));
        assertEquals(90500, ClipPicker.parse("٠٠:٠١:٣٠٫٥"));
        assertEquals(90500, ClipPicker.parse("90,5"));
        assertEquals(86400000, ClipPicker.parse("24:00:00"));
        assertEquals("00:01:30.500", ClipPicker.format(90500));
        for (String bad : List.of("", "-1", "1:60", "24:00:00.001", "0.0001", "0:1:2:3", "9999999999", "1:"))
            assertThrows(IllegalArgumentException.class, () -> ClipPicker.parse(bad));
    }

    @Test public void chapterBoundsUseNextStartAndDurationWithoutInventingTimes() throws Exception {
        JSONObject info = new JSONObject("""
                {"duration":120,"chapters":[
                {"title":"Intro","start_time":0},
                {"title":"Talk","start_time":12.345,"end_time":80},
                {"title":"Invalid","start_time":50,"end_time":45},
                {"title":"Outside","start_time":60,"end_time":125},
                {"title":"Outro","start_time":80}]}
                """);
        var chapters = ClipPicker.chapters(info);
        assertEquals(3,chapters.size());
        assertEquals(new ClipPicker.Chapter(0,12345,"Intro"), chapters.get(0));
        assertEquals(new ClipPicker.Chapter(12345,80000,"Talk"), chapters.get(1));
        assertEquals(new ClipPicker.Chapter(80000,120000,"Outro"), chapters.get(2));
        assertTrue(ClipPicker.chapters(new JSONObject()).isEmpty());
    }

    @Test public void rangeSurvivesRoutingButDoesNotLeakIntoReusablePresets() {
        var clip = DownloadSpec.DEFAULT.withClip(500,1500);
        var picked = SaveRule.MEDIA.resolve(URL,DownloadOption.QUICK,clip);
        assertEquals(500,picked.startMs());
        assertEquals(1500,picked.endMs());
        assertEquals(0,DownloadPreset.capture("Study",DownloadOption.QUICK,picked,SaveRule.MEDIA).output().endMs());
        assertNotEquals(DownloadQueue.name(URL,DownloadOption.QUICK,clip),
                DownloadQueue.name(URL,DownloadOption.QUICK,DownloadSpec.DEFAULT));
    }

    @Test public void directVideoRequiresConfirmedValidStartAndEnd() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app,
                new Configuration.Builder().setExecutor(new ArrayDeque<Runnable>()::addLast).build());
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = screen.get();
            List<DownloadSpec> selected = new ArrayList<>();
            AlertDialog dialog = ClipPicker.show(activity,new Views(activity),URL,DownloadSpec.DEFAULT,selected::add);
            List<EditText> fields = new ArrayList<>();
            inputs(dialog.getWindow().getDecorView(),fields);
            assertEquals(2,fields.size());
            fields.get(0).setText("10");
            fields.get(1).setText("5");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());
            assertTrue(selected.isEmpty());
            fields.get(1).setText("0:20.500");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(List.of(DownloadSpec.DEFAULT.withClip(10000,20500)),selected);
        } finally { WorkManagerTestInitHelper.closeWorkDatabase(); }
    }

    private static void inputs(View v,List<EditText> result) {
        if (v instanceof EditText input) result.add(input);
        else if (v instanceof ViewGroup group)
            for (int i=0; i<group.getChildCount(); i++) inputs(group.getChildAt(i),result);
    }
}
