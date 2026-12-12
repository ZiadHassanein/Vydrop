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
    static final String RELEASES = "https://github.com/" + REPO + "/releases";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases?per_page=20";
    private static final String BACKUP = "https://raw.githubusercontent.com/" + REPO + "/main/android-release.json";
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
        return RELEASES + "/download/android-v" + version + "/" + name;
    }

    String page() {
        return RELEASES + "/tag/android-v" + version;
    }

    interface Feed {
        JSONArray get(String url) throws IOException, JSONException;
    }

    static AndroidRelease check() throws IOException, JSONException {
        return check(AndroidRelease::read, BuildConfig.VERSION_NAME, Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a"));
    }

    static AndroidRelease check(Feed feed, String current, boolean arm64) throws IOException, JSONException {
        try {
            return select(feed.get(API), current, arm64);
        } catch (IOException | JSONException unavailable) {
            // The public releases API can be unavailable on a shared or rate-limited network.
            // The repository mirror has the same schema and must pass the same asset checks.
            return select(feed.get(BACKUP), current, arm64);
        }
    }

    private static JSONArray read(String url) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(3500);
        connection.setReadTimeout(4000);
        connection.setRequestProperty("User-Agent", "Vydrop-Android");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK)
                throw new IOException("GitHub returned HTTP " + connection.getResponseCode());
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[16384];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (bytes.size() + count > 4 * 1024 * 1024) throw new IOException("Release list too large");
                    bytes.write(buffer, 0, count);
                }
                return new JSONArray(bytes.toString(StandardCharsets.UTF_8.name()));
            }
        } finally {
            connection.disconnect();
        }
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
