package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.ocr.CompanionApkInstaller;
import com.harsh.pdfstudio.ocr.CompanionHandshakeClient;
import com.harsh.pdfstudio.ocr.CompanionOcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngineType;
import com.harsh.pdfstudio.ocr.OcrOptions;
import com.harsh.pdfstudio.ocr.ipc.IPaddleOcrService;
import com.harsh.pdfstudio.ocr.ipc.OcrCompanionCapabilities;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class PaddleOcrSecurityAndFaultInjectionInstrumentedTest {

    @Test
    public void companionApkVerification_rejectsCorruptAndWrongPackageApks() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File corrupt = new File(ctx.getCacheDir(), "corrupt_companion.apk");
        try (FileOutputStream fos = new FileOutputStream(corrupt)) {
            fos.write("not-a-valid-apk".getBytes(StandardCharsets.UTF_8));
        }
        try {
            assertFalse("Corrupt APK must be rejected",
                    CompanionApkInstaller.isExpectedCompanionArchive(ctx, corrupt));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            corrupt.delete();
        }

        // Main app's own APK has valid debug cert, but wrong package name
        File selfApk = new File(ctx.getApplicationInfo().sourceDir);
        assertFalse("Wrong-package APK must be rejected",
                CompanionApkInstaller.isExpectedCompanionArchive(ctx, selfApk));
    }

    @Test
    public void protocolCompatibility_rejectsIncompatibleVersion() {
        OcrCompanionCapabilities incompatible = new OcrCompanionCapabilities(
                2, 2, 2L, "2.0.0", true, new String[]{"x86_64"}, new String[]{"English"});
        assertFalse(incompatible.isCompatibleWithClient(OcrIpcConstants.PROTOCOL_VERSION));
    }

    @Test
    public void oversizedImage_isRejectedByCompanionWithoutLeakingTempFiles() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        if (!CompanionHandshakeClient.isCompanionInstalled(ctx)) {
            return;
        }
        Bitmap oversized = Bitmap.createBitmap(4200, 64, Bitmap.Config.ARGB_8888);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<IOException> errRef = new AtomicReference<>();

        try (CompanionOcrEngine engine = new CompanionOcrEngine()) {
            OcrOptions opts = new OcrOptions(
                    OcrEngineType.PADDLE_OCR, "English", "Plain Text (.txt)", "All Pages", false, false);
            engine.recognizePageAsync(ctx, oversized, opts, new OcrEngine.PageCallback() {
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
            assertTrue("Timed out waiting for oversized rejection", latch.await(30, TimeUnit.SECONDS));
        } finally {
            oversized.recycle();
        }

        assertNotNull("Oversized image must produce an error", errRef.get());
        assertTrue("Expected dimension rejection, got: " + errRef.get().getMessage(),
                errRef.get().getMessage() != null
                        && errRef.get().getMessage().contains("Unsupported image dimensions"));

        File tmpDir = new File(ctx.getCacheDir(), "ocr_ipc_tmp");
        File[] remaining = tmpDir.exists() ? tmpDir.listFiles() : null;
        assertTrue("Temp IPC directory must have 0 leaked files", remaining == null || remaining.length == 0);
    }

    @Test
    public void cancellationDuringOcr_cleansUpTempFilesImmediately() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        if (!CompanionHandshakeClient.isCompanionInstalled(ctx)) {
            return;
        }
        Bitmap bmp = Bitmap.createBitmap(320, 120, Bitmap.Config.ARGB_8888);
        try (CompanionOcrEngine engine = new CompanionOcrEngine()) {
            OcrOptions opts = new OcrOptions(
                    OcrEngineType.PADDLE_OCR, "English", "Plain Text (.txt)", "All Pages", false, false);
            engine.recognizePageAsync(ctx, bmp, opts, new OcrEngine.PageCallback() {
                @Override
                public void onSuccess(@NonNull String text) {
                }

                @Override
                public void onError(@NonNull IOException error) {
                }
            });
            engine.cancel();
        } finally {
            bmp.recycle();
        }

        Thread.sleep(300);
        File tmpDir = new File(ctx.getCacheDir(), "ocr_ipc_tmp");
        File[] remaining = tmpDir.exists() ? tmpDir.listFiles() : null;
        assertTrue("Cancelled OCR must not leave temp files", remaining == null || remaining.length == 0);
    }

    @Test
    public void signingIdentityVerifier_rejectsUnauthorizedPackageAndMismatchedCerts() {
        Context targetCtx = ApplicationProvider.getApplicationContext();
        assertFalse("Unexpected package name must be rejected for current UID",
                com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier.verifyCallingUid(
                        targetCtx,
                        android.os.Process.myUid(),
                        "com.evil.unauthorized"));
        assertFalse("Invalid UID must be rejected",
                com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier.verifyCallingUid(
                        targetCtx,
                        -1,
                        OcrIpcConstants.MAIN_APP_PACKAGE_NAME));
        assertFalse("System package with different signing cert must be rejected",
                com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier.verifyPackageMatchesSelf(
                        targetCtx,
                        "com.android.settings"));
    }
}
