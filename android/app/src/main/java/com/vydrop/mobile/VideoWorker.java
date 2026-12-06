package com.vydrop.mobile;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import androidx.work.*;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.nio.file.Files;
import java.util.Locale;
import kotlin.Unit;

public final class VideoWorker extends Worker {
    static final String TAG = "vydrop-download";
    private static final String CHANNEL = "video-downloads";
    private long lastProgress;

    public VideoWorker(Context context, WorkerParameters params) { super(context, params); }

    @Override public Result doWork() {
        Context context = getApplicationContext();
        String url = getInputData().getString("url");
        if (url == null || !url.equals(ShareLink.parse(url))) return Result.failure();
        ConnectivityManager connectivity = context.getSystemService(ConnectivityManager.class);
        if (connectivity.getActiveNetwork() == null) return Result.retry();
        File staging = DownloadFiles.directory(context, getId());
        boolean retry = false;
        try {
            setForegroundAsync(foreground()).get();
            ensureRunning();
            DownloadFiles.prepare(context, getId());
            YoutubeDL engine = YoutubeDL.getInstance();
            engine.init(context);
            FFmpeg.getInstance().init(context);
            ensureRunning();
            YoutubeDLRequest request = new YoutubeDLRequest(url);
            request.addOption("--ignore-config");
            request.addOption("--continue");
            request.addOption("--no-playlist");
            request.addOption("--playlist-end", "1");
            request.addOption("--match-filter", "!is_live");
            request.addOption("--socket-timeout", "20");
            request.addOption("-f", "bv[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv+ba/b");
            request.addOption("-o", new File(staging, "%(title).100B [%(id).32B].%(ext)s").getAbsolutePath());
            engine.execute(request, getId().toString(), (percent, eta, line) -> {
                long now = SystemClock.elapsedRealtime();
                if (percent >= 0 && now - lastProgress >= 750 && !isStopped()) {
                    lastProgress = now;
                    setProgressAsync(new Data.Builder().putInt("percent", Math.min(99, percent.intValue())).build());
                }
                return Unit.INSTANCE;
            });
            ensureRunning();
            File[] files = staging.listFiles(f -> f.isFile() && f.length() > 0 && !f.getName().endsWith(".part") && !f.getName().endsWith(".ytdl"));
            if (files == null || files.length != 1) throw new IOException("No finished video was available for this link.");
            Uri saved = publish(files[0]);
            return Result.success(new Data.Builder().putString("uri", saved.toString()).putString("title", files[0].getName()).build());
        } catch (Exception failure) {
            if (isStopped() || connectivity.getActiveNetwork() == null ||
                    (getRunAttemptCount() < 3 && transientConnectionFailure(failure.getMessage()))) {
                retry = true;
                return Result.retry();
            }
            String detail = failure.getMessage();
            if (detail == null || detail.trim().isEmpty()) detail = context.getString(R.string.failed);
            String[] lines = detail.trim().split("\\R");
            detail = lines[lines.length - 1].replaceAll("https?://\\S+", "…");
            return Result.failure(new Data.Builder().putString("error", detail.substring(0, Math.min(detail.length(), 210)))
                    .putString("url", url).build());
        } finally {
            if (!retry && !isStopped()) DownloadFiles.discard(staging);
        }
    }

    static boolean transientConnectionFailure(String detail) {
        if (detail == null) return false;
        String text = detail.toLowerCase(Locale.ROOT);
        return text.contains("connection reset") || text.contains("network is unreachable") ||
                text.contains("timed out") || text.contains("temporary failure in name resolution") ||
                text.contains("connection aborted") || text.contains("remote end closed connection");
    }

    private Uri publish(File video) throws IOException, InterruptedException {
        ContentResolver resolver = getApplicationContext().getContentResolver();
        String name = video.getName();
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime == null || !mime.startsWith("video/")) throw new IOException("Unsupported downloaded video type.");
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Vydrop");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (item == null) throw new IOException("Could not create the file in Downloads.");
        boolean published = false;
        try {
            try (InputStream in = Files.newInputStream(video.toPath()); OutputStream out = resolver.openOutputStream(item)) {
                if (out == null) throw new IOException("Could not open the new file.");
                byte[] buffer = new byte[65536];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    ensureRunning();
                    out.write(buffer, 0, count);
                }
            }
            ensureRunning();
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            if (resolver.update(item, values, null, null) != 1) throw new IOException("Could not finish saving the video.");
            published = true;
            return item;
        } finally {
            if (!published) resolver.delete(item, null, null);
        }
    }

    private void ensureRunning() throws InterruptedException {
        if (isStopped() || Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private ForegroundInfo foreground() {
        Context context = getApplicationContext();
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, context.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.vydrop).setContentTitle("Vydrop").setContentText(context.getString(R.string.working))
                .setOngoing(true).setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, context.getString(R.string.cancel),
                        CancelDownload.notificationAction(context, getId())).build()).build();
        return new ForegroundInfo(getId().hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
    }

    @Override public void onStopped() {
        super.onStopped();
        YoutubeDL.getInstance().destroyProcessById(getId().toString());
    }
}
