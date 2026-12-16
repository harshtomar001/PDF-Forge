package com.harsh.pdfstudio.utils;

import android.graphics.Bitmap;
import android.util.LruCache;

import com.harsh.pdfstudio.model.RecentFileItem;

/**
 * Shared thread-safe in-memory thumbnail cache for Home and History screens.
 * Does not hold Context, Activity, or Fragment references.
 */
public final class HistoryThumbnailCache {

    public static final int THUMBNAIL_MAX_DIM_PX = 300;
    private static final int CACHE_SIZE_KB = Math.max(
            1024,
            (int) (Runtime.getRuntime().maxMemory() / 1024L / 16L)
    );

    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(CACHE_SIZE_KB) {
                @Override
                protected int sizeOf(String key, Bitmap bitmap) {
                    if (bitmap == null || bitmap.isRecycled()) {
                        return 0;
                    }
                    return Math.max(1, bitmap.getByteCount() / 1024);
                }
            };

    private HistoryThumbnailCache() {
    }

    public static String buildCacheKey(RecentFileItem item) {
        if (item == null) {
            return "";
        }
        String uri = item.getPdfUri() != null ? item.getPdfUri() : "";
        String size = item.getPdfSize() != null ? item.getPdfSize() : "";
        String date = item.getPdfDate() != null ? item.getPdfDate() : "";
        return uri + "|" + size + "|" + date + "|" + item.getPdfPages();
    }

    public static Bitmap get(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        Bitmap bitmap = CACHE.get(key);
        if (bitmap != null && bitmap.isRecycled()) {
            CACHE.remove(key);
            return null;
        }
        return bitmap;
    }

    public static void put(String key, Bitmap bitmap) {
        if (key == null || key.isEmpty() || bitmap == null || bitmap.isRecycled()) {
            return;
        }
        CACHE.put(key, bitmap);
    }

    public static void invalidate(String key) {
        if (key != null && !key.isEmpty()) {
            CACHE.remove(key);
        }
    }

    public static void clear() {
        CACHE.evictAll();
    }

    public static int getCacheSizeKb() {
        return CACHE_SIZE_KB;
    }

    public static int getCacheCurrentKb() {
        return CACHE.size();
    }
}
