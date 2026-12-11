package com.vydrop.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Toast;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Check release metadata only. A user action opens the official release page. */
final class AppUpdates {
    private final Activity activity;
    private final View button;
    private boolean started;
    private AlertDialog dialog;

    AppUpdates(Activity activity, View button) {
        this.activity = activity;
        this.button = button;
        button.setOnClickListener(view -> check());
    }

    void start() { started = true; }

    void stop() {
        started = false;
        if (dialog != null) dialog.dismiss();
    }

    private void check() {
        button.setEnabled(false);
        button.setAlpha(0.55f);
        button.setContentDescription(activity.getString(R.string.checking));
        button.announceForAccessibility(button.getContentDescription());
        CompletableFuture.supplyAsync(() -> {
            try { return AndroidRelease.check(); }
            catch (Exception e) { throw new CompletionException(e); }
        }).whenCompleteAsync((release, error) -> {
            button.setEnabled(true);
            button.setAlpha(1);
            button.setContentDescription(activity.getString(R.string.check_updates));
            if (!started || activity.isFinishing() || activity.isDestroyed()) return;
            if (error != null) {
                Toast.makeText(activity, R.string.update_error, Toast.LENGTH_LONG).show();
            } else if (release == null) {
                Toast.makeText(activity, activity.getString(R.string.current, BuildConfig.VERSION_NAME), Toast.LENGTH_LONG).show();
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
                .setPositiveButton(R.string.view_release, (d, which) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.page()))
                                .addCategory(Intent.CATEGORY_BROWSABLE));
                    } catch (ActivityNotFoundException | SecurityException ex) {
                        Toast.makeText(activity, R.string.browser_error, Toast.LENGTH_LONG).show();
                    }
                }).show();
    }
}
