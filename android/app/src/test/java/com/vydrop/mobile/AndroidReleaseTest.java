package com.vydrop.mobile;

import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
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
            String name = "Vydrop-Android-" + version + "-" + variant + "-test.apk";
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
        assertEquals(arm.url(), AndroidRelease.from(arm.data()).url());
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

    @Test public void verifiesFileAndLimitsInstallerAccessToUpdateDirectory() throws Exception {
        AndroidRelease update = AndroidRelease.select(new JSONArray().put(release("0.2.0", true)), "0.1.1", true);
        var app = RuntimeEnvironment.getApplication();
        File target = update.file(app);
        Files.createDirectories(target.getParentFile().toPath());
        Files.writeString(target.toPath(), "abc");
        update.verifyBytes(target);
        String authority = app.getPackageName() + ".updates";
        assertEquals("content", FileProvider.getUriForFile(app, authority, target).getScheme());
        assertThrows(IllegalArgumentException.class, () -> FileProvider.getUriForFile(app, authority, new File(app.getCacheDir(), "other.apk")));
        Files.writeString(target.toPath(), "xyz");
        assertThrows(SecurityException.class, () -> update.verifyBytes(target));
        Files.writeString(target.toPath(), "a");
        assertThrows(SecurityException.class, () -> update.verifyBytes(target));
    }

    @Test public void installRequiresSameSignerPackageAndHigherVersionCode() throws Exception {
        AndroidRelease update = AndroidRelease.select(new JSONArray().put(release("0.2.0", true)), "0.1.1", true);
        PackageInfo current = new PackageInfo(), next = new PackageInfo();
        current.packageName = next.packageName = "com.vydrop.mobile";
        current.versionName = "0.1.1";
        current.setLongVersionCode(2);
        next.versionName = "0.2.0";
        next.setLongVersionCode(3);
        Signature[] signer = {new Signature("aabb")};
        update.verifyIdentity(current, next, signer, signer);
        assertThrows(SecurityException.class, () -> update.verifyIdentity(current, next, signer, new Signature[]{new Signature("cccc")}));
        next.packageName = "other";
        assertThrows(SecurityException.class, () -> update.verifyIdentity(current, next, signer, signer));
        next.packageName = current.packageName;
        next.setLongVersionCode(2);
        assertThrows(SecurityException.class, () -> update.verifyIdentity(current, next, signer, signer));
    }
}
