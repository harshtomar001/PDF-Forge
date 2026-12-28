package com.harsh.pdfstudio.creation;

import android.content.Context;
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
import com.tom_roush.pdfbox.util.Matrix;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;

/**
 * Adds formatted page numbers onto PDF pages using percentage-based positioning so
 * pages of different widths, heights, or rotations receive consistent relative placement.
 */
public class PageNumberAdder {

    public enum PositionPreset {
        TOP_LEFT(0.08f, 0.05f, Align.LEFT),
        TOP_CENTER(0.50f, 0.05f, Align.CENTER),
        TOP_RIGHT(0.92f, 0.05f, Align.RIGHT),
        MIDDLE_LEFT(0.08f, 0.50f, Align.LEFT),
        MIDDLE_RIGHT(0.92f, 0.50f, Align.RIGHT),
        BOTTOM_LEFT(0.08f, 0.95f, Align.LEFT),
        BOTTOM_CENTER(0.50f, 0.95f, Align.CENTER),
        BOTTOM_RIGHT(0.92f, 0.95f, Align.RIGHT),
        CUSTOM(0.50f, 0.90f, Align.CENTER);

        public final float defaultXRatio;
        public final float defaultYRatio;
        public final Align align;

        PositionPreset(float defaultXRatio, float defaultYRatio, Align align) {
            this.defaultXRatio = defaultXRatio;
            this.defaultYRatio = defaultYRatio;
            this.align = align;
        }
    }

    public enum Align {
        LEFT, CENTER, RIGHT
    }

    public enum Format {
        NUMBER_ONLY,
        FRACTION_SPACED,
        FRACTION_COMPACT,
        PAGE_NUMBER,
        PAGE_OF_TOTAL,
        DASHED
    }

    public static class Options {
        public PositionPreset positionPreset = PositionPreset.BOTTOM_CENTER;
        public float xRatio = 0.50f;
        public float yRatio = 0.95f;
        public Format format = Format.PAGE_NUMBER;
        public int startingNumber = 1;
        public boolean skipFirstPage = false;
        public float fontSizePt = 12f;
        public int colorInt = Color.parseColor("#111827");
    }

    public interface ProgressCallback {
        void onPageProcessed(int pagesDone, int totalPages);
        default void onSaving() {}
    }

    public static String formatNumber(Format format, int pageNum, int totalNum) {
        switch (format) {
            case NUMBER_ONLY:
                return String.valueOf(pageNum);
            case FRACTION_SPACED:
                return pageNum + " / " + totalNum;
            case FRACTION_COMPACT:
                return pageNum + "/" + totalNum;
            case PAGE_OF_TOTAL:
                return "Page " + pageNum + " of " + totalNum;
            case DASHED:
                return "- " + pageNum + " -";
            case PAGE_NUMBER:
            default:
                return "Page " + pageNum;
        }
    }

    public static Uri addPageNumbers(
            Context context,
            Uri uri,
            Options options,
            ProgressCallback callback
    ) throws IOException {
        if (context == null || uri == null) {
            throw new IOException("Invalid PDF input");
        }
        Options safeOptions = options != null ? options : new Options();
        PDFBoxResourceLoader.init(context.getApplicationContext());

        File inputFile = copyUriToCache(context, uri);
        File outputFile = new File(
                context.getCacheDir(),
                com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("numbered_")
        );

        boolean success = false;
        try (PDDocument document = PDDocument.load(inputFile, MemoryUsageSetting.setupTempFileOnly())) {
            int totalPages = document.getNumberOfPages();
            if (callback != null) {
                callback.onPageProcessed(0, totalPages);
            }

            int startNum = Math.max(1, safeOptions.startingNumber);
            int numberedCount = safeOptions.skipFirstPage ? Math.max(1, totalPages - 1) : totalPages;
            int totalDisplay = startNum + numberedCount - 1;
            PDType1Font font = PDType1Font.HELVETICA_BOLD;
            float fontSize = Math.max(8f, Math.min(36f, safeOptions.fontSizePt));

            float xRatio = safeOptions.positionPreset == PositionPreset.CUSTOM
                    ? clamp01(safeOptions.xRatio)
                    : safeOptions.positionPreset.defaultXRatio;
            float yRatio = safeOptions.positionPreset == PositionPreset.CUSTOM
                    ? clamp01(safeOptions.yRatio)
                    : safeOptions.positionPreset.defaultYRatio;
            Align align = safeOptions.positionPreset.align;

            int r = Color.red(safeOptions.colorInt);
            int g = Color.green(safeOptions.colorInt);
            int b = Color.blue(safeOptions.colorInt);

            for (int i = 0; i < totalPages; i++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedIOException("Page numbering cancelled");
                }

                if (!(safeOptions.skipFirstPage && i == 0)) {
                    PDPage page = document.getPage(i);
                    int displayNum = startNum + (safeOptions.skipFirstPage ? (i - 1) : i);
                    String label = formatNumber(safeOptions.format, displayNum, totalDisplay);
                    drawNumberOnPage(document, page, label, font, fontSize, r, g, b, xRatio, yRatio, align);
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
            if (inputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                inputFile.delete();
            }
            if (!success && outputFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outputFile.delete();
            }
        }
    }

    private static void drawNumberOnPage(
            PDDocument document,
            PDPage page,
            String label,
            PDType1Font font,
            float fontSize,
            int r,
            int g,
            int b,
            float xRatio,
            float yRatio,
            Align align
    ) throws IOException {
        PDRectangle box = page.getCropBox();
        if (box == null) {
            box = page.getMediaBox();
        }
        if (box == null) {
            return;
        }

        int rotation = ((page.getRotation() % 360) + 360) % 360;
        boolean swapped = (rotation == 90 || rotation == 270);
        float visW = swapped ? box.getHeight() : box.getWidth();
        float visH = swapped ? box.getWidth() : box.getHeight();

        float textW = (font.getStringWidth(label) / 1000f) * fontSize;
        float textH = fontSize * 0.72f;

        // Visual anchor in points from visual left and visual top
        float targetXFromLeft = xRatio * visW;
        float targetYFromTop = yRatio * visH;

        float visTextLeft;
        if (align == Align.LEFT) {
            visTextLeft = targetXFromLeft;
        } else if (align == Align.RIGHT) {
            visTextLeft = targetXFromLeft - textW;
        } else {
            visTextLeft = targetXFromLeft - (textW / 2f);
        }
        visTextLeft = clamp(visTextLeft, 0f, Math.max(0f, visW - textW));

        // Baseline Y in visual coordinates (measured from visual bottom)
        float visBaselineY = (visH - targetYFromTop) - (textH / 2f);
        visBaselineY = clamp(visBaselineY, 0f, Math.max(0f, visH - textH));

        try (PDPageContentStream cs = new PDPageContentStream(
                document,
                page,
                PDPageContentStream.AppendMode.APPEND,
                true,
                true
        )) {
            cs.saveGraphicsState();
            cs.setNonStrokingColor(r, g, b);
            cs.beginText();
            cs.setFont(font, fontSize);

            // Transform visual (0..visW, 0..visH) origin to unrotated CropBox coordinates
            Matrix transform;
            float llx = box.getLowerLeftX();
            float lly = box.getLowerLeftY();
            if (rotation == 90) {
                transform = new Matrix(0, -1, 1, 0, llx + visBaselineY, lly + box.getHeight() - visTextLeft);
            } else if (rotation == 180) {
                transform = new Matrix(-1, 0, 0, -1, llx + box.getWidth() - visTextLeft, lly + box.getHeight() - visBaselineY);
            } else if (rotation == 270) {
                transform = new Matrix(0, 1, -1, 0, llx + box.getWidth() - visBaselineY, lly + visTextLeft);
            } else {
                transform = Matrix.getTranslateInstance(llx + visTextLeft, lly + visBaselineY);
            }

            cs.setTextMatrix(transform);
            cs.showText(label);
            cs.endText();
            cs.restoreGraphicsState();
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static File copyUriToCache(Context context, Uri uri) throws IOException {
        File temp = new File(context.getCacheDir(), com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("num_src_"));
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(temp)) {
            if (is == null) {
                throw new IOException("Unable to open selected PDF");
            }
            byte[] buf = new byte[64 * 1024];
            int len;
            while ((len = is.read(buf)) > 0) {
                fos.write(buf, 0, len);
            }
            fos.flush();
        }
        return temp;
    }
}
