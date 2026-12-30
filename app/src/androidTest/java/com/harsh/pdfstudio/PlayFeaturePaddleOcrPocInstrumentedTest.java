package com.harsh.pdfstudio;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.play.core.splitinstall.SplitInstallSessionState;
import com.harsh.pdfstudio.ocr.MlKitOcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngineType;
import com.harsh.pdfstudio.ocr.OcrOptions;
import com.harsh.pdfstudio.ocr.PaddleOcrBundleState;
import com.harsh.pdfstudio.ocr.PaddleOcrModelRepository;
import com.harsh.pdfstudio.ocr.PlayFeatureOcrEngine;
import com.harsh.pdfstudio.ocr.PlayFeatureOcrEntryPoint;
import com.harsh.pdfstudio.ocr.PlayFeaturePaddleOcrInstaller;
import com.harsh.pdfstudio.ocr.PlayFeaturePaddleOcrProvider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class PlayFeaturePaddleOcrPocInstrumentedTest {

    private static Bitmap createTextBitmap(String text) {
        Bitmap bmp = Bitmap.createBitmap(900, 260, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTextSize(64f);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        canvas.drawText(text, 48f, 150f, paint);
        return bmp;
    }

    @Test
    public void playFeature_installsLoadsNativeLibsAndExecutesRealInference() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        PlayFeaturePaddleOcrInstaller installer = new PlayFeaturePaddleOcrInstaller(ctx);

        if (!installer.isFeatureInstalled()) {
            CountDownLatch installLatch = new CountDownLatch(1);
            AtomicBoolean installed = new AtomicBoolean(false);
            AtomicReference<String> errRef = new AtomicReference<>();

            installer.requestInstall(ctx, new PlayFeaturePaddleOcrInstaller.InstallCallback() {
                @Override
                public void onProgress(int percent, int sessionStatus) {
                }

                @Override
                public void onRequiresUserConfirmation(@NonNull SplitInstallSessionState state) {
                    errRef.set("Requires user confirmation");
                    installLatch.countDown();
                }

                @Override
                public void onInstalled() {
                    installed.set(true);
                    installLatch.countDown();
                }

                @Override
                public void onCanceled() {
                    errRef.set("Canceled");
                    installLatch.countDown();
                }

                @Override
                public void onFailed(int errorCode, @NonNull String message) {
                    errRef.set(message);
                    installLatch.countDown();
                }
            });

            assertTrue("SplitInstall timed out", installLatch.await(60, TimeUnit.SECONDS));
            if (!installed.get()) {
                // When not installed via Play Store or bundletool --local-testing, verify clean failure
                try {
                    installer.loadFeatureEntryPoint(ctx);
                } catch (IOException expected) {
                    assertTrue(expected.getMessage() != null);
                    return;
                }
            }
        }

        Bitmap bmp = createTextBitmap("PDF FORGE 2026");
        try (PlayFeatureOcrEntryPoint entry = installer.loadFeatureEntryPoint(ctx)) {
            assertNotNull(entry);
            entry.prepareModelsBlocking(ctx, "English", null);
            assertTrue(entry.isModelBundleReady(ctx, "English"));
            String text = entry.recognizePage(ctx, bmp, "English", true, false);
            assertNotNull(text);
            String upper = text.toUpperCase(Locale.ROOT);
            assertTrue("Expected PDF or FORGE or 2026 in feature OCR output, got: " + text,
                    upper.contains("PDF") || upper.contains("FORGE") || upper.contains("2026"));
        } finally {
            bmp.recycle();
            installer.release();
        }
    }

    @Test
    public void unifiedBundle_downloadsAllFiveModels_runsRealOcr_andReleasesOnDelete() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        PlayFeaturePaddleOcrInstaller installer = new PlayFeaturePaddleOcrInstaller(ctx);
        Assume.assumeTrue(
                "Requires paddleocr_feature split installed (skipped in sideloaded base-only debug)",
                installer.isFeatureInstalled());

        PaddleOcrModelRepository repo = new PaddleOcrModelRepository(ctx);
        repo.downloadAllResourcesBlocking(null);
        assertTrue("All 5 PaddleOCR resources must be verified", repo.areAllResourcesReady());

        PlayFeaturePaddleOcrProvider provider = new PlayFeaturePaddleOcrProvider();
        assertEquals(PaddleOcrBundleState.READY, provider.getBundleState(ctx));

        Bitmap paddleBmp = createTextBitmap("PDF FORGE OCR 2026");
        Bitmap mlkitBmp = createTextBitmap("PDF FORGE MLKIT 2026");
        PlayFeatureOcrEngine engine = new PlayFeatureOcrEngine(installer);
        OcrOptions paddleEn = new OcrOptions(OcrEngineType.PADDLE_OCR, "English", "Plain Text", "All Pages", true, false);
        OcrOptions mlKitEn = new OcrOptions(OcrEngineType.ML_KIT, "English", "Plain Text", "All Pages", true, false);
        OcrOptions mlKitHi = new OcrOptions(OcrEngineType.ML_KIT, "Hindi", "Plain Text", "All Pages", true, false);
        try {
            String paddleOut = engine.recognizePage(ctx, paddleBmp, paddleEn);
            assertNotNull(paddleOut);
            String upper = paddleOut.toUpperCase(Locale.ROOT);
            assertTrue("Expected PDF/FORGE/OCR/2026 in output, got: " + paddleOut,
                    upper.contains("PDF") || upper.contains("FORGE") || upper.contains("OCR") || upper.contains("2026"));

            MlKitOcrEngine mlKit = new MlKitOcrEngine();
            try {
                String mlkitOut = mlKit.recognizePage(ctx, mlkitBmp, mlKitEn);
                assertNotNull(mlkitOut);
                assertTrue("Expected ML Kit English text", !mlkitOut.trim().isEmpty());

                // Verify Hindi ML Kit routing does not fail even during/after PaddleOCR
                String hindiOut = engine.recognizePage(ctx, mlkitBmp, mlKitHi);
                assertNotNull(hindiOut);
            } finally {
                mlKit.close();
            }

            // Simulate bundle deletion lifecycle: block new OCR, release ONNX, delete 5 files
            PlayFeatureOcrEngine.beginBundleRemovalAndReleaseAll(2000L);
            try {
                try {
                    engine.recognizePage(ctx, paddleBmp, paddleEn);
                    fail("Expected IOException while bundle removal is in progress");
                } catch (IOException expected) {
                    assertTrue(expected.getMessage() != null);
                }
                assertTrue(repo.deleteAllResources());
                assertFalse(repo.areAllResourcesReady());
            } finally {
                PlayFeatureOcrEngine.endBundleRemoval();
            }
        } finally {
            engine.close();
            paddleBmp.recycle();
            mlkitBmp.recycle();
            installer.release();
        }
    }

    @Test
    public void installedFeature_runsChineseInference() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        PlayFeaturePaddleOcrInstaller installer = new PlayFeaturePaddleOcrInstaller(ctx);
        Assume.assumeTrue(
                "Requires paddleocr_feature split installed (skipped in sideloaded base-only debug)",
                installer.isFeatureInstalled());

        PaddleOcrModelRepository repo = new PaddleOcrModelRepository(ctx);
        repo.downloadAllResourcesBlocking(null);
        assertTrue(repo.areAllResourcesReady());

        Bitmap zhBmp = createTextBitmap("中文测试 2026");
        PlayFeatureOcrEngine engine = new PlayFeatureOcrEngine(installer);
        try {
            String zhOut = engine.recognizePage(
                    ctx,
                    zhBmp,
                    new OcrOptions(OcrEngineType.PADDLE_OCR, "Chinese", "Plain Text", "All Pages", true, false));
            assertNotNull(zhOut);
            assertFalse("Expected non-empty Chinese OCR output", zhOut.trim().isEmpty());
        } finally {
            engine.close();
            zhBmp.recycle();
            installer.release();
        }
    }

    @Test
    public void hindiMlKit_worksWithoutPaddleOcrFeature() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        Bitmap bmp = createTextBitmap("PDF FORGE MLKIT 2026");
        MlKitOcrEngine mlKit = new MlKitOcrEngine();
        try {
            String enOut = mlKit.recognizePage(
                    ctx,
                    bmp,
                    new OcrOptions(OcrEngineType.ML_KIT, "English", "Plain Text", "All Pages", true, false));
            assertNotNull(enOut);
            assertFalse("Expected non-empty ML Kit English output", enOut.trim().isEmpty());

            String hindiOut = mlKit.recognizePage(
                    ctx,
                    bmp,
                    new OcrOptions(OcrEngineType.ML_KIT, "Hindi", "Plain Text", "All Pages", true, false));
            assertNotNull(hindiOut);
        } finally {
            mlKit.close();
            bmp.recycle();
        }
    }
}
