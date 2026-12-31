package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.ocr.PaddleOcrBundleState;
import com.harsh.pdfstudio.ocr.PaddleOcrModelRepository;
import com.harsh.pdfstudio.ocr.PlayFeatureOcrEngine;
import com.harsh.pdfstudio.ocr.PlayFeaturePaddleOcrProvider;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import okhttp3.OkHttpClient;

public class PaddleOcrBundleStateUnitTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void resolveBundleState_coversAllSevenUnifiedStatesAndRemovalPendingHonesty() {
        assertEquals(
                PaddleOcrBundleState.NOT_INSTALLED,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        false, false, false, false, false, false, false, null));

        assertEquals(
                PaddleOcrBundleState.INSTALLING,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        false, false, false, false, true, false, false, null));

        assertEquals(
                PaddleOcrBundleState.DOWNLOADING_RESOURCES,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        true, false, false, false, false, true, false, null));

        assertEquals(
                PaddleOcrBundleState.READY,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        true, false, true, false, false, false, false, null));

        assertEquals(
                PaddleOcrBundleState.REMOVING,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        true, false, true, false, false, false, true, null));

        // Critical: while Play Feature is still installed, models are missing, and uninstall is pending,
        // bundle state MUST be REMOVAL_PENDING, never NOT_INSTALLED.
        assertEquals(
                PaddleOcrBundleState.REMOVAL_PENDING,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        true, true, false, false, false, false, false, null));

        // Once models are recovered while uninstall is still pending, stale removal state
        // must not override READY.
        assertEquals(
                PaddleOcrBundleState.READY,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        true, true, true, false, false, false, false, null));

        // Once Play actually removes the split (featureInstalled = false), state becomes NOT_INSTALLED.
        assertEquals(
                PaddleOcrBundleState.NOT_INSTALLED,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        false, true, false, false, false, false, false, null));

        assertEquals(
                PaddleOcrBundleState.ERROR,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        true, false, false, true, false, false, false, null));

        assertEquals(
                PaddleOcrBundleState.ERROR,
                PlayFeaturePaddleOcrProvider.resolveBundleState(
                        false, false, false, false, false, false, false, "Network failure"));
    }

    @Test
    public void repository_areAllResourcesReadyRequiresAllFiveFilesAndDeleteCleansDirectory() throws Exception {
        File dir = tempFolder.newFolder("paddle_bundle_repo");
        PaddleOcrModelRepository repo = new PaddleOcrModelRepository(dir, new OkHttpClient());

        assertFalse(repo.areAllResourcesReady());

        // Write only English dictionary (not all 5)
        try (FileOutputStream fos = new FileOutputStream(new File(dir, PaddleOcrModelRepository.EN_DICT_FILE))) {
            fos.write("a\nb\nc\n".getBytes(StandardCharsets.UTF_8));
        }
        assertFalse(repo.areAllResourcesReady());

        // Also leave a .tmp file and a dummy file to verify deleteAllResources cleans everything
        try (FileOutputStream fos = new FileOutputStream(new File(dir, "partial.tmp"))) {
            fos.write("tmp".getBytes(StandardCharsets.UTF_8));
        }
        assertTrue(new File(dir, "partial.tmp").exists());

        assertTrue(repo.deleteAllResources());
        assertEquals(0L, repo.getTotalDownloadedBytes());
        assertFalse(dir.exists());
    }

    @Test
    public void removalCoordinator_blocksNewOcrDuringRemovalAndRestoresAfterwards() {
        assertFalse(PlayFeatureOcrEngine.isRemovalBlockingOcr());
        PlayFeatureOcrEngine.beginBundleRemovalAndReleaseAll(0L);
        assertTrue(PlayFeatureOcrEngine.isRemovalBlockingOcr());
        PlayFeatureOcrEngine.endBundleRemoval();
        assertFalse(PlayFeatureOcrEngine.isRemovalBlockingOcr());
    }

    @Test
    public void decidePreparation_handlesReinstallCasesAndDuplicateGuards() {
        // Case A: Feature installed, no pending uninstall -> reuse feature & download models
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.REUSE_INSTALLED_FEATURE,
                PlayFeaturePaddleOcrProvider.decidePreparation(true, false, false, false, false));

        // Case B: Feature still installed AND uninstall pending -> reuse feature & recover models
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.REUSE_INSTALLED_FEATURE,
                PlayFeaturePaddleOcrProvider.decidePreparation(true, true, false, false, false));

        // Case C: Feature removed (even if stale uninstallPending flag passed) -> fresh install
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.PROCEED_FRESH_INSTALL,
                PlayFeaturePaddleOcrProvider.decidePreparation(false, false, false, false, false));
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.PROCEED_FRESH_INSTALL,
                PlayFeaturePaddleOcrProvider.decidePreparation(false, true, false, false, false));

        // Duplicate/concurrent guards
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.BLOCKED_ALREADY_IN_FLIGHT,
                PlayFeaturePaddleOcrProvider.decidePreparation(false, false, true, false, false));
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.BLOCKED_ALREADY_IN_FLIGHT,
                PlayFeaturePaddleOcrProvider.decidePreparation(true, false, false, true, false));
        assertEquals(
                PlayFeaturePaddleOcrProvider.PreparationDecision.BLOCKED_REMOVAL_IN_PROGRESS,
                PlayFeaturePaddleOcrProvider.decidePreparation(true, false, false, false, true));
    }
}
