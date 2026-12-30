package com.harsh.pdfstudio.viewer;

import android.graphics.Bitmap;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded LRU cache for rendered PDF page bitmaps, keyed by page index, width bucket, and rotation.
 */
public final class PdfPageBitmapCache {

    private final LruCache<String, Bitmap> cache;
    private final AtomicInteger hitCount = new AtomicInteger(0);
    private final AtomicInteger missCount = new AtomicInteger(0);

    public PdfPageBitmapCache() {
        long maxBytes = Math.min(64L * 1024L * 1024L, Runtime.getRuntime().maxMemory() / 6L);
        int maxKb = (int) Math.max(4096L, maxBytes / 1024L);
        this.cache = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(@NonNull String key, @NonNull Bitmap value) {
                return Math.max(1, value.getAllocationByteCount() / 1024);
            }
        };
    }

    @NonNull
    public static String buildKey(int pageIndex, int widthBucketPx, int rotationDegrees) {
        return pageIndex + "_" + widthBucketPx + "_" + rotationDegrees;
    }

    @Nullable
    public Bitmap get(@NonNull String key) {
        Bitmap bmp = cache.get(key);
        if (bmp != null && bmp.isRecycled()) {
            cache.remove(key);
            missCount.incrementAndGet();
            return null;
        }
        if (bmp != null) {
            hitCount.incrementAndGet();
        } else {
            missCount.incrementAndGet();
        }
        return bmp;
    }

    public int getHitCount() {
        return hitCount.get();
    }

    public int getMissCount() {
        return missCount.get();
    }

    public void put(@NonNull String key, @NonNull Bitmap bitmap) {
        if (!bitmap.isRecycled()) {
            cache.put(key, bitmap);
        }
    }

    public void clear() {
        cache.evictAll();
    }
}
