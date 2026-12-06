package com.vydrop.mobile;

import android.app.Application;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import androidx.work.*;
import androidx.work.testing.WorkManagerTestInitHelper;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ShareFlowTest {
    private Application app;
    private WorkManager work;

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

    @Test public void sharesheetQueuesOnceAndAcceptsAnotherLinkWhileOpen() throws Exception {
        Intent first = share("Watch this video\nhttps://example.org/clip?x=1&y=2");
        assertTrue(app.getPackageManager().queryIntentActivities(first, PackageManager.MATCH_DEFAULT_ONLY)
                .stream().anyMatch(r -> r.activityInfo.name.equals(MainActivity.class.getName())));
        ActivityController<MainActivity> screen = Robolectric.buildActivity(MainActivity.class, first).setup();
        assertEquals(1, downloads().size());
        screen.newIntent(first);
        assertEquals(1, downloads().size());
        screen.newIntent(share("not a link"));
        assertEquals(1, downloads().size());
        screen.newIntent(share("https://example.org/second"));
        assertEquals(2, downloads().size());
        Bundle saved = new Bundle();
        screen.pause().saveInstanceState(saved).stop().destroy();
        Robolectric.buildActivity(MainActivity.class, first).create(saved).start().resume().pause().stop().destroy();
        assertEquals(2, downloads().size());
    }

    @Test public void parsesCaptionsAndRejectsUnusableShares() {
        assertEquals("https://example.org/a_(b)?v=1", ShareLink.parse("Watch (https://example.org/a_(b)?v=1)."));
        assertEquals("https://example.org/a", ShareLink.parse("فيديو\nhttps://example.org/a"));
        assertNull(ShareLink.parse("file:///tmp/movie"));
        assertNull(ShareLink.parse("https://user:password@example.org/a"));
        assertNull(ShareLink.parse("https://example.org/a https://example.org/b"));
    }
}
