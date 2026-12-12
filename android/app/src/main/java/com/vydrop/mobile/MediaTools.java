package com.vydrop.mobile;

import android.content.Context;
import java.io.File;
import java.util.Map;

/** Paths installed by the bundled youtubedl-android and FFmpeg libraries. */
final class MediaTools {
    final File python, extractor, ffmpeg, quickJs;
    private final File packages, cache;

    MediaTools(Context app) {
        File bin = new File(app.getApplicationInfo().nativeLibraryDir);
        File root = new File(app.getNoBackupFilesDir(), "youtubedl-android");
        packages = new File(root, "packages");
        cache = app.getCacheDir();
        python = new File(bin, "libpython.so");
        extractor = new File(root, "yt-dlp/yt-dlp");
        ffmpeg = new File(bin, "libffmpeg.so");
        quickJs = new File(bin, "libqjs.so");
    }

    ProcessBuilder process(String... command) {
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        File home = new File(packages, "python/usr");
        env.put("LD_LIBRARY_PATH", home + "/lib:" + packages + "/ffmpeg/usr/lib:" + packages + "/aria2c/usr/lib");
        env.put("SSL_CERT_FILE", home + "/etc/tls/cert.pem");
        env.put("PYTHONHOME", home.toString());
        env.put("PYTHONUTF8", "1");
        env.put("HOME", home.toString());
        env.put("TMPDIR", cache.toString());
        env.put("PATH", env.get("PATH") + ":" + python.getParent());
        return builder;
    }
}
