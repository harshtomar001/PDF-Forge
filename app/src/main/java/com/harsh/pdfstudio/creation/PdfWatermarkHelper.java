package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;

import androidx.core.content.FileProvider;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import com.tom_roush.pdfbox.util.Matrix;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;

/**
 * Applies percentage-positioned Text or Image watermarks onto either a single selected PDF page
 * or every page of the PDF, preserving relative placement across heterogeneous page sizes.
 */
public class PdfWatermarkHelper {

    public enum WatermarkType {
        TEXT, IMAGE
    }

    public enum PositionPreset {
        TOP_LEFT(0.08f, 0.08f),
        TOP_CENTER(0.50f, 0.08f),
        TOP_RIGHT(0.92f, 0.08f),
        MIDDLE_LEFT(0.08f, 0.50f),
        CENTER(0.50f, 0.50f),
        MIDDLE_RIGHT(0.92f, 0.50f),
        BOTTOM_LEFT(0.08f, 0.92f),
        BOTTOM_CENTER(0.50f, 0.92f),
        BOTTOM_RIGHT(0.92f, 0.92f),
        CUSTOM(0.50f, 0.50f);

        public final float defaultXRatio;
        public final float defaultYRatio;

        PositionPreset(float defaultXRatio, float defaultYRatio) {
            this.defaultXRatio = defaultXRatio;
            this.defaultYRatio = defaultYRatio;
        }
    }

    public static class Options {
        public WatermarkType type = WatermarkType.TEXT;
        public String text = "CONFIDENTIAL";
        public Uri imageUri = null;
        public float fontSizePt = 28f;
        public float imageWidthPercent = 0.30f; // 30% of visual page width
        public int colorInt = Color.parseColor("#2563EB");
        public float opacity = 0.35f; // 0.1f..1.0f
        public float rotationDegrees = -30f;
        public PositionPreset positionPreset = PositionPreset.CENTER;
        public float xRatio = 0.50f;
        public float yRatio = 0.50f;
        public boolean applyToAllPages = true;
        public int targetPageIndex = 0; // 0-based when applyToAllPages == false
    }

    public interface ProgressCallback {
        void onPageProcessed(int pagesDone, int totalPages);
        default void onSaving() {}
    }

    public static Uri applyWatermark(
            Context context,
            Uri pdfUri,
            Options options,
            ProgressCallback callback
    ) throws IOException {
        if (context == null || pdfUri == null) {
            throw new IOException("Invalid PDF input");
        }
        Options safe = options != null ? options : new Options();
        if (safe.type == WatermarkType.TEXT && (safe.text == null || safe.text.trim().isEmpty())) {
            throw new IOException("Watermark text cannot be empty");
        }
        if (safe.type == WatermarkType.IMAGE && safe.imageUri == null) {
            throw new IOException("Please select a watermark image");
        }

        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);
        File inputFile = com.harsh.pdfstudio.utils.FileCacheUtils.copyUriToCache(context, pdfUri, "wm_src_");
        File outputFile = new File(
                com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context),
                com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("watermarked_")
        );

        Bitmap watermarkBitmap = null;
        boolean success = false;
        try (PDDocument document = PDDocument.load(inputFile, MemoryUsageSetting.setupTempFileOnly())) {
            int totalPages = document.getNumberOfPages();
            if (callback != null) {
                callback.onPageProcessed(0, totalPages);
            }

            PDImageXObject pdImage = null;
            if (safe.type == WatermarkType.IMAGE) {
                watermarkBitmap = loadScaledBitmap(context, safe.imageUri, 1200);
                if (watermarkBitmap == null) {
                    throw new IOException("Unable to decode selected watermark image");
                }
                pdImage = LosslessFactory.createFromImage(document, watermarkBitmap);
            }

            PDType1Font font = PDType1Font.HELVETICA_BOLD;
            float xRatio = safe.positionPreset == PositionPreset.CUSTOM
                    ? clamp01(safe.xRatio)
                    : safe.positionPreset.defaultXRatio;
            float yRatio = safe.positionPreset == PositionPreset.CUSTOM
                    ? clamp01(safe.yRatio)
                    : safe.positionPreset.defaultYRatio;

            float alpha = Math.max(0.05f, Math.min(1.0f, safe.opacity));
            int r = Color.red(safe.colorInt);
            int g = Color.green(safe.colorInt);
            int b = Color.blue(safe.colorInt);

            for (int i = 0; i < totalPages; i++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException("Watermark cancelled");
                }

                if (safe.applyToAllPages || i == safe.targetPageIndex) {
                    PDPage page = document.getPage(i);
                    drawWatermarkOnPage(
                            document, page, safe, font, pdImage,
                            xRatio, yRatio, alpha, r, g, b
                    );
                }

                if (callback != null) {
                    callback.onPageProcessed(i + 1, totalPages);
                }
            }

            if (callback != null) {
                callback.onSaving();
            }
            document.save(outputFile);
            success = true;
            return FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".provider",
                    outputFile
            );
        } finally {
            if (watermarkBitmap != null && !watermarkBitmap.isRecycled()) {
                watermarkBitmap.recycle();
            }
            if (inputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                inputFile.delete();
            }
            com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(inputFile);
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }

    private static void drawWatermarkOnPage(
            PDDocument document,
            PDPage page,
            Options opt,
            PDType1Font font,
            PDImageXObject pdImage,
            float xRatio,
            float yRatio,
            float alpha,
            int r,
            int g,
            int b
    ) throws IOException {
        PDRectangle box = page.getCropBox();
        if (box == null) {
            box = page.getMediaBox();
        }
        if (box == null) {
            return;
        }

        int pageRot = ((page.getRotation() % 360) + 360) % 360;
        boolean swapped = (pageRot == 90 || pageRot == 270);
        float visW = swapped ? box.getHeight() : box.getWidth();
        float visH = swapped ? box.getWidth() : box.getHeight();

        // Target center in visual coordinates (from bottom-left of visual page)
        float visCenterX = xRatio * visW;
        float visCenterY = visH - (yRatio * visH);

        float drawW = 0f;
        float drawH = 0f;
        float textW = 0f;
        float textH = 0f;
        float fontSize = Math.max(8f, opt.fontSizePt);
        String text = null;

        if (opt.type == WatermarkType.TEXT) {
            text = opt.text.trim();
            float rawWidth = (font.getStringWidth(text) / 1000f) * fontSize;
            // Cap watermark size so it never exceeds the page's visual width or height
            if (rawWidth > visW * 0.96f && rawWidth > 0f) {
                fontSize *= (visW * 0.96f) / rawWidth;
            }
            if (fontSize > visH * 0.90f) {
                fontSize = visH * 0.90f;
            }
            textW = (font.getStringWidth(text) / 1000f) * fontSize;
            textH = fontSize * 0.72f;
            drawW = textW;
            drawH = textH;
        } else if (pdImage != null) {
            drawW = Math.min(visW, Math.max(24f, visW * Math.max(0.08f, Math.min(1.0f, opt.imageWidthPercent))));
            float aspect = pdImage.getHeight() / (float) Math.max(1, pdImage.getWidth());
            drawH = drawW * aspect;
            if (drawH > visH && drawH > 0f) {
                float scale = visH / drawH;
                drawW *= scale;
                drawH = visH;
            }
        }

        // Clamp visual center so the rotated watermark never clips outside the page edges
        double visRad = Math.toRadians(opt.rotationDegrees);
        float halfBoxW = (float) (Math.abs(drawW * Math.cos(visRad)) + Math.abs(drawH * Math.sin(visRad))) / 2f;
        float halfBoxH = (float) (Math.abs(drawW * Math.sin(visRad)) + Math.abs(drawH * Math.cos(visRad))) / 2f;
        float margin = Math.min(8f, Math.min(visW, visH) * 0.02f);
        float minCenterX = halfBoxW + margin;
        float maxCenterX = visW - halfBoxW - margin;
        visCenterX = minCenterX <= maxCenterX
                ? Math.max(minCenterX, Math.min(maxCenterX, visCenterX))
                : visW / 2f;
        float minCenterY = halfBoxH + margin;
        float maxCenterY = visH - halfBoxH - margin;
        visCenterY = minCenterY <= maxCenterY
                ? Math.max(minCenterY, Math.min(maxCenterY, visCenterY))
                : visH / 2f;

        // Map visual center back to unrotated CropBox coordinates
        float pdfCenterX;
        float pdfCenterY;
        float llx = box.getLowerLeftX();
        float lly = box.getLowerLeftY();
        if (pageRot == 90) {
            pdfCenterX = llx + visCenterY;
            pdfCenterY = lly + box.getHeight() - visCenterX;
        } else if (pageRot == 180) {
            pdfCenterX = llx + box.getWidth() - visCenterX;
            pdfCenterY = lly + box.getHeight() - visCenterY;
        } else if (pageRot == 270) {
            pdfCenterX = llx + box.getWidth() - visCenterY;
            pdfCenterY = lly + visCenterX;
        } else {
            pdfCenterX = llx + visCenterX;
            pdfCenterY = lly + visCenterY;
        }

        try (PDPageContentStream cs = new PDPageContentStream(
                document,
                page,
                PDPageContentStream.AppendMode.APPEND,
                true,
                true
        )) {
            cs.saveGraphicsState();

            PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
            gs.setNonStrokingAlphaConstant(alpha);
            gs.setStrokingAlphaConstant(alpha);
            cs.setGraphicsStateParameters(gs);

            // Counter-clockwise PDF rotation around target center
            double theta = Math.toRadians(-opt.rotationDegrees - pageRot);
            Matrix centerRot = Matrix.getTranslateInstance(pdfCenterX, pdfCenterY);
            centerRot.concatenate(Matrix.getRotateInstance(theta, 0, 0));

            if (opt.type == WatermarkType.TEXT && text != null) {
                cs.setNonStrokingColor(r, g, b);
                cs.beginText();
                cs.setFont(font, fontSize);
                Matrix textMatrix = centerRot.clone();
                textMatrix.concatenate(Matrix.getTranslateInstance(-textW / 2f, -textH / 2f));
                cs.setTextMatrix(textMatrix);
                cs.showText(text);
                cs.endText();
            } else if (pdImage != null) {
                Matrix imgMatrix = centerRot.clone();
                imgMatrix.concatenate(Matrix.getTranslateInstance(-drawW / 2f, -drawH / 2f));
                cs.transform(imgMatrix);
                cs.drawImage(pdImage, 0, 0, drawW, drawH);
            }

            cs.restoreGraphicsState();
        }
    }

    private static Bitmap loadScaledBitmap(Context context, Uri uri, int maxDim) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int sample = 1;
        while ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            return BitmapFactory.decodeStream(is, null, opts);
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
