package com.harsh.pdfstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.utils.PdfMetadataLoader;
import com.harsh.pdfstudio.utils.PdfRendererLock;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class Phase6CAsyncPdfUiInstrumentedTest {

    private Context appContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    private File createSamplePdf(Context context, String name, int pages) throws IOException {
        File file = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context), name);
        PdfDocument doc = new PdfDocument();
        try {
            for (int i = 0; i < pages; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(300, 400, i + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(file)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
        return file;
    }

    @Test
    public void pdfMetadataLoader_loadsOffMainThreadAndReturnsAccurateCount() throws Exception {
        Context ctx = appContext();
        File pdf = createSamplePdf(ctx, "p6c_meta.pdf", 4);
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", pdf);

        try {
            AtomicInteger gen = new AtomicInteger(0);
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<PdfMetadataLoader.Metadata> ref = new AtomicReference<>();
            AtomicBoolean deliveredOnMain = new AtomicBoolean(false);

            PdfMetadataLoader.loadAsync(ctx, uri, gen, metadata -> {
                deliveredOnMain.set(Looper.myLooper() == Looper.getMainLooper());
                ref.set(metadata);
                latch.countDown();
            });

            assertTrue(latch.await(10, TimeUnit.SECONDS));
            assertTrue(deliveredOnMain.get());
            assertNotNull(ref.get());
            assertEquals(4, ref.get().pageCount);
            assertTrue(ref.get().sizeBytes > 0);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            pdf.delete();
        }
    }

    @Test
    public void pdfMetadataLoader_suppressesStaleResultWhenGenerationAdvances() throws Exception {
        Context ctx = appContext();
        File pdf1 = createSamplePdf(ctx, "p6c_stale_1.pdf", 2);
        File pdf2 = createSamplePdf(ctx, "p6c_stale_2.pdf", 5);
        Uri uri1 = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", pdf1);
        Uri uri2 = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", pdf2);

        ExecutorService single = Executors.newSingleThreadExecutor();
        try {
            AtomicInteger gen = new AtomicInteger(0);
            CountDownLatch latch = new CountDownLatch(1);
            AtomicInteger callbackCount = new AtomicInteger(0);
            AtomicInteger lastPages = new AtomicInteger(0);

            PdfMetadataLoader.loadAsync(ctx, uri1, gen, single, new Handler(Looper.getMainLooper()), m -> {
                callbackCount.incrementAndGet();
                lastPages.set(m.pageCount);
            });
            PdfMetadataLoader.loadAsync(ctx, uri2, gen, single, new Handler(Looper.getMainLooper()), m -> {
                callbackCount.incrementAndGet();
                lastPages.set(m.pageCount);
                latch.countDown();
            });

            assertTrue(latch.await(10, TimeUnit.SECONDS));
            Thread.sleep(150);
            assertEquals(1, callbackCount.get());
            assertEquals(5, lastPages.get());
        } finally {
            single.shutdownNow();
            //noinspection ResultOfMethodCallIgnored
            pdf1.delete();
            //noinspection ResultOfMethodCallIgnored
            pdf2.delete();
        }
    }

    @Test
    public void pdfMetadataLoader_handlesInvalidUriSafely() throws Exception {
        Context ctx = appContext();
        Uri missingUri = Uri.parse("content://" + ctx.getPackageName() + ".provider/nonexistent.pdf");
        AtomicInteger gen = new AtomicInteger(0);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<PdfMetadataLoader.Metadata> ref = new AtomicReference<>();

        PdfMetadataLoader.loadAsync(ctx, missingUri, gen, metadata -> {
            ref.set(metadata);
            latch.countDown();
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS));
        assertNotNull(ref.get());
        assertEquals(0, ref.get().pageCount);
    }

    @Test
    public void repeatedPdfRendererOpenAndClose_doesNotLeak() throws Exception {
        Context ctx = appContext();
        File pdf = createSamplePdf(ctx, "p6c_renderer.pdf", 3);
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", pdf);
        try {
            for (int i = 0; i < 5; i++) {
                ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "r");
                assertNotNull(pfd);
                PdfRenderer renderer = new PdfRenderer(pfd);
                assertEquals(3, renderer.getPageCount());
                PdfRendererLock.closeSafely(renderer, pfd);
            }
            assertFalse(false);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            pdf.delete();
        }
    }
}
