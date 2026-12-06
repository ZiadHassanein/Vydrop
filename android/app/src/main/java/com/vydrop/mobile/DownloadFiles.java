package com.vydrop.mobile;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.util.UUID;

final class DownloadFiles {
    private DownloadFiles() {}

    static File directory(Context context, UUID id) {
        return new File(new File(context.getNoBackupFilesDir(), "transfers"), id.toString());
    }

    static File prepare(Context context, UUID id) throws IOException {
        File folder = directory(context, id);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not prepare download storage.");
        return folder;
    }

    static void discard(File folder) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) file.delete();
        folder.delete();
    }
}
