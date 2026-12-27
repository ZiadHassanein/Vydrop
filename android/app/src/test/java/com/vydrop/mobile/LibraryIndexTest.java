package com.vydrop.mobile;

import android.database.MatrixCursor;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class LibraryIndexTest {
    @Test public void photosAreSearchableWithoutAppearingAsVideos() {
        try (MatrixCursor cursor = new MatrixCursor(new String[]{"id", "name", "mime", "size", "date"})) {
            cursor.addRow(new Object[]{1L, "Instagram [demo].jpg", "image/jpeg", 100L, 1L});
            var rows = LibraryIndex.snapshot(cursor);
            assertEquals(1, LibraryIndex.filter(rows, "instagram", 0).size());
            assertTrue(LibraryIndex.filter(rows, "", 3).get(0).photo());
            assertTrue(LibraryIndex.filter(rows, "", 1).isEmpty());
            assertTrue(LibraryIndex.filter(rows, "", 2).isEmpty());
        }
    }

    @Test public void searchUsesSnapshotAfterCursorCloseAndKeepsSourceOrder() {
        List<LibraryIndex.Entry> rows;
        try (MatrixCursor data = new MatrixCursor(new String[]{"id", "name", "mime", "size", "date"})) {
            for (int i = 1000; i > 0; i--) {
                boolean audio = i % 2 == 0;
                data.addRow(new Object[]{i, audio ? "أغنية " + i + ".MP3" : "Clip " + i + ".mp4",
                        audio ? "audio/mpeg" : "video/mp4", 12345L, 98765L});
            }
            rows = LibraryIndex.snapshot(data);
        }
        assertSame(rows, LibraryIndex.filter(rows, "", 0));
        List<LibraryIndex.Entry> audio = LibraryIndex.filter(rows, "أغنية", 2);
        assertEquals(500, audio.size());
        assertSame(rows.get(0), audio.get(0));
        assertEquals(1000, audio.get(0).id());
        assertEquals("أغنية 1000.MP3", audio.get(0).name());
        assertEquals(98765L, audio.get(0).added());
        assertEquals(500, LibraryIndex.filter(rows, ".mp3", 0).size());
        assertEquals(999, LibraryIndex.filter(rows, "clip", 1).get(0).id());
        assertTrue(LibraryIndex.filter(rows, "clip", 2).isEmpty());
        assertTrue(LibraryIndex.snapshot(null).isEmpty());
    }

    @Test public void cancelledSearchStopsWithoutReturningPartialResults() {
        var entry = new LibraryIndex.Entry(42, "Clip.mp4", "clip.mp4", false, false, 10, 20);
        try {
            Thread.currentThread().interrupt();
            assertTrue(LibraryIndex.filter(List.of(entry), "clip", 0).isEmpty());
        } finally { Thread.interrupted(); }
        assertSame(entry, LibraryIndex.filter(List.of(entry), "clip", 0).get(0));
    }
}
