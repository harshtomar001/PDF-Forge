package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.ocr.PaddleOcrModelRepository;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import okhttp3.OkHttpClient;

public class PaddleOcrModelRepositoryUnitTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void inventory_containsFiveDataResourcesAndZeroNativeLibraries() {
        List<PaddleOcrModelRepository.ResourceSpec> specs = PaddleOcrModelRepository.getAllSpecs();
        assertEquals(5, specs.size());
        for (PaddleOcrModelRepository.ResourceSpec spec : specs) {
            assertFalse("External resources must never include .so files",
                    spec.fileName.endsWith(".so") || spec.downloadUrl.endsWith(".so"));
            assertTrue(spec.downloadUrl.startsWith("https://"));
        }
        assertEquals(
                "d2a7720d45a54257208b1e13e36a8479894cb74155a5efe29462512d42f49da9",
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.DET_MODEL_FILE).expectedSha256);
        assertEquals(
                "ef7abd8bd3629ae57ea2c28b425c1bd258a871b93fd2fe7c433946ade9b5d9ea",
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.EN_REC_MODEL_FILE).expectedSha256);
        assertEquals(
                "48fc40f24f6d2a207a2b1091d3437eb3cc3eb6b676dc3ef9c37384005483683b",
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.MULTI_REC_MODEL_FILE).expectedSha256);
        assertEquals(
                "5662df9d2d03f0e8ca0d3b0649d6acbab904b6a14b3d3521463c71c37c668ce3",
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.EN_DICT_FILE).expectedSha256);
        assertEquals(
                "a1c84d9bdb9ab29043c58896224d32941783eb821629618416dcb08f12886492",
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.MULTI_DICT_FILE).expectedSha256);
        assertTrue(PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.EN_DICT_FILE).hasPinnedSha256());
        assertTrue(PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.MULTI_DICT_FILE).hasPinnedSha256());
    }

    @Test
    public void stateMachine_distinguishesFeatureAndModelStatesAndDetectsCorruption() throws Exception {
        File dir = tempFolder.newFolder("paddle_repo");
        PaddleOcrModelRepository repo = new PaddleOcrModelRepository(dir, new OkHttpClient());

        // 1. Feature not installed & models not downloaded
        assertEquals(
                PaddleOcrModelRepository.FeatureAndModelState.FEATURE_NOT_INSTALLED,
                repo.computeFeatureAndModelState(false, "English"));

        // 2. Feature installed, models not downloaded
        assertEquals(
                PaddleOcrModelRepository.FeatureAndModelState.FEATURE_INSTALLED_MODELS_NOT_DOWNLOADED,
                repo.computeFeatureAndModelState(true, "English"));

        // 3. Partial .tmp file is never treated as ready
        File detTmp = new File(dir, PaddleOcrModelRepository.DET_MODEL_FILE + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(detTmp)) {
            fos.write(new byte[1024]);
        }
        assertEquals(
                PaddleOcrModelRepository.ResourceState.PARTIAL,
                repo.inspectResource(PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.DET_MODEL_FILE)).state);
        assertEquals(
                PaddleOcrModelRepository.FeatureAndModelState.MODELS_PARTIALLY_DOWNLOADED,
                repo.computeFeatureAndModelState(true, "English"));
        //noinspection ResultOfMethodCallIgnored
        detTmp.delete();

        // 4. Corrupted .onnx file (wrong SHA-256) is rejected and deleted
        File detBad = new File(dir, PaddleOcrModelRepository.DET_MODEL_FILE);
        try (FileOutputStream fos = new FileOutputStream(detBad)) {
            fos.write(new byte[120_000]);
        }
        assertEquals(
                PaddleOcrModelRepository.ResourceState.VERIFICATION_FAILED,
                repo.inspectResource(PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.DET_MODEL_FILE)).state);
        assertFalse("Corrupted file must be deleted", detBad.exists());
        assertEquals(
                PaddleOcrModelRepository.FeatureAndModelState.MODELS_VERIFICATION_FAILED,
                repo.computeFeatureAndModelState(true, "English"));
    }

    @Test
    public void dictionaryIntegrity_rejectsEmptyTruncatedCorruptedAndTmpFiles() throws Exception {
        File dir = tempFolder.newFolder("paddle_dict_integrity");
        PaddleOcrModelRepository repo = new PaddleOcrModelRepository(dir, new OkHttpClient());
        PaddleOcrModelRepository.ResourceSpec enSpec =
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.EN_DICT_FILE);
        PaddleOcrModelRepository.ResourceSpec multiSpec =
                PaddleOcrModelRepository.findSpec(PaddleOcrModelRepository.MULTI_DICT_FILE);

        // 1. Empty dictionary -> PARTIAL (not ready)
        File enFile = new File(dir, PaddleOcrModelRepository.EN_DICT_FILE);
        try (FileOutputStream fos = new FileOutputStream(enFile)) {
            fos.write(new byte[0]);
        }
        assertEquals(PaddleOcrModelRepository.ResourceState.PARTIAL, repo.inspectResource(enSpec).state);
        assertFalse(repo.isBundleReady("English"));

        // 2. Truncated dictionary (< 190 bytes) -> PARTIAL
        try (FileOutputStream fos = new FileOutputStream(enFile)) {
            fos.write("0\n1\n2\n".getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(PaddleOcrModelRepository.ResourceState.PARTIAL, repo.inspectResource(enSpec).state);

        // 3. Corrupted dictionary (>= 190 bytes, wrong SHA-256) -> VERIFICATION_FAILED & deleted
        byte[] corrupted = new byte[220];
        for (int i = 0; i < corrupted.length; i++) {
            corrupted[i] = 'x';
        }
        try (FileOutputStream fos = new FileOutputStream(enFile)) {
            fos.write(corrupted);
        }
        assertEquals(PaddleOcrModelRepository.ResourceState.VERIFICATION_FAILED, repo.inspectResource(enSpec).state);
        assertFalse("Corrupted dictionary must be removed", enFile.exists());
        assertTrue(repo.hasAnyVerificationFailure());

        // 4. Partial .tmp dictionary is never treated as ready
        File multiTmp = new File(dir, PaddleOcrModelRepository.MULTI_DICT_FILE + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(multiTmp)) {
            fos.write("tmp".getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(PaddleOcrModelRepository.ResourceState.PARTIAL, repo.inspectResource(multiSpec).state);

        // 5. Recovery cleanup clears verification errors and partial files
        assertTrue(repo.deleteAllResources());
        assertFalse(repo.hasAnyVerificationFailure());
        assertFalse(repo.areAllResourcesReady());
    }
}
