package com.harsh.pdfstudio.paddleocr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class PaddleOcrManagerUnitTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void computeSha256Hex_producesKnownDigest() throws Exception {
        File f = tempFolder.newFile("sample.txt");
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write("abc".getBytes(StandardCharsets.UTF_8));
        }
        String sha = PaddleOcrManager.computeSha256Hex(f);
        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                sha);
    }

    @Test
    public void isEnglishOnly_matchesExpectedProfiles() {
        assertTrue(PaddleOcrManager.isEnglishOnly("English"));
        assertTrue(PaddleOcrManager.isEnglishOnly(null));
        assertFalse(PaddleOcrManager.isEnglishOnly("French"));
    }
}
