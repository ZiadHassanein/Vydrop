package com.vydrop.mobile;

import android.content.Context;
import android.net.Uri;
import androidx.work.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class DownloadQueue {
    private DownloadQueue() {}

    static Operation enqueue(Context context, String url, DownloadOption option) {
        // Include the output choice so saving a soundtrack doesn't suppress the video.
        String key = option == DownloadOption.BEST ? url : option.name() + "\n" + url;
        String name = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(VideoWorker.class)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .setInputData(new Data.Builder().putString("url", url).putString("option", option.name()).build())
                .addTag(VideoWorker.TAG).addTag("site=" + Uri.parse(url).getHost())
                .addTag("option=" + option.name()).addTag("time=" + System.currentTimeMillis()).build();
        return WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request);
    }

    static String tag(WorkInfo info, String prefix) {
        for (String tag : info.getTags()) if (tag.startsWith(prefix)) return tag.substring(prefix.length());
        return "";
    }

    static DownloadOption option(WorkInfo info) {
        String name = tag(info, "option=");
        return name.isEmpty() ? DownloadOption.BEST : DownloadOption.from(name);
    }
}
