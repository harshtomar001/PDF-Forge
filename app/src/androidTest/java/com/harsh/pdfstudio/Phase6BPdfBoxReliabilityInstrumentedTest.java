package com.harsh.pdfstudio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.creation.PDF_Compression;
import com.harsh.pdfstudio.creation.ReversingPDF;
import com.harsh.pdfstudio.creation.RotatingPDF;
import com.harsh.pdfstudio.creation.Spliting_PDF;
import com.harsh.pdfstudio.model.FileItem;
import com.harsh.pdfstudio.utils.PdfBoxInitializer;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(AndroidJUnit4.class)
public class Phase6BPdfBoxReliabilityInstrumentedTest {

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

    private boolean isValidPdfFile(File f) throws IOException {
        if (f == null || !f.exists() || f.length() < 5) return false;
        byte[] header = new byte[5];
        try (FileInputStream fis = new FileInputStream(f)) {
            int read = fis.read(header);
            return read == 5 && header[0] == '%' && header[1] == 'P'
                    && header[2] == 'D' && header[3] == 'F' && header[4] == '-';
        }
    }

    private Set<String> snapshotCache(Context context, String prefix) {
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

    @Test
    public void pdfBoxInitializer_isIdempotentAndReady() {
        Context ctx = appContext();
        PdfBoxInitializer.ensureInitialized(ctx);
        PdfBoxInitializer.ensureInitialized(ctx);
        assertTrue(PDFBoxResourceLoader.isReady());
    }

    @Test
    public void splitPdf_preservesOrderAndCleansUpOnCancellation() throws IOException {
        Context ctx = appContext();
        File src = createSamplePdf(ctx, "p6b_split_src.pdf", 3);
        Uri srcUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", src);
        try {
            Spliting_PDF.SplitBatchResult batch = Spliting_PDF.getIndividualPDFsWithPartialOom(ctx, srcUri, null);
            assertEquals(3, batch.items.size());
            assertFalse(batch.partialOom);
            for (FileItem item : batch.items) {
                assertEquals(1, item.getPageCount());
                assertTrue(item.getFileSize() > 0);
            }

            Set<String> beforeCancel = snapshotCache(ctx, "pg_");
            Thread.currentThread().interrupt();
            try {
                Spliting_PDF.getIndividualPDFsWithPartialOom(ctx, srcUri, null);
                fail("Expected SplitCancelledException");
            } catch (Spliting_PDF.SplitCancelledException expected) {
                assertTrue(expected.getCause() instanceof InterruptedIOException);
                assertTrue(Thread.currentThread().isInterrupted());
            } finally {
                Thread.interrupted();
            }
            assertEquals(beforeCancel, snapshotCache(ctx, "pg_"));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            src.delete();
        }
    }

    @Test
    public void generatePdf_normalAndEmptyFailureCleanup() throws IOException {
        Context ctx = appContext();
        File imgFile = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(ctx), "p6b_img.png");
        Bitmap bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.BLUE);
        try (FileOutputStream fos = new FileOutputStream(imgFile)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        } finally {
            bmp.recycle();
        }
        Uri imgUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", imgFile);

        File out = null;
        try {
            out = GeneratePDF.createPdf(
                    ctx,
                    new ArrayList<>(Arrays.asList(imgUri)),
                    "p6b_gen_ok.pdf",
                    GeneratePDF.PageSizeOption.ORIGINAL,
                    GeneratePDF.PageMarginOption.NONE,
                    GeneratePDF.QualityOption.BALANCED,
                    null
            );
            assertTrue(isValidPdfFile(out));

            String failName = "p6b_gen_fail.pdf";
            try {
                GeneratePDF.createPdf(
                        ctx,
                        new ArrayList<>(),
                        failName,
                        GeneratePDF.PageSizeOption.ORIGINAL,
                        GeneratePDF.PageMarginOption.NONE,
                        GeneratePDF.QualityOption.BALANCED,
                        null
                );
                fail("Expected IOException for empty image list");
            } catch (IOException expected) {
                assertFalse(new File(ctx.getCacheDir(), failName).exists());
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            imgFile.delete();
            if (out != null) {
                //noinspection ResultOfMethodCallIgnored
                out.delete();
            }
        }
    }

    @Test
    public void compression_returnsValidPdfExtensionAndCleansTempFiles() throws IOException {
        Context ctx = appContext();
        File src = createSamplePdf(ctx, "p6b_cmp_src.pdf", 2);
        Uri srcUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", src);
        ArrayList<FileItem> list = new ArrayList<>();
        list.add(new FileItem("p6b_cmp_src.pdf", srcUri, src.length(), 2));

        Set<String> beforeTemp = snapshotCache(ctx, "cmp_in_");
        File out = null;
        try {
            out = PDF_Compression.compressPdf(ctx, list, "p6b_out", PDF_Compression.CompressMode.NORMAL);
            assertNotNull(out);
            assertTrue(out.getName().endsWith(".pdf"));
            assertTrue(isValidPdfFile(out));
            assertEquals(beforeTemp, snapshotCache(ctx, "cmp_in_"));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            src.delete();
            if (out != null) {
                //noinspection ResultOfMethodCallIgnored
                out.delete();
            }
        }
    }

    @Test
    public void rotateAndReverse_succeedAcrossRepeatedRuns() throws IOException {
        Context ctx = appContext();
        File src = createSamplePdf(ctx, "p6b_rot_rev.pdf", 2);
        Uri srcUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", src);
        try {
            for (int i = 0; i < 2; i++) {
                Uri rot = RotatingPDF.rotatePDF(ctx, srcUri, 90);
                assertNotNull(rot);
                Uri rev = ReversingPDF.reversePDF(ctx, srcUri);
                assertNotNull(rev);
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            src.delete();
        }
    }
}
