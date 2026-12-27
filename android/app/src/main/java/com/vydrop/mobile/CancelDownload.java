package com.vydrop.mobile;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.work.WorkManager;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CancelDownload extends BroadcastReceiver {
    private static final ExecutorService CLEANUP = Executors.newSingleThreadExecutor();

    static Intent intent(Context context, UUID id) {
        return new Intent(context, CancelDownload.class).setData(Uri.parse("vydrop:cancel/" + id));
    }

    static PendingIntent notificationAction(Context context, UUID id, boolean confirmCancel) {
        // Distinct data URIs keep one job's action from replacing another. Only the
        // confirmation dialog in the activity can send our private cancel broadcast.
        Intent target = new Intent(context, MainActivity.class)
                .setData(Uri.parse("vydrop://queue/" + id + (confirmCancel ? "/cancel" : "")))
                .putExtra("showQueue", true)
                .putExtra("workId", id.toString())
                .putExtra("confirmCancel", confirmCancel);
        return PendingIntent.getActivity(context, 0, target, PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onReceive(Context context, Intent intent) {
        Uri data = intent.getData();
        if (data == null || !data.toString().startsWith("vydrop:cancel/")) return;
        UUID id;
        try { id = UUID.fromString(data.toString().substring("vydrop:cancel/".length())); }
        catch (IllegalArgumentException invalid) { return; }
        PendingResult pending = goAsync();
        var operation = WorkManager.getInstance(context).cancelWorkById(id).getResult();
        operation.addListener(() -> {
            try {
                operation.get();
                var info = WorkManager.getInstance(context).getWorkInfoById(id).get();
                if (info != null && info.getState() == androidx.work.WorkInfo.State.CANCELLED
                        && TransferJournal.forget(context, info, true))
                    DownloadFiles.cleanup(context, DownloadQueue.transfer(info));
            } catch (java.util.concurrent.ExecutionException failed) {
                android.util.Log.w("Vydrop", "Could not cancel download", failed);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally { pending.finish(); }
        }, CLEANUP);
    }
}
