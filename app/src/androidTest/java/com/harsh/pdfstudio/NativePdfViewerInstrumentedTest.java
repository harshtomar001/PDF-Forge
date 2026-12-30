package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.viewer.NativePdfViewerView;
import com.harsh.pdfstudio.viewer.PdfPageAdapter;
import com.harsh.pdfstudio.viewer.PdfPageBitmapCache;
import com.harsh.pdfstudio.viewer.PdfRenderSession;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission;
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class NativePdfViewerInstrumentedTest {

    private static final String TAG = "NativePdfViewerTest";

    private Context context;
    private File singlePagePdf;
    private File multiPagePdf;
    private File corruptPdf;
    private File encryptedPdf;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        singlePagePdf = createPdfFile("viewer_single.pdf", 1);
        multiPagePdf = createPdfFile("viewer_multi_12p.pdf", 12);
        corruptPdf = new File(context.getCacheDir(), "viewer_corrupt.pdf");
        try (FileOutputStream fos = new FileOutputStream(corruptPdf)) {
            fos.write("NOT A VALID PDF FILE".getBytes(StandardCharsets.UTF_8));
        }

        PDFBoxResourceLoader.init(context);
        encryptedPdf = new File(context.getCacheDir(), "viewer_encrypted.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            AccessPermission ap = new AccessPermission();
            StandardProtectionPolicy spp = new StandardProtectionPolicy("secret123", "secret123", ap);
            spp.setEncryptionKeyLength(128);
            doc.protect(spp);
            doc.save(encryptedPdf);
        }
    }

    @After
    public void tearDown() {
        deleteQuietly(singlePagePdf);
        deleteQuietly(multiPagePdf);
        deleteQuietly(corruptPdf);
        deleteQuietly(encryptedPdf);
    }

    private File createPdfFile(String name, int pages) throws Exception {
        File file = new File(context.getCacheDir(), name);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(24f);
        for (int i = 0; i < pages; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(400, 600, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(Color.WHITE);
            c.drawText("Page " + (i + 1), 40f, 80f, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return file;
    }

    private static void deleteQuietly(File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    @Test
    public void renderSession_rendersPagesAndHandlesRotationAndRepeatedOpenClose() throws Exception {
        long startNs = System.nanoTime();
        for (int cycle = 0; cycle < 5; cycle++) {
            try (PdfRenderSession session = PdfRenderSession.open(context, Uri.fromFile(multiPagePdf), null)) {
                assertEquals(12, session.getPageCount());
                Bitmap bmp = session.renderPage(cycle % 12, 400, (cycle * 90) % 360);
                assertNotNull(bmp);
                bmp.recycle();
                session.close();
                assertTrue(session.isClosed());
                assertNull(session.renderPage(0, 400, 0));
            }
        }
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
        Log.i(TAG, "5 open/render/close cycles elapsedMs=" + elapsedMs);
    }

    @Test
    public void renderSession_passwordHandlingByApiLevel() throws Exception {
        try {
            PdfRenderSession s = PdfRenderSession.open(context, Uri.fromFile(encryptedPdf), null);
            s.close();
            fail("Expected SecurityException for encrypted PDF without password");
        } catch (SecurityException expected) {
            // Expected on all API levels
        }

        if (Build.VERSION.SDK_INT >= 35) {
            try {
                PdfRenderSession s = PdfRenderSession.open(context, Uri.fromFile(encryptedPdf), "wrong");
                s.close();
                fail("Expected SecurityException for wrong password on API 35+");
            } catch (SecurityException expected) {
                // Expected
            }
            try (PdfRenderSession ok = PdfRenderSession.open(context, Uri.fromFile(encryptedPdf), "secret123")) {
                assertEquals(1, ok.getPageCount());
                Bitmap bmp = ok.renderPage(0, 300, 0);
                assertNotNull(bmp);
                bmp.recycle();
            }
        }
    }

    @Test
    public void viewerActivity_singlePageZoomFitRotationAndLifecycle() {
        Intent intent = new Intent(context, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(singlePagePdf));
        intent.putExtra("mode", "view");

        long startNs = System.nanoTime();
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            waitForPageCount(scenario, 1, 10_000L);
            long openSmallMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
            Log.i(TAG, "singlePage openMs=" + openSmallMs);

            long sourceLenBefore = singlePagePdf.length();
            scenario.onActivity(activity -> {
                NativePdfViewerView view = activity.findViewById(R.id.pdfView);
                assertNotNull(view);
                assertEquals(1, view.getPageCount());
                view.zoomWithAnimation(2.0f);
                view.setFitMode(PdfPageAdapter.FitMode.PAGE);
                view.setFitMode(PdfPageAdapter.FitMode.WIDTH);
                view.rotateClockwise90();
                assertEquals(90, view.getRotationDegrees());
                view.resetZoomWithAnimation();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertEquals("Viewer rotation must not modify source PDF", sourceLenBefore, singlePagePdf.length());

            scenario.moveToState(Lifecycle.State.CREATED);
            scenario.moveToState(Lifecycle.State.RESUMED);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
    }

    @Test
    public void viewerActivity_multiPageFastScrollAndImmediateClose() {
        Intent intent = new Intent(context, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(multiPagePdf));
        intent.putExtra("mode", "view");

        long startNs = System.nanoTime();
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            waitForPageCount(scenario, 12, 10_000L);
            long openMultiMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

            long jumpStartNs = System.nanoTime();
            scenario.onActivity(activity -> {
                NativePdfViewerView view = activity.findViewById(R.id.pdfView);
                assertNotNull(view);
                view.jumpTo(11, false);
                view.jumpTo(0, false);
                view.jumpTo(6, true);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            long jumpMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - jumpStartNs);
            Log.i(TAG, "multiPage(12p) openMs=" + openMultiMs + " jumpMs=" + jumpMs);
        }

        // Launch and immediately close during active rendering
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.moveToState(Lifecycle.State.DESTROYED);
        }
    }

    @Test
    public void viewerActivity_handlesCorruptAndMissingUrisGracefully() {
        Intent corruptIntent = new Intent(context, PdfViewerActivity.class);
        corruptIntent.putExtra("pdf_uri", Uri.fromFile(corruptPdf));
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(corruptIntent)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            // Should finish or remain stable without crashing
        }

        Intent missingIntent = new Intent(context, PdfViewerActivity.class);
        missingIntent.putExtra("pdf_uri", Uri.fromFile(new File(context.getCacheDir(), "does_not_exist.pdf")));
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(missingIntent)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
    }

    @Test
    public void bitmapCache_storesRetrievesAndClears() {
        PdfPageBitmapCache cache = new PdfPageBitmapCache();
        Bitmap b = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        String key = PdfPageBitmapCache.buildKey(0, 512, 0);
        cache.put(key, b);
        assertNotNull(cache.get(key));
        cache.clear();
        assertNull(cache.get(key));
        b.recycle();
    }

    @Test
    public void viewerActivity_zoomOutAndZoomIn_scalesOnlyPdfPages_notViewerOrToolbar() throws Exception {
        Intent intent = new Intent(context, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(multiPagePdf));
        intent.putExtra("mode", "view");

        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            waitForPageCount(scenario, 12, 10000L);

            final int[] baseMetrics = new int[6]; // [toolbarW, toolbarH, rvW, rvH, pageW, pageH]
            scenario.onActivity(activity -> {
                android.view.View toolbar = activity.findViewById(R.id.topAppBarContainer);
                NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                androidx.recyclerview.widget.RecyclerView rv =
                        (androidx.recyclerview.widget.RecyclerView) pdfView.getChildAt(0);
                android.view.View pageContainer = rv.getChildAt(0);
                android.view.View pageImage = ((android.view.ViewGroup) pageContainer).getChildAt(0);

                baseMetrics[0] = toolbar.getWidth();
                baseMetrics[1] = toolbar.getHeight();
                baseMetrics[2] = rv.getWidth();
                baseMetrics[3] = rv.getHeight();
                baseMetrics[4] = pageImage.getWidth();
                baseMetrics[5] = pageImage.getHeight();
                assertTrue(baseMetrics[4] > 0 && baseMetrics[5] > 0);
            });

            // Zoom out -> only PDF page shrinks; toolbar & RecyclerView stay 1.0f scale and full size
            scenario.onActivity(activity -> activity.findViewById(R.id.btnZoomOut).performClick());
            Thread.sleep(300L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                android.view.View toolbar = activity.findViewById(R.id.topAppBarContainer);
                NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                androidx.recyclerview.widget.RecyclerView rv =
                        (androidx.recyclerview.widget.RecyclerView) pdfView.getChildAt(0);
                android.view.View pageContainer = rv.getChildAt(0);
                android.view.View pageImage = ((android.view.ViewGroup) pageContainer).getChildAt(0);

                assertEquals(0.5f, pdfView.getZoom(), 0.05f);
                assertEquals(1.0f, toolbar.getScaleX(), 0.001f);
                assertEquals(1.0f, toolbar.getScaleY(), 0.001f);
                assertEquals(baseMetrics[0], toolbar.getWidth());
                assertEquals(baseMetrics[1], toolbar.getHeight());
                assertEquals(1.0f, rv.getScaleX(), 0.001f);
                assertEquals(1.0f, rv.getScaleY(), 0.001f);
                assertEquals(baseMetrics[2], rv.getWidth());
                assertEquals(baseMetrics[3], rv.getHeight());
                assertTrue("Expected zoomed-out page width to shrink", pageImage.getWidth() < baseMetrics[4]);
                assertTrue("Expected zoomed-out page height to shrink", pageImage.getHeight() < baseMetrics[5]);
            });

            // Zoom in twice (0.5 -> 1.0 -> 1.5) -> only PDF page enlarges; RecyclerView stays unscaled
            scenario.onActivity(activity -> activity.findViewById(R.id.btnZoomIn).performClick());
            Thread.sleep(300L);
            scenario.onActivity(activity -> activity.findViewById(R.id.btnZoomIn).performClick());
            Thread.sleep(350L);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(activity -> {
                NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                androidx.recyclerview.widget.RecyclerView rv =
                        (androidx.recyclerview.widget.RecyclerView) pdfView.getChildAt(0);
                android.view.View pageContainer = rv.getChildAt(0);
                android.view.View pageImage = ((android.view.ViewGroup) pageContainer).getChildAt(0);

                assertTrue(pdfView.getZoom() > 1.2f);
                assertEquals(1.0f, rv.getScaleX(), 0.001f);
                assertEquals(1.0f, rv.getScaleY(), 0.001f);
                assertTrue("Expected zoomed-in page width to grow", pageImage.getWidth() > baseMetrics[4]);
                assertTrue("Expected zoomed-in page height to grow", pageImage.getHeight() > baseMetrics[5]);
                assertTrue("Multi-page PDF should remain vertically scrollable when zoomed", rv.canScrollVertically(1));
            });

            // Fit-Page, Fit-Width, and Rotation keep RecyclerView unscaled
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.btnFitPage).performClick();
                NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                pdfView.rotateClockwise90();
                androidx.recyclerview.widget.RecyclerView rv =
                        (androidx.recyclerview.widget.RecyclerView) pdfView.getChildAt(0);
                assertEquals(1.0f, rv.getScaleX(), 0.001f);
                assertEquals(1.0f, rv.getScaleY(), 0.001f);
            });
        }
    }

    @Test
    public void viewerActivity_long100PageScroll_doesNotBlockMainThreadAndUsesCache() throws Exception {
        File longPdf = createPdfFile("viewer_long_100p.pdf", 100);
        try {
            Intent intent = new Intent(context, PdfViewerActivity.class);
            intent.putExtra("pdf_uri", Uri.fromFile(longPdf));
            intent.putExtra("mode", "view");

            try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
                waitForPageCount(scenario, 100, 15000L);

                // Measure main-thread scroll responsiveness across rapid jumps/scrolls on a 100-page PDF
                final long[] maxMainThreadStepMs = new long[]{0L};
                for (int page = 0; page < 100; page += 10) {
                    final int target = page;
                    scenario.onActivity(activity -> {
                        long t0 = System.nanoTime();
                        NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                        pdfView.jumpTo(target, false);
                        androidx.recyclerview.widget.RecyclerView rv =
                                (androidx.recyclerview.widget.RecyclerView) pdfView.getChildAt(0);
                        rv.scrollBy(0, 300);
                        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
                        if (elapsedMs > maxMainThreadStepMs[0]) {
                            maxMainThreadStepMs[0] = elapsedMs;
                        }
                    });
                    Thread.sleep(60L);
                }

                // Scroll back through recently rendered pages and verify smooth responsiveness
                scenario.onActivity(activity -> {
                    long t0 = System.nanoTime();
                    NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                    pdfView.jumpTo(0, false);
                    long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
                    if (elapsedMs > maxMainThreadStepMs[0]) {
                        maxMainThreadStepMs[0] = elapsedMs;
                    }
                    assertEquals(100, pdfView.getPageCount());
                });

                Log.i(TAG, "100-page scroll benchmark maxMainThreadStepMs=" + maxMainThreadStepMs[0]);
                assertTrue(
                        "Main-thread scroll step should stay responsive (< 150ms), was " + maxMainThreadStepMs[0] + "ms",
                        maxMainThreadStepMs[0] < 150L
                );

                // Verify visible pages actually render BitmapDrawables (no ClassCastException blank pages)
                Thread.sleep(600L);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                    androidx.recyclerview.widget.RecyclerView rv =
                            (androidx.recyclerview.widget.RecyclerView) pdfView.getChildAt(0);
                    assertTrue(rv.getChildCount() > 0);
                    for (int i = 0; i < rv.getChildCount(); i++) {
                        android.view.View pageContainer = rv.getChildAt(i);
                        android.widget.ImageView iv = (android.widget.ImageView) ((android.view.ViewGroup) pageContainer).getChildAt(0);
                        assertNotNull("Visible PDF page must render a drawable (not stay blank)", iv.getDrawable());
                    }
                });
            }
        } finally {
            deleteQuietly(longPdf);
        }
    }

    private void waitForPageCount(
            ActivityScenario<PdfViewerActivity> scenario,
            int expectedCount,
            long timeoutMs
    ) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        final int[] count = new int[]{0};
        while (System.currentTimeMillis() < deadline && count[0] < expectedCount) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                NativePdfViewerView view = activity.findViewById(R.id.pdfView);
                if (view != null) {
                    count[0] = view.getPageCount();
                }
            });
            if (count[0] >= expectedCount) break;
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
                break;
            }
        }
        assertEquals(expectedCount, count[0]);
    }
}
