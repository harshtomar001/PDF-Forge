package com.harsh.pdfstudio.paddleocr;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import ai.onnxruntime.OrtEnvironment;

@RunWith(AndroidJUnit4.class)
public class OnnxDynamicLoadPocInstrumentedTest {

    @Test
    public void systemLoadFromAppPrivateStorage_initializesOrtEnvironment() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File pocDir = new File(ctx.getFilesDir(), "ort_poc");
        if (!pocDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            pocDir.mkdirs();
        }
        File targetSo = new File(pocDir, "libonnxruntime.so");

        // Stage libonnxruntime.so into app-private storage (simulating verified download)
        String sourceApk = ctx.getApplicationInfo().sourceDir;
        String entryName = "lib/" + android.os.Build.SUPPORTED_ABIS[0] + "/libonnxruntime.so";
        try (ZipFile zip = new ZipFile(sourceApk)) {
            ZipEntry entry = zip.getEntry(entryName);
            assertNotNull("Expected " + entryName + " in APK", entry);
            try (InputStream is = zip.getInputStream(entry);
                 FileOutputStream fos = new FileOutputStream(targetSo)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                }
                fos.flush();
            }
        }
        // Mark read-only before loading
        //noinspection ResultOfMethodCallIgnored
        targetSo.setReadOnly();

        try {
            System.load(targetSo.getAbsolutePath());
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            assertNotNull(env);
            String version = env.getVersion();
            assertNotNull(version);
            assertTrue("Expected ORT version 1.23.x, got: " + version, version.startsWith("1.23"));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            targetSo.delete();
        }
    }
}
