package com.harsh.pdfstudio;

import com.harsh.pdfstudio.creation.GeneratePDF;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;

import androidx.exifinterface.media.ExifInterface;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GeneratePdfLayoutTest {

    private static final float EPS = 0.01f;

    @Test
    public void originalSize_preservesDimensionsAndAddsMargin() {
        GeneratePDF.PageLayout none = GeneratePDF.computePageLayout(
                800f, 1200f, GeneratePDF.PageSizeOption.ORIGINAL, GeneratePDF.PageMarginOption.NONE);
        assertEquals(800f, none.pageWidth, EPS);
        assertEquals(1200f, none.pageHeight, EPS);
        assertEquals(0f, none.drawX, EPS);
        assertEquals(0f, none.drawY, EPS);
        assertEquals(800f, none.drawWidth, EPS);
        assertEquals(1200f, none.drawHeight, EPS);

        GeneratePDF.PageLayout large = GeneratePDF.computePageLayout(
                800f, 1200f, GeneratePDF.PageSizeOption.ORIGINAL, GeneratePDF.PageMarginOption.LARGE);
        float m = GeneratePDF.PageMarginOption.LARGE.points;
        assertEquals(800f + 2f * m, large.pageWidth, EPS);
        assertEquals(1200f + 2f * m, large.pageHeight, EPS);
        assertEquals(m, large.drawX, EPS);
        assertEquals(m, large.drawY, EPS);
        assertEquals(800f, large.drawWidth, EPS);
        assertEquals(1200f, large.drawHeight, EPS);
    }

    @Test
    public void a4AndLetter_orientAndCenterWithLargeMargins() {
        GeneratePDF.PageLayout a4Portrait = GeneratePDF.computePageLayout(
                900f, 1600f, GeneratePDF.PageSizeOption.A4, GeneratePDF.PageMarginOption.LARGE);
        assertEquals(PDRectangle.A4.getWidth(), a4Portrait.pageWidth, EPS);
        assertEquals(PDRectangle.A4.getHeight(), a4Portrait.pageHeight, EPS);
        assertFitsCenteredWithMargin(a4Portrait, GeneratePDF.PageMarginOption.LARGE.points);

        GeneratePDF.PageLayout a4Landscape = GeneratePDF.computePageLayout(
                1600f, 900f, GeneratePDF.PageSizeOption.A4, GeneratePDF.PageMarginOption.LARGE);
        assertEquals(PDRectangle.A4.getHeight(), a4Landscape.pageWidth, EPS);
        assertEquals(PDRectangle.A4.getWidth(), a4Landscape.pageHeight, EPS);
        assertFitsCenteredWithMargin(a4Landscape, GeneratePDF.PageMarginOption.LARGE.points);

        GeneratePDF.PageLayout letterLandscape = GeneratePDF.computePageLayout(
                2000f, 1000f, GeneratePDF.PageSizeOption.LETTER, GeneratePDF.PageMarginOption.SMALL);
        assertEquals(PDRectangle.LETTER.getHeight(), letterLandscape.pageWidth, EPS);
        assertEquals(PDRectangle.LETTER.getWidth(), letterLandscape.pageHeight, EPS);
        assertFitsCenteredWithMargin(letterLandscape, GeneratePDF.PageMarginOption.SMALL.points);
    }

    @Test
    public void extremeAspectRatios_scaleProportionallyInsideBounds() {
        GeneratePDF.PageLayout ultraWide = GeneratePDF.computePageLayout(
                4000f, 200f, GeneratePDF.PageSizeOption.A4, GeneratePDF.PageMarginOption.SMALL);
        assertFitsCenteredWithMargin(ultraWide, GeneratePDF.PageMarginOption.SMALL.points);
        assertEquals(20f, ultraWide.drawWidth / ultraWide.drawHeight, 0.05f);

        GeneratePDF.PageLayout ultraTall = GeneratePDF.computePageLayout(
                200f, 4000f, GeneratePDF.PageSizeOption.LETTER, GeneratePDF.PageMarginOption.LARGE);
        assertFitsCenteredWithMargin(ultraTall, GeneratePDF.PageMarginOption.LARGE.points);
        assertEquals(20f, ultraTall.drawHeight / ultraTall.drawWidth, 0.05f);
    }

    @Test
    public void resizedDimensions_clampsExtremeRatiosAtLeastOne() {
        assertArrayEquals(new int[]{2000, 1}, GeneratePDF.computeResizedDimensions(4000, 1, 2000));
        assertArrayEquals(new int[]{1, 2000}, GeneratePDF.computeResizedDimensions(1, 8000, 2000));
    }

    @Test
    public void allEightExifOrientations_mapAccurately() {
        assertNull(GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_NORMAL));
        assertArrayEquals(new float[]{0f, -1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_FLIP_HORIZONTAL), EPS);
        assertArrayEquals(new float[]{180f, 1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_ROTATE_180), EPS);
        assertArrayEquals(new float[]{180f, -1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_FLIP_VERTICAL), EPS);
        assertArrayEquals(new float[]{90f, -1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_TRANSPOSE), EPS);
        assertArrayEquals(new float[]{90f, 1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_ROTATE_90), EPS);
        assertArrayEquals(new float[]{-90f, -1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_TRANSVERSE), EPS);
        assertArrayEquals(new float[]{270f, 1f}, GeneratePDF.exifTransformParams(ExifInterface.ORIENTATION_ROTATE_270), EPS);
    }

    @Test
    public void fitSmallestModes_preserveAspectRatioWithoutDistortion() {
        // FIT_SMALLEST_WIDTH: 1200x1800 image fitted to smallestWidth=800 -> 800x1200
        GeneratePDF.PageLayout fitW = GeneratePDF.computePageLayout(
                1200f, 1800f, GeneratePDF.PageSizeOption.FIT_SMALLEST_WIDTH,
                GeneratePDF.PageMarginOption.NONE, 800f, 1000f);
        assertEquals(800f, fitW.pageWidth, EPS);
        assertEquals(1200f, fitW.pageHeight, EPS);
        assertEquals(1200f / 1800f, fitW.drawWidth / fitW.drawHeight, 0.001f);

        // FIT_SMALLEST_HEIGHT: 1200x1800 image fitted to smallestHeight=900 -> 600x900
        GeneratePDF.PageLayout fitH = GeneratePDF.computePageLayout(
                1200f, 1800f, GeneratePDF.PageSizeOption.FIT_SMALLEST_HEIGHT,
                GeneratePDF.PageMarginOption.NONE, 800f, 900f);
        assertEquals(600f, fitH.pageWidth, EPS);
        assertEquals(900f, fitH.pageHeight, EPS);
        assertEquals(1200f / 1800f, fitH.drawWidth / fitH.drawHeight, 0.001f);

        // FIT_BOTH: 1200x1800 image fitted inside common 800x1000 -> ~666.67x1000 centered
        GeneratePDF.PageLayout fitBoth = GeneratePDF.computePageLayout(
                1200f, 1800f, GeneratePDF.PageSizeOption.FIT_BOTH,
                GeneratePDF.PageMarginOption.SMALL, 800f, 1000f);
        float m = GeneratePDF.PageMarginOption.SMALL.points;
        assertEquals(800f + 2f * m, fitBoth.pageWidth, EPS);
        assertEquals(1000f + 2f * m, fitBoth.pageHeight, EPS);
        assertFitsCenteredWithMargin(fitBoth, m);
        assertEquals(1200f / 1800f, fitBoth.drawWidth / fitBoth.drawHeight, 0.001f);
    }

    private void assertFitsCenteredWithMargin(GeneratePDF.PageLayout layout, float margin) {
        assertTrue(layout.drawX >= margin - EPS);
        assertTrue(layout.drawY >= margin - EPS);
        assertTrue(layout.drawX + layout.drawWidth <= layout.pageWidth - margin + EPS);
        assertTrue(layout.drawY + layout.drawHeight <= layout.pageHeight - margin + EPS);
        assertEquals(layout.pageWidth / 2f, layout.drawX + layout.drawWidth / 2f, EPS);
        assertEquals(layout.pageHeight / 2f, layout.drawY + layout.drawHeight / 2f, EPS);
    }
}
