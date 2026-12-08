package com.harsh.pdfstudio.utils;

import java.util.Locale;

/**
 * Pure validation helpers for Office-to-PDF requests and PDF responses.
 */
public final class OfficeConversionValidator {

    private static final byte[] PDF_MAGIC = new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D}; // %PDF-

    private OfficeConversionValidator() {
    }

    public static boolean hasSupportedExtension(String fileName, String expectedExtension) {
        if (fileName == null || expectedExtension == null) return false;
        String lowerName = fileName.trim().toLowerCase(Locale.ROOT);
        String lowerExt = expectedExtension.trim().toLowerCase(Locale.ROOT);
        return !lowerName.isEmpty() && lowerName.endsWith(lowerExt);
    }

    public static String buildOutputPdfName(String inputFileName, String defaultInputName) {
        String safe = (inputFileName == null || inputFileName.trim().isEmpty())
                ? defaultInputName
                : inputFileName.trim();
        int dot = safe.lastIndexOf('.');
        String base = (dot > 0) ? safe.substring(0, dot) : safe;
        return base + ".pdf";
    }

    public static boolean isPdfSignature(byte[] bytes, int length) {
        if (bytes == null || length < PDF_MAGIC.length || bytes.length < PDF_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (bytes[i] != PDF_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    public static boolean isAcceptablePdfContentType(String contentType) {
        if (contentType == null || contentType.trim().isEmpty()) {
            return true; // Rely on %PDF- magic header when header is absent
        }
        String lower = contentType.toLowerCase(Locale.ROOT);
        return lower.contains("application/pdf") || lower.contains("application/octet-stream");
    }
}
