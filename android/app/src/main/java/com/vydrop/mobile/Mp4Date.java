package com.vydrop.mobile;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;

/** Android indexes the movie header as the video's date, even in a freshly saved file. */
final class Mp4Date {
    private static final long SECONDS_1904_TO_1970 = 2_082_844_800L;

    private Mp4Date() {}

    // Only touch the two fixed-size timestamps in the private, completed staging file.
    static void stamp(File file, long nowMillis) throws IOException {
        if (file.length() < 8) return;
        try (RandomAccessFile mp4 = new RandomAccessFile(file, "rw")) {
            long movieEnd = find(mp4, 0x6d6f6f76, mp4.length()); // moov
            if (movieEnd < 0) return;
            long headerEnd = find(mp4, 0x6d766864, movieEnd); // mvhd
            long remaining = headerEnd - mp4.getFilePointer();
            if (remaining < 100) return;
            int versionAndFlags = mp4.readInt();
            long seconds = nowMillis / 1000L + SECONDS_1904_TO_1970;
            if (versionAndFlags == 0 && seconds >= 0 && seconds <= 0xffff_ffffL) {
                mp4.write(ByteBuffer.allocate(8).putInt((int) seconds).putInt((int) seconds).array());
            } else if (versionAndFlags == 0x01000000 && remaining >= 112) {
                mp4.write(ByteBuffer.allocate(16).putLong(seconds).putLong(seconds).array());
            }
        }
    }

    // Skip complete boxes, including large media payloads. Never search inside media bytes.
    private static long find(RandomAccessFile mp4, int type, long end) throws IOException {
        for (int count = 0; count < 4096; count++) {
            long start = mp4.getFilePointer();
            if (end - start < 8) break;
            long size = Integer.toUnsignedLong(mp4.readInt());
            int code = mp4.readInt();
            if (size == 1) {
                if (end - start < 16) break;
                size = mp4.readLong();
            } else if (size == 0) {
                size = end - start;
            }
            if (size < mp4.getFilePointer() - start || size > end - start) break;
            if (code == type) return start + size;
            mp4.seek(start + size);
        }
        return -1;
    }

}
