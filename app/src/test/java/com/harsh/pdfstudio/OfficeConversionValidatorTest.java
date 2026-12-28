package com.harsh.pdfstudio;

import com.harsh.pdfstudio.utils.ApiClient;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionValidator;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfficeConversionValidatorTest {

    @Test
    public void validatesSupportedExtensions() {
        assertTrue(OfficeConversionValidator.hasSupportedExtension("deck.pptx", ".pptx"));
        assertTrue(OfficeConversionValidator.hasSupportedExtension("Deck.PPTX", ".pptx"));
        assertTrue(OfficeConversionValidator.hasSupportedExtension("report.docx", ".docx"));
        assertFalse(OfficeConversionValidator.hasSupportedExtension("report.txt", ".docx"));
        assertFalse(OfficeConversionValidator.hasSupportedExtension("", ".pptx"));
        assertFalse(OfficeConversionValidator.hasSupportedExtension(null, ".docx"));
    }

    @Test
    public void buildsOutputPdfNames() {
        assertEquals("slides.pdf", OfficeConversionValidator.buildOutputPdfName("slides.pptx", "presentation.pptx"));
        assertEquals("my.report.pdf", OfficeConversionValidator.buildOutputPdfName("my.report.docx", "document.docx"));
        assertEquals("document.pdf", OfficeConversionValidator.buildOutputPdfName("   ", "document.docx"));
    }

    @Test
    public void validatesPdfMagicHeader() {
        byte[] valid = "%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII);
        byte[] html = "<html><body>OK</body></html>".getBytes(StandardCharsets.US_ASCII);
        byte[] plainText = "Conversion succeeded".getBytes(StandardCharsets.US_ASCII);

        assertTrue(OfficeConversionValidator.isPdfSignature(valid, valid.length));
        assertFalse(OfficeConversionValidator.isPdfSignature(html, html.length));
        assertFalse(OfficeConversionValidator.isPdfSignature(plainText, plainText.length));
        assertFalse(OfficeConversionValidator.isPdfSignature(new byte[]{0x25, 0x50}, 2));
    }

    @Test
    public void validatesContentTypeAndEndpointUrls() {
        assertTrue(OfficeConversionValidator.isAcceptablePdfContentType("application/pdf"));
        assertTrue(OfficeConversionValidator.isAcceptablePdfContentType("application/octet-stream"));
        assertFalse(OfficeConversionValidator.isAcceptablePdfContentType("text/plain; charset=utf-8"));
        assertFalse(OfficeConversionValidator.isAcceptablePdfContentType("application/json"));

        assertEquals(OfficeApiConfig.Mode.REMOTE, OfficeApiConfig.getActiveMode());
        assertEquals(
                "https://pdfforge-api.bravecliff-57fc8ba7.indonesiacentral.azurecontainerapps.io",
                OfficeApiConfig.getBaseUrl());
        assertTrue(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.REMOTE, OfficeApiConfig.getBaseUrl()));
        assertTrue(OfficeApiConfig.buildEndpointUrl(OfficeApiConfig.DocumentType.PPTX).endsWith("/PDFStudio/pptx-to-pdf"));
        assertTrue(OfficeApiConfig.buildEndpointUrl(OfficeApiConfig.DocumentType.DOCX).endsWith("/PDFStudio/docx-to-pdf"));
    }

    @Test
    public void apiClientTimeoutsMatchStagingBackend() {
        assertEquals(60_000, ApiClient.client.connectTimeoutMillis());
        assertEquals(120_000, ApiClient.client.writeTimeoutMillis());
        assertEquals(210_000, ApiClient.client.readTimeoutMillis());
    }

    @Test
    public void releaseBuildDisablesMockAndPlaceholderEndpoints() {
        assertTrue(OfficeApiConfig.isConversionEnabled(true, OfficeApiConfig.Mode.MOCK, "https://api.pdfstudio.example"));
        assertFalse(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.MOCK, "https://api.pdfstudio.example"));
        assertFalse(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.MOCK, "https://real.example.com"));
        assertFalse(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.REMOTE, "https://api.pdfstudio.example"));
        assertFalse(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.REMOTE, "http://insecure.example.com"));
        assertTrue(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.REMOTE, "https://real.example.com"));
    }

    @Test
    public void buildsPrimaryAndFallbackEndpointUrls() {
        String originalBase = OfficeApiConfig.getBaseUrl();
        String originalFallback = OfficeApiConfig.getFallbackBaseUrl();
        try {
            assertEquals("https://pdfforge-render-api.onrender.com", originalFallback);
            java.util.List<String> urls = OfficeApiConfig.buildEndpointUrls(OfficeApiConfig.DocumentType.DOCX);
            assertEquals(2, urls.size());
            assertEquals(
                    "https://pdfforge-api.bravecliff-57fc8ba7.indonesiacentral.azurecontainerapps.io/PDFStudio/docx-to-pdf",
                    urls.get(0));
            assertEquals(
                    "https://pdfforge-render-api.onrender.com/PDFStudio/docx-to-pdf",
                    urls.get(1));

            OfficeApiConfig.setFallbackBaseUrl("");
            java.util.List<String> singleUrl = OfficeApiConfig.buildEndpointUrls(OfficeApiConfig.DocumentType.PPTX);
            assertEquals(1, singleUrl.size());
        } finally {
            OfficeApiConfig.setBaseUrl(originalBase);
            OfficeApiConfig.setFallbackBaseUrl(originalFallback);
        }
    }
}
