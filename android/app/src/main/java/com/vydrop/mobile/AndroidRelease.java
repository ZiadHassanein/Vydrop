package com.vydrop.mobile;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import androidx.work.Data;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import java.util.regex.Pattern;

final class AndroidRelease {
    private static final String REPO = "ZiadHassanein/Vydrop";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases?per_page=50";
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}");
    final String version, name, digest;
    final long size;

    private AndroidRelease(String version, String name, String digest, long size) {
        this.version = version;
        this.name = name;
        this.digest = digest;
        this.size = size;
    }

    String url() {
        return "https://github.com/" + REPO + "/releases/download/android-v" + version + "/" + name;
    }

    static PackageInfo installed(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
    }

    static AndroidRelease check(Context app) throws Exception {
        HttpURLConnection connection = connect(API);
        try (InputStream in = connection.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (bytes.size() + count > 4 * 1024 * 1024) throw new IOException("Release list too large");
                bytes.write(buffer, 0, count);
            }
            JSONArray releases = new JSONArray(bytes.toString(StandardCharsets.UTF_8.name()));
            return select(releases, installed(app).versionName, Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a"));
        } finally {
            connection.disconnect();
        }
    }

    static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setUseCaches(false);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("User-Agent", "Vydrop-Android");
        connection.setRequestProperty("Accept-Encoding", "identity");
        return connection;
    }

    static int compare(String left, String right) {
        String[] a = left.split("\\."), b = right.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (diff != 0) return diff;
        }
        return 0;
    }

    static AndroidRelease select(JSONArray releases, String current, boolean arm64) throws JSONException, IOException {
        String latest = null;
        JSONArray assets = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            String tag = release.optString("tag_name");
            if (release.optBoolean("draft") || !tag.startsWith("android-v")) continue;
            String version = tag.substring("android-v".length());
            if (!VERSION.matcher(version).matches() || (latest != null && compare(version, latest) <= 0)) continue;
            latest = version;
            assets = release.getJSONArray("assets");
        }
        if (latest == null) throw new IOException("No Android release");
        if (compare(latest, current) <= 0) return null;
        AndroidRelease universal = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (!"uploaded".equals(asset.optString("state"))) continue;
            AndroidRelease candidate = new AndroidRelease(latest, asset.optString("name"),
                    asset.optString("digest"), asset.optLong("size"));
            if (!candidate.valid() || !candidate.url().equals(asset.optString("browser_download_url"))) continue;
            if (candidate.arm64()) {
                if (arm64) return candidate;
            } else universal = candidate;
        }
        if (universal == null) throw new IOException("Missing compatible Android APK");
        return universal;
    }

    boolean arm64() { return name.contains("-arm64-"); }

    private boolean valid() {
        if (version == null || name == null || digest == null || !VERSION.matcher(version).matches()) return false;
        String prefix = "Vydrop-Android-" + version + "-";
        return (name.equals(prefix + "arm64-test.apk") || name.equals(prefix + "universal-test.apk"))
                && digest.matches("sha256:[a-fA-F0-9]{64}") && size > 0 && size <= 512L * 1024 * 1024;
    }

    Data data() {
        return new Data.Builder().putString("version", version).putString("name", name)
                .putString("digest", digest).putLong("size", size).build();
    }

    static AndroidRelease from(Data data) {
        AndroidRelease release = new AndroidRelease(data.getString("version"), data.getString("name"),
                data.getString("digest"), data.getLong("size", 0));
        if (!release.valid()) throw new SecurityException("Invalid release");
        return release;
    }

    File file(Context app) { return new File(new File(app.getCacheDir(), "updates"), name); }

    void verifyBytes(File file) throws IOException, NoSuchAlgorithmException {
        if (file.length() != size) throw new SecurityException("Incomplete APK");
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[131072];
            int n;
            while ((n = input.read(buffer)) != -1) sha256.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder("sha256:");
        for (byte b : sha256.digest()) hex.append(Integer.toHexString((b & 255) + 256).substring(1));
        if (!digest.equalsIgnoreCase(hex.toString())) throw new SecurityException("Invalid APK digest");
    }

    void verify(Context app, File file) throws Exception {
        verifyBytes(file);
        PackageInfo current = installed(app);
        PackageInfo apk = app.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (apk == null || apk.signingInfo == null || current.signingInfo == null)
            throw new SecurityException("Missing APK signature");
        verifyIdentity(current, apk, current.signingInfo.getApkContentsSigners(), apk.signingInfo.getApkContentsSigners());
    }

    void verifyIdentity(PackageInfo current, PackageInfo apk, Signature[] expected, Signature[] actual) {
        if (!current.packageName.equals(apk.packageName) || !version.equals(apk.versionName)
                || apk.getLongVersionCode() <= current.getLongVersionCode() || compare(version, current.versionName) <= 0)
            throw new SecurityException("Unexpected APK");
        if (expected == null || expected.length == 0 || !Arrays.equals(expected, actual))
            throw new SecurityException("APK signer mismatch");
    }
}
