package com.harsh.pdfstudio.ocr.ipc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OcrIpcContractUnitTest {

    @Test
    public void protocolConstants_areExplicitAndPositive() {
        assertEquals(1, OcrIpcConstants.PROTOCOL_VERSION);
        assertEquals(1, OcrIpcConstants.MIN_SUPPORTED_PROTOCOL_VERSION);
        assertEquals("com.harsh.pdfstudio.paddleocr", OcrIpcConstants.COMPANION_PACKAGE_NAME);
        assertEquals("com.harsh.pdfstudio.permission.ACCESS_PADDLE_OCR", OcrIpcConstants.PERMISSION_ACCESS_PADDLE_OCR);
    }

    @Test
    public void capabilities_compatibilityCheck_handlesCompatibleAndIncompatibleVersions() {
        OcrCompanionCapabilities caps = new OcrCompanionCapabilities(
                1, 1, 1L, "1.0.0", false, new String[]{"arm64-v8a"}, new String[]{"English"});
        assertTrue(caps.isCompatibleWithClient(1));
        assertFalse(caps.isCompatibleWithClient(0));

        OcrCompanionCapabilities newerCompanionRequiringV2 = new OcrCompanionCapabilities(
                2, 2, 2L, "2.0.0", true, new String[]{"arm64-v8a"}, new String[]{"English"});
        assertFalse(newerCompanionRequiringV2.isCompatibleWithClient(1));
        assertTrue(newerCompanionRequiringV2.isCompatibleWithClient(2));
    }

    @Test
    public void errorCodes_areExplicitAndDistinct() {
        OcrIpcError err = new OcrIpcError(OcrIpcError.ERROR_UNAUTHORIZED, "denied", false);
        assertEquals(1001, err.getCode());
        assertEquals("denied", err.getMessage());
        assertFalse(err.isRecoverable());
    }
}
