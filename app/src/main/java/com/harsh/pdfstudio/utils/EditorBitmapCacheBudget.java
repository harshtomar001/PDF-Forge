package com.harsh.pdfstudio.utils;

import android.graphics.Bitmap;
import android.util.LruCache;

/**
 * Defines and partitions an explicit aggregate memory budget across the PDF editor's
 * bitmap caches so combined configured capacity cannot exceed ~16.7% of JVM heap
 * (clamped between 4 MB and 96 MB), instead of 4 independent maxMemory/8 caches (50%).
 */
public final class EditorBitmapCacheBudget {

    public static final int MIN_AGGREGATE_BUDGET_KB = 4 * 1024;
    public static final int MAX_AGGREGATE_BUDGET_KB = 96 * 1024;

    public static final class Partition {
        public final int aggregateBudgetKb;
        public final int editorOriginalKb;
        public final int editorModifiedKb;
        public final int adapterThumbnailKb;
        public final int adapterModifiedLegacyKb;

        public Partition(
                int aggregateBudgetKb,
                int editorOriginalKb,
                int editorModifiedKb,
                int adapterThumbnailKb,
                int adapterModifiedLegacyKb
        ) {
            this.aggregateBudgetKb = aggregateBudgetKb;
            this.editorOriginalKb = editorOriginalKb;
            this.editorModifiedKb = editorModifiedKb;
            this.adapterThumbnailKb = adapterThumbnailKb;
            this.adapterModifiedLegacyKb = adapterModifiedLegacyKb;
        }

        public int totalConfiguredKb() {
            return editorOriginalKb + editorModifiedKb + adapterThumbnailKb + adapterModifiedLegacyKb;
        }
    }

    private EditorBitmapCacheBudget() {
    }

    public static Partition computePartition() {
        return computePartition(Runtime.getRuntime().maxMemory());
    }

    public static Partition computePartition(long maxMemoryBytes) {
        long maxMemoryKb = Math.max(1024L, maxMemoryBytes / 1024L);
        int rawAggregateKb = (int) Math.min(Integer.MAX_VALUE, maxMemoryKb / 6L);
        int aggregateKb = Math.max(
                MIN_AGGREGATE_BUDGET_KB,
                Math.min(MAX_AGGREGATE_BUDGET_KB, rawAggregateKb)
        );

        int editorOriginalKb = Math.max(1, (aggregateKb * 40) / 100);
        int editorModifiedKb = Math.max(1, (aggregateKb * 40) / 100);
        int adapterThumbnailKb = Math.max(1, (aggregateKb * 15) / 100);
        int adapterModifiedLegacyKb = Math.max(
                1,
                aggregateKb - editorOriginalKb - editorModifiedKb - adapterThumbnailKb
        );

        return new Partition(
                aggregateKb,
                editorOriginalKb,
                editorModifiedKb,
                adapterThumbnailKb,
                adapterModifiedLegacyKb
        );
    }

    public static int bitmapSizeKb(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return 0;
        }
        return Math.max(1, (bitmap.getAllocationByteCount() + 1023) / 1024);
    }

    public static <K> LruCache<K, Bitmap> createCache(int maxSizeKb) {
        return new LruCache<K, Bitmap>(Math.max(1, maxSizeKb)) {
            @Override
            protected int sizeOf(K key, Bitmap bitmap) {
                return bitmapSizeKb(bitmap);
            }
        };
    }
}
