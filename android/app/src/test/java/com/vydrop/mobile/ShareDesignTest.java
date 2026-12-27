package com.vydrop.mobile;

import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import androidx.work.testing.WorkManagerTestInitHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "en-w360dp-h720dp-notnight")
public class ShareDesignTest {
    private Application app;

    @Before public void setup() {
        app = RuntimeEnvironment.getApplication();
        WorkManagerTestInitHelper.initializeTestWorkManager(app,
                new Configuration.Builder().setExecutor(new java.util.ArrayDeque<Runnable>()::addLast).build());
    }

    @After public void finish() {
        WorkManagerTestInitHelper.closeWorkDatabase();
    }

    private static Intent share(String url) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url);
    }

    private static TextView text(View root, String label) {
        if (root instanceof TextView view && label.contentEquals(view.getText())) return view;
        if (root instanceof ViewGroup parent) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                TextView match = text(parent.getChildAt(i), label);
                if (match != null) return match;
            }
        }
        return null;
    }

    @Test public void editSelectsWholeLinkAndAnotherShareRequiresPermissionBeforeReplacingIt() throws Exception {
        try (var screen = Robolectric.buildActivity(MainActivity.class, share("https://example.org/a?x=1")).setup()) {
            View root = screen.get().findViewById(android.R.id.content);
            TextView input = root.findViewById(android.R.id.input);
            assertFalse(input.isShown());
            text(root, "Edit link").performClick();
            assertTrue(input.isShown());
            assertEquals(0, input.getSelectionStart());
            assertEquals(input.length(), input.getSelectionEnd());
            input.setText("https://example.org/changed");
            screen.newIntent(share("https://another.example/path"));
            AlertDialog confirm = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(confirm.isShowing());
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            Shadows.shadowOf(app.getMainLooper()).idle();
            assertEquals("https://example.org/changed", input.getText().toString());
            screen.newIntent(share("https://another.example/path"));
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(app.getMainLooper()).idle();
            assertTrue(text(root, "another.example").isShown());
            assertFalse(input.isShown());
            assertEquals("https://another.example/path", input.getText().toString());
            assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(VideoWorker.TAG).get().isEmpty());
        }
    }

    @Test public void darkArabicUsesNeutralLabelsAndHighContrastDownloadText() {
        AppDisplay.setLanguage(app, 2);
        AppDisplay.setTheme(app, 2);
        try (var screen = Robolectric.buildActivity(MainActivity.class, share("https://example.org/clip")).setup()) {
            MainActivity activity = screen.get();
            View root = activity.findViewById(android.R.id.content);
            assertEquals(View.LAYOUT_DIRECTION_RTL, activity.getResources().getConfiguration().getLayoutDirection());
            assertEquals(0xff17191e, activity.getColor(R.color.page));
            assertEquals(0xffffffff, text(root, "تنزيل").getCurrentTextColor());
            assertEquals(activity.getColor(R.color.ink), text(root, "فيديو").getCurrentTextColor());
            assertTrue(text(root, "English").isShown());
            assertEquals(View.TEXT_DIRECTION_LTR, text(root, "example.org").getTextDirection());
        }
        AppDisplay.setLanguage(app, 0);
        AppDisplay.setTheme(app, 0);
        assertSame(app, AppDisplay.forUser(app));
    }

    @Test public void switchingLocaleOnRecreationRetainsSharedLinkAndOutput() {
        Intent source = share("https://example.org/item");
        android.os.Bundle state = new android.os.Bundle();
        var screen = Robolectric.buildActivity(MainActivity.class, source).setup();
        text(screen.get().findViewById(android.R.id.content), "Audio").performClick();
        screen.pause().saveInstanceState(state).stop().destroy();
        AppDisplay.setLanguage(app, 2);
        try (var restored = Robolectric.buildActivity(MainActivity.class, source)
                .create(state).start().restoreInstanceState(state).resume().visible()) {
            View root = restored.get().findViewById(android.R.id.content);
            assertTrue(text(root, "صوت").isSelected());
            assertTrue(text(root, "M4A").isShown());
            assertTrue(text(root, "example.org").isShown());
            assertEquals("https://example.org/item", ((TextView) root.findViewById(android.R.id.input)).getText().toString());
        }
    }
}
