package com.harsh.pdfstudio.utils;

import com.harsh.pdfstudio.BuildConfig;

/**
 * Centralized Office-to-PDF API configuration.
 * Debug builds use Mode.MOCK for development/testing; release builds disable
 * mock conversion and require Mode.REMOTE with a non-placeholder HTTPS endpoint.
 */
public final class OfficeApiConfig {

    public enum Mode {
        MOCK,
        REMOTE
    }

    public enum DocumentType {
        PPTX(
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                ".pptx",
                "presentation.pptx",
                "/PdfStudio/pptx-to-pdf"
        ),
        DOCX(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                ".docx",
                "document.docx",
                "/PdfStudio/docx-to-pdf"
        );

        public final String mimeType;
        public final String extension;
        public final String defaultFileName;
        public final String endpointPath;

        DocumentType(String mimeType, String extension, String defaultFileName, String endpointPath) {
            this.mimeType = mimeType;
            this.extension = extension;
            this.defaultFileName = defaultFileName;
            this.endpointPath = endpointPath;
        }
    }

    private static volatile Mode activeMode = Mode.MOCK;
    private static volatile String baseUrl = "https://api.pdfstudio.example";

    private OfficeApiConfig() {
    }

    public static Mode getActiveMode() {
        return activeMode;
    }

    public static void setActiveMode(Mode mode) {
        if (mode != null) {
            activeMode = mode;
        }
    }

    public static String getBaseUrl() {
        return baseUrl;
    }

    public static void setBaseUrl(String url) {
        if (url != null && !url.trim().isEmpty()) {
            String trimmed = url.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            baseUrl = trimmed;
        }
    }

    public static String buildEndpointUrl(DocumentType type) {
        return baseUrl + type.endpointPath;
    }

    public static boolean isPlaceholderBaseUrl(String url) {
        return url == null || url.trim().isEmpty() || url.contains("api.pdfstudio.example");
    }

    public static boolean isConversionEnabled() {
        return isConversionEnabled(BuildConfig.DEBUG, activeMode, baseUrl);
    }

    public static boolean isConversionEnabled(boolean isDebugBuild, Mode mode, String configuredBaseUrl) {
        if (isDebugBuild) {
            return true;
        }
        return mode == Mode.REMOTE
                && !isPlaceholderBaseUrl(configuredBaseUrl)
                && configuredBaseUrl.startsWith("https://");
    }
}
