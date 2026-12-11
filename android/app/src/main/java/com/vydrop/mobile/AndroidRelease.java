package com.vydrop.mobile;

import android.os.Build;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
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

    String page() {
        return "https://github.com/" + REPO + "/releases/tag/android-v" + version;
    }

    static AndroidRelease check() throws Exception {
        HttpURLConnection connection = connect();
        try (InputStream in = connection.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (bytes.size() + count > 4 * 1024 * 1024) throw new IOException("Release list too large");
                bytes.write(buffer, 0, count);
            }
            JSONArray releases = new JSONArray(bytes.toString(StandardCharsets.UTF_8.name()));
            return select(releases, BuildConfig.VERSION_NAME, Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a"));
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection connect() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(API).openConnection();
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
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

    boolean arm64() { return name.endsWith("-arm64.apk"); }

    private boolean valid() {
        if (version == null || name == null || digest == null || !VERSION.matcher(version).matches()) return false;
        String prefix = "Vydrop-Android-" + version + "-";
        return (name.equals(prefix + "arm64.apk") || name.equals(prefix + "universal.apk"))
                && digest.matches("sha256:[a-fA-F0-9]{64}") && size > 0 && size <= 512L * 1024 * 1024;
    }

}
