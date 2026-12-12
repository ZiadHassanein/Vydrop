package com.vydrop.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowAlertDialog;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class AndroidReleaseTest {
    private static final String DIGEST = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private JSONObject release(String version, boolean includeArm) throws Exception {
        JSONArray assets = new JSONArray();
        String tag = "android-v" + version;
        for (String variant : new String[]{"universal", "arm64"}) {
            if (!includeArm && variant.equals("arm64")) continue;
            String name = "Vydrop-Android-" + version + "-" + variant + ".apk";
            assets.put(new JSONObject().put("name", name).put("size", 3).put("state", "uploaded")
                    .put("digest", DIGEST).put("browser_download_url",
                            "https://github.com/ZiadHassanein/Vydrop/releases/download/" + tag + "/" + name));
        }
        return new JSONObject().put("tag_name", tag).put("prerelease", true).put("assets", assets);
    }

    @Test public void selectsLatestAndroidReleaseByVersionAndDevice() throws Exception {
        JSONArray releases = new JSONArray().put(new JSONObject().put("tag_name", "v4.4.20"))
                .put(release("1.0.0", true).put("draft", true))
                .put(release("0.10.0", true)).put(release("0.9.1", true));
        AndroidRelease arm = AndroidRelease.select(releases, "0.2.0", true);
        assertTrue(arm.arm64());
        assertEquals("0.10.0", arm.version);
        assertEquals("https://github.com/ZiadHassanein/Vydrop/releases/tag/android-v0.10.0", arm.page());
        assertFalse(AndroidRelease.select(releases, "0.2.0", false).arm64());
        assertNull(AndroidRelease.select(releases, "0.10.0", true));
        assertNull(AndroidRelease.select(releases, "0.11.0", false));
        assertFalse(AndroidRelease.select(new JSONArray().put(release("0.3.0", false)), "0.2.0", true).arm64());
    }

    @Test public void rejectsUntrustedOrIncompleteReleases() throws Exception {
        JSONObject item = release("0.2.0", false);
        JSONArray releases = new JSONArray().put(item);
        JSONObject asset = item.getJSONArray("assets").getJSONObject(0);
        asset.put("digest", "");
        assertThrows(IOException.class, () -> AndroidRelease.select(releases, "0.1.1", false));
        asset.put("digest", DIGEST).put("browser_download_url", "https://example.org/other.apk");
        assertThrows(IOException.class, () -> AndroidRelease.select(releases, "0.1.1", false));
        assertThrows(IOException.class, () -> AndroidRelease.select(new JSONArray(), "0.1.1", true));
    }

    @Test public void noPackageInstallerPermissionOrUpdateProvider() throws Exception {
        var app = RuntimeEnvironment.getApplication();
        var pm = app.getPackageManager();
        var pkg = pm.getPackageInfo(app.getPackageName(), PackageManager.GET_PERMISSIONS);
        assertFalse(Arrays.asList(pkg.requestedPermissions).contains("android.permission.REQUEST_INSTALL_PACKAGES"));
        assertNull(pm.resolveContentProvider(app.getPackageName() + ".updates", 0));
    }

    @Test public void apiFailureUsesTheRepositoryMirrorWithTheSameValidation() throws Exception {
        JSONArray mirror = new JSONArray().put(release("0.3.1", true));
        AtomicInteger attempts = new AtomicInteger();
        AndroidRelease.Feed feed = url -> {
            attempts.incrementAndGet();
            if (url.startsWith("https://api.github.com/")) throw new IOException("HTTP 403");
            assertEquals("https://raw.githubusercontent.com/ZiadHassanein/Vydrop/main/android-release.json", url);
            return mirror;
        };
        assertTrue(AndroidRelease.check(feed, "0.3.0", true).arm64());
        assertEquals(2, attempts.get());
        assertFalse(AndroidRelease.check(feed, "0.3.0", false).arm64());
        assertNull(AndroidRelease.check(feed, "0.3.1", true));
        mirror.getJSONObject(0).getJSONArray("assets").getJSONObject(0)
                .put("browser_download_url", "https://example.org/universal.apk");
        assertThrows(IOException.class, () -> AndroidRelease.check(feed, "0.3.0", false));
        assertThrows(IOException.class, () -> AndroidRelease.check(url -> {
            throw new IOException("Offline");
        }, "0.3.0", true));
        assertNull(AndroidRelease.check(url -> {
            assertTrue(url.startsWith("https://api.github.com/"));
            return mirror;
        }, "0.3.1", true));
    }

    @Test public void checkingTimesOutAndRetryShowsAnExplicitResult() {
        var screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        var button = new android.widget.ImageButton(activity);
        var stalled = new CompletableFuture<AndroidRelease>();
        AtomicInteger attempts = new AtomicInteger();
        AppUpdates updates = new AppUpdates(activity, button, () ->
                attempts.getAndIncrement() == 0 ? stalled : CompletableFuture.completedFuture(null));
        updates.start();
        assertTrue(button.performClick());
        var loop = Shadows.shadowOf(activity.getMainLooper());
        AlertDialog progress = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(Shadows.shadowOf(progress).getMessage().toString().contains(activity.getString(R.string.checking)));
        loop.idleFor(12, TimeUnit.SECONDS);
        assertTrue(stalled.isCompletedExceptionally());
        AlertDialog failed = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(activity.getString(R.string.update_error), Shadows.shadowOf(failed).getMessage().toString());
        failed.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        loop.idle();
        AlertDialog current = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(activity.getString(R.string.current, BuildConfig.VERSION_NAME),
                Shadows.shadowOf(current).getMessage().toString());
        assertTrue(current.isShowing());
        assertEquals(2, attempts.get());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        current.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        loop.idle();
        assertEquals(AndroidRelease.RELEASES, Shadows.shadowOf(activity).getNextStartedActivity().getDataString());
        updates.stop();
        screen.pause().stop().destroy();
    }

    @Test public void cancelledOrBackgroundedCheckNeverOpensAnUpdate() throws Exception {
        var screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        var button = new android.widget.ImageButton(activity);
        var pending = new CompletableFuture<AndroidRelease>();
        var next = new CompletableFuture<AndroidRelease>();
        AppUpdates updates = new AppUpdates(activity, button, () -> pending.isDone() ? next : pending);
        updates.start();
        button.performClick();
        AlertDialog progress = ShadowAlertDialog.getLatestAlertDialog();
        progress.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        var loop = Shadows.shadowOf(activity.getMainLooper());
        loop.idle();
        assertTrue(pending.isCancelled());
        button.performClick();
        AlertDialog second = ShadowAlertDialog.getLatestAlertDialog();
        updates.stop();
        next.complete(AndroidRelease.select(new JSONArray().put(release("0.4.0", true)), "0.3.1", true));
        loop.idleFor(13, TimeUnit.SECONDS);
        assertSame(second, ShadowAlertDialog.getLatestAlertDialog());
        assertFalse(second.isShowing());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        screen.pause().stop().destroy();
    }

    @Test public void releaseOpensOnlyAfterConfirmationInAnExternalBrowser() throws Exception {
        var screen = Robolectric.buildActivity(Activity.class).setup();
        Activity activity = screen.get();
        var update = AndroidRelease.select(new JSONArray().put(release("0.4.0", true)), "0.3.0", true);
        AppUpdates updates = new AppUpdates(activity, new android.widget.ImageButton(activity));
        updates.offer(update);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(activity.getMainLooper()).idle();
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        updates.offer(update);
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        Shadows.shadowOf(activity.getMainLooper()).idle();
        Intent intent = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE));
        assertEquals("https://github.com/ZiadHassanein/Vydrop/releases/tag/android-v0.4.0", intent.getDataString());
        assertNull(intent.getType());
        for (boolean arm : new boolean[]{true, false}) {
            var result = AndroidRelease.select(new JSONArray().put(release("0.4.0", true)), "0.3.1", arm);
            var button = new android.widget.ImageButton(activity);
            var check = new AppUpdates(activity, button, () -> CompletableFuture.completedFuture(result));
            check.start();
            button.performClick();
            Shadows.shadowOf(activity.getMainLooper()).idle();
            AlertDialog offered = ShadowAlertDialog.getLatestAlertDialog();
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
            assertEquals(activity.getString(R.string.download), offered.getButton(AlertDialog.BUTTON_POSITIVE).getText());
            offered.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(activity.getMainLooper()).idle();
            Intent download = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW, download.getAction());
            assertEquals("https://github.com/ZiadHassanein/Vydrop/releases/download/android-v0.4.0/"
                    + "Vydrop-Android-0.4.0-" + (arm ? "arm64" : "universal") + ".apk", download.getDataString());
            check.stop();
        }
        screen.pause().stop().destroy();
    }
}
