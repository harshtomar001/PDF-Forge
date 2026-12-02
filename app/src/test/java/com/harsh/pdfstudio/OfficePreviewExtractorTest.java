package com.harsh.pdfstudio;

import com.harsh.pdfstudio.utils.OfficePreviewExtractor;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;

public class OfficePreviewExtractorTest {

    @Test
    public void extractFromPptx_readsHeadlineAndSnippet() throws Exception {
        byte[] zip = buildZip(
                "ppt/slides/slide1.xml",
                "<p:sld><a:t>Quarterly Review</a:t><a:t>Revenue and Q4 deliverables</a:t></p:sld>"
        );
        OfficePreviewExtractor.PreviewInfo info = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(zip), "deck.pptx", false);
        assertEquals("Quarterly Review", info.headline);
        assertEquals("Revenue and Q4 deliverables", info.snippet);
    }

    @Test
    public void extractFromDocx_readsHeadlineAndSnippet() throws Exception {
        byte[] zip = buildZip(
                "word/document.xml",
                "<w:document><w:t>Project Proposal</w:t><w:t>Architecture overview and verification</w:t></w:document>"
        );
        OfficePreviewExtractor.PreviewInfo info = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(zip), "proposal.docx", true);
        assertEquals("Project Proposal", info.headline);
        assertEquals("Architecture overview and verification", info.snippet);
    }

    @Test
    public void corruptOrMissingEntry_fallsBackSafelyToFilename() {
        byte[] junk = "not-a-valid-zip-payload".getBytes(StandardCharsets.UTF_8);
        OfficePreviewExtractor.PreviewInfo info = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(junk), "Sample_Deck.pptx", false);
        assertEquals("Sample_Deck", info.headline);
        assertEquals("", info.snippet);
    }

    @Test
    public void excessiveZipEntries_stopsSafelyAtEntryBound() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (int i = 0; i < 80; i++) {
                zos.putNextEntry(new ZipEntry("dummy/entry_" + i + ".txt"));
                zos.write("x".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
            zos.putNextEntry(new ZipEntry("ppt/slides/slide1.xml"));
            zos.write("<p:sld><a:t>Unreached After Cap</a:t></p:sld>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        OfficePreviewExtractor.PreviewInfo info = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(baos.toByteArray()), "Bounded.pptx", false);
        assertEquals("Bounded", info.headline);
        assertEquals("", info.snippet);
    }

    @Test
    public void oversizedPreTargetEntry_stopsScanningAtEntryBudget() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("ppt/media/large_blob.bin"));
            byte[] chunk = new byte[OfficePreviewExtractor.MAX_ENTRY_BYTES + 4096];
            zos.write(chunk);
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("ppt/slides/slide1.xml"));
            zos.write("<p:sld><a:t>Should Not Reach</a:t></p:sld>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        OfficePreviewExtractor.PreviewInfo info = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(baos.toByteArray()), "HugeBlob.pptx", false);
        assertEquals("HugeBlob", info.headline);
        assertEquals("", info.snippet);
    }

    @Test
    public void doctypeXml_isRejectedAndFallsBackSafely() throws Exception {
        byte[] zip = buildZip(
                "word/document.xml",
                "<!DOCTYPE foo [<!ENTITY xxe \"secret\">]><w:document><w:t>&xxe;</w:t></w:document>"
        );
        OfficePreviewExtractor.PreviewInfo info = OfficePreviewExtractor.extractFromStream(
                new ByteArrayInputStream(zip), "SafeFallback.docx", true);
        assertEquals("SafeFallback", info.headline);
        assertEquals("", info.snippet);
    }

    private byte[] buildZip(String entryName, String content) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry(entryName));
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
