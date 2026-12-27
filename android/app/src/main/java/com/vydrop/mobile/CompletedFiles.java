package com.vydrop.mobile;

import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import static android.provider.MediaStore.MediaColumns.*;

/** Only a profile fingerprint and a MediaStore ID survive completion, never the source URL. */
final class CompletedFiles {
    private CompletedFiles() {}
    private static final Uri DOWNLOADS = MediaStore.Downloads.EXTERNAL_CONTENT_URI;

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("saved-downloads", Context.MODE_PRIVATE);
    }

    static void record(Context context, TransferJournal.Entry entry, Publication.Saved saved) {
        long id = ContentUris.parseId(saved.uri());
        if (id >= 0 && saved.uri().equals(ContentUris.withAppendedId(DOWNLOADS, id)))
            store(context).edit().putLong(entry.key(), id).apply();
    }

    static boolean known(Context context, String key) {
        return store(context).contains(key);
    }

    /** Call off the main thread. Android or the user may have moved or removed a saved file. */
    static Publication.Saved lookup(Context context, String key, DownloadSpec spec) {
        SharedPreferences saved = store(context);
        long id = saved.getLong(key, -1);
        if (id < 0) return null;
        Uri uri = ContentUris.withAppendedId(DOWNLOADS, id);
        String directory = Publication.directory(spec.folder());
        String[] projection = {_ID, OWNER_PACKAGE_NAME, RELATIVE_PATH, DISPLAY_NAME, IS_PENDING, SIZE};
        try (Cursor row = context.getContentResolver().query(uri, projection, null, null, null)) {
            if (row == null) return null;
            if (row.moveToFirst() && row.getLong(0) == id && context.getPackageName().equals(row.getString(1))
                    && (directory.equals(row.getString(2)) || (directory + "/").equals(row.getString(2)))
                    && row.getInt(4) == 0 && row.getLong(5) > 0)
                return new Publication.Saved(uri, row.getString(3));
        } catch (RuntimeException unavailable) { return null; }
        if (saved.getLong(key, -1) == id) saved.edit().remove(key).apply();
        return null;
    }
}
