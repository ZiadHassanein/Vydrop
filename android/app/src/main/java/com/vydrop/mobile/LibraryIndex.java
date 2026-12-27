package com.vydrop.mobile;

import android.content.Context;
import android.content.CursorLoader;
import android.database.Cursor;
import android.database.CursorWrapper;
import android.net.Uri;
import android.os.OperationCanceledException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Each MediaStore result owns a read-only snapshot. Filters never touch the cursor. */
final class LibraryIndex {
    record Entry(long id, String name, String searchName, boolean audio, boolean photo, long bytes, long added) {}

    static final class Loader extends CursorLoader {
        Loader(Context context, Uri uri, String[] columns, String selection, String[] args, String order) {
            super(context, uri, columns, selection, args, order);
        }

        @Override public Cursor loadInBackground() {
            Cursor cursor = super.loadInBackground();
            if (cursor == null) return null;
            try {
                return new IndexedCursor(cursor, read(cursor, this::isLoadInBackgroundCanceled));
            } catch (RuntimeException error) {
                cursor.close();
                throw error;
            }
        }
    }

    // Leave the registered observer and cursor lifetime with CursorLoader.
    private static final class IndexedCursor extends CursorWrapper {
        final List<Entry> entries;
        IndexedCursor(Cursor cursor, List<Entry> entries) {
            super(cursor);
            this.entries = entries;
        }
    }

    static List<Entry> snapshot(Cursor cursor) {
        if (cursor == null) return Collections.emptyList();
        if (cursor instanceof IndexedCursor indexed) return indexed.entries;
        return read(cursor, () -> false);
    }

    private static List<Entry> read(Cursor cursor, BooleanSupplier cancelled) {
        List<Entry> rows = new ArrayList<>(cursor.getCount());
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            if (cancelled.getAsBoolean()) throw new OperationCanceledException();
            String name = cursor.getString(1);
            String type = cursor.getString(2);
            if (name == null || type == null) continue;
            rows.add(new Entry(cursor.getLong(0), name, name.toLowerCase(Locale.ROOT),
                    type.startsWith("audio/"), type.startsWith("image/"), cursor.getLong(3), cursor.getLong(4)));
        }
        return Collections.unmodifiableList(rows);
    }

    static List<Entry> filter(List<Entry> rows, String query, int type) {
        if (type == 0 && query.isEmpty()) return rows;
        List<Entry> results = new ArrayList<>();
        for (Entry row : rows) {
            if (Thread.currentThread().isInterrupted()) return Collections.emptyList();
            if ((type == 0 || type == (row.photo() ? 3 : row.audio() ? 2 : 1)) && row.searchName().contains(query))
                results.add(row);
        }
        return results;
    }
}
