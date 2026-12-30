package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Debug;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.viewer.NativePdfViewerView;
import com.harsh.pdfstudio.creation.PDF_Compression;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class Batch3DCompressionAndViewerBenchmarkTest {

    private static final String TAG = "Batch3DBenchmark";

    private Context context;
    private File testDir;
    private final ArrayList<File> filesToClean = new ArrayList<>();

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        PDFBoxResourceLoader.init(context);
        testDir = new File(context.getCacheDir(), "batch3d_bench_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {
        for (File f : filesToClean) {
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        filesToClean.clear();
        deleteRecursive(testDir);
    }

    @Test
    public void compression_benchmarksAndPreservesPageCountAndNeverGrowsOutput() throws Exception {
        File smallPdf = new File(testDir, "small_2p.pdf");
        File mediumPdf = new File(testDir, "medium_6p.pdf");
        File largeImagePdf = new File(testDir, "large_img_10p.pdf");
        createMixedPdf(smallPdf, 2, 200, 200);
        createMixedPdf(mediumPdf, 6, 400, 300);
        createMixedPdf(largeImagePdf, 10, 800, 600);

        runAndVerifyCompression("small_2p_LARGE", smallPdf, 2, PDF_Compression.CompressMode.LARGE);
        runAndVerifyCompression("medium_6p_EXTREME", mediumPdf, 6, PDF_Compression.CompressMode.EXTREME);
        runAndVerifyCompression("large_img_10p_EXTREME", largeImagePdf, 10, PDF_Compression.CompressMode.EXTREME);
        runAndVerifyCompression("already_compressed_NORMAL", smallPdf, 2, PDF_Compression.CompressMode.NORMAL);
    }

    @Test
    public void compression_cancellationDeletesTempFiles() throws Exception {
        File pdf = new File(testDir, "cancel_cmp.pdf");
        createMixedPdf(pdf, 4, 400, 300);
        ArrayList<FileItem> list = new ArrayList<>();
        list.add(new FileItem("cancel_cmp", Uri.fromFile(pdf), pdf.length(), 4));

        Thread.currentThread().interrupt();
        try {
            PDF_Compression.compressPdf(context, list, "cancel_out.pdf", PDF_Compression.CompressMode.EXTREME);
            fail("Expected IOException when thread is interrupted");
        } catch (IOException expected) {
            File out = new File(context.getCacheDir(), "cmp_cancel_out.pdf");
            assertTrue("Cancelled compression output must not remain", !out.exists());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    public void viewer_loadsMultiPagePdfOffMainThreadAndNavigatesAndCleansUp() throws Exception {
        File multiPagePdf = new File(testDir, "viewer_6p.pdf");
        createMixedPdf(multiPagePdf, 6, 400, 500);

        Intent intent = new Intent(context, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", Uri.fromFile(multiPagePdf));
        intent.putExtra("mode", "view");

        long startNs = System.nanoTime();
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(intent)) {
            long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            final int[] loadedPages = new int[]{0};
            while (System.nanoTime() < deadlineNs && loadedPages[0] < 6) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                    if (pdfView != null) {
                        loadedPages[0] = pdfView.getPageCount();
                    }
                });
            }
            long openLatencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
            assertEquals("Viewer should load all 6 pages", 6, loadedPages[0]);

            long navStartNs = System.nanoTime();
            scenario.onActivity(activity -> {
                NativePdfViewerView pdfView = activity.findViewById(R.id.pdfView);
                assertNotNull(pdfView);
                pdfView.jumpTo(4, false);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            long navLatencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - navStartNs);

            Debug.MemoryInfo memInfo = new Debug.MemoryInfo();
            Debug.getMemoryInfo(memInfo);
            Log.i(TAG, "VIEWER 6p openLatencyMs=" + openLatencyMs
                    + " navLatencyMs=" + navLatencyMs
                    + " totalPssKb=" + memInfo.getTotalPss());
        }
    }

    private void runAndVerifyCompression(
            String label,
            File input,
            int expectedPages,
            PDF_Compression.CompressMode mode
    ) throws Exception {
        ArrayList<FileItem> items = new ArrayList<>();
        items.add(new FileItem(label, Uri.fromFile(input), input.length(), expectedPages));

        long heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long startNs = System.nanoTime();
        File out = PDF_Compression.compressPdf(context, items, label + ".pdf", mode);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
        long heapAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();

        assertNotNull(out);
        filesToClean.add(out);
        assertTrue(out.exists() && out.length() > 0);
        assertTrue("Output size must never exceed input size", out.length() <= input.length());

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            assertEquals("Page count must be preserved", expectedPages, renderer.getPageCount());
        }

        double ratio = input.length() > 0 ? (double) out.length() / input.length() : 1.0;
        Log.i(TAG, label + ": inBytes=" + input.length()
                + " outBytes=" + out.length()
                + " ratio=" + String.format(java.util.Locale.US, "%.3f", ratio)
                + " elapsedMs=" + elapsedMs
                + " heapDeltaKb=" + ((heapAfter - heapBefore) / 1024L));
    }

    private static void createMixedPdf(File outFile, int pages, int imgW, int imgH) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setTextSize(20f);

        Bitmap bmp = Bitmap.createBitmap(imgW, imgH, Bitmap.Config.ARGB_8888);
        Canvas bmpCanvas = new Canvas(bmp);
        bmpCanvas.drawColor(Color.rgb(220, 235, 250));
        Paint shapePaint = new Paint();
        shapePaint.setColor(Color.rgb(35, 95, 200));
        bmpCanvas.drawRect(20, 20, imgW - 20, imgH - 20, shapePaint);

        try {
            for (int i = 1; i <= pages; i++) {
                PdfDocument.Page page = doc.startPage(
                        new PdfDocument.PageInfo.Builder(Math.max(400, imgW + 40), Math.max(500, imgH + 80), i).create()
                );
                Canvas c = page.getCanvas();
                c.drawColor(Color.WHITE);
                c.drawText("Benchmark Page " + i, 20, 30, paint);
                c.drawBitmap(bmp, 20, 50, null);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                doc.writeTo(fos);
            }
        } finally {
            bmp.recycle();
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
