package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.LruCache;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.adapter.EditPDF_adap;
import com.harsh.pdfstudio.utils.EditorBitmapCacheBudget;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class EditorBitmapCacheBudgetInstrumentedTest {

    @Test
    public void bitmapSizeKb_usesAllocationBytesAndHandlesNullOrRecycled() {
        assertEquals(0, EditorBitmapCacheBudget.bitmapSizeKb(null));

        Bitmap small = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        assertTrue(EditorBitmapCacheBudget.bitmapSizeKb(small) >= 1);

        Bitmap large = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        int expectedKb = Math.max(1, large.getAllocationByteCount() / 1024);
        assertEquals(expectedKb, EditorBitmapCacheBudget.bitmapSizeKb(large));

        large.recycle();
        assertEquals(0, EditorBitmapCacheBudget.bitmapSizeKb(large));
        small.recycle();
    }

    @Test
    public void lruEviction_evictsOldestWithoutRecyclingActiveConsumerBitmap() {
        Bitmap b1 = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888); // 256 KB
        b1.eraseColor(Color.RED);
        Bitmap b2 = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888); // 256 KB
        Bitmap b3 = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888); // 256 KB

        LruCache<Long, Bitmap> cache = EditorBitmapCacheBudget.createCache(520);
        try {
            cache.put(1L, b1);
            cache.put(2L, b2);
            assertSame(b1, cache.get(1L)); // touch 1 -> 2 becomes LRU
            cache.put(3L, b3); // evicts 2

            assertNull(cache.get(2L));
            assertSame(b1, cache.get(1L));
            assertSame(b3, cache.get(3L));
            assertFalse("Evicted bitmap must remain unrecycled for active views", b2.isRecycled());
            assertEquals(Color.RED, b1.getPixel(1, 1));
            assertTrue(cache.evictionCount() >= 1);
            assertTrue(cache.hitCount() >= 1);
        } finally {
            cache.evictAll();
            b1.recycle();
            b2.recycle();
            b3.recycle();
        }
    }

    @Test
    public void cacheInvalidationAndDistinctKeys_isolateEntries() {
        LruCache<Long, Bitmap> cache = EditorBitmapCacheBudget.createCache(1024);
        Bitmap page1 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Bitmap page2 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        try {
            cache.put(10L, page1);
            cache.put(20L, page2);

            assertSame(page1, cache.get(10L));
            assertSame(page2, cache.get(20L));

            cache.remove(10L);
            assertNull(cache.get(10L));
            assertSame(page2, cache.get(20L));
        } finally {
            cache.evictAll();
            page1.recycle();
            page2.recycle();
        }
    }

    @Test
    public void concurrentCacheAccess_isThreadSafe() throws Exception {
        LruCache<Long, Bitmap> cache = EditorBitmapCacheBudget.createCache(2048);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch latch = new CountDownLatch(4);
        AtomicReference<Throwable> err = new AtomicReference<>();

        try {
            for (int t = 0; t < 4; t++) {
                final int threadId = t;
                pool.submit(() -> {
                    try {
                        for (int i = 0; i < 20; i++) {
                            long key = (threadId * 100L) + i;
                            Bitmap bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
                            cache.put(key, bmp);
                            cache.get(key);
                        }
                    } catch (Throwable ex) {
                        err.compareAndSet(null, ex);
                    } finally {
                        latch.countDown();
                    }
                });
            }
            assertTrue(latch.await(10, TimeUnit.SECONDS));
            if (err.get() != null) {
                throw new AssertionError("Concurrent LruCache access failed", err.get());
            }
        } finally {
            pool.shutdownNow();
            cache.evictAll();
        }
    }

    @Test
    public void editPdfAdapter_shutdownCleansUpSafely() {
        EditPDF_adap adapter = new EditPDF_adap(null);
        assertNotNull(adapter);
        adapter.shutdown();
        adapter.shutdown(); // idempotent
    }
}
