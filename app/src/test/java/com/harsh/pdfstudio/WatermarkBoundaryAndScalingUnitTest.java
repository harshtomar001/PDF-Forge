package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.renderer.WatermarkLayoutMath;

import org.junit.Test;

public class WatermarkBoundaryAndScalingUnitTest {

    @Test
    public void rotatedBounds_handlesZeroAnd45And90Degrees() {
        WatermarkLayoutMath.SizeF r0 = WatermarkLayoutMath.rotatedBounds(200f, 100f, 0f);
        assertEquals(200f, r0.width, 0.01f);
        assertEquals(100f, r0.height, 0.01f);

        WatermarkLayoutMath.SizeF r90 = WatermarkLayoutMath.rotatedBounds(200f, 100f, 90f);
        assertEquals(100f, r90.width, 0.01f);
        assertEquals(200f, r90.height, 0.01f);

        WatermarkLayoutMath.SizeF r45 = WatermarkLayoutMath.rotatedBounds(200f, 100f, 45f);
        float expected = (float) ((200.0 + 100.0) * Math.sqrt(0.5));
        assertEquals(expected, r45.width, 0.1f);
        assertEquals(expected, r45.height, 0.1f);
    }

    @Test
    public void fitImageDimensions_preservesAspectRatioAndFitsRotatedBounds() {
        // Wide image 1000x200 into portrait 300x500 available area at 45 deg
        WatermarkLayoutMath.SizeF fitted = WatermarkLayoutMath.fitImageDimensions(
                1000f, 200f, 400f, 300f, 500f, 45f
        );
        assertEquals(5.0f, fitted.width / fitted.height, 0.01f);
        WatermarkLayoutMath.SizeF rot = WatermarkLayoutMath.rotatedBounds(fitted.width, fitted.height, 45f);
        assertTrue(rot.width <= 300.5f);
        assertTrue(rot.height <= 500.5f);
    }

    @Test
    public void previewTextPxToPdfPx_scalesProportionallyForPortraitLandscapeAndCustom() {
        // Preview 400x560, PDF 595x842
        float portraitPx = WatermarkLayoutMath.previewTextPxToPdfPx(24f, 400f, 560f, 595f, 842f);
        float expectedScale = Math.min(595f / 400f, 842f / 560f);
        assertEquals(24f * expectedScale, portraitPx, 0.01f);

        // Landscape preview 600x400, PDF 842x595
        float landscapePx = WatermarkLayoutMath.previewTextPxToPdfPx(20f, 600f, 400f, 842f, 595f);
        float expectedLandscapeScale = Math.min(842f / 600f, 595f / 400f);
        assertEquals(20f * expectedLandscapeScale, landscapePx, 0.01f);

        // Zero preview dimensions fall back safely
        assertEquals(20f, WatermarkLayoutMath.previewTextPxToPdfPx(20f, 0f, 400f, 842f, 595f), 0.01f);
    }

    @Test
    public void clampPositionInsidePage_preventsOverflowIncludingRotatedCorners() {
        float pageW = 595f;
        float pageH = 842f;
        float margin = 16f;
        float w = 180f;
        float h = 60f;
        float degrees = 45f;

        float[] clamped = WatermarkLayoutMath.clampPositionInsidePage(
                -50f, 900f, w, h, pageW, pageH, margin, degrees
        );
        WatermarkLayoutMath.SizeF rot = WatermarkLayoutMath.rotatedBounds(w, h, degrees);
        float cx = clamped[0] + w / 2f;
        float cy = clamped[1] + h / 2f;
        float left = cx - rot.width / 2f;
        float right = cx + rot.width / 2f;
        float top = cy - rot.height / 2f;
        float bottom = cy + rot.height / 2f;

        assertTrue("left=" + left, left >= margin - 0.1f);
        assertTrue("right=" + right, right <= pageW - margin + 0.1f);
        assertTrue("top=" + top, top >= margin - 0.1f);
        assertTrue("bottom=" + bottom, bottom <= pageH - margin + 0.1f);
    }
}
