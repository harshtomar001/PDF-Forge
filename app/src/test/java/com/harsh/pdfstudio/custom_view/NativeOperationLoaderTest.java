package com.harsh.pdfstudio.custom_view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class NativeOperationLoaderTest {

    @Test
    public void allThirteenLoaderTypesAreDefinedWithUniqueOrdinals() {
        PdfOperationLoaderView.LoaderType[] values = PdfOperationLoaderView.LoaderType.values();
        assertEquals(14, values.length);

        Set<Integer> ordinals = new HashSet<>();
        for (PdfOperationLoaderView.LoaderType type : values) {
            assertNotNull(type);
            ordinals.add(type.ordinal());
        }
        assertEquals(14, ordinals.size());

        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("CRT_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("CMP_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("MRG_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("OCR_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("ROT_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("PPT_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("DOC_3"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("WTM_2"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("EDT_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("NUM_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("LCK_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("UNL_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("IMG_1"));
        assertNotNull(PdfOperationLoaderView.LoaderType.valueOf("SPL_2"));
    }
}
