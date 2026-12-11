package com.vydrop.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.text.format.Formatter;
import android.widget.Button;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.*;
import java.io.File;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class AppUpdates {
    static final int INSTALL_SETTINGS = 42;
    private final Activity activity;
    private final Context app;
    private final Button button;
    private final WorkManager work;
    private final SharedPreferences preferences;
    private LiveData<WorkInfo> job;
    private final Observer<WorkInfo> observer = this::render;
    private AndroidRelease ready;
    private boolean started;
    private boolean busy;
    private AlertDialog dialog;

    AppUpdates(Activity activity, Button button) {
        this.activity = activity;
        this.button = button;
        app = activity.getApplicationContext();
        work = WorkManager.getInstance(app);
        preferences = activity.getPreferences(0);
        button.setOnClickListener(v -> {
            if (ready == null) check();
            else install();
        });
    }

    void start() {
        started = true;
        String id = preferences.getString("updateJob", null);
        if (id != null) observe(UUID.fromString(id));
        else if (!busy) reset();
    }

    void stop() {
        started = false;
        if (job != null) job.removeObserver(observer);
        if (dialog != null) dialog.dismiss();
    }

    private void reset() {
        busy = false;
        ready = null;
        button.setText(R.string.check_updates);
        button.setEnabled(true);
    }

    private void check() {
        busy = true;
        button.setEnabled(false);
        button.setText(R.string.checking);
        CompletableFuture.supplyAsync(() -> {
            try { return AndroidRelease.check(app); }
            catch (Exception ex) { throw new java.util.concurrent.CompletionException(ex); }
        }).whenCompleteAsync((release, error) -> {
            reset();
            if (!started) return;
            if (error != null) {
                message(R.string.update_error);
            } else if (release == null) {
                Toast.makeText(activity, activity.getString(R.string.current, BuildConfig.VERSION_NAME), Toast.LENGTH_LONG).show();
            } else {
                String variant = release.arm64() ? "ARM64" : activity.getString(R.string.universal);
                String size = Formatter.formatShortFileSize(activity, release.size);
                dialog = new AlertDialog.Builder(activity).setTitle(R.string.updates)
                        .setMessage(activity.getString(R.string.offer, release.version, variant, size))
                        .setPositiveButton(R.string.download, (d, which) -> download(release))
                        .setNegativeButton(R.string.later, null).show();
            }
        }, app.getMainExecutor());
    }

    private void download(AndroidRelease release) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(UpdateWorker.class)
                .setInputData(release.data()).build();
        button.setEnabled(false);
        button.setText(activity.getString(R.string.update_progress, 0));
        preferences.edit().putString("updateJob", request.getId().toString()).apply();
        var queued = work.enqueueUniqueWork(UpdateWorker.NAME, ExistingWorkPolicy.REPLACE, request).getResult();
        queued.addListener(() -> {
            try {
                queued.get();
                if (started) observe(request.getId());
            } catch (Exception ex) {
                preferences.edit().remove("updateJob").apply();
                if (started) {
                    reset();
                    message(R.string.download_error);
                }
            }
        }, app.getMainExecutor());
    }

    private void observe(UUID id) {
        if (job != null) job.removeObserver(observer);
        job = work.getWorkInfoByIdLiveData(id);
        job.observeForever(observer);
    }

    private void render(WorkInfo info) {
        if (info == null || info.getState().isFinished() && info.getState() != WorkInfo.State.SUCCEEDED) {
            preferences.edit().remove("updateJob").apply();
            reset();
            if (info != null && info.getState() == WorkInfo.State.FAILED) {
                message(info.getOutputData().getBoolean("verification", false)
                        ? R.string.verification_error : R.string.download_error);
            }
            return;
        }
        if (info.getState() == WorkInfo.State.SUCCEEDED) {
            ready = AndroidRelease.from(info.getOutputData());
            if (!ready.file(app).isFile() || AndroidRelease.compare(ready.version, BuildConfig.VERSION_NAME) <= 0) {
                ready.file(app).delete();
                preferences.edit().remove("updateJob").apply();
                reset();
                return;
            }
            button.setText(R.string.install);
            button.setEnabled(!busy);
            return;
        }
        int percent = info.getProgress().getInt("percent", 0);
        button.setEnabled(false);
        button.setText(percent == 100 ? activity.getString(R.string.verifying) :
                activity.getString(R.string.update_progress, percent));
    }

    void install() {
        if (ready == null || busy) return;
        if (!app.getPackageManager().canRequestPackageInstalls()) {
            dialog = new AlertDialog.Builder(activity).setTitle(R.string.install).setMessage(R.string.allow_install)
                    .setPositiveButton(R.string.settings, (d, which) -> {
                        try {
                            activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + app.getPackageName())), INSTALL_SETTINGS);
                        } catch (ActivityNotFoundException | SecurityException ex) { message(R.string.install_error); }
                    }).setNegativeButton(R.string.later, null).show();
            return;
        }

        AndroidRelease release = ready;
        File file = release.file(app);
        busy = true;
        button.setEnabled(false);
        button.setText(R.string.verifying);
        CompletableFuture.runAsync(() -> {
            try { release.verify(app, file); }
            catch (Exception ex) { throw new java.util.concurrent.CompletionException(ex); }
        }).whenCompleteAsync((unused, error) -> {
            busy = false;
            if (!started) return;
            if (error != null) {
                file.delete();
                preferences.edit().remove("updateJob").apply();
                reset();
                message(R.string.verification_error);
                return;
            }
            button.setText(R.string.install);
            button.setEnabled(true);
            try {
                Uri uri = FileProvider.getUriForFile(app, app.getPackageName() + ".updates", file);
                activity.startActivity(new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException ex) {
                message(R.string.install_error);
            }
        }, app.getMainExecutor());
    }

    private void message(int id) { Toast.makeText(activity, id, Toast.LENGTH_LONG).show(); }
}
