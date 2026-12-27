package com.vydrop.mobile;

import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import androidx.work.testing.WorkManagerTestInitHelper;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class DirectInputTest {
    private final Application app = RuntimeEnvironment.getApplication();
    @Before public void prepare() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app,
                new Configuration.Builder().setExecutor(new ArrayDeque<Runnable>()::addLast).build());
    }
    @After public void finish() { WorkManagerTestInitHelper.closeWorkDatabase(); }

    private static Intent share(String link) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,link);
    }

    private static TextView label(View view, String text) {
        if (view instanceof TextView child && text.contentEquals(child.getText())) return child;
        if (view instanceof ViewGroup children) for (int i=0; i < children.getChildCount(); i++) {
            TextView result = label(children.getChildAt(i),text);
            if (result != null) return result;
        }
        return null;
    }

    @Test public void directAudioFollowsThePathAndKeepsTheVideoDefault() throws Exception {
        String song = "https://cdn.example/music/track.MP3?token=1&file=fake.mp4";
        String next = "https://cdn.example/sound.m4a?token=2";
        try (var screen = Robolectric.buildActivity(MainActivity.class,share(song)).setup()) {
            View content = screen.get().findViewById(android.R.id.content);
            assertTrue(label(content,"Audio").isSelected());
            assertNull(label(content,"Video"));
            assertTrue(label(content,"MP3").isShown());
            screen.newIntent(share("https://cdn.example/page?name=demo.mp3"));
            assertTrue(label(content,"Video").isSelected());
            assertTrue(label(content,"Quick download").isShown());
            screen.newIntent(share(next));
            assertTrue(label(content,"M4A").isShown());
            assertNull(label(content,"Video"));
            var work = WorkManager.getInstance(app);
            assertTrue(work.getWorkInfosByTag(VideoWorker.TAG).get().isEmpty());
            label(content,"Download").performClick();
            var jobs = work.getWorkInfosByTag(VideoWorker.TAG).get();
            assertEquals(1,jobs.size());
            assertEquals(DownloadOption.M4A,DownloadQueue.option(jobs.get(0)));
        }
    }

    @Test public void fullRestartCreditsOnlyOwnedPartialAndKeepsItOnEarlyFailure() throws Exception {
        final int kb=1024;
        final long[] free = {8L*1024*kb+40*kb-1};
        File folder = new File(DownloadFiles.prepare(app,UUID.randomUUID()).getAbsolutePath()) {
            @Override public long getUsableSpace() {return free[0];}
        };
        File target = new File(folder,"full.mp4") {
            @Override public File getParentFile() {return folder;}
        };
        byte[] previous = new byte[24*kb], bytes = new byte[32*kb];
        new Random(30).nextBytes(previous);
        ByteBuffer.wrap(bytes).putInt(24).putInt(0x66747970);
        class FullReply extends HttpURLConnection {
            final boolean fail;
            FullReply(boolean fail) throws Exception { super(new URL("https://cdn.example/full.mp4")); this.fail=fail; }
            @Override public int getResponseCode(){return 200;}
            @Override public String getContentType(){return "video/mp4";}
            @Override public String getContentEncoding(){return null;}
            @Override public String getHeaderField(String key){return "new";}
            @Override public long getContentLengthLong(){return bytes.length;}
            @Override public InputStream getInputStream(){
                return new ByteArrayInputStream(fail ? new byte[0] : bytes);
            }
            @Override public boolean usingProxy(){return false;}
            @Override public void connect(){}
            @Override public void disconnect(){}
        }
        try {
            File part=new File(folder,"direct.part");
            Files.write(part.toPath(),previous);
            Files.writeString(new File(folder,"direct.validator").toPath(),"old");
            assertThrows(DownloadFiles.LowStorageException.class, () ->
                    DirectTransfer.transfer(new FullReply(false),target,"mp4",(n,total)->{}));
            free[0]++;
            assertThrows(EOFException.class, () ->
                    DirectTransfer.transfer(new FullReply(true),target,"mp4",(n,total)->{}));
            assertArrayEquals(previous,Files.readAllBytes(part.toPath()));
            var reply=new FullReply(false);
            DirectTransfer.transfer(reply,target,"mp4",(n,total)->assertEquals(bytes.length,total));
            assertEquals("bytes=24576-",reply.getRequestProperty("Range"));
            assertArrayEquals(bytes,Files.readAllBytes(target.toPath()));
        } finally {DownloadFiles.discard(folder);}
    }
}
