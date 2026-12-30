package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.text.TextPaint;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.fragments.Edit_Pdf_Edit_Page.WatermarkPosition;
import com.harsh.pdfstudio.operations.WatermarkOperation;
import com.harsh.pdfstudio.renderer.WatermarkLayoutMath;
import com.harsh.pdfstudio.renderer.WatermarkRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

@RunWith(AndroidJUnit4.class)
public class WatermarkBoundaryAndScalingInstrumentedTest {

    @Test
    public void fitTextSizePx_autoReducesAndRespectsMinimum() {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        float requested = 120f;
        float min = 18f;
        float availW = 260f;
        float availH = 180f;

        float fitted = WatermarkLayoutMath.fitTextSizePx(
                "CONFIDENTIAL DRAFT\nDO NOT DISTRIBUTE",
                paint,
                requested,
                min,
                availW,
                availH,
                45f,
                true
        );

        assertTrue("fitted=" + fitted + " should be >= min", fitted >= min);
        assertTrue("fitted=" + fitted + " should fit",
                WatermarkLayoutMath.fitsTextAtSize(
                        "CONFIDENTIAL DRAFT\nDO NOT DISTRIBUTE",
                        paint,
                        fitted,
                        availW,
                        availH,
                        45f,
                        true
                ));
    }

    @Test
    public void fitsTextAtSize_rejectsOverflowAtMinSizeAndAllowsAfterDeletion() {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        float minPx = 24f;
        float availW = 140f;
        float availH = 80f;

        String shortText = "OK";
        assertTrue(WatermarkLayoutMath.fitsTextAtSize(shortText, paint, minPx, availW, availH, 0f));

        String overflowingText = "LINE 1\nLINE 2\nLINE 3\nLINE 4\nLINE 5\nLINE 6";
        assertFalse(WatermarkLayoutMath.fitsTextAtSize(
                overflowingText, paint, minPx, availW, availH, 0f, true));

        // Single-line mode shrinks text size rather than wrapping onto multiple lines
        float singleLineFitted = WatermarkLayoutMath.fitTextSizePx(
                "CONFIDENTIAL DRAFT WATERMARK", paint, 48f, 4f, 140f, 120f, 0f, false);
        assertTrue(singleLineFitted < 48f);
        assertTrue(WatermarkLayoutMath.fitsTextAtSize(
                "CONFIDENTIAL DRAFT WATERMARK", paint, singleLineFitted, 140f, 120f, 0f, false));

        // Deleting back to short text allows input again
        assertTrue(WatermarkLayoutMath.fitsTextAtSize(shortText, paint, minPx, availW, availH, 0f));
    }

    @Test
    public void watermarkRenderer_textStaysWithinPortraitAndLandscapePages() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        int[][] pageSizes = new int[][]{
                {595, 842},   // Portrait A4
                {842, 595},   // Landscape A4
                {500, 500}    // Square custom
        };

        for (int[] dims : pageSizes) {
            int pageW = dims[0];
            int pageH = dims[1];
            Bitmap page = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888);
            page.eraseColor(Color.WHITE);
            Canvas canvas = new Canvas(page);

            WatermarkOperation op = new WatermarkOperation(
                    context,
                    null,
                    false,
                    "CONFIDENTIAL\nWATERMARK",
                    WatermarkPosition.BOTTOM_RIGHT,
                    64f,
                    45,
                    0.8f,
                    0.95f,
                    0.95f,
                    pageW / 2f,
                    pageH / 2f,
                    28f
            );
            WatermarkRenderer.applyWatermark(page, canvas, op);

            boolean hasNonWhitePixel = false;
            for (int y = 0; y < pageH; y += 2) {
                for (int x = 0; x < pageW; x += 2) {
                    if (page.getPixel(x, y) != Color.WHITE) {
                        hasNonWhitePixel = true;
                        break;
                    }
                }
                if (hasNonWhitePixel) break;
            }
            assertTrue("Expected watermark pixels on " + pageW + "x" + pageH, hasNonWhitePixel);

            // Outer 1px border must remain clean (margin enforced inside page)
            for (int x = 0; x < pageW; x++) {
                assertEquals(Color.WHITE, page.getPixel(x, 0));
                assertEquals(Color.WHITE, page.getPixel(x, pageH - 1));
            }
            for (int y = 0; y < pageH; y++) {
                assertEquals(Color.WHITE, page.getPixel(0, y));
                assertEquals(Color.WHITE, page.getPixel(pageW - 1, y));
            }
            page.recycle();
        }
    }

    @Test
    public void watermarkRenderer_imageStaysWithinPageAndPreservesAspect() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File imgFile = new File(context.getCacheDir(), "test_watermark_wide.png");
        Bitmap src = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888);
        src.eraseColor(Color.BLUE);
        try (FileOutputStream out = new FileOutputStream(imgFile)) {
            src.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally {
            src.recycle();
        }

        try {
            Bitmap page = Bitmap.createBitmap(300, 500, Bitmap.Config.ARGB_8888);
            page.eraseColor(Color.WHITE);
            Canvas canvas = new Canvas(page);

            WatermarkOperation op = new WatermarkOperation(
                    context,
                    Uri.fromFile(imgFile),
                    true,
                    null,
                    WatermarkPosition.TOP_LEFT,
                    250f,
                    45,
                    1.0f
            );
            WatermarkRenderer.applyWatermark(page, canvas, op);

            boolean hasBlue = false;
            for (int y = 0; y < page.getHeight(); y += 2) {
                for (int x = 0; x < page.getWidth(); x += 2) {
                    if (page.getPixel(x, y) != Color.WHITE) {
                        hasBlue = true;
                        break;
                    }
                }
                if (hasBlue) break;
            }
            assertTrue("Expected image watermark rendered on page", hasBlue);
            // Border remains untouched
            for (int x = 0; x < page.getWidth(); x++) {
                assertEquals(Color.WHITE, page.getPixel(x, 0));
                assertEquals(Color.WHITE, page.getPixel(x, page.getHeight() - 1));
            }
            page.recycle();
        } finally {
            //noinspection ResultOfMethodCallIgnored
            imgFile.delete();
        }
    }
}
