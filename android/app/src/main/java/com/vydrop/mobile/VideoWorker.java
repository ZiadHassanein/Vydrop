package com.vydrop.mobile;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import androidx.work.*;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import kotlin.Unit;

public final class VideoWorker extends Worker {
    static final String TAG = "vydrop-download";
    private static final String CHANNEL = "video-downloads";
    private static CompletableFuture<YoutubeDL> initialization;
    private final DirectTransfer direct = new DirectTransfer();
    private final ExtractorWarmup warmup = new ExtractorWarmup();
    private final GalleryVideo gallery = new GalleryVideo();
    private final DownloadPreview preview;
    private Data latest;
    private long lastProgress;
    private String lastStage;
    private String title;
    private long firstByteTime;
    private long initialOffset;

    public VideoWorker(Context context, WorkerParameters params) {
        super(context, params);
        preview = new DownloadPreview(getId(), this::previewReady);
    }

    // Unpack the bundled runtime off the UI thread while WorkManager schedules the job.
    // No network requests are made until a download starts.
    static synchronized CompletableFuture<YoutubeDL> prepareEngine(Context context) {
        if (initialization == null || initialization.isCompletedExceptionally()) {
            Context app = context.getApplicationContext();
            initialization = CompletableFuture.supplyAsync(() -> {
                try {
                    YoutubeDL engine = YoutubeDL.getInstance();
                    engine.init(app);
                    FFmpeg.getInstance().init(app);
                    return engine;
                } catch (Exception failure) {
                    throw new java.util.concurrent.CompletionException(failure);
                }
            });
        }
        return initialization;
    }

    @Override public Result doWork() {
        Context context = getApplicationContext();
        String url = getInputData().getString("url");
        if (url == null || !url.equals(ShareLink.parse(url))) return Result.failure();
        String choice = getInputData().getString("option");
        // Already queued 0.1.1 tasks requested the highest quality.
        DownloadOption option = choice == null ? DownloadOption.BEST : DownloadOption.from(choice);
        ConnectivityManager connectivity = context.getSystemService(ConnectivityManager.class);
        if (connectivity.getActiveNetwork() == null) return Result.retry();
        File staging = DownloadFiles.directory(context, getId());
        boolean retry = false;
        try {
            setForegroundAsync(getForegroundInfo()).get();
            ensureRunning();
            DownloadFiles.prepare(context, getId());
            File file = DownloadFiles.finished(staging, option);
            if (file == null) file = direct.download(url, option, staging, this::directProgress);
            if (file == null) file = extract(url, option, staging);
            ensureRunning();
            if (option == DownloadOption.BEST) {
                file = gallery.prepare(context, file, () -> report(TransferProgress.stage("converting")));
                ensureRunning();
            }
            report(TransferProgress.stage("saving"));
            Uri saved = publish(file, option);
            return Result.success(new Data.Builder().putString("uri", saved.toString())
                    .putString("title", file.getName()).build());
        } catch (Exception failure) {
            boolean refreshSource = getRunAttemptCount() == 0 && failure.getMessage() != null
                    && failure.getMessage().contains("HTTP Error 403");
            if (isStopped() || connectivity.getActiveNetwork() == null || refreshSource ||
                    (getRunAttemptCount() < 3 && recoverable(failure))) {
                retry = true;
                return Result.retry();
            }
            String detail = failure.getMessage();
            if (detail == null || detail.trim().isEmpty()) detail = context.getString(R.string.failed);
            String[] lines = detail.trim().split("\\R");
            detail = lines[lines.length - 1].replaceAll("https?://\\S+", "…");
            return Result.failure(new Data.Builder().putString("error", detail.substring(0, Math.min(detail.length(), 210)))
                    .putString("url", url).putString("option", option.name()).build());
        } finally {
            closePreview();
            if (!retry && !isStopped()) DownloadFiles.discard(staging);
        }
    }

    private File extract(String url, DownloadOption option, File staging) throws Exception {
        Context context = getApplicationContext();
        report(TransferProgress.stage("preparing"));
        YoutubeDL engine = prepareEngine(context).get();
        ensureRunning();
        Files.deleteIfExists(new File(staging, DownloadFiles.RECEIPT).toPath());
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        option.configure(request, staging, new File(context.getCacheDir(), "extractor"));
        report(TransferProgress.stage("finding"));
        if (!warmup.execute(request.buildCommand(), this::extractorProgress)) {
            ensureRunning();
            engine.execute(request, getId().toString(), (percent, eta, line) -> {
                extractorProgress(line);
                return Unit.INSTANCE;
            });
        }
        ensureRunning();
        File finished = DownloadFiles.finished(staging, option);
        if (finished == null) throw new IOException(context.getString(R.string.no_media));
        return finished;
    }

    private void extractorProgress(String line) {
        if (line.startsWith(DownloadPreview.PREFIX)) {
            preview.metadata(line);
            return;
        }
        Data data = TransferProgress.parse(line);
        if (data != null) report(data);
    }

    private void directProgress(long bytes, long total) throws InterruptedException {
        ensureRunning();
        long now = SystemClock.elapsedRealtime();
        if (firstByteTime == 0) {
            firstByteTime = now;
            initialOffset = bytes;
        }
        if (now - lastProgress < 700 && "transfer".equals(lastStage)) return;
        long speed = (bytes - initialOffset) * 1000 / Math.max(1, now - firstByteTime);
        report(TransferProgress.bytes("transfer", bytes, total, speed, speed > 0 ? (total - bytes) / speed : -1));
    }

    private synchronized void report(Data data) {
        if (isStopped()) return;
        long now = SystemClock.elapsedRealtime();
        String stage = data.getString("stage");
        if (stage.equals(lastStage) && now - lastProgress < 700) return;
        lastProgress = now;
        lastStage = stage;
        if (data.getString("title") != null) title = data.getString("title");
        else if (title != null) data = new Data.Builder().putAll(data).putString("title", title).build();
        if (("transfer".equals(stage) || "video".equals(stage)) && DownloadPreview.get(getId()) == null) {
            preview.frame(DownloadFiles.directory(getApplicationContext(), getId()), data.getLong("bytes", 0));
        }
        update(data);
    }

    private synchronized void previewReady() {
        if (latest != null && !isStopped()) update(latest);
    }

    private synchronized void closePreview() {
        latest = null;
        preview.close();
    }

    private void update(Data data) {
        // WorkManager suppresses identical progress. Signal the row even if the byte count is unchanged.
        if (DownloadPreview.get(getId()) != null)
            data = new Data.Builder().putAll(data).putBoolean("preview", true).build();
        latest = data;
        setProgressAsync(data);
        setForegroundAsync(foreground(data));
    }

    static boolean recoverable(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof EOFException || cause instanceof SocketException ||
                    cause instanceof SocketTimeoutException || cause instanceof UnknownHostException ||
                    (android.os.Build.VERSION.SDK_INT >= 31 && cause instanceof android.app.ForegroundServiceStartNotAllowedException) ||
                    transientConnectionFailure(cause.getMessage())) return true;
        }
        return false;
    }

    static boolean transientConnectionFailure(String detail) {
        if (detail == null) return false;
        String text = detail.toLowerCase(Locale.ROOT);
        return text.contains("connection reset") || text.contains("network is unreachable") ||
                text.contains("timed out") || text.contains("temporary failure in name resolution") ||
                text.contains("connection aborted") || text.contains("remote end closed connection") ||
                text.contains("connection broken") || text.contains("unable to resolve host") ||
                text.contains("incompleteread") || text.contains("bytes read,") ||
                text.contains("unexpected end of stream") || text.contains("failed to resolve") ||
                text.contains("content too short") || text.contains("bytes, expected") ||
                text.contains("not found, unable to continue") ||
                text.matches("(?s).*http(?: error)? (429|5\\d\\d)\\b.*");
    }

    Uri publish(File file, DownloadOption option) throws IOException, InterruptedException {
        Context context = getApplicationContext();
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        String mime = DownloadFiles.mediaType(file, option);
        if ("video/mp4".equals(mime)) Mp4Date.stamp(file, System.currentTimeMillis());
        values.put(MediaStore.Downloads.DISPLAY_NAME, file.getName());
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Vydrop");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (item == null) throw new IOException(context.getString(R.string.save_failed));
        boolean published = false;
        try {
            long size = file.length();
            long written = 0;
            try (InputStream in = Files.newInputStream(file.toPath()); OutputStream out = resolver.openOutputStream(item)) {
                if (out == null) throw new IOException(context.getString(R.string.save_failed));
                byte[] buffer = new byte[131072];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    ensureRunning();
                    out.write(buffer, 0, count);
                    written += count;
                }
            }
            if (written != size || size == 0) throw new EOFException(context.getString(R.string.save_failed));
            ensureRunning();
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            if (resolver.update(item, values, null, null) != 1) throw new IOException(context.getString(R.string.save_failed));
            published = true;
            return item;
        } finally {
            if (!published) resolver.delete(item, null, null);
        }
    }

    private void ensureRunning() throws InterruptedException {
        if (isStopped() || Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    @Override public ForegroundInfo getForegroundInfo() {
        return foreground(TransferProgress.stage("connecting"));
    }

    private ForegroundInfo foreground(Data data) {
        Context context = getApplicationContext();
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, context.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
        Intent intent = new Intent(context, MainActivity.class).putExtra("showQueue", true);
        PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        int percent = data.getInt("percent", -1);
        String url = getInputData().getString("url");
        String site = url == null ? null : Uri.parse(url).getHost();
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setLargeIcon(DownloadPreview.get(getId()))
                .setSmallIcon(R.drawable.vydrop_mono).setContentTitle(title != null ? title : site == null ? "Vydrop" : site)
                .setContentText(TransferProgress.describe(context, data))
                .setProgress(100, Math.max(0, percent), percent < 0)
                .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, context.getString(R.string.cancel),
                        CancelDownload.notificationAction(context, getId())).build()).build();
        return new ForegroundInfo(getId().hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
    }

    @Override public void onStopped() {
        super.onStopped();
        closePreview();
        direct.stop();
        warmup.stop();
        gallery.stop();
        YoutubeDL.getInstance().destroyProcessById(getId().toString());
    }
}
