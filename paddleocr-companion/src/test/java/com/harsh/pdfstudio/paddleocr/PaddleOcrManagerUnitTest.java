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

    @Test
    public void deleteManagedModels_deletesOnlyManagedFilesAndIsIdempotent() throws Exception {
        File modelDir = tempFolder.newFolder("ocr_models");
        PaddleOcrManager manager = new PaddleOcrManager(modelDir);

        // Repeated deletion when empty succeeds cleanly
        assertTrue(manager.deleteManagedModels());

        String[] managed = {
                PaddleOcrManager.DET_MODEL_FILE,
                PaddleOcrManager.EN_REC_MODEL_FILE,
                PaddleOcrManager.MULTI_REC_MODEL_FILE,
                PaddleOcrManager.EN_DICT_FILE,
                PaddleOcrManager.MULTI_DICT_FILE,
                PaddleOcrManager.DET_MODEL_FILE + ".tmp"
        };
        for (String name : managed) {
            try (FileOutputStream fos = new FileOutputStream(new File(modelDir, name))) {
                fos.write("data".getBytes(StandardCharsets.UTF_8));
            }
            assertTrue(new File(modelDir, name).exists());
        }

        // Unrelated file in same parent must not be deleted
        File unrelated = new File(modelDir, "custom_keep.txt");
        try (FileOutputStream fos = new FileOutputStream(unrelated)) {
            fos.write("keep".getBytes(StandardCharsets.UTF_8));
        }

        assertTrue(manager.deleteManagedModels());
        for (String name : managed) {
            assertFalse(new File(modelDir, name).exists());
        }
        assertTrue(unrelated.exists());

        // Repeated deletion remains idempotent
        assertTrue(manager.deleteManagedModels());
    }
}
