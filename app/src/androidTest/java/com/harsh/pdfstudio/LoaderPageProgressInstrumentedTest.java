package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.creation.ReversingPDF;
import com.harsh.pdfstudio.creation.RotatingPDF;
import com.harsh.pdfstudio.model.MergePdfItem;
import com.harsh.pdfstudio.model.MergePdfOptions;
import com.harsh.pdfstudio.model.MergeResult;
import com.harsh.pdfstudio.renderer.MergePdfRenderer;
import com.harsh.pdfstudio.ui.MergePdfActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class LoaderPageProgressInstrumentedTest {

    private Context context;
    private File testDir;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testDir = new File(context.getCacheDir(), "loader_progress_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {
        deleteRecursive(testDir);
    }

    @Test
    public void generatePdf_reportsPagesDoneOutOfTotal() throws Exception {
        ArrayList<Uri> imageUris = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            File img = new File(testDir, "img_" + i + ".png");
            createSamplePng(img, Color.BLUE);
            imageUris.add(Uri.fromFile(img));
        }

        List<String> progressUpdates = new ArrayList<>();
        File outPdf = GeneratePDF.createPdf(
                context,
                imageUris,
                "progress_gen_" + System.currentTimeMillis() + ".pdf",
                GeneratePDF.PageSizeOption.A4,
                GeneratePDF.PageMarginOption.NONE,
                (done, total) -> progressUpdates.add(done + "/" + total)
        );
        try {
            assertTrue(outPdf.exists() && outPdf.length() > 0);
            assertEquals(Arrays.asList("0/3", "1/3", "2/3", "3/3"), progressUpdates);
        } finally {
            outPdf.delete();
        }
    }

    @Test
    public void mergePdfRenderer_reportsPagesDoneOutOfTotal() throws Exception {
        File pdf1 = new File(testDir, "m1.pdf");
        File pdf2 = new File(testDir, "m2.pdf");
        createSamplePdf(pdf1, 2);
        createSamplePdf(pdf2, 1);

        List<MergePdfItem> items = Arrays.asList(
                new MergePdfItem(Uri.fromFile(pdf1), "m1.pdf", pdf1.length()),
                new MergePdfItem(Uri.fromFile(pdf2), "m2.pdf", pdf2.length())
        );

        List<String> progressUpdates = new ArrayList<>();
        MergePdfRenderer renderer = new MergePdfRenderer();
        MergeResult result = renderer.render(
                context,
                items,
                new MergePdfOptions(MergePdfActivity.PageSizeMode.ORIGINAL, MergePdfActivity.PageMargin.NONE),
                (done, total) -> progressUpdates.add(done + "/" + total)
        );
        assertEquals(MergeResult.Status.SUCCESS, result.getStatus());
        assertNotNull(result.getFileItem());
        assertEquals(Arrays.asList("0/3", "1/3", "2/3", "3/3"), progressUpdates);
    }

    @Test
    public void reversingPdf_reportsPagesDoneOutOfTotal() throws Exception {
        File pdf = new File(testDir, "rev_in.pdf");
        createSamplePdf(pdf, 3);

        List<String> progressUpdates = new ArrayList<>();
        Uri outUri = ReversingPDF.reversePDF(
                context,
                Uri.fromFile(pdf),
                (done, total) -> progressUpdates.add(done + "/" + total)
        );
        assertNotNull(outUri);
        assertEquals(Arrays.asList("0/3", "1/3", "2/3", "3/3"), progressUpdates);
    }

    @Test
    public void rotatingPdf_reportsPagesDoneOutOfTotal() throws Exception {
        File pdf = new File(testDir, "rot_in.pdf");
        createSamplePdf(pdf, 3);

        List<String> progressUpdates = new ArrayList<>();
        Uri outUri = RotatingPDF.rotatePDF(
                context,
                Uri.fromFile(pdf),
                90,
                (done, total) -> progressUpdates.add(done + "/" + total)
        );
        assertNotNull(outUri);
        assertEquals(Arrays.asList("0/3", "1/3", "2/3", "3/3"), progressUpdates);
    }

    private static void createSamplePng(File outFile, int color) throws IOException {
        Bitmap bmp = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(color);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, fos));
        } finally {
            bmp.recycle();
        }
    }

    private static void createSamplePdf(File outFile, int pageCount) throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            for (int i = 0; i < pageCount; i++) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(200, 300, i + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        file.delete();
    }
}
