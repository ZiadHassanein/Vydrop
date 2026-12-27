package com.vydrop.mobile;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import static android.provider.MediaStore.MediaColumns.*;

/** A durable per-transfer receipt spans the gap between MediaStore and WorkManager commits. */
final class Publication {
    static final String RECORD = ".publication";
    private static final String DESTINATION = Environment.DIRECTORY_DOWNLOADS + "/Vydrop";
    private static final Uri DOWNLOADS = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
    private final Context context;
    private final ContentResolver resolver;
    private final File record;
    private final UUID transfer;
    private final String folder;

    Publication(Context context, File staging, UUID transfer) {
        // Cleanup can run independently of the job. Its receipt identifies the folder.
        this(context, staging, transfer, null);
    }

    Publication(Context context, File staging, UUID transfer, String folder) {
        this.context = context;
        this.resolver = context.getContentResolver();
        this.record = new File(staging, RECORD);
        this.transfer = transfer;
        this.folder = folder == null ? null : DownloadSpec.DEFAULT.withFolder(folder).folder();
    }

    static String directory(String folder) {
        return folder == null || folder.isEmpty() ? DESTINATION : DESTINATION + "/" + folder;
    }

    record Saved(Uri uri, String title) {}

    private IOException failed() { return new IOException(context.getString(R.string.save_failed)); }

    // The initial record, written before insert, uses a unique pending name so that even an
    // interruption before the returned row ID is journaled can be reconciled.
    private String pendingName(String title) {
        return "vydrop-" + transfer + title.substring(title.lastIndexOf('.'));
    }

    private void write(String name, long size, long id) throws IOException {
        File temporary = new File(record.getParentFile(), RECORD + ".tmp");
        if (Files.isSymbolicLink(temporary.toPath())) throw failed();
        try (FileOutputStream stream = new FileOutputStream(temporary);
             DataOutputStream out = new DataOutputStream(stream)) {
            out.writeUTF(transfer.toString());
            out.writeUTF(name);
            out.writeLong(size);
            out.writeLong(id);
            out.writeUTF(folder == null ? "" : folder);
            stream.getFD().sync();
        }
        Files.move(temporary.toPath(), record.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    @SuppressWarnings("deprecation") // Include our pending rows on Android 10 as well.
    Saved recover() throws IOException {
        if (!record.exists()) return null;
        if (Files.isSymbolicLink(record.toPath()) || record.length() > 4096) throw failed();
        String name, destination;
        long expected, id;
        try (DataInputStream in = new DataInputStream(new FileInputStream(record))) {
            if (!transfer.toString().equals(in.readUTF())) throw failed();
            name = in.readUTF();
            expected = in.readLong();
            id = in.readLong();
            // Older receipts saved to the root and ended immediately after the ID.
            String savedFolder = in.available() == 0 ? "" : in.readUTF();
            if (folder != null && !folder.equals(savedFolder)) throw failed();
            try { destination = directory(DownloadSpec.DEFAULT.withFolder(savedFolder).folder()); }
            catch (IllegalArgumentException invalid) { throw failed(); }
            if (name.indexOf('.') < 1 || !name.equals(new File(name).getName()) || expected < 1 || id < -1)
                throw failed();
        }
        String temporary = pendingName(name);
        Uri lookup = id < 0 ? DOWNLOADS : ContentUris.withAppendedId(DOWNLOADS, id);
        String[] columns = {_ID, OWNER_PACKAGE_NAME, RELATIVE_PATH, DISPLAY_NAME, IS_PENDING, SIZE};
        String where = id < 0 ? DISPLAY_NAME + "=? AND " + IS_PENDING + "=1" : null;
        try (Cursor c = resolver.query(MediaStore.setIncludePending(lookup), columns, where,
                id < 0 ? new String[]{temporary} : null, null)) {
            if (c == null || c.getCount() > 1) throw failed();
            if (c.moveToFirst()) {
                if (id >= 0 && id != c.getLong(0)) throw failed();
                String directory = c.getString(2);
                if (!context.getPackageName().equals(c.getString(1))
                        || !(destination + "/").equals(directory) && !destination.equals(directory))
                    throw failed();
                Uri row = ContentUris.withAppendedId(DOWNLOADS, c.getLong(0));
                if (c.getInt(4) == 0) {
                    // Once visible, never mutate or delete the row. MediaStore may have
                    // changed its name to avoid a collision with an earlier download.
                    if (id < 0 || c.getLong(5) != expected) throw failed();
                    return new Saved(row, c.getString(3));
                }
                if (!temporary.equals(c.getString(3)) || !removePending(row, temporary)) throw failed();
            }
        }
        Files.deleteIfExists(record.toPath());
        return null;
    }

    private boolean removePending(Uri row, String temporary) {
        return resolver.delete(row, IS_PENDING + "=1 AND " + DISPLAY_NAME + "=? AND "
                + OWNER_PACKAGE_NAME + "=?", new String[]{temporary, context.getPackageName()}) == 1;
    }

    interface Check { void run() throws InterruptedException; }

    Uri publish(File file, DownloadOption option, Check running) throws IOException, InterruptedException {
        String mime = DownloadFiles.mediaType(file, option);
        long size = file.length();
        if (size == 0 || record.exists()) throw failed();
        DownloadFiles.requireSpace(file.getParentFile(), size, 1);
        if ("video/mp4".equals(mime)) Mp4Date.stamp(file, System.currentTimeMillis());
        String name = file.getName();
        String temporary = pendingName(name);
        ContentValues values = new ContentValues();
        values.put(DISPLAY_NAME, temporary);
        values.put(MIME_TYPE, mime);
        values.put(RELATIVE_PATH, directory(folder));
        values.put(IS_PENDING, 1);
        running.run();
        write(name, size, -1);
        Uri row = resolver.insert(DOWNLOADS, values);
        if (row == null) throw failed();
        boolean committed = false;
        try {
            write(name, size, ContentUris.parseId(row));
            long written = 0;
            ParcelFileDescriptor target = resolver.openFileDescriptor(row, "w");
            if (target == null) throw failed();
            try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(target);
                 InputStream in = Files.newInputStream(file.toPath())) {
                byte[] buffer = new byte[131072];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    running.run();
                    out.write(buffer, 0, count);
                    written += count;
                }
                out.flush();
                long stored = target.getStatSize();
                if (written != size || stored >= 0 && stored != size) throw new EOFException();
            }
            running.run();
            values.clear();
            values.put(DISPLAY_NAME, name);
            values.put(IS_PENDING, 0);
            if (resolver.update(row, values, IS_PENDING + "=1", null) != 1) throw failed();
            committed = true;
            return row;
        } finally {
            // A failed provider call may have actually committed. The conditional delete
            // preserves any visible item and leaves its receipt for the next attempt.
            if (!committed && removePending(row, temporary)) Files.deleteIfExists(record.toPath());
        }
    }
}
