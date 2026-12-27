package com.vydrop.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.text.format.Formatter;
import android.view.View;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/** Only an explicit user action opens the verified GitHub page or APK URL in a browser. */
final class AppUpdates {
    private final Activity activity;
    private final Supplier<CompletableFuture<AndroidRelease>> lookup;
    private boolean started;
    private AlertDialog dialog;

    AppUpdates(Activity activity) {
        this(activity, null, () -> CompletableFuture.supplyAsync(() -> {
            try { return AndroidRelease.check(); }
            catch (Exception e) { throw new CompletionException(e); }
        }));
    }

    AppUpdates(Activity activity, View button) {
        this(activity);
        button.setOnClickListener(view -> check());
    }

    AppUpdates(Activity activity, View button, Supplier<CompletableFuture<AndroidRelease>> lookup) {
        this.activity = activity;
        this.lookup = lookup;
        if (button != null) button.setOnClickListener(view -> check());
    }

    void start() { started = true; }

    void stop() {
        started = false;
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    void check() {
        if (!started || activity.isFinishing() || activity.isDestroyed()) return;
        AlertDialog progress = new AlertDialog.Builder(activity).setTitle(R.string.updates)
                .setMessage(activity.getString(R.string.checking) + "\nVydrop " + BuildConfig.VERSION_NAME)
                .setNegativeButton(R.string.cancel, null).show();
        dialog = progress;
        CompletableFuture<AndroidRelease> request = lookup.get();
        Handler main = new Handler(activity.getMainLooper());
        Runnable timeout = () -> request.completeExceptionally(new TimeoutException());
        main.postDelayed(timeout, 12000);
        progress.setOnDismissListener(d -> {
            main.removeCallbacks(timeout);
            request.cancel(false);
        });
        request.whenCompleteAsync((release, error) -> {
            // A cancelled, superseded or background check must never reopen the dialog.
            if (dialog != progress || !progress.isShowing() || !started
                    || activity.isFinishing() || activity.isDestroyed()) return;
            progress.dismiss();
            if (error != null) {
                dialog = new AlertDialog.Builder(activity).setTitle(R.string.updates)
                        .setMessage(R.string.update_error)
                        .setNegativeButton(R.string.cancel, null)
                        .setNeutralButton(R.string.view_release, (d, which) -> open(AndroidRelease.RELEASES))
                        .setPositiveButton(R.string.retry, (d, which) -> check()).show();
            } else if (release == null) {
                dialog = new AlertDialog.Builder(activity).setTitle(R.string.updates)
                        .setMessage(activity.getString(R.string.current, BuildConfig.VERSION_NAME))
                        .setNeutralButton(R.string.view_release, (d, which) -> open(AndroidRelease.RELEASES))
                        .setPositiveButton(android.R.string.ok, null).show();
            } else {
                offer(release);
            }
        }, activity.getMainExecutor());
    }

    void offer(AndroidRelease release) {
        String variant = release.arm64() ? "ARM64" : activity.getString(R.string.universal);
        String size = Formatter.formatShortFileSize(activity, release.size);
        dialog = new AlertDialog.Builder(activity).setTitle(R.string.updates)
                .setMessage(activity.getString(R.string.offer, release.version, variant, size))
                .setNegativeButton(R.string.later, null)
                .setNeutralButton(R.string.view_release, (d, which) -> open(release.page()))
                .setPositiveButton(R.string.download, (d, which) -> open(release.url())).show();
    }

    private void open(String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException ex) {
            dialog = new AlertDialog.Builder(activity).setTitle(R.string.updates)
                    .setMessage(activity.getString(R.string.browser_error) + "\n\n" + url)
                    .setPositiveButton(android.R.string.ok, null).show();
        }
    }
}
