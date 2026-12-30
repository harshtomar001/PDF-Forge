package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.ocr.CompanionDistributionConfig;
import com.harsh.pdfstudio.ocr.CompanionPaddleOcrProvider;
import com.harsh.pdfstudio.ocr.OcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngineProvider;
import com.harsh.pdfstudio.ocr.OcrEngineProviders;
import com.harsh.pdfstudio.ocr.OcrEngineType;
import com.harsh.pdfstudio.ocr.PaddleOcrAvailability;
import com.harsh.pdfstudio.ocr.PaddleOcrStatus;
import com.harsh.pdfstudio.ocr.PlayFeaturePaddleOcrProvider;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;

public class OcrProviderDecouplingUnitTest {

    @After
    public void tearDown() {
        OcrEngineProviders.reset();
    }

    @Test
    public void paddleOcrAvailability_containsAllLifecycleStates() {
        PaddleOcrAvailability[] values = PaddleOcrAvailability.values();
        assertEquals(8, values.length);
        assertNotNull(PaddleOcrAvailability.valueOf("NOT_INSTALLED"));
        assertNotNull(PaddleOcrAvailability.valueOf("INSTALL_AVAILABLE"));
        assertNotNull(PaddleOcrAvailability.valueOf("INSTALLING"));
        assertNotNull(PaddleOcrAvailability.valueOf("INSTALLED"));
        assertNotNull(PaddleOcrAvailability.valueOf("MODEL_DOWNLOAD_REQUIRED"));
        assertNotNull(PaddleOcrAvailability.valueOf("READY"));
        assertNotNull(PaddleOcrAvailability.valueOf("INCOMPATIBLE"));
        assertNotNull(PaddleOcrAvailability.valueOf("ERROR"));
    }

    @Test
    public void paddleOcrStatus_helpersReflectLifecycleState() {
        PaddleOcrStatus ready = PaddleOcrStatus.of(PaddleOcrAvailability.READY);
        assertTrue(ready.isReady());
        assertFalse(ready.requiresSetup());

        assertTrue(PaddleOcrStatus.of(PaddleOcrAvailability.NOT_INSTALLED).requiresSetup());
        assertTrue(PaddleOcrStatus.of(PaddleOcrAvailability.INSTALL_AVAILABLE).requiresSetup());
        assertTrue(PaddleOcrStatus.of(PaddleOcrAvailability.INSTALLED).requiresSetup());
        assertTrue(PaddleOcrStatus.of(PaddleOcrAvailability.MODEL_DOWNLOAD_REQUIRED).requiresSetup());

        PaddleOcrStatus incompatible = PaddleOcrStatus.of(PaddleOcrAvailability.INCOMPATIBLE, "Unsupported ABI");
        assertFalse(incompatible.isReady());
        assertFalse(incompatible.requiresSetup());
        assertEquals("Unsupported ABI", incompatible.getMessage());

        PaddleOcrStatus error = PaddleOcrStatus.of(PaddleOcrAvailability.ERROR, "IPC failed");
        assertFalse(error.isReady());
        assertFalse(error.requiresSetup());
        assertEquals("IPC failed", error.getMessage());
    }

    @Test
    public void ocrEngineProviders_defaultsToDefaultProviderAndSupportsOverride() {
        assertTrue(CompanionDistributionConfig.getRoute() == CompanionDistributionConfig.DistributionRoute.PLAY_STORE
                ? OcrEngineProviders.getDefault() instanceof PlayFeaturePaddleOcrProvider
                : OcrEngineProviders.getDefault() instanceof CompanionPaddleOcrProvider);

        OcrEngineProvider fake = new OcrEngineProvider() {
            @NonNull
            @Override
            public OcrEngine createEngine(@NonNull Context context, @NonNull OcrEngineType engineType) throws IOException {
                throw new IOException("stub");
            }

            @NonNull
            @Override
            public PaddleOcrStatus getPaddleOcrStatus(@NonNull Context context, @Nullable String language) {
                return PaddleOcrStatus.of(PaddleOcrAvailability.NOT_INSTALLED);
            }

            @Override
            public boolean isEngineReady(@NonNull Context context, @NonNull OcrEngineType engineType, @Nullable String language) {
                return engineType == OcrEngineType.ML_KIT;
            }

            @Override
            public void preparePaddleOcr(@NonNull Context context, @Nullable String language, @NonNull PreparationListener listener) {
                listener.onFailed("stub");
            }
        };

        OcrEngineProviders.setOverride(fake);
        assertSame(fake, OcrEngineProviders.getDefault());

        OcrEngineProviders.reset();
        assertTrue(CompanionDistributionConfig.getRoute() == CompanionDistributionConfig.DistributionRoute.PLAY_STORE
                ? OcrEngineProviders.getDefault() instanceof PlayFeaturePaddleOcrProvider
                : OcrEngineProviders.getDefault() instanceof CompanionPaddleOcrProvider);
    }
}
