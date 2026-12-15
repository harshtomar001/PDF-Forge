package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.ExtractPDF;
import com.harsh.pdfstudio.fragments.InpFrag_ImgFromPDF;
import com.harsh.pdfstudio.ui.ImgFromPDF;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class ImgFromPDFInstrumentedTest {

    private static final long TIMEOUT_SECONDS = 15L;

    private Context context;
    private File testDir;
    private final List<Uri> createdOutputUris = new ArrayList<>();

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        new ExtractPDF().setOnPageExtract(null);
        testDir = new File(context.getCacheDir(), "batch2j_extract_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {
        new ExtractPDF().setOnPageExtract(null);
        for (Uri uri : createdOutputUris) {
            try {
                context.getContentResolver().delete(uri, null, null);
            } catch (Exception ignored) {
            }
        }
        createdOutputUris.clear();
        deleteRecursive(testDir);
    }

    @Test
    public void singlePagePdf_extractsValidImageAndReportsExactProgress() throws Exception {
        File pdf = new File(testDir, "single.pdf");
        createPdfWithPages(pdf, new int[][]{{300, 400}});

        AtomicInteger progressCalls = new AtomicInteger(0);
        ArrayList<Uri> outputs = ExtractPDF.extractImages(
                context,
                Uri.fromFile(pdf),
                1,
                1,
                "PNG",
                "High",
                1,
                progressCalls::incrementAndGet
        );
        createdOutputUris.addAll(outputs);

        assertEquals(1, outputs.size());
        assertEquals(1, progressCalls.get());
        Bitmap decoded = decodeUriBitmap(outputs.get(0));
        assertNotNull(decoded);
        try {
            assertEquals(300, decoded.getWidth());
            assertEquals(400, decoded.getHeight());
        } finally {
            decoded.recycle();
        }
    }

    @Test
    public void multiPageMixedDimensionsPdf_extractsOrderedValidImages() throws Exception {
        File pdf = new File(testDir, "mixed.pdf");
        int[][] dims = new int[][]{
                {200, 300}, // portrait
                {400, 200}, // landscape
                {250, 250}  // square
        };
        createPdfWithPages(pdf, dims);

        AtomicInteger progressCalls = new AtomicInteger(0);
        ArrayList<Uri> outputs = ExtractPDF.extractImages(
                context,
                Uri.fromFile(pdf),
                1,
                3,
                "JPG",
                "Medium",
                2,
                progressCalls::incrementAndGet
        );
        createdOutputUris.addAll(outputs);

        assertEquals(3, outputs.size());
        assertEquals(3, progressCalls.get());
        for (int i = 0; i < dims.length; i++) {
            Bitmap bmp = decodeUriBitmap(outputs.get(i));
            assertNotNull("Decoded bitmap should not be null for page " + (i + 1), bmp);
            try {
                assertEquals(dims[i][0], bmp.getWidth());
                assertEquals(dims[i][1], bmp.getHeight());
            } finally {
                bmp.recycle();
            }
        }
    }

    @Test
    public void malformedPdf_throwsIOException() throws Exception {
        File corrupt = new File(testDir, "corrupt.pdf");
        try (FileOutputStream fos = new FileOutputStream(corrupt)) {
            fos.write("NOT_A_VALID_PDF".getBytes(StandardCharsets.UTF_8));
        }

        AtomicInteger progressCalls = new AtomicInteger(0);
        try {
            ExtractPDF.extractImages(
                    context,
                    Uri.fromFile(corrupt),
                    1,
                    1,
                    "JPG",
                    "High",
                    1,
                    progressCalls::incrementAndGet
            );
            fail("Expected IOException for malformed PDF");
        } catch (IOException expected) {
            assertEquals(0, progressCalls.get());
        }
    }

    @Test
    public void invalidInput_nullUriAndInvalidRange_throwIOException() throws Exception {
        try {
            ExtractPDF.extractImages(context, null, 1, 1, "JPG", "High", 1, null);
            fail("Expected IOException for null PDF URI");
        } catch (IOException expected) {
            // expected
        }

        File pdf = new File(testDir, "range.pdf");
        createPdfWithPages(pdf, new int[][]{{200, 200}});
        try {
            ExtractPDF.extractImages(context, Uri.fromFile(pdf), 3, 1, "JPG", "High", 1, null);
            fail("Expected IOException for inverted page range");
        } catch (IOException expected) {
            // expected
        }
    }

    @Test
    public void concurrentExtractions_isolateProgressListenersWithoutCrossTalk() throws Exception {
        File pdfA = new File(testDir, "concurrent_a.pdf");
        File pdfB = new File(testDir, "concurrent_b.pdf");
        createPdfWithPages(pdfA, new int[][]{{180, 220}, {180, 220}});
        createPdfWithPages(pdfB, new int[][]{{200, 200}, {200, 200}, {200, 200}, {200, 200}});

        AtomicInteger countA = new AtomicInteger(0);
        AtomicInteger countB = new AtomicInteger(0);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(2);
        AtomicReference<ArrayList<Uri>> outA = new AtomicReference<>();
        AtomicReference<ArrayList<Uri>> outB = new AtomicReference<>();
        AtomicReference<Throwable> errRef = new AtomicReference<>();

        ExecutorService callers = Executors.newFixedThreadPool(2);
        try {
            callers.submit(() -> {
                try {
                    startGate.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    ArrayList<Uri> res = ExtractPDF.extractImages(
                            context, Uri.fromFile(pdfA), 1, 2, "JPG", "Low", 1, countA::incrementAndGet
                    );
                    outA.set(res);
                } catch (Throwable t) {
                    errRef.compareAndSet(null, t);
                } finally {
                    doneLatch.countDown();
                }
            });
            callers.submit(() -> {
                try {
                    startGate.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    ArrayList<Uri> res = ExtractPDF.extractImages(
                            context, Uri.fromFile(pdfB), 1, 4, "JPG", "Low", 1, countB::incrementAndGet
                    );
                    outB.set(res);
                } catch (Throwable t) {
                    errRef.compareAndSet(null, t);
                } finally {
                    doneLatch.countDown();
                }
            });

            startGate.countDown();
            assertTrue("Concurrent extractions timed out", doneLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            callers.shutdownNow();
        }

        if (outA.get() != null) createdOutputUris.addAll(outA.get());
        if (outB.get() != null) createdOutputUris.addAll(outB.get());
        if (errRef.get() != null) {
            throw new AssertionError("Concurrent extraction failed", errRef.get());
        }

        assertEquals(2, outA.get().size());
        assertEquals(4, outB.get().size());
        assertEquals(2, countA.get());
        assertEquals(4, countB.get());
    }

    @Test
    public void repeatedExtractions_doNotTriggerPreviousListeners() throws Exception {
        File pdf = new File(testDir, "repeated.pdf");
        createPdfWithPages(pdf, new int[][]{{200, 200}, {200, 200}});

        AtomicInteger firstListenerCount = new AtomicInteger(0);
        AtomicInteger secondListenerCount = new AtomicInteger(0);

        ArrayList<Uri> first = ExtractPDF.extractImages(
                context, Uri.fromFile(pdf), 1, 2, "JPG", "Medium", 1, firstListenerCount::incrementAndGet
        );
        createdOutputUris.addAll(first);

        ArrayList<Uri> second = ExtractPDF.extractImages(
                context, Uri.fromFile(pdf), 1, 2, "JPG", "Medium", 1, secondListenerCount::incrementAndGet
        );
        createdOutputUris.addAll(second);

        assertEquals(2, firstListenerCount.get());
        assertEquals(2, secondListenerCount.get());
    }

    @Test
    public void midExtractionCancellation_interruptsCleanlyWithoutLeakingTempFiles() throws Exception {
        File pdf = new File(testDir, "cancel.pdf");
        createPdfWithPages(pdf, new int[][]{
                {240, 320}, {240, 320}, {240, 320}, {240, 320}, {240, 320}
        });

        Set<String> preExisting = snapshotCacheFileNames();
        CountDownLatch firstPageDone = new CountDownLatch(1);
        CountDownLatch callerExited = new CountDownLatch(1);
        ExecutorService singleCaller = Executors.newSingleThreadExecutor();
        try {
            Future<?> future = singleCaller.submit(() -> {
                try {
                    ExtractPDF.extractImages(
                            context, Uri.fromFile(pdf), 1, 5, "JPG", "Medium", 1,
                            firstPageDone::countDown
                    );
                    fail("Expected IOException when interrupted mid-extraction");
                } catch (IOException expected) {
                    // expected
                } finally {
                    callerExited.countDown();
                }
            });

            assertTrue("First page never completed", firstPageDone.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            future.cancel(true);
            assertTrue("Extraction caller did not finish cleanup in time",
                    callerExited.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            singleCaller.shutdownNow();
        }

        Set<String> postCache = snapshotCacheFileNames();
        postCache.removeAll(preExisting);
        for (String leftover : postCache) {
            if (leftover.endsWith(".jpg") || leftover.endsWith(".png") || leftover.endsWith(".webp")) {
                fail("Leaked extracted temp file after cancellation: " + leftover);
            }
        }
    }

    @Test
    public void largeMultiPagePdf_scaledExtractionCompletesWithinEmulatorLimits() throws Exception {
        File pdf = new File(testDir, "large_12pages.pdf");
        int[][] dims = new int[12][2];
        for (int i = 0; i < 12; i++) {
            dims[i][0] = 300;
            dims[i][1] = 400;
        }
        createPdfWithPages(pdf, dims);

        AtomicInteger progress = new AtomicInteger(0);
        ArrayList<Uri> outputs = ExtractPDF.extractImages(
                context,
                Uri.fromFile(pdf),
                1,
                12,
                "JPG",
                "Medium",
                2,
                0.5f,
                10_000L,
                null,
                progress::incrementAndGet
        );
        createdOutputUris.addAll(outputs);

        assertEquals(12, outputs.size());
        assertEquals(12, progress.get());
        Bitmap sample = decodeUriBitmap(outputs.get(11));
        assertNotNull(sample);
        try {
            assertEquals(150, sample.getWidth());
            assertEquals(200, sample.getHeight());
        } finally {
            sample.recycle();
        }
    }

    @Test
    public void imgFromPdfActivity_hostsInputFragmentAndHandlesRestartAndFinishSafely() {
        try (ActivityScenario<ImgFromPDF> scenario = ActivityScenario.launch(ImgFromPDF.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                assertTrue(activity.getSupportFragmentManager()
                        .findFragmentById(R.id.Fragment_container) instanceof InpFrag_ImgFromPDF);
                activity.restartExtractionFlow();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> assertTrue(activity.getSupportFragmentManager()
                    .findFragmentById(R.id.Fragment_container) instanceof InpFrag_ImgFromPDF));
        }
    }

    private Bitmap decodeUriBitmap(Uri uri) throws IOException {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(is);
        }
    }

    private Set<String> snapshotCacheFileNames() {
        Set<String> names = new HashSet<>();
        File[] files = context.getCacheDir().listFiles();
        if (files != null) {
            for (File f : files) {
                names.add(f.getName());
            }
        }
        return names;
    }

    private static void createPdfWithPages(File outFile, int[][] pageDims) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(18f);

        for (int i = 0; i < pageDims.length; i++) {
            PdfDocument.Page page = doc.startPage(
                    new PdfDocument.PageInfo.Builder(pageDims[i][0], pageDims[i][1], i + 1).create()
            );
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            canvas.drawText("Page " + (i + 1), 20, 40, paint);
            doc.finishPage(page);
        }

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
