package com.vydrop.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Spinner;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.File;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.annotation.Config;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=29)
public class FormatPickerTest {
    static JSONObject source() throws Exception {
        return new JSONObject("""
          {"duration":60,"formats":[
            {"format_id":"137","vcodec":"avc1.4","acodec":"none","height":1920,"width":1080,"filesize":5000},
            {"format_id":"140","acodec":"mp4a.40","vcodec":"none","language":"en","filesize_approx":400},
            {"format_id":"141","acodec":"mp4a.40","vcodec":"none","language":"ar","tbr":128},
            {"format_id":"18","vcodec":"avc1","acodec":"mp4a","height":360,"width":640},
            {"format_id":"drm","vcodec":"h264","acodec":"none","height":720,"has_drm":true},
            {"format_id":"bad/ba","acodec":"none","vcodec":"h264","height":720}],
           "subtitles":{"en":[{"ext":"vtt"}],"live_chat":[{"ext":"vtt"}]},
           "automatic_captions":{"ar":[{"ext":"srt"}]}}
          """);
    }

    @Test public void choicesArePlayablePairsWithEstimates() throws Exception {
        var formats = new AvailableFormats(source());
        var video = formats.choices(DownloadOption.QUICK);
        assertEquals(3,video.size());
        assertEquals("137+141",video.get(0).id());
        assertEquals(1080,video.get(0).edge());
        assertEquals(965000,video.get(0).bytes());
        assertEquals(5400,video.get(1).bytes());
        assertEquals(0,video.get(2).bytes());
        assertEquals(2,formats.captions.size());
        assertTrue(formats.captions.get(0).automatic());
        assertTrue(formats.choices(DownloadOption.MP3).get(0).convert());
    }

    @Test public void exactChoiceAndCaptionsSurviveQueue() {
        var spec = new DownloadSpec("English", "137+140", 1080, "en",0,"ar",true,true);
        assertEquals(spec, DownloadSpec.decode(spec.encode()));
        String url = "https://example.org/one";
        assertEquals("",DownloadSpec.decode(null).key());
        assertNotEquals(DownloadQueue.name(url,DownloadOption.HD), DownloadQueue.name(url,DownloadOption.HD,spec));
        assertThrows(IllegalArgumentException.class,()->spec.withFolder("../Pictures"));
        assertThrows(IllegalArgumentException.class,()->new DownloadSpec("", "137/b",1080,"",0,"",false,true));
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        DownloadOption.HD.configure(request,new File("/tmp"),new File("/cache"),spec);
        assertEquals("137+140",request.getOption("-f"));
        assertEquals("^ar$",request.getOption("--sub-langs"));
        assertTrue(request.hasOption("--embed-subs"));
        assertTrue(request.hasOption("--write-auto-subs"));
        assertFalse(request.hasOption("--write-subs"));
        assertFalse(request.hasOption("-S"));
    }

    @Test public void cachedLookupOnlyConsumedByMatchingLinkOnce() throws Exception {
        var info = source().put("requested_downloads","remove-me").put("filepath","not-used");
        MediaInspector.remember("https://example.org/a",info);
        assertNull(MediaInspector.take("https://example.org/b"));
        String cached = MediaInspector.take("https://example.org/a");
        assertFalse(cached.contains("requested_downloads"));
        assertFalse(cached.contains("filepath"));
        assertNull(MediaInspector.take("https://example.org/a"));
    }

    @Test public void audioArtworkAndRatePreserveAudioOnlyMaps() {
        var command = AudioFinish.command(new File("input.mp3"),new File("out.mp3"),new File("cover.jpg"),"mp3",128);
        assertTrue(command.containsAll(List.of("attached_pic","128k","libmp3lame","0:a:0","1:v:0")));
        assertFalse(AudioFinish.command(new File("a"),new File("b"),null,"m4a",0).contains("attached_pic"));
    }
}
