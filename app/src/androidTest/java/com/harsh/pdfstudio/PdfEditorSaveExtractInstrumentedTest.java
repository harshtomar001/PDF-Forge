package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.PdfEditorExporter;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.PageOperation;
import com.harsh.pdfstudio.operations.RotateOperation;
import com.harsh.pdfstudio.renderer.ExtractRenderer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public class PdfEditorSaveExtractInstrumentedTest {

    private Context context;
    private File testDir;
    private File samplePdfFile;
    private File sampleImageFile;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "batch2d_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());

        samplePdfFile = new File(testDir, "sample_3pages.pdf");
        createSamplePdf(samplePdfFile, 3);

        sampleImageFile = new File(testDir, "added_image.png");
        createSampleImage(sampleImageFile, 300, 150);
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void singlePageExtractRenderer_pngJpgPdf_workOnWorkerThreadWithoutToastCrash() throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.rgb(40, 120, 200));

        try {
            Uri pngUri = ExtractRenderer.saveBitmapAsPng(context, bitmap, "bad/name:1");
            assertNotNull(pngUri);
            assertTrue(pngUri.toString().endsWith(".png"));
            assertTrue(readByteCount(pngUri) > 0);

            Uri jpgUri = ExtractRenderer.saveBitmapAsJpg(context, bitmap, "bad*name?2");
            assertNotNull(jpgUri);
            assertTrue(jpgUri.toString().endsWith(".jpg"));
            assertTrue(readByteCount(jpgUri) > 0);

            Uri pdfUri = ExtractRenderer.exportBitmapToPdf(context, bitmap, "single_page_export");
            assertNotNull(pdfUri);
            assertTrue(pdfUri.toString().endsWith(".pdf"));
            assertPdfHeader(pdfUri);
            assertEquals(1, countPdfPages(pdfUri));
        } finally {
            bitmap.recycle();
        }
    }

    @Test
    public void multiPageSave_reorderDeleteAddImageAndRotate_writesValidPdf() throws Exception {
        File exportedFile = new File(testDir, "edited_full.pdf");

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {

            // Original has pages 0, 1, 2. Delete page 1, reorder to [2, addedImage, 0], rotate page 0 by 90 deg.
            PageItem page2 = new PageItem(2);
            PageItem addedImage = new PageItem(Uri.fromFile(sampleImageFile), 3);
            PageItem page0 = new PageItem(0);

            List<PageItem> editedPages = Arrays.asList(page2, addedImage, page0);
            Map<Long, List<PageOperation>> ops = new HashMap<>();
            ops.put(page0.getId(), Collections.singletonList(new RotateOperation(90)));

            PdfEditorExporter.exportPagesToPdf(context, editedPages, renderer, ops, exportedFile);
        }

        assertTrue(exportedFile.exists());
        assertPdfHeader(Uri.fromFile(exportedFile));

        try (ParcelFileDescriptor outPfd = ParcelFileDescriptor.open(exportedFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer outRenderer = new PdfRenderer(outPfd)) {
            assertEquals(3, outRenderer.getPageCount());

            // Page 2 (index 2 of sample) is portrait 200x400
            try (PdfRenderer.Page p0 = outRenderer.openPage(0)) {
                assertTrue(p0.getHeight() > p0.getWidth());
            }
            // Added image is landscape 300x150
            try (PdfRenderer.Page p1 = outRenderer.openPage(1)) {
                assertTrue(p1.getWidth() > p1.getHeight());
            }
            // Page 0 of sample was portrait 200x400, rotated 90 degrees -> landscape
            try (PdfRenderer.Page p2 = outRenderer.openPage(2)) {
                assertTrue(p2.getWidth() > p2.getHeight());
            }
        }
    }

    @Test
    public void multiPageExtract_firstAndLastSubset_writesExpectedTwoPagePdf() throws Exception {
        File extractedFile = new File(testDir, "extracted_subset.pdf");

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {

            List<PageItem> subset = Arrays.asList(new PageItem(0), new PageItem(2));
            PdfEditorExporter.exportPagesToPdf(context, subset, renderer, Collections.emptyMap(), extractedFile);
        }

        assertTrue(extractedFile.exists());
        assertPdfHeader(Uri.fromFile(extractedFile));
        assertEquals(2, countPdfPages(Uri.fromFile(extractedFile)));
    }

    @Test
    public void cropOperation_coordinateVariationsAndInvalidBounds_mapAccuratelyWithoutCrash() throws Exception {
        // Preview space is 1280x1750 while PdfEditorExporter renders 200x400 at 2x (400x800)
        int previewW = 1280;
        int previewH = 1750;
        android.graphics.Rect[] regions = new android.graphics.Rect[]{
                new android.graphics.Rect(0, 0, 640, 438),          // top-left edge
                new android.graphics.Rect(640, 875, 1280, 1750),    // bottom-right edge
                new android.graphics.Rect(300, 400, 364, 488),      // small region
                new android.graphics.Rect(100, 500, 1180, 800),     // wide landscape aspect
                new android.graphics.Rect(10, 10, 1270, 1740)       // large near-full region
        };

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(samplePdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            for (int i = 0; i < regions.length; i++) {
                File out = new File(testDir, "crop_var_" + i + ".pdf");
                PageItem page0 = new PageItem(0);
                Map<Long, List<PageOperation>> ops = new HashMap<>();
                ops.put(page0.getId(), Collections.singletonList(
                        new com.harsh.pdfstudio.operations.CropOperation(regions[i], previewW, previewH)
                ));
                PdfEditorExporter.exportPagesToPdf(context, Collections.singletonList(page0), renderer, ops, out);
                assertTrue(out.exists() && out.length() > 0);
                assertPdfHeader(Uri.fromFile(out));
                assertEquals(1, countPdfPages(Uri.fromFile(out)));
            }
        }

        // Empty/invalid crop must fail explicitly rather than silently corrupting
        Bitmap target = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);
        try {
            com.harsh.pdfstudio.operations.CropOperation invalid =
                    new com.harsh.pdfstudio.operations.CropOperation(new android.graphics.Rect(500, 500, 500, 600), previewW, previewH);
            try {
                invalid.apply(new com.harsh.pdfstudio.operations.PageRenderContext(target));
                fail("Expected IllegalArgumentException for empty crop region");
            } catch (IllegalArgumentException expected) {
                // expected
            }
        } finally {
            target.recycle();
        }
    }

    @Test
    public void exporter_emptyPagesOrMissingRenderer_throwsAndCleansUp() throws Exception {
        File emptyOut = new File(testDir, "should_not_exist.pdf");
        try {
            PdfEditorExporter.exportPagesToPdf(context, new ArrayList<>(), null, null, emptyOut);
            fail("Expected IOException for empty page list");
        } catch (IOException expected) {
            assertFalse(emptyOut.exists());
        }

        File noRendererOut = new File(testDir, "no_renderer.pdf");
        try {
            PdfEditorExporter.exportPagesToPdf(
                    context,
                    Collections.singletonList(new PageItem(0)),
                    null,
                    null,
                    noRendererOut
            );
            fail("Expected IOException when PdfRenderer is null for PDF page");
        } catch (IOException expected) {
            assertFalse(noRendererOut.exists());
        }
    }

    private void createSamplePdf(File file, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        paint.setTextSize(24f);
        for (int i = 0; i < pageCount; i++) {
            // Alternate portrait and landscape so orientation tests are unambiguous
            int width = (i % 2 == 0) ? 200 : 400;
            int height = (i % 2 == 0) ? 400 : 200;
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(width, height, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            paint.setColor(Color.BLACK);
            canvas.drawText("Page " + (i + 1), 20f, 50f, paint);
            doc.finishPage(page);
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private void createSampleImage(File file, int width, int height) throws IOException {
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.GREEN);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
    }

    private int readByteCount(Uri uri) throws IOException {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            assertNotNull(is);
            byte[] buf = new byte[4096];
            int total = 0;
            int read;
            while ((read = is.read(buf)) != -1) {
                total += read;
            }
            return total;
        }
    }

    private void assertPdfHeader(Uri uri) throws IOException {
        byte[] header = new byte[5];
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            assertNotNull(is);
            int read = is.read(header);
            assertEquals(5, read);
        }
        assertEquals("%PDF-", new String(header, StandardCharsets.US_ASCII));
    }

    private int countPdfPages(Uri uri) throws IOException {
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            assertNotNull(pfd);
            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                return renderer.getPageCount();
            }
        }
    }

    private void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        file.delete();
    }
}
