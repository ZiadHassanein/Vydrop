package com.vydrop.mobile;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.SystemClock;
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
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import kotlin.Unit;

public final class VideoWorker extends Worker {
    static final String TAG = "vydrop-download";
    private static final String CHANNEL = "video-downloads";
    private static CompletableFuture<YoutubeDL> initialization;
    private final DirectTransfer direct = new DirectTransfer();
    private final InstagramPhoto photo = new InstagramPhoto();
    private final ExtractorWarmup warmup = new ExtractorWarmup();
    private final GalleryVideo gallery = new GalleryVideo();
    private final AudioFinish audioFinish = new AudioFinish();
    private final ClipExport clip = new ClipExport();
    private static final Object SLOTS = new Object();
    private static int active;
    private final DownloadSpec spec;
    private final DownloadPreview preview;
    private final UUID transfer;
    private Data latest;
    private long lastProgress;
    private String lastStage;
    private boolean sawVideo;
    private String title;
    private long firstByteTime;
    private long initialOffset;

    public VideoWorker(Context context, WorkerParameters params) {
        super(context, params);
        transfer = DownloadQueue.transfer(getId(), getTags());
        spec = DownloadSpec.decode(params.getInputData().getString("spec"));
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
        boolean image = option == DownloadOption.PHOTO;
        String postId = image ? InstagramPhoto.postId(url) : null;
        if (image && (postId == null || !spec.equals(DownloadSpec.DEFAULT.withFolder(spec.folder()))))
            return Result.failure();
        if (!DownloadFiles.acquire(transfer)) return Result.retry();
        boolean fetching = false;
        try {
            ensureRunning();
            long time = System.currentTimeMillis();
            for (String tag : getTags()) if (tag.startsWith("time="))
                try { time = Long.parseLong(tag.substring(5)); } catch (NumberFormatException ignored) { }
            if (!TransferJournal.begin(context, url, option, getId(), transfer, time, spec)) return Result.retry();
            File staging = DownloadFiles.prepare(context, transfer);
            Publication publication = new Publication(context, staging, transfer, spec.folder());
            Publication.Saved saved = publication.recover();
            if (saved != null) return completed(staging, saved, 0);
            File file = image ? InstagramPhoto.finished(staging, postId) : DownloadFiles.finished(staging, option);
            if (!image && file == null) file = DirectTransfer.finished(url, option, staging);
            fetching = file == null;
            if (fetching && !DownloadQueue.networkAllowed(context)) return Result.retry();
            setForegroundAsync(getForegroundInfo()).get();
            ensureRunning();
            DownloadFiles.requireSpace(staging, 0, 1);
            if (fetching) {
                synchronized (SLOTS) {
                    while (active >= DownloadQueue.limit(context)) {
                        ensureRunning();
                        SLOTS.wait(400);
                    }
                    active++;
                }
                try {
                    ensureRunning();
                    if (!DownloadQueue.networkAllowed(context)) return Result.retry();
                    if (image) file = fetchPhoto(url, postId, staging);
                    else {
                        file = direct.download(url, option, staging, this::directProgress);
                        if (file == null) file = extract(url, option, staging);
                    }
                } finally {
                    synchronized (SLOTS) { active--; SLOTS.notifyAll(); }
                }
                fetching = false;
            }
            ensureRunning();
            if (image) {
                report(TransferProgress.stage("saving"));
                Uri uri = publication.publish(file, option, this::ensureRunning);
                return completed(staging, new Publication.Saved(uri, file.getName()), 0);
            }
            File source = file;
            int resolution;
            try {
                if (option.audio != null) {
                    audioFinish.apply(context, file, option, spec.bitrate(), spec.cover() ? DownloadPreview.get(getId()) : null);
                    ensureRunning();
                } else if (option == DownloadOption.BEST && spec.format().isEmpty() && spec.endMs() == 0) {
                    file = gallery.prepare(context, file, () -> report(TransferProgress.stage("converting")));
                    ensureRunning();
                }
                report(TransferProgress.stage("verifying"));
                resolution = MediaValidation.verify(context, file, option);
                ensureRunning();
            } catch (MediaValidation.InvalidMediaException invalid) {
                ensureRunning();
                Files.deleteIfExists(new File(staging, DownloadFiles.RECEIPT).toPath());
                Files.deleteIfExists(file.toPath());
                if (!source.equals(file)) Files.deleteIfExists(source.toPath());
                throw invalid;
            }
            if (spec.endMs() > 0) {
                if (option.audio != null) throw new IOException("Unsupported output format");
                report(TransferProgress.stage("converting"));
                file = clip.export(context, file, spec);
                ensureRunning();
            }
            report(TransferProgress.stage("saving"));
            Uri uri = publication.publish(file, option, this::ensureRunning);
            return completed(staging, new Publication.Saved(uri, file.getName()), resolution);
        } catch (Exception failure) {
            boolean refreshSource = getRunAttemptCount() == 0 && failure.getMessage() != null
                    && failure.getMessage().contains("HTTP Error 403");
            if (isStopped() || fetching && !DownloadQueue.networkAllowed(context) || refreshSource ||
                    (getRunAttemptCount() < 3 && recoverable(failure))) {
                return Result.retry();
            }
            // Persist a reason, never raw extractor output. Re-localize it when the row is shown.
            DownloadIssue reason = DownloadIssue.classify(context, failure);
            if (image && reason == DownloadIssue.INSTAGRAM_PHOTO) reason = DownloadIssue.NO_PHOTO;
            String issue = reason.name();
            TransferJournal.failure(context, getId(), DownloadQueue.name(url, option, spec),
                    latest == null ? Data.EMPTY : latest, issue);
            return Result.failure(new Data.Builder().putString("issue", issue)
                    .putString("spec", spec.encode())
                    .putString("title", title)
                    .putString("url", url).putString("option", option.name()).build());
        } finally {
            closePreview();
            DownloadFiles.release(context, transfer);
        }
    }

    private Result completed(File staging, Publication.Saved saved, int resolution) {
        Context app = getApplicationContext();
        TransferJournal.Entry entry = TransferJournal.entries(app).get(getId());
        if (entry != null) {
            CompletedFiles.record(app, entry, saved);
            TransferJournal.remove(app, entry);
        }
        // Keep only the small receipt until WorkManager reports SUCCEEDED. If killed
        // before then the next attempt can still acknowledge the visible file.
        if (!DownloadFiles.discardExcept(staging, Publication.RECORD))
            android.util.Log.w("Vydrop", "Deferring staged media cleanup");
        return Result.success(new Data.Builder().putString("uri", saved.uri().toString())
                .putString("title", saved.title()).putInt("resolution", resolution).build());
    }

    private File fetchPhoto(String url, String postId, File staging) throws Exception {
        Context app = getApplicationContext();
        report(TransferProgress.stage("photo"));
        prepareEngine(app).get();
        ensureRunning();
        YoutubeDLRequest request = new YoutubeDLRequest(InstagramPhoto.postLink(url));
        DownloadOption.PHOTO.configure(request, staging, app.getCacheDir());
        String[] address = {null};
        if (!warmup.execute(app, request.buildCommand(), line -> {
            if (line.startsWith("{") && line.length() <= 1024 * 1024) {
                try { address[0] = new org.json.JSONObject(line).optString("vydrop_photo_url", null); }
                catch (org.json.JSONException ignored) { /* Never expose raw source metadata. */ }
            }
        }) || !InstagramPhoto.validCdn(address[0])) throw new IOException("VYDROP_INSTAGRAM_NO_PHOTO");
        ensureRunning();
        report(TransferProgress.stage("transfer"));
        return photo.download(address[0], staging, postId);
    }

    private File extract(String url, DownloadOption option, File staging) throws Exception {
        Context context = getApplicationContext();
        report(TransferProgress.stage("preparing"));
        YoutubeDL engine = prepareEngine(context).get();
        ensureRunning();
        Files.deleteIfExists(new File(staging, DownloadFiles.RECEIPT).toPath());
        Files.deleteIfExists(new File(staging, MediaValidation.EXPECTED).toPath());
        String cached = getRunAttemptCount() == 0 ? MediaInspector.take(url) : null;
        File info = new File(staging, ".source.json");
        try {
            Files.deleteIfExists(info.toPath());
            if (cached != null) Files.write(info.toPath(), cached.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            try {
                runExtractor(engine, url, option, staging, cached == null ? null : info);
            } catch (IOException | com.yausername.youtubedl_android.YoutubeDLException failed) {
                String message = String.valueOf(failed.getMessage());
                if (cached == null || firstByteTime != 0 || (latest != null && latest.getLong("bytes", 0)>0)
                        || !(message.contains("403") || message.contains("410")
                        || message.contains("Requested format is not available"))) throw failed;
                ensureRunning();
                runExtractor(engine, url, option, staging, null);
            }
        } finally {
            Files.deleteIfExists(info.toPath());
        }
        ensureRunning();
        File finished = DownloadFiles.finished(staging, option);
        if (finished == null) throw new IOException(context.getString(R.string.no_media));
        return finished;
    }

    private void runExtractor(YoutubeDL engine, String url, DownloadOption option, File staging, File info) throws Exception {
        Context context = getApplicationContext();
        YoutubeDLRequest request = info == null ? new YoutubeDLRequest(url)
                : new YoutubeDLRequest(java.util.Collections.emptyList());
        if (info != null) request.addOption("--load-info-json", info.getAbsolutePath());
        option.configure(request, staging, new File(context.getCacheDir(), "extractor"), spec);
        report(TransferProgress.stage("finding"));
        if (!warmup.execute(context, request.buildCommand(), this::extractorProgress)) {
            ensureRunning();
            engine.execute(request, getId().toString(), (percent, eta, line) -> {
                extractorProgress(line);
                return Unit.INSTANCE;
            });
        }
        ensureRunning();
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
        if ("video".equals(stage)) sawVideo = true;
        if ("audio".equals(stage) && sawVideo)
            data = new Data.Builder().putAll(data).putBoolean("videoReceived", true).build();
        if (data.getString("title") != null) title = data.getString("title");
        else if (title != null) data = new Data.Builder().putAll(data).putString("title", title).build();
        if (("transfer".equals(stage) || "video".equals(stage)) && DownloadPreview.get(getId()) == null) {
            preview.frame(DownloadFiles.directory(getApplicationContext(), transfer), data.getLong("bytes", 0));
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

    private void ensureRunning() throws InterruptedException {
        if (isStopped() || Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    @Override public ForegroundInfo getForegroundInfo() {
        return foreground(TransferProgress.stage("connecting"));
    }

    private ForegroundInfo foreground(Data data) {
        Context context = AppDisplay.forUser(getApplicationContext());
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, context.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = CancelDownload.notificationAction(context, getId(), false);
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
                        CancelDownload.notificationAction(context, getId(), true)).build()).build();
        return new ForegroundInfo(getId().hashCode(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
    }

    @Override public void onStopped() {
        super.onStopped();
        closePreview();
        direct.stop();
        photo.stop();
        warmup.stop();
        gallery.stop();
        audioFinish.stop();
        clip.stop();
        YoutubeDL.getInstance().destroyProcessById(getId().toString());
    }
}
