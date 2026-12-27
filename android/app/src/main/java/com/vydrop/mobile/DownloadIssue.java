package com.vydrop.mobile;

import android.content.Context;
import androidx.work.Data;
import java.util.Locale;

/** Stable failure types survive changes to the display language and app resources. */
enum DownloadIssue {
    INSTAGRAM_PHOTO(R.string.instagram_image_only, R.string.save_photo),
    NO_PHOTO(R.string.instagram_no_photo, R.string.edit_link),
    FORMAT(R.string.queue_format_error, R.string.change_format),
    STORAGE(R.string.storage_full, R.string.free_space),
    SAVE(R.string.save_failed, R.string.free_space),
    CONNECTION(R.string.queue_network_error, 0),
    BUSY(R.string.queue_busy_error, 0),
    SOURCE(R.string.queue_source_error, R.string.edit_options),
    OTHER(R.string.queue_unknown_error, R.string.edit_options);

    final int message, action;

    DownloadIssue(int message, int action) {
        this.message = message;
        this.action = action;
    }

    static DownloadIssue from(Context context, Data output) {
        String code = output.getString("issue");
        if (code != null) {
            try { return valueOf(code); }
            catch (IllegalArgumentException unexpected) { return OTHER; }
        }
        // Older versions kept a localized message or a raw extractor error.
        return classify(context, new Exception(output.getString("error")));
    }

    static DownloadIssue classify(Context context, Throwable failure) {
        String detail = failure.getMessage();
        String text = detail == null ? "" : detail.toLowerCase(Locale.ROOT);
        if (text.contains("vydrop_instagram_no_photo")) return NO_PHOTO;
        if (text.contains("vydrop_instagram_photo")
                || text.contains("[instagram]") && text.contains("there is no video in this post"))
            return INSTAGRAM_PHOTO;
        if (failure instanceof DownloadFiles.LowStorageException || text.contains("enospc")
                || text.contains("no space left") || context.getString(R.string.storage_full).equals(detail))
            return STORAGE;
        if (context.getString(R.string.save_failed).equals(detail)) return SAVE;
        if (failure instanceof MediaValidation.InvalidMediaException
                || context.getString(R.string.invalid_media).equals(detail)
                || context.getString(R.string.incompatible).equals(detail)
                || context.getString(R.string.no_media).equals(detail)
                || text.contains("requested format is not available") || text.contains("unsupported output format"))
            return FORMAT;
        if (text.matches("(?s).*http(?: error)? (429|5\\d\\d)\\b.*")) return BUSY;
        if (text.matches("(?s).*http(?: error)? (401|403|404|410)\\b.*") || text.contains("unsupported url")
                || text.contains("private video") || text.contains("video unavailable")) return SOURCE;
        return VideoWorker.recoverable(failure) ? CONNECTION : OTHER;
    }
}
