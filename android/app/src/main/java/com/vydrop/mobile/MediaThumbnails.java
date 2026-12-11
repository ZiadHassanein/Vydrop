package com.vydrop.mobile;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.util.LruCache;
import android.util.Size;
import android.view.View;
import android.widget.ImageView;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Load small previews from Android's local media index only while the row is visible. */
final class MediaThumbnails {
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final LruCache<Uri, Bitmap> cache = new LruCache<>(6 * 1024 * 1024) {
        @Override protected int sizeOf(Uri key, Bitmap value) { return value.getAllocationByteCount(); }
    };

    void bind(ImageView target, Uri uri) {
        target.setClipToOutline(true);
        target.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            private CancellationSignal request;

            @Override public void onViewAttachedToWindow(View view) {
                Bitmap cached = cache.get(uri);
                if (cached != null) { show(cached); return; }
                if (executor.isShutdown()) return;
                ContentResolver resolver = view.getContext().getContentResolver();
                CancellationSignal signal = request = new CancellationSignal();
                executor.execute(() -> {
                    if (signal.isCanceled()) return;
                    try {
                        Bitmap result = resolver.loadThumbnail(uri, new Size(192, 144), signal);
                        if (result == null || signal.isCanceled()) return;
                        cache.put(uri, result);
                        view.post(() -> { if (!signal.isCanceled()) show(result); });
                    } catch (IOException | SecurityException | IllegalArgumentException | OperationCanceledException ignored) {
                        // Keep the type icon when a provider can't supply artwork.
                    }
                });
            }

            private void show(Bitmap bitmap) {
                target.setScaleType(ImageView.ScaleType.CENTER_CROP);
                target.setPadding(0, 0, 0, 0);
                target.setImageBitmap(bitmap);
            }

            @Override public void onViewDetachedFromWindow(View view) {
                if (request != null) request.cancel();
            }
        });
    }

    void close() {
        executor.shutdownNow();
        cache.evictAll();
    }
}
