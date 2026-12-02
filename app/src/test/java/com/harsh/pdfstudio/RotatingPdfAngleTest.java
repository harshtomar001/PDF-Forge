package com.harsh.pdfstudio;

import com.harsh.pdfstudio.creation.RotatingPDF;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RotatingPdfAngleTest {

    @Test
    public void normalizeRotationDelta_mapsCommonAndNegativeAnglesToMultiplesOf90() {
        assertEquals(0, RotatingPDF.normalizeRotationDelta(0));
        assertEquals(90, RotatingPDF.normalizeRotationDelta(90));
        assertEquals(180, RotatingPDF.normalizeRotationDelta(180));
        assertEquals(270, RotatingPDF.normalizeRotationDelta(270));
        assertEquals(0, RotatingPDF.normalizeRotationDelta(360));
        assertEquals(270, RotatingPDF.normalizeRotationDelta(-90));
        assertEquals(90, RotatingPDF.normalizeRotationDelta(450));
    }
}
