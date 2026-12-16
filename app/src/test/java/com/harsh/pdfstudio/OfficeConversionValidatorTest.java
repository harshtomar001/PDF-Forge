package com.harsh.pdfstudio;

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

        assertEquals(OfficeApiConfig.Mode.MOCK, OfficeApiConfig.getActiveMode());
        assertTrue(OfficeApiConfig.buildEndpointUrl(OfficeApiConfig.DocumentType.PPTX).endsWith("/PdfStudio/pptx-to-pdf"));
        assertTrue(OfficeApiConfig.buildEndpointUrl(OfficeApiConfig.DocumentType.DOCX).endsWith("/PdfStudio/docx-to-pdf"));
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
}
