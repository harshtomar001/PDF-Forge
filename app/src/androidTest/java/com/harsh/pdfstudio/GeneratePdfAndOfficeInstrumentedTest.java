package com.harsh.pdfstudio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.utils.OfficePreviewExtractor;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class GeneratePdfAndOfficeInstrumentedTest {

    @Test
    public void exifMatrices_allEightOrientationsTransformPixelsCorrectly() {
        // Build canonical upright asymmetric bitmap:
        // TL = RED, TR = GREEN, BL = BLUE, BR = YELLOW
        Bitmap upright = buildFourCornerBitmap(120, 80, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW);

        // Create inversely-transformed "sensor stored" versions for each EXIF orientation tag,
        // then apply GeneratePDF.matrixForExifOrientation(tag) and assert upright TL=R, TR=G, BL=B, BR=Y.
        int[] orientations = {
                ExifInterface.ORIENTATION_NORMAL,
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL,
                ExifInterface.ORIENTATION_ROTATE_180,
                ExifInterface.ORIENTATION_FLIP_VERTICAL,
                ExifInterface.ORIENTATION_TRANSPOSE,
                ExifInterface.ORIENTATION_ROTATE_90,
                ExifInterface.ORIENTATION_TRANSVERSE,
                ExifInterface.ORIENTATION_ROTATE_270
        };

        for (int tag : orientations) {
            Matrix fix = GeneratePDF.matrixForExifOrientation(tag);
            Bitmap stored;
            if (fix == null) {
                stored = upright.copy(Bitmap.Config.ARGB_8888, false);
            } else {
                Matrix inverse = new Matrix();
                assertTrue("Matrix must be invertible for EXIF " + tag, fix.invert(inverse));
                stored = Bitmap.createBitmap(upright, 0, 0, upright.getWidth(), upright.getHeight(), inverse, false);
            }

            Bitmap corrected = fix == null
                    ? stored
                    : Bitmap.createBitmap(stored, 0, 0, stored.getWidth(), stored.getHeight(), fix, false);

            assertEquals("Width mismatch for EXIF " + tag, 120, corrected.getWidth());
            assertEquals("Height mismatch for EXIF " + tag, 80, corrected.getHeight());
            assertCornerColor("TL for EXIF " + tag, corrected, 20, 15, Color.RED);
            assertCornerColor("TR for EXIF " + tag, corrected, 100, 15, Color.GREEN);
            assertCornerColor("BL for EXIF " + tag, corrected, 20, 65, Color.BLUE);
            assertCornerColor("BR for EXIF " + tag, corrected, 100, 65, Color.YELLOW);

            if (corrected != stored) corrected.recycle();
            stored.recycle();
        }
        upright.recycle();
    }

    @Test
    public void transparentPng_createsWhiteBackgroundPdfPage() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bmp = buildFourCornerBitmap(160, 120, Color.TRANSPARENT, Color.GREEN, Color.BLUE, Color.YELLOW);
        File png = new File(ctx.getCacheDir(), "qa_alpha_corner.png");
        try (FileOutputStream fos = new FileOutputStream(png)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
        bmp.recycle();

        ArrayList<Uri> uris = new ArrayList<>();
        uris.add(Uri.fromFile(png));
        File outPdf = GeneratePDF.createPdf(
                ctx,
                uris,
                "qa_alpha_test.pdf",
                GeneratePDF.PageSizeOption.A4,
                GeneratePDF.PageMarginOption.SMALL
        );
        assertTrue(outPdf.exists() && outPdf.length() > 0);

        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(outPdf, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            assertEquals(1, renderer.getPageCount());
            try (PdfRenderer.Page page = renderer.openPage(0)) {
                Bitmap rendered = Bitmap.createBitmap(page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
                rendered.eraseColor(Color.WHITE);
                page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                // Sample inside top-left quadrant (should remain near-white after transparency flattening)
                int tl = rendered.getPixel(rendered.getWidth() / 4, rendered.getHeight() / 4);
                assertTrue("Transparent quadrant should flatten to white, got R=" + Color.red(tl), Color.red(tl) > 235);
                assertTrue("Transparent quadrant should flatten to white, got G=" + Color.green(tl), Color.green(tl) > 235);
                assertTrue("Transparent quadrant should flatten to white, got B=" + Color.blue(tl), Color.blue(tl) > 235);
                rendered.recycle();
            }
        } finally {
            png.delete();
            outPdf.delete();
        }
    }

    @Test
    public void officeExtractor_worksOnAndroidRuntimeAndRejectsDoctype() throws Exception {
        ByteArrayOutputStream validZip = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(validZip)) {
            zos.putNextEntry(new ZipEntry("ppt/slides/slide1.xml"));
            zos.write("<p:sld><a:t>Runtime Slide</a:t><a:t>Verified on Android OS</a:t></p:sld>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        OfficePreviewExtractor.PreviewInfo validInfo = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(validZip.toByteArray()), "Runtime.pptx", false);
        assertNotNull(validInfo);
        assertEquals("Runtime Slide", validInfo.headline);
        assertEquals("Verified on Android OS", validInfo.snippet);

        ByteArrayOutputStream doctypeZip = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(doctypeZip)) {
            zos.putNextEntry(new ZipEntry("word/document.xml"));
            zos.write("<!DOCTYPE foo><w:document><w:t>Blocked</w:t></w:document>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        OfficePreviewExtractor.PreviewInfo safeFallback = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(doctypeZip.toByteArray()), "DoctypeSafe.docx", true);
        assertEquals("DoctypeSafe", safeFallback.headline);
        assertEquals("", safeFallback.snippet);
    }

    private Bitmap buildFourCornerBitmap(int w, int h, int tl, int tr, int bl, int br) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setColor(tl);
        c.drawRect(0, 0, w / 2f, h / 2f, p);
        p.setColor(tr);
        c.drawRect(w / 2f, 0, w, h / 2f, p);
        p.setColor(bl);
        c.drawRect(0, h / 2f, w / 2f, h, p);
        p.setColor(br);
        c.drawRect(w / 2f, h / 2f, w, h, p);
        return b;
    }

    private void assertCornerColor(String label, Bitmap bmp, int x, int y, int expected) {
        int actual = bmp.getPixel(x, y);
        assertEquals(label + " R", Color.red(expected), Color.red(actual));
        assertEquals(label + " G", Color.green(expected), Color.green(actual));
        assertEquals(label + " B", Color.blue(expected), Color.blue(actual));
    }
}
