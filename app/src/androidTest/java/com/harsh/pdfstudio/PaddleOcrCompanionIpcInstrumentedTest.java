package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.ocr.CompanionHandshakeClient;
import com.harsh.pdfstudio.ocr.CompanionOcrEngine;
import com.harsh.pdfstudio.ocr.CompanionPaddleOcrProvider;
import com.harsh.pdfstudio.ocr.OcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngineProvider;
import com.harsh.pdfstudio.ocr.OcrEngineType;
import com.harsh.pdfstudio.ocr.OcrOptions;
import com.harsh.pdfstudio.ocr.PaddleOcrAvailability;
import com.harsh.pdfstudio.ocr.PaddleOcrStatus;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class PaddleOcrCompanionIpcInstrumentedTest {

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
    public void mlKitAndHindi_workEvenWithoutCompanionDependency() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        CompanionPaddleOcrProvider provider = new CompanionPaddleOcrProvider();
        assertTrue(provider.isEngineReady(ctx, OcrEngineType.ML_KIT, "English"));
        assertTrue(provider.isEngineReady(ctx, OcrEngineType.PADDLE_OCR, "Hindi"));
        assertEquals(PaddleOcrAvailability.READY, provider.getPaddleOcrStatus(ctx, "Hindi").getAvailability());

        Bitmap bmp = createTextBitmap("HELLO 123");
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> outText = new AtomicReference<>("");
        AtomicReference<IOException> outErr = new AtomicReference<>();

        try (OcrEngine engine = provider.createEngine(ctx, OcrEngineType.ML_KIT)) {
            OcrOptions opts = new OcrOptions(OcrEngineType.ML_KIT, "English", "Plain Text (.txt)", "All Pages", true, false);
            engine.recognizePageAsync(ctx, bmp, opts, new OcrEngine.PageCallback() {
                @Override
                public void onSuccess(@NonNull String text) {
                    outText.set(text);
                    latch.countDown();
                }

                @Override
                public void onError(@NonNull IOException error) {
                    outErr.set(error);
                    latch.countDown();
                }
            });
            assertTrue("ML Kit timed out", latch.await(30, TimeUnit.SECONDS));
        } finally {
            bmp.recycle();
        }
        if (outErr.get() != null) {
            throw outErr.get();
        }
        assertTrue("Expected HELLO in ML Kit output, got: " + outText.get(),
                outText.get().toUpperCase(Locale.ROOT).contains("HELLO"));
    }

    @Test
    public void companionHandshake_andRemotePaddleOcr_succeedAcrossProcesses() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        if (!CompanionHandshakeClient.isCompanionInstalled(ctx)) {
            // If companion APK is not installed in this run, verify clean NOT_INSTALLED status
            CompanionPaddleOcrProvider provider = new CompanionPaddleOcrProvider();
            PaddleOcrStatus status = provider.getPaddleOcrStatus(ctx, "English");
            assertEquals(PaddleOcrAvailability.NOT_INSTALLED, status.getAvailability());
            return;
        }

        assertTrue("Companion signing cert must match main app",
                SigningIdentityVerifier.verifyPackageMatchesSelf(ctx, OcrIpcConstants.COMPANION_PACKAGE_NAME));

        // 1. Verify Handshake
        CountDownLatch hsLatch = new CountDownLatch(1);
        AtomicReference<CompanionHandshakeClient.HandshakeResult> hsRef = new AtomicReference<>();
        CompanionHandshakeClient.checkHandshakeAsync(ctx, result -> {
            hsRef.set(result);
            hsLatch.countDown();
        });
        assertTrue("Handshake timed out", hsLatch.await(15, TimeUnit.SECONDS));
        CompanionHandshakeClient.HandshakeResult hs = hsRef.get();
        assertNotNull(hs);
        assertEquals(CompanionHandshakeClient.HandshakeState.COMPATIBLE, hs.state);
        assertNotNull(hs.capabilities);
        assertTrue(hs.capabilities.isOcrEngineReady());
        assertEquals(OcrIpcConstants.PROTOCOL_VERSION, hs.capabilities.getProtocolVersion());

        // 2. Prepare Models (downloads & verifies HuggingFace SHA-256)
        CompanionPaddleOcrProvider provider = new CompanionPaddleOcrProvider();
        CountDownLatch prepLatch = new CountDownLatch(1);
        AtomicBoolean prepReady = new AtomicBoolean(false);
        AtomicReference<String> prepError = new AtomicReference<>();
        provider.preparePaddleOcr(ctx, "English", new OcrEngineProvider.PreparationListener() {
            @Override
            public void onProgress(int percent) {
            }

            @Override
            public void onReady() {
                prepReady.set(true);
                prepLatch.countDown();
            }

            @Override
            public void onFailed(@NonNull String error) {
                prepError.set(error);
                prepLatch.countDown();
            }
        });
        assertTrue("Model preparation timed out", prepLatch.await(180, TimeUnit.SECONDS));
        assertTrue("Model preparation failed: " + prepError.get(), prepReady.get());
        assertEquals(PaddleOcrAvailability.READY, provider.getPaddleOcrStatus(ctx, "English").getAvailability());

        // 3. Execute Remote OCR over ParcelFileDescriptor
        Bitmap bmp = createTextBitmap("PDF FORGE 2026");
        CountDownLatch ocrLatch = new CountDownLatch(1);
        AtomicReference<String> ocrText = new AtomicReference<>("");
        AtomicReference<IOException> ocrErr = new AtomicReference<>();
        AtomicBoolean sawProgress = new AtomicBoolean(false);

        try (OcrEngine engine = provider.createEngine(ctx, OcrEngineType.PADDLE_OCR)) {
            assertTrue(engine instanceof CompanionOcrEngine);
            OcrOptions opts = new OcrOptions(OcrEngineType.PADDLE_OCR, "English", "Plain Text (.txt)", "All Pages", true, false);
            engine.recognizePageAsync(ctx, bmp, opts, new OcrEngine.PageCallback() {
                @Override
                public void onProgress(int percent) {
                    sawProgress.set(true);
                }

                @Override
                public void onSuccess(@NonNull String text) {
                    ocrText.set(text);
                    ocrLatch.countDown();
                }

                @Override
                public void onError(@NonNull IOException error) {
                    ocrErr.set(error);
                    ocrLatch.countDown();
                }
            });
            assertTrue("Remote OCR timed out", ocrLatch.await(60, TimeUnit.SECONDS));
        } finally {
            bmp.recycle();
        }
        if (ocrErr.get() != null) {
            throw ocrErr.get();
        }
        android.util.Log.i("PaddleOcrAudit", "WEBSITE_ENGLISH_OCR_OUTPUT=" + ocrText.get());
        String normalized = ocrText.get().toUpperCase(Locale.ROOT);
        assertTrue("Expected PDF or FORGE in PaddleOCR output, got: " + ocrText.get(),
                normalized.contains("PDF") || normalized.contains("FORGE") || normalized.contains("2026"));
        assertTrue("Expected progress callbacks", sawProgress.get());

        // 4. Verify no temp IPC files leaked
        File tmpDir = new File(ctx.getCacheDir(), "ocr_ipc_tmp");
        File[] remaining = tmpDir.exists() ? tmpDir.listFiles() : null;
        assertTrue("Temp IPC directory should be empty", remaining == null || remaining.length == 0);
    }

    @Test
    public void companionOcrEngine_hindiRoutesToLocalMlKit() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        CompanionPaddleOcrProvider provider = new CompanionPaddleOcrProvider();
        Bitmap bmp = createTextBitmap("TEST");
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<IOException> errRef = new AtomicReference<>();

        try (OcrEngine engine = provider.createEngine(ctx, OcrEngineType.PADDLE_OCR)) {
            OcrOptions opts = new OcrOptions(OcrEngineType.PADDLE_OCR, "Hindi", "Plain Text (.txt)", "All Pages", true, false);
            engine.recognizePageAsync(ctx, bmp, opts, new OcrEngine.PageCallback() {
                @Override
                public void onSuccess(@NonNull String text) {
                    latch.countDown();
                }

                @Override
                public void onError(@NonNull IOException error) {
                    errRef.set(error);
                    latch.countDown();
                }
            });
            assertTrue(latch.await(30, TimeUnit.SECONDS));
        } finally {
            bmp.recycle();
        }
        assertFalse("Hindi routing should succeed locally without error: " + errRef.get(),
                errRef.get() != null);
    }

    @Test
    public void companionHandshake_andRemoteChinesePaddleOcr_succeedsAcrossProcesses() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        Assume.assumeTrue("Companion APK must be installed",
                CompanionHandshakeClient.isCompanionInstalled(ctx));

        CompanionPaddleOcrProvider provider = new CompanionPaddleOcrProvider();
        CountDownLatch prepLatch = new CountDownLatch(1);
        AtomicBoolean prepReady = new AtomicBoolean(false);
        AtomicReference<String> prepError = new AtomicReference<>();
        provider.preparePaddleOcr(ctx, "Chinese", new OcrEngineProvider.PreparationListener() {
            @Override
            public void onProgress(int percent) {
            }

            @Override
            public void onReady() {
                prepReady.set(true);
                prepLatch.countDown();
            }

            @Override
            public void onFailed(@NonNull String error) {
                prepError.set(error);
                prepLatch.countDown();
            }
        });
        assertTrue("Chinese model preparation timed out", prepLatch.await(180, TimeUnit.SECONDS));
        assertTrue("Chinese model preparation failed: " + prepError.get(), prepReady.get());

        Bitmap bmp = createTextBitmap("中文测试 2026");
        CountDownLatch ocrLatch = new CountDownLatch(1);
        AtomicReference<String> ocrText = new AtomicReference<>("");
        AtomicReference<IOException> ocrErr = new AtomicReference<>();

        try (OcrEngine engine = provider.createEngine(ctx, OcrEngineType.PADDLE_OCR)) {
            OcrOptions opts = new OcrOptions(OcrEngineType.PADDLE_OCR, "Chinese", "Plain Text (.txt)", "All Pages", true, false);
            engine.recognizePageAsync(ctx, bmp, opts, new OcrEngine.PageCallback() {
                @Override
                public void onSuccess(@NonNull String text) {
                    ocrText.set(text);
                    ocrLatch.countDown();
                }

                @Override
                public void onError(@NonNull IOException error) {
                    ocrErr.set(error);
                    ocrLatch.countDown();
                }
            });
            assertTrue("Remote Chinese OCR timed out", ocrLatch.await(60, TimeUnit.SECONDS));
        } finally {
            bmp.recycle();
        }
        if (ocrErr.get() != null) {
            throw ocrErr.get();
        }
        android.util.Log.i("PaddleOcrAudit", "WEBSITE_CHINESE_OCR_OUTPUT=" + ocrText.get());
        assertFalse("Expected non-empty Chinese OCR output", ocrText.get().trim().isEmpty());
    }
}
