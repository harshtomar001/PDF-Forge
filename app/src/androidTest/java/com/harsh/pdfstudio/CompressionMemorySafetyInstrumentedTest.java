package com.harsh.pdfstudio;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.creation.ImageConversion;
import com.harsh.pdfstudio.creation.PDF_Compression;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.ui.CompressPDF;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(AndroidJUnit4.class)
public class CompressionMemorySafetyInstrumentedTest {

    private File createMultiImagePdf(Context ctx, String name, int pageCount) throws IOException {
        File out = new File(ctx.getCacheDir(), name);
        PdfDocument doc = new PdfDocument();
        Paint paint = new Paint();
        Bitmap sampleImg = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888);
        Canvas imgCanvas = new Canvas(sampleImg);
        imgCanvas.drawColor(Color.LTGRAY);
        paint.setColor(Color.BLUE);
        imgCanvas.drawCircle(400, 300, 180, paint);

        for (int i = 0; i < pageCount; i++) {
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, i + 1).create();
            PdfDocument.Page page = doc.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(Color.WHITE);
            c.drawBitmap(sampleImg, 40f, 80f, null);
            doc.finishPage(page);
        }
        sampleImg.recycle();

        try (FileOutputStream fos = new FileOutputStream(out)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
        return out;
    }

    private File createSampleImage(Context ctx, String name, int width, int height) throws IOException {
        File out = new File(ctx.getCacheDir(), name);
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.CYAN);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
        } finally {
            bmp.recycle();
        }
        return out;
    }

    private int countFilesWithPrefix(File dir, String prefix) {
        File[] files = dir.listFiles((d, name) -> name.startsWith(prefix));
        return files != null ? files.length : 0;
    }

    @Test
    public void pdfCompressionModesCleanTempFilesAndProduceValidOutput() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File srcPdf = createMultiImagePdf(ctx, "batch2c_src.pdf", 3);
        Uri srcUri = Uri.fromFile(srcPdf);
        ArrayList<FileItem> items = new ArrayList<>();
        items.add(new FileItem("batch2c_src.pdf", srcUri, srcPdf.length(), 3));

        for (PDF_Compression.CompressMode mode : PDF_Compression.CompressMode.values()) {
            int tempBefore = countFilesWithPrefix(ctx.getCacheDir(), "temp_input_");
            File out = PDF_Compression.compressPdf(ctx, items, "out_" + mode.name() + ".pdf", mode);
            assertNotNull(out);
            assertTrue(out.exists());
            assertTrue(out.length() > 0);
            int tempAfter = countFilesWithPrefix(ctx.getCacheDir(), "temp_input_");
            assertTrue("Leaked temp_input_ file in mode " + mode, tempAfter <= tempBefore + (out.getName().startsWith("temp_input_") ? 1 : 0));
            //noinspection ResultOfMethodCallIgnored
            out.delete();
        }
    }

    @Test
    public void pdfCompressionHandlesInvalidInputsAndInterruption() {
        Context ctx = ApplicationProvider.getApplicationContext();

        try {
            PDF_Compression.compressPdf(ctx, new ArrayList<>(), "empty.pdf", PDF_Compression.CompressMode.LARGE);
            fail("Expected IOException for empty list");
        } catch (IOException expected) {
            // Expected
        }

        try {
            ArrayList<FileItem> bad = new ArrayList<>();
            bad.add(new FileItem("missing.pdf", Uri.fromFile(new File(ctx.getCacheDir(), "no_such_file.pdf")), 0, 0));
            PDF_Compression.compressPdf(ctx, bad, "bad.pdf", PDF_Compression.CompressMode.LARGE);
            fail("Expected IOException for missing input file");
        } catch (IOException expected) {
            // Expected
        }

        try {
            File srcPdf = createMultiImagePdf(ctx, "batch2c_cancel.pdf", 2);
            ArrayList<FileItem> items = new ArrayList<>();
            items.add(new FileItem("batch2c_cancel.pdf", Uri.fromFile(srcPdf), srcPdf.length(), 2));
            Thread.currentThread().interrupt();
            try {
                PDF_Compression.compressPdf(ctx, items, "cancelled.pdf", PDF_Compression.CompressMode.EXTREME);
                fail("Expected InterruptedIOException when thread is interrupted");
            } catch (InterruptedIOException expected) {
                assertFalse(new File(ctx.getCacheDir(), "cmp_cancelled.pdf").exists());
            } finally {
                Thread.interrupted(); // clear interrupt flag
            }
        } catch (Exception e) {
            Thread.interrupted();
            fail("Unexpected exception: " + e.getMessage());
        }
    }

    @Test
    public void imageConversionHandlesNullListenerAndLargeImages() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File img1 = createSampleImage(ctx, "batch2c_small.jpg", 640, 480);
        File img2 = createSampleImage(ctx, "batch2c_large.jpg", 4500, 4500);

        ImageConversion.clearListener();
        ArrayList<Uri> out = ImageConversion.imageConversion(
                ctx,
                Arrays.asList(Uri.fromFile(img1), Uri.fromFile(img2)),
                "jpeg",
                80,
                4
        );
        assertEquals(2, out.size());
    }

    @Test
    public void compressPdfActivitySurvivesLaunchAndRecreation() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        Intent intent = new Intent(ctx, CompressPDF.class);
        try (ActivityScenario<CompressPDF> scenario = ActivityScenario.launch(intent)) {
            Thread.sleep(300);
            scenario.recreate();
            Thread.sleep(300);
        }
    }
}
