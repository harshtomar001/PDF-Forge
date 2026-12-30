package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@link OcrEngine} backed by the on-demand {@code :paddleocr_feature} dynamic module,
 * with local {@link MlKitOcrEngine} routing for Hindi/Devanagari.
 */
public final class PlayFeatureOcrEngine implements OcrEngine {

    private static final Set<PlayFeatureOcrEngine> ACTIVE_ENGINES = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger IN_FLIGHT_COUNT = new AtomicInteger(0);
    private static final AtomicBoolean REMOVAL_IN_PROGRESS = new AtomicBoolean(false);
    private static final Object IN_FLIGHT_LOCK = new Object();

    private final PlayFeaturePaddleOcrInstaller installer;
    @Nullable
    private PlayFeatureOcrEntryPoint featureEntryPoint;
    @Nullable
    private MlKitOcrEngine localDevanagariEngine;
    private volatile boolean cancelled = false;

    public PlayFeatureOcrEngine(@NonNull PlayFeaturePaddleOcrInstaller installer) {
        this.installer = installer;
        ACTIVE_ENGINES.add(this);
    }

    public static boolean isRemovalBlockingOcr() {
        return REMOVAL_IN_PROGRESS.get();
    }

    public static void beginBundleRemovalAndReleaseAll(long waitTimeoutMs) {
        REMOVAL_IN_PROGRESS.set(true);
        for (PlayFeatureOcrEngine engine : ACTIVE_ENGINES) {
            engine.cancelled = true;
        }
        long deadline = System.currentTimeMillis() + Math.max(0L, waitTimeoutMs);
        synchronized (IN_FLIGHT_LOCK) {
            while (IN_FLIGHT_COUNT.get() > 0) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0L) {
                    break;
                }
                try {
                    IN_FLIGHT_LOCK.wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        for (PlayFeatureOcrEngine engine : ACTIVE_ENGINES) {
            engine.close();
        }
        ACTIVE_ENGINES.clear();
    }

    public static void endBundleRemoval() {
        REMOVAL_IN_PROGRESS.set(false);
    }

    @Override
    public String recognizePage(Context context, Bitmap bitmap, OcrOptions options) throws IOException {
        String language = options != null ? options.getLanguage() : "English";
        if ("Hindi".equalsIgnoreCase(language)) {
            return getLocalDevanagariEngine().recognizePage(context, bitmap, options);
        }
        if (REMOVAL_IN_PROGRESS.get() || cancelled) {
            throw new IOException("PaddleOCR bundle is being removed");
        }
        if (!new PaddleOcrModelRepository(context).areAllResourcesReady()) {
            throw new IOException("PaddleOCR bundle resources are not verified or downloaded");
        }
        IN_FLIGHT_COUNT.incrementAndGet();
        try {
            if (REMOVAL_IN_PROGRESS.get() || cancelled) {
                throw new IOException("PaddleOCR bundle is being removed");
            }
            PlayFeatureOcrEntryPoint entry = getOrLoadFeatureEntryPoint(context);
            boolean enhance = options == null || options.isEnhanceContrast();
            boolean binarize = options != null && options.isBinarizeScan();
            return entry.recognizePage(context, bitmap, language, enhance, binarize);
        } finally {
            synchronized (IN_FLIGHT_LOCK) {
                IN_FLIGHT_COUNT.decrementAndGet();
                IN_FLIGHT_LOCK.notifyAll();
            }
        }
    }

    private synchronized PlayFeatureOcrEntryPoint getOrLoadFeatureEntryPoint(@NonNull Context context)
            throws IOException {
        if (featureEntryPoint == null) {
            featureEntryPoint = installer.loadFeatureEntryPoint(context);
        }
        return featureEntryPoint;
    }

    private synchronized MlKitOcrEngine getLocalDevanagariEngine() {
        if (localDevanagariEngine == null) {
            localDevanagariEngine = new MlKitOcrEngine();
        }
        return localDevanagariEngine;
    }

    @Override
    public synchronized void close() {
        ACTIVE_ENGINES.remove(this);
        if (featureEntryPoint != null) {
            featureEntryPoint.close();
            featureEntryPoint = null;
        }
        if (localDevanagariEngine != null) {
            localDevanagariEngine.close();
            localDevanagariEngine = null;
        }
    }
}
