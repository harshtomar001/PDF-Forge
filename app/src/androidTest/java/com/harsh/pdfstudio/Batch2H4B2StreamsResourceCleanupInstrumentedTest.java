package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.ExtractPDF;
import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.creation.ImageConversion;
import com.harsh.pdfstudio.creation.Spliting_PDF;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.renderer.ExtractRenderer;
import com.harsh.pdfstudio.ui.SplitPDF;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.PdfToFilterImgUri;
import com.harsh.pdfstudio.utils.PdfToImageUri;
import com.harsh.pdfstudio.utils.SaveBitmapGetUri;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RunWith(AndroidJUnit4.class)
public class Batch2H4B2StreamsResourceCleanupInstrumentedTest {

    private Context context;
    private final List<File> tempFiles = new ArrayList<>();
    private final List<Uri> createdUris = new ArrayList<>();

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @After
    public void tearDown() {
        Thread.interrupted(); // clear interrupt flag if a test left it set
        for (Uri u : createdUris) {
            if (u != null) {
                try {
                    context.getContentResolver().delete(u, null, null);
                } catch (Exception ignored) {
                }
            }
        }
        createdUris.clear();
        for (File f : tempFiles) {
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        tempFiles.clear();
    }

    private File createMultiPagePdf(int pageCount) throws IOException {
        File pdfFile = File.createTempFile(
                "b2h4b2_src_",
                ".pdf",
                com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context)
        );
        tempFiles.add(pdfFile);
        PdfDocument doc = new PdfDocument();
        try {
            for (int i = 0; i < pageCount; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(300, 400, i + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                page.getCanvas().drawColor(i % 2 == 0 ? Color.LTGRAY : Color.WHITE);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(pdfFile)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
        return pdfFile;
    }

    private Set<String> snapshotCacheNames(String prefix) {
        Set<String> names = new HashSet<>();
        File[] files = context.getCacheDir().listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().startsWith(prefix)) {
                    names.add(f.getName());
                }
            }
        }
        return names;
    }

    private Set<String> snapshotSharedCacheNames(String prefix) {
        Set<String> names = new HashSet<>();
        File[] files = com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context).listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().startsWith(prefix)) {
                    names.add(f.getName());
                }
            }
        }
        return names;
    }

    @Test
    public void splitPdf_andIndividualPdfs_preservePagesAndCleanUpOnFailureAndCancellation()
            throws IOException {
        File pdfFile = createMultiPagePdf(3);
        Uri pdfUri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".provider", pdfFile);

        // Happy path: split pages 2..3
        Uri splitUri = Spliting_PDF.getSplitPDF(context, pdfUri, 2, 3);
        assertNotNull(splitUri);
        createdUris.add(splitUri);
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(splitUri, "r");
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            assertEquals(2, renderer.getPageCount());
        }

        // Happy path: individual PDFs (3 pages)
        ArrayList<FileItem> items = Spliting_PDF.getIndividualPDFs(context, pdfUri);
        assertEquals(3, items.size());
        for (FileItem item : items) {
            createdUris.add(item.getUri());
            try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(item.getUri(), "r");
                 PdfRenderer renderer = new PdfRenderer(pfd)) {
                assertEquals(1, renderer.getPageCount());
            }
        }

        // Failure path: out-of-range split leaves no new split files in cacheDir
        Set<String> beforeFail = snapshotCacheNames("pg_");
        try {
            Spliting_PDF.getSplitPDF(context, pdfUri, 5, 6);
            fail("Expected exception on invalid split range");
        } catch (RuntimeException expected) {
            // Expected
        }
        assertEquals("Failed split must not leave partial split files",
                beforeFail, snapshotCacheNames("pg_"));

        // Cancellation path: interrupted thread cancels split without leaving partial file
        Thread.currentThread().interrupt();
        try {
            Spliting_PDF.getSplitPDF(context, pdfUri, 1, 2);
            fail("Expected cancellation exception");
        } catch (RuntimeException expected) {
            assertTrue(expected.getCause() instanceof InterruptedIOException);
        } finally {
            Thread.interrupted();
        }
        assertEquals("Cancelled split must not leave partial split files",
                beforeFail, snapshotCacheNames("pg_"));
    }

    @Test
    public void pdfToFilterImgUri_andPdfToImageUri_cleanUpOnFailureAndCancellation()
            throws IOException {
        File pdfFile = createMultiPagePdf(2);
        Uri pdfUri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".provider", pdfFile);

        // Happy path: PdfToFilterImgUri
        ArrayList<Uri> filtered = PdfToFilterImgUri.filteredImages(
                context, pdfUri, new ArrayList<>(Arrays.asList(1, 2)));
        assertEquals(2, filtered.size());
        for (Uri u : filtered) {
            createdUris.add(u);
            try (InputStream is = context.getContentResolver().openInputStream(u)) {
                assertNotNull(is);
                assertTrue(is.read() != -1);
            }
        }

        // Failure path: page 1 succeeds, page 99 fails -> page 1 cache file must be cleaned up
        Set<String> beforeFilterFail = new HashSet<>();
        File[] cacheBefore = context.getCacheDir().listFiles();
        if (cacheBefore != null) {
            for (File f : cacheBefore) beforeFilterFail.add(f.getName());
        }
        try {
            PdfToFilterImgUri.filteredImages(
                    context, pdfUri, new ArrayList<>(Arrays.asList(1, 99)));
            fail("Expected exception on invalid page index 99");
        } catch (RuntimeException | IOException expected) {
            // Expected
        }
        Set<String> afterFilterFail = new HashSet<>();
        File[] cacheAfter = context.getCacheDir().listFiles();
        if (cacheAfter != null) {
            for (File f : cacheAfter) afterFilterFail.add(f.getName());
        }
        assertEquals("Failed filter batch must clean up previously written page images",
                beforeFilterFail, afterFilterFail);

        // Happy path: PdfToImageUri
        ArrayList<Uri> pageImages = PdfToImageUri.convertPdfPagesToImageUris(context, pdfUri);
        assertEquals(2, pageImages.size());
        createdUris.addAll(pageImages);

        // Cancellation path: interrupted PdfToImageUri returns empty and leaves 0 pdf_page_ files
        Set<String> beforeCancel = snapshotCacheNames("pdf_page_");
        Thread.currentThread().interrupt();
        ArrayList<Uri> cancelledImages = PdfToImageUri.convertPdfPagesToImageUris(context, pdfUri);
        Thread.interrupted();
        assertTrue(cancelledImages.isEmpty());
        assertEquals(beforeCancel, snapshotCacheNames("pdf_page_"));
    }

    @Test
    public void pageCount_docxAndPptx_parseCountsAndHandleErrorsSafely() throws IOException {
        File docx = File.createTempFile("b2h4b2_doc_", ".docx", context.getCacheDir());
        tempFiles.add(docx);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(docx))) {
            zos.putNextEntry(new ZipEntry("docProps/app.xml"));
            zos.write("<Properties><Pages>7</Pages></Properties>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertEquals(7, Page_Count.getDocxPageCount(context, Uri.fromFile(docx)));

        File pptx = File.createTempFile("b2h4b2_ppt_", ".pptx", context.getCacheDir());
        tempFiles.add(pptx);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(pptx))) {
            zos.putNextEntry(new ZipEntry("ppt/slides/slide1.xml"));
            zos.write("<sld/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("ppt/slides/slide2.xml"));
            zos.write("<sld/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("ppt/slides/slide3.xml"));
            zos.write("<sld/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertEquals(3, Page_Count.getPptxSlideCount(context, Uri.fromFile(pptx)));

        // Missing/invalid URI returns 0 safely without leaking
        Uri missing = Uri.fromFile(new File(context.getCacheDir(), "does_not_exist_2h4b2.docx"));
        assertEquals(0, Page_Count.getDocxPageCount(context, missing));
        assertEquals(0, Page_Count.getPptxSlideCount(context, missing));
        assertEquals(0, Page_Count.getPdfPageCount(context, missing));
    }

    @Test
    public void saveBitmapGetUri_extractRenderer_andGeneratePdf_handleFailuresAndCancellation()
            throws IOException {
        Bitmap valid = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
        valid.eraseColor(Color.BLUE);
        try {
            Uri jpgUri = SaveBitmapGetUri.getBitmapUri(context, valid);
            assertNotNull(jpgUri);
            createdUris.add(jpgUri);

            Uri pngUri = ExtractRenderer.saveBitmapAsPng(context, valid, "b2h4b2_ok");
            assertNotNull(pngUri);
            createdUris.add(pngUri);

            Uri pdfUri = ExtractRenderer.exportBitmapToPdf(context, valid, "b2h4b2_ok_pdf");
            assertNotNull(pdfUri);
            createdUris.add(pdfUri);
        } finally {
            valid.recycle();
        }

        // Recycled bitmap must fail cleanly without creating orphaned files
        try {
            SaveBitmapGetUri.getBitmapUri(context, valid);
            fail("Expected IOException for recycled bitmap");
        } catch (IOException expected) {
            // Expected
        }
        assertNull(ExtractRenderer.saveBitmapAsPng(context, valid, "b2h4b2_should_not_exist"));
        assertNull(ExtractRenderer.saveBitmapAsJpg(context, valid, "b2h4b2_should_not_exist"));
        assertNull(ExtractRenderer.exportBitmapToPdf(context, valid, "b2h4b2_should_not_exist"));

        // GeneratePDF cancellation deletes partial file
        String outName = "b2h4b2_gen_cancel.pdf";
        File outFile = new File(context.getCacheDir(), outName);
        tempFiles.add(outFile);
        Thread.currentThread().interrupt();
        try {
            GeneratePDF.createPdf(
                    context,
                    new ArrayList<>(Collections.singletonList(Uri.parse("file:///nonexistent"))),
                    outName,
                    GeneratePDF.PageSizeOption.ORIGINAL,
                    GeneratePDF.PageMarginOption.NONE);
            fail("Expected InterruptedIOException on cancelled GeneratePDF");
        } catch (InterruptedIOException expected) {
            // Expected
        } finally {
            Thread.interrupted();
        }
        assertFalse("Cancelled GeneratePDF must not leave partial PDF", outFile.exists());
    }

    @Test
    public void extractPdf_midBatchCancellation_waitsForActiveWorkerAndLeavesNoOrphanedFiles()
            throws Exception {
        File pdfFile = createMultiPagePdf(2);
        Uri pdfUri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".provider", pdfFile);

        Set<String> cacheBefore = snapshotSharedCacheNames("");
        java.util.concurrent.CountDownLatch firstWorkerPaused = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseWorker = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger callbackCount = new java.util.concurrent.atomic.AtomicInteger(0);
        Throwable[] thrown = new Throwable[1];

        new ExtractPDF().setOnPageExtract(() -> {
            callbackCount.incrementAndGet();
            firstWorkerPaused.countDown();
            try {
                releaseWorker.await(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        Thread extractThread = new Thread(() -> {
            try {
                ExtractPDF.extractImages(
                        context,
                        pdfUri,
                        1,
                        2,
                        "JPEG",
                        "Medium",
                        1,
                        0.5f);
            } catch (Throwable t) {
                thrown[0] = t;
            }
        }, "test-extract-cancel");

        try {
            extractThread.start();
            assertTrue("Worker should reach first page callback",
                    firstWorkerPaused.await(10, java.util.concurrent.TimeUnit.SECONDS));

            // Interrupt caller while worker is paused inside callback and wait until caller
            // reaches awaitTermination (cancelled=true & shutdownNow() already executed)
            extractThread.interrupt();
            long waitStateDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while (extractThread.getState() != Thread.State.TIMED_WAITING
                    && extractThread.isAlive()
                    && System.nanoTime() < waitStateDeadline) {
                Thread.yield();
            }
            releaseWorker.countDown();
            extractThread.join(10_000);

            assertFalse("Extract thread must finish cleanly", extractThread.isAlive());
            assertTrue("Cancelled extract must throw IOException", thrown[0] instanceof IOException);
            assertEquals("Page 2 callback must not fire after cancellation", 1, callbackCount.get());
            assertEquals("No orphaned extract files may remain in cacheDir",
                    cacheBefore, snapshotSharedCacheNames(""));
        } finally {
            releaseWorker.countDown();
            new ExtractPDF().setOnPageExtract(null);
        }
    }

    @Test
    public void imageConversion_midBatchCancellation_waitsForActiveWorkerAndLeavesNoOrphanedFiles()
            throws Exception {
        File sharedDir = com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context);
        File img1 = File.createTempFile("b2h4b2_ic1_", ".png", sharedDir);
        File img2 = File.createTempFile("b2h4b2_ic2_", ".png", sharedDir);
        tempFiles.add(img1);
        tempFiles.add(img2);
        for (File f : Arrays.asList(img1, img2)) {
            Bitmap b = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.GREEN);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, fos);
            } finally {
                b.recycle();
            }
        }
        ArrayList<Uri> inputs = new ArrayList<>(Arrays.asList(
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img1),
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img2)
        ));

        File extDir = context.getExternalFilesDir(null);
        assertNotNull("External files dir must be available", extDir);
        File outDir = new File(extDir, "ConvertedImages");
        Set<String> outBefore = new HashSet<>();
        if (outDir.exists() && outDir.listFiles() != null) {
            for (File f : outDir.listFiles()) outBefore.add(f.getName());
        }

        java.util.concurrent.CountDownLatch firstWorkerPaused = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseWorker = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger callbackCount = new java.util.concurrent.atomic.AtomicInteger(0);
        Throwable[] thrown = new Throwable[1];

        ImageConversion.onImageConverted imgListener = () -> {
            callbackCount.incrementAndGet();
            firstWorkerPaused.countDown();
            try {
                releaseWorker.await(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        new ImageConversion().setOnImageConverted(imgListener);

        Thread convertThread = new Thread(() -> {
            try {
                ImageConversion.imageConversion(
                        context,
                        inputs,
                        "jpeg",
                        80,
                        1);
            } catch (Throwable t) {
                thrown[0] = t;
            }
        }, "test-imgconv-cancel");

        try {
            convertThread.start();
            assertTrue("Worker should reach first image callback",
                    firstWorkerPaused.await(10, java.util.concurrent.TimeUnit.SECONDS));

            convertThread.interrupt();
            long waitStateDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while (convertThread.getState() != Thread.State.TIMED_WAITING
                    && convertThread.isAlive()
                    && System.nanoTime() < waitStateDeadline) {
                Thread.yield();
            }
            releaseWorker.countDown();
            convertThread.join(10_000);

            assertFalse("Conversion thread must finish cleanly", convertThread.isAlive());
            assertTrue("Cancelled conversion must throw IOException", thrown[0] instanceof IOException);
            assertEquals("Second image callback must not fire after cancellation", 1, callbackCount.get());

            Set<String> outAfter = new HashSet<>();
            if (outDir.exists() && outDir.listFiles() != null) {
                for (File f : outDir.listFiles()) outAfter.add(f.getName());
            }
            assertEquals("No orphaned ConvertedImages files may remain after cancellation",
                    outBefore, outAfter);
        } finally {
            releaseWorker.countDown();
            ImageConversion.clearListener();
        }
    }

    @Test
    public void splitPdfExecutorTask_deliversFailureAndCancellationWithoutUncaughtException()
            throws Exception {
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            Uri missingUri = Uri.fromFile(new File(context.getCacheDir(), "missing_split_2h4b2.pdf"));
            boolean[] results = new boolean[3]; // [cancelled, failed, gotOutput]
            java.util.concurrent.Future<?> f = executor.submit(() ->
                    SplitPDF.executeSplitTask(
                            context,
                            missingUri,
                            1,
                            1,
                            false,
                            (outputUri, multiplePdfs, cancelled, failed) -> {
                                results[0] = cancelled;
                                results[1] = failed;
                                results[2] = (outputUri != null);
                            }));
            f.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertFalse("IO failure should not mark cancelled", results[0]);
            assertTrue("IO failure should set failed=true", results[1]);
            assertFalse("Failed split must not produce outputUri", results[2]);

            // Interrupted task marks cancelled=true and restores interrupt flag without uncaught throw
            File validPdf = createMultiPagePdf(2);
            Uri validUri = FileProvider.getUriForFile(
                    context, context.getPackageName() + ".provider", validPdf);
            boolean[] cancelResults = new boolean[3];
            java.util.concurrent.Future<?> f2 = executor.submit(() -> {
                Thread.currentThread().interrupt();
                try {
                    SplitPDF.executeSplitTask(
                            context,
                            validUri,
                            1,
                            2,
                            false,
                            (outputUri, multiplePdfs, cancelled, failed) -> {
                                cancelResults[0] = cancelled;
                                cancelResults[1] = failed;
                                cancelResults[2] = Thread.currentThread().isInterrupted();
                            });
                } finally {
                    Thread.interrupted();
                }
            });
            f2.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue("Interrupted split should set cancelled=true", cancelResults[0]);
            assertFalse("Interrupted split should not set failed=true", cancelResults[1]);
            assertTrue("Interrupted flag must be preserved during callback", cancelResults[2]);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void extractPdf_twoWorkersTimeout_callerDoesNotRaceAndLastWorkerCleansOutputs()
            throws Exception {
        File pdfFile = createMultiPagePdf(3);
        Uri pdfUri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".provider", pdfFile);

        Set<String> cacheBefore = snapshotSharedCacheNames("");
        java.util.concurrent.CountDownLatch workerPaused = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseWorker = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger callbackCount = new java.util.concurrent.atomic.AtomicInteger(0);
        Throwable[] thrown = new Throwable[1];
        boolean[] interruptPreserved = new boolean[1];

        new ExtractPDF().setOnPageExtract(() -> {
            if (callbackCount.incrementAndGet() == 1) {
                workerPaused.countDown();
                // Ignore interrupt while held so awaitTermination(50ms) genuinely times out
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while (releaseWorker.getCount() > 0 && System.nanoTime() < deadline) {
                    try {
                        releaseWorker.await(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        });

        Thread extractThread = new Thread(() -> {
            try {
                ExtractPDF.extractImages(
                        context, pdfUri, 1, 3, "JPEG", "Medium", 2, 0.5f, 50L);
            } catch (Throwable t) {
                thrown[0] = t;
                interruptPreserved[0] = Thread.currentThread().isInterrupted();
            }
        }, "test-extract-timeout");

        try {
            extractThread.start();
            assertTrue("At least one worker should reach page callback",
                    workerPaused.await(10, java.util.concurrent.TimeUnit.SECONDS));

            // Interrupt caller; 50ms timeout must expire while worker is still blocked
            extractThread.interrupt();
            extractThread.join(3000);
            assertFalse("Caller must return after bounded 50ms timeout even while worker is active",
                    extractThread.isAlive());
            assertTrue("Cancelled extract must throw IOException", thrown[0] instanceof IOException);
            assertTrue("Caller interrupt status must be preserved", interruptPreserved[0]);

            // While worker is STILL active, caller must NOT have deleted the already-published file
            assertTrue("Already-published file must not be deleted concurrently before last worker exits",
                    snapshotSharedCacheNames("").size() > cacheBefore.size());

            // Release active worker; last worker to exit must clean up all published outputs
            releaseWorker.countDown();
            long cleanDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (!snapshotSharedCacheNames("").equals(cacheBefore) && System.nanoTime() < cleanDeadline) {
                Thread.yield();
            }
            assertEquals("Last exiting worker must clean all published ExtractPDF outputs",
                    cacheBefore, snapshotSharedCacheNames(""));
        } finally {
            releaseWorker.countDown();
            new ExtractPDF().setOnPageExtract(null);
        }
    }

    @Test
    public void imageConversion_twoWorkersTimeout_callerDoesNotRaceAndLastWorkerCleansExternalDirOutputs()
            throws Exception {
        File sharedDir = com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context);
        File img1 = File.createTempFile("b2h4b2_to1_", ".png", sharedDir);
        File img2 = File.createTempFile("b2h4b2_to2_", ".png", sharedDir);
        File img3 = File.createTempFile("b2h4b2_to3_", ".png", sharedDir);
        tempFiles.add(img1);
        tempFiles.add(img2);
        tempFiles.add(img3);
        for (File f : Arrays.asList(img1, img2, img3)) {
            Bitmap b = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.CYAN);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, fos);
            } finally {
                b.recycle();
            }
        }
        ArrayList<Uri> inputs = new ArrayList<>(Arrays.asList(
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img1),
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img2),
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img3)
        ));

        File extDir = context.getExternalFilesDir(null);
        assertNotNull("External files dir must be available", extDir);
        File outDir = new File(extDir, "ConvertedImages");
        Set<String> outBefore = new HashSet<>();
        if (outDir.exists() && outDir.listFiles() != null) {
            for (File f : outDir.listFiles()) outBefore.add(f.getName());
        }

        java.util.concurrent.CountDownLatch workerPaused = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseWorker = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger callbackCount = new java.util.concurrent.atomic.AtomicInteger(0);
        Throwable[] thrown = new Throwable[1];
        boolean[] interruptPreserved = new boolean[1];

        ImageConversion.onImageConverted imgListener = () -> {
            if (callbackCount.incrementAndGet() == 1) {
                workerPaused.countDown();
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while (releaseWorker.getCount() > 0 && System.nanoTime() < deadline) {
                    try {
                        releaseWorker.await(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        };
        new ImageConversion().setOnImageConverted(imgListener);

        Thread convertThread = new Thread(() -> {
            try {
                ImageConversion.imageConversion(context, inputs, "jpeg", 80, 2, 50L);
            } catch (Throwable t) {
                thrown[0] = t;
                interruptPreserved[0] = Thread.currentThread().isInterrupted();
            }
        }, "test-imgconv-timeout");

        try {
            convertThread.start();
            assertTrue("At least one worker should reach image callback",
                    workerPaused.await(10, java.util.concurrent.TimeUnit.SECONDS));

            convertThread.interrupt();
            convertThread.join(3000);
            assertFalse("Caller must return after bounded 50ms timeout even while worker is active",
                    convertThread.isAlive());
            assertTrue("Cancelled conversion must throw IOException", thrown[0] instanceof IOException);
            assertTrue("Caller interrupt status must be preserved", interruptPreserved[0]);

            // While worker is STILL active, caller must NOT have deleted published file in ConvertedImages
            Set<String> outDuring = new HashSet<>();
            if (outDir.exists() && outDir.listFiles() != null) {
                for (File f : outDir.listFiles()) outDuring.add(f.getName());
            }
            assertTrue("Published ConvertedImages file must not be deleted before last worker exits",
                    outDuring.size() > outBefore.size());

            releaseWorker.countDown();
            long cleanDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < cleanDeadline) {
                Set<String> current = new HashSet<>();
                if (outDir.exists() && outDir.listFiles() != null) {
                    for (File f : outDir.listFiles()) current.add(f.getName());
                }
                if (current.equals(outBefore)) {
                    break;
                }
                Thread.yield();
            }
            Set<String> outAfter = new HashSet<>();
            if (outDir.exists() && outDir.listFiles() != null) {
                for (File f : outDir.listFiles()) outAfter.add(f.getName());
            }
            assertEquals("Last exiting worker must clean all ConvertedImages outputs",
                    outBefore, outAfter);
        } finally {
            releaseWorker.countDown();
            ImageConversion.clearListener();
        }
    }

    @Test
    public void extractPdf_queuedTaskRemovedByShutdownNow_activeWorkerCleansPublishedOutputs()
            throws Exception {
        File pdfFile = createMultiPagePdf(3);
        Uri pdfUri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".provider", pdfFile);

        Set<String> cacheBefore = snapshotSharedCacheNames("");
        java.util.concurrent.CountDownLatch workerPaused = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseWorker = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch poolTerminated = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger callbackCount = new java.util.concurrent.atomic.AtomicInteger(0);
        Throwable[] thrown = new Throwable[1];
        boolean[] interruptPreserved = new boolean[1];

        java.util.concurrent.ExecutorService singleThreadPool =
                new java.util.concurrent.ThreadPoolExecutor(
                        1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
                        new java.util.concurrent.LinkedBlockingQueue<>()) {
                    @Override
                    protected void terminated() {
                        poolTerminated.countDown();
                    }
                };

        new ExtractPDF().setOnPageExtract(() -> {
            if (callbackCount.incrementAndGet() == 1) {
                workerPaused.countDown();
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while (releaseWorker.getCount() > 0 && System.nanoTime() < deadline) {
                    try {
                        releaseWorker.await(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        });

        Thread extractThread = new Thread(() -> {
            try {
                // 2 submitted tasks on a 1-thread pool: task #1 runs, task #2 stays queued
                ExtractPDF.extractImages(
                        context, pdfUri, 1, 3, "JPEG", "Medium",
                        2, 0.5f, 50L, singleThreadPool);
            } catch (Throwable t) {
                thrown[0] = t;
                interruptPreserved[0] = Thread.currentThread().isInterrupted();
            }
        }, "test-extract-queued");

        try {
            extractThread.start();
            assertTrue("Active worker must reach page callback",
                    workerPaused.await(10, java.util.concurrent.TimeUnit.SECONDS));

            extractThread.interrupt();
            extractThread.join(3000);
            assertFalse("Caller must return after bounded 50ms timeout", extractThread.isAlive());
            assertTrue("Cancelled extract must throw IOException", thrown[0] instanceof IOException);
            assertTrue("Caller interrupt status must be preserved", interruptPreserved[0]);
            assertTrue("Published file must remain until active worker finishes",
                    snapshotSharedCacheNames("").size() > cacheBefore.size());

            releaseWorker.countDown();
            assertTrue("Single-thread pool must terminate after active worker exits",
                    poolTerminated.await(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("No success callback may fire after cancellation", 1, callbackCount.get());
            assertEquals("Active worker must clean published files even though queued task never ran",
                    cacheBefore, snapshotSharedCacheNames(""));
        } finally {
            releaseWorker.countDown();
            singleThreadPool.shutdownNow();
            new ExtractPDF().setOnPageExtract(null);
        }
    }

    @Test
    public void imageConversion_queuedTaskRemovedByShutdownNow_activeWorkerCleansExternalDirOutputs()
            throws Exception {
        File sharedDir = com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context);
        File img1 = File.createTempFile("b2h4b2_q1_", ".png", sharedDir);
        File img2 = File.createTempFile("b2h4b2_q2_", ".png", sharedDir);
        File img3 = File.createTempFile("b2h4b2_q3_", ".png", sharedDir);
        tempFiles.add(img1);
        tempFiles.add(img2);
        tempFiles.add(img3);
        for (File f : Arrays.asList(img1, img2, img3)) {
            Bitmap b = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.MAGENTA);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, fos);
            } finally {
                b.recycle();
            }
        }
        ArrayList<Uri> inputs = new ArrayList<>(Arrays.asList(
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img1),
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img2),
                FileProvider.getUriForFile(context, context.getPackageName() + ".provider", img3)
        ));

        File extDir = context.getExternalFilesDir(null);
        assertNotNull("External files dir must be available", extDir);
        File outDir = new File(extDir, "ConvertedImages");
        Set<String> outBefore = new HashSet<>();
        if (outDir.exists() && outDir.listFiles() != null) {
            for (File f : outDir.listFiles()) outBefore.add(f.getName());
        }

        java.util.concurrent.CountDownLatch workerPaused = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseWorker = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch poolTerminated = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger callbackCount = new java.util.concurrent.atomic.AtomicInteger(0);
        Throwable[] thrown = new Throwable[1];
        boolean[] interruptPreserved = new boolean[1];

        java.util.concurrent.ExecutorService singleThreadPool =
                new java.util.concurrent.ThreadPoolExecutor(
                        1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
                        new java.util.concurrent.LinkedBlockingQueue<>()) {
                    @Override
                    protected void terminated() {
                        poolTerminated.countDown();
                    }
                };

        new ImageConversion().setOnImageConverted(() -> {
            if (callbackCount.incrementAndGet() == 1) {
                workerPaused.countDown();
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while (releaseWorker.getCount() > 0 && System.nanoTime() < deadline) {
                    try {
                        releaseWorker.await(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        });

        Thread convertThread = new Thread(() -> {
            try {
                // 2 submitted tasks on a 1-thread pool: task #1 runs, task #2 stays queued
                ImageConversion.imageConversion(
                        context, inputs, "jpeg", 80, 2, 50L, singleThreadPool);
            } catch (Throwable t) {
                thrown[0] = t;
                interruptPreserved[0] = Thread.currentThread().isInterrupted();
            }
        }, "test-imgconv-queued");

        try {
            convertThread.start();
            assertTrue("Active worker must reach image callback",
                    workerPaused.await(10, java.util.concurrent.TimeUnit.SECONDS));

            convertThread.interrupt();
            convertThread.join(3000);
            assertFalse("Caller must return after bounded 50ms timeout", convertThread.isAlive());
            assertTrue("Cancelled conversion must throw IOException", thrown[0] instanceof IOException);
            assertTrue("Caller interrupt status must be preserved", interruptPreserved[0]);

            Set<String> outDuring = new HashSet<>();
            if (outDir.exists() && outDir.listFiles() != null) {
                for (File f : outDir.listFiles()) outDuring.add(f.getName());
            }
            assertTrue("Published ConvertedImages file must remain until active worker finishes",
                    outDuring.size() > outBefore.size());

            releaseWorker.countDown();
            assertTrue("Single-thread pool must terminate after active worker exits",
                    poolTerminated.await(10, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("No success callback may fire after cancellation", 1, callbackCount.get());

            Set<String> outAfter = new HashSet<>();
            if (outDir.exists() && outDir.listFiles() != null) {
                for (File f : outDir.listFiles()) outAfter.add(f.getName());
            }
            assertEquals("Active worker must clean ConvertedImages files even though queued task never ran",
                    outBefore, outAfter);
        } finally {
            releaseWorker.countDown();
            singleThreadPool.shutdownNow();
            ImageConversion.clearListener();
        }
    }
}
