package com.vydrop.mobile;

import android.content.Context;
import androidx.work.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public final class UpdateWorker extends Worker {
    static final String NAME = "vydrop-app-update";

    public UpdateWorker(Context app, WorkerParameters params) { super(app, params); }

    @Override public Result doWork() {
        Context app = getApplicationContext();
        File part = null;
        boolean verifying = false;
        try {
            AndroidRelease release = AndroidRelease.from(getInputData());
            File target = release.file(app);
            File directory = target.getParentFile();
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Update storage unavailable");
            if (!target.isFile()) {
                part = File.createTempFile("download-", ".apk", directory);
                download(release, part);
                verifying = true;
                setProgressAsync(new Data.Builder().putInt("percent", 100).build());
                release.verify(app, part);
                if (isStopped()) return Result.failure();
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } else {
                verifying = true;
                try {
                    release.verify(app, target);
                } catch (Exception failure) {
                    target.delete();
                    throw failure;
                }
            }
            return Result.success(release.data());
        } catch (Exception ex) {
            return Result.failure(new Data.Builder().putBoolean("verification", verifying || ex instanceof SecurityException).build());
        } finally {
            if (part != null) part.delete();
        }
    }

    private void download(AndroidRelease release, File part) throws IOException {
        HttpURLConnection connection = AndroidRelease.connect(release.url());
        try {
            if (connection.getResponseCode() != 200 || !"https".equals(connection.getURL().getProtocol()))
                throw new IOException("Update download unavailable");
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[131072];
                long count = 0;
                int n, last = -1;
                while ((n = in.read(buffer)) != -1) {
                    if (isStopped()) throw new InterruptedIOException();
                    count += n;
                    if (count > release.size) throw new SecurityException("Unexpected download size");
                    out.write(buffer, 0, n);
                    int percent = (int) (count * 100 / release.size);
                    if (percent != last) {
                        last = percent;
                        setProgressAsync(new Data.Builder().putInt("percent", percent).build());
                    }
                }
            }
        } finally {
            connection.disconnect();
        }
    }
}
