package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import android.util.Size;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import androidx.exifinterface.media.ExifInterface;

import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;


public class GeneratePDF {

    private static final String TAG = "GeneratePDF";
    private static final int MAX_IMAGE_DIMENSION = 2000;
    private static final float JPEG_QUALITY = 0.85f;

    public enum PageSizeOption {
        ORIGINAL,
        A4,
        LETTER,
        FIT_SMALLEST_WIDTH,
        FIT_SMALLEST_HEIGHT,
        FIT_BOTH
    }

    public enum QualityOption {
        HIGH(3000, 0.95f),
        BALANCED(2000, 0.85f),
        COMPACT(1200, 0.70f),
        ORIGINAL(4096, 1.0f);

        public final int maxDimension;
        public final float jpegQuality;

        QualityOption(int maxDimension, float jpegQuality) {
            this.maxDimension = maxDimension;
            this.jpegQuality = jpegQuality;
        }
    }

    public enum PageMarginOption {
        NONE(0f),
        SMALL(24f),
        LARGE(48f);

        public final float points;

        PageMarginOption(float points) {
            this.points = points;
        }
    }

    public static final class PageLayout {
        public final float pageWidth;
        public final float pageHeight;
        public final float drawX;
        public final float drawY;
        public final float drawWidth;
        public final float drawHeight;

        PageLayout(float pageWidth, float pageHeight, float drawX, float drawY, float drawWidth, float drawHeight) {
            this.pageWidth = pageWidth;
            this.pageHeight = pageHeight;
            this.drawX = drawX;
            this.drawY = drawY;
            this.drawWidth = drawWidth;
            this.drawHeight = drawHeight;
        }
    }

    public static PageLayout computePageLayout(
            float imgW,
            float imgH,
            PageSizeOption pageSize,
            PageMarginOption pageMargin
    ) {
        return computePageLayout(imgW, imgH, pageSize, pageMargin, imgW, imgH);
    }

    public static PageLayout computePageLayout(
            float imgW,
            float imgH,
            PageSizeOption pageSize,
            PageMarginOption pageMargin,
            float targetSmallestWidth,
            float targetSmallestHeight
    ) {
        PageSizeOption resolvedSize = pageSize != null ? pageSize : PageSizeOption.ORIGINAL;
        PageMarginOption resolvedMargin = pageMargin != null ? pageMargin : PageMarginOption.NONE;
        float safeW = Math.max(1f, imgW);
        float safeH = Math.max(1f, imgH);
        float margin = resolvedMargin.points;
        float m2 = margin * 2f;

        float rectW;
        float rectH;
        if (resolvedSize == PageSizeOption.A4) {
            boolean landscape = safeW > safeH;
            rectW = landscape ? PDRectangle.A4.getHeight() : PDRectangle.A4.getWidth();
            rectH = landscape ? PDRectangle.A4.getWidth() : PDRectangle.A4.getHeight();
        } else if (resolvedSize == PageSizeOption.LETTER) {
            boolean landscape = safeW > safeH;
            rectW = landscape ? PDRectangle.LETTER.getHeight() : PDRectangle.LETTER.getWidth();
            rectH = landscape ? PDRectangle.LETTER.getWidth() : PDRectangle.LETTER.getHeight();
        } else if (resolvedSize == PageSizeOption.FIT_SMALLEST_WIDTH) {
            float commonContentW = Math.max(1f, targetSmallestWidth);
            float scale = commonContentW / safeW;
            rectW = commonContentW + m2;
            rectH = (safeH * scale) + m2;
        } else if (resolvedSize == PageSizeOption.FIT_SMALLEST_HEIGHT) {
            float commonContentH = Math.max(1f, targetSmallestHeight);
            float scale = commonContentH / safeH;
            rectW = (safeW * scale) + m2;
            rectH = commonContentH + m2;
        } else if (resolvedSize == PageSizeOption.FIT_BOTH) {
            rectW = Math.max(1f, targetSmallestWidth) + m2;
            rectH = Math.max(1f, targetSmallestHeight) + m2;
        } else {
            rectW = safeW + m2;
            rectH = safeH + m2;
        }

        float availW = Math.max(1f, rectW - m2);
        float availH = Math.max(1f, rectH - m2);
        float scale = Math.min(availW / safeW, availH / safeH);
        float drawW = safeW * scale;
        float drawH = safeH * scale;
        float drawX = (rectW - drawW) / 2f;
        float drawY = (rectH - drawH) / 2f;
        return new PageLayout(rectW, rectH, drawX, drawY, drawW, drawH);
    }

    public interface ProgressCallback {
        void onPageProcessed(int pagesDone, int totalPages);
    }

    public static File createPdf(Context context, ArrayList<Uri> imageUris, String fileName) throws IOException {
        return createPdf(context, imageUris, fileName, PageSizeOption.ORIGINAL, PageMarginOption.NONE, null);
    }

    public static File createPdf(
            Context context,
            ArrayList<Uri> imageUris,
            String fileName,
            PageSizeOption pageSize,
            PageMarginOption pageMargin
    ) throws IOException {
        return createPdf(context, imageUris, fileName, pageSize, pageMargin, null);
    }

    public static File createPdf(
            Context context,
            ArrayList<Uri> imageUris,
            String fileName,
            PageSizeOption pageSize,
            PageMarginOption pageMargin,
            ProgressCallback progressCallback
    ) throws IOException {
        return createPdf(context, imageUris, fileName, pageSize, pageMargin, QualityOption.BALANCED, progressCallback);
    }

    public static File createPdf(
            Context context,
            ArrayList<Uri> imageUris,
            String fileName,
            PageSizeOption pageSize,
            PageMarginOption pageMargin,
            QualityOption qualityOption,
            ProgressCallback progressCallback
    ) throws IOException {

        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);
        File pdfFile = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context), fileName);
        QualityOption resolvedQuality = qualityOption != null ? qualityOption : QualityOption.BALANCED;

        int pagesAdded = 0;
        int totalImages = imageUris != null ? imageUris.size() : 0;
        if (progressCallback != null) {
            progressCallback.onPageProcessed(0, totalImages);
        }

        float smallestW = Float.MAX_VALUE;
        float smallestH = Float.MAX_VALUE;
        if ((pageSize == PageSizeOption.FIT_SMALLEST_WIDTH
                || pageSize == PageSizeOption.FIT_SMALLEST_HEIGHT
                || pageSize == PageSizeOption.FIT_BOTH) && imageUris != null) {
            for (Uri uri : imageUris) {
                if (uri == null) continue;
                int[] dims = probeImageDimensions(context, uri, resolvedQuality.maxDimension);
                if (dims != null) {
                    smallestW = Math.min(smallestW, dims[0]);
                    smallestH = Math.min(smallestH, dims[1]);
                }
            }
        }
        if (smallestW == Float.MAX_VALUE) smallestW = 595f;
        if (smallestH == Float.MAX_VALUE) smallestH = 842f;

        boolean success = false;
        try (PDDocument document = new PDDocument(MemoryUsageSetting.setupTempFileOnly())) {

            if (imageUris != null) {
                for (Uri uri : imageUris) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new java.io.InterruptedIOException("PDF generation cancelled");
                    }
                    if (uri == null) continue;
                    Bitmap bitmap = decodeBitmap(context, uri, resolvedQuality.maxDimension);

                    if (bitmap == null) {
                        continue; // bad/unreadable image — skip, don't abort the whole batch
                    }

                    try {
                        bitmap = ensureOpaqueSoftwareBitmap(bitmap);
                        if (bitmap == null) {
                            continue;
                        }

                        PageLayout layout = computePageLayout(
                                bitmap.getWidth(),
                                bitmap.getHeight(),
                                pageSize,
                                pageMargin,
                                smallestW,
                                smallestH
                        );
                        PDPage page = new PDPage(new PDRectangle(layout.pageWidth, layout.pageHeight));
                        document.addPage(page);

                        PDImageXObject image = (resolvedQuality == QualityOption.ORIGINAL)
                                ? LosslessFactory.createFromImage(document, bitmap)
                                : JPEGFactory.createFromImage(document, bitmap, resolvedQuality.jpegQuality);

                        try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                            content.drawImage(image, layout.drawX, layout.drawY, layout.drawWidth, layout.drawHeight);
                        }
                        pagesAdded++;
                        if (progressCallback != null) {
                            progressCallback.onPageProcessed(pagesAdded, totalImages);
                        }
                    } finally {
                        if (bitmap != null && !bitmap.isRecycled()) {
                            bitmap.recycle();
                        }
                    }
                }
            }

            if (pagesAdded == 0) {
                throw new IOException("No readable images found to generate PDF.");
            }

            document.save(pdfFile);
            success = true;
        } catch (IOException | RuntimeException e) {
            if (e instanceof IOException) {
                throw (IOException) e;
            }
            throw new IOException("Failed to generate PDF.", e);
        } finally {
            if (!success && pdfFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                pdfFile.delete();
            }
        }

        return pdfFile;
    }

    private static int[] probeImageDimensions(Context context, Uri uri, int maxDimension) {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(is, null, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            int w = opts.outWidth;
            int h = opts.outHeight;
            int maxSide = Math.max(w, h);
            if (maxSide > maxDimension && maxDimension > 0) {
                float ratio = (float) maxDimension / maxSide;
                w = Math.max(1, Math.round(w * ratio));
                h = Math.max(1, Math.round(h * ratio));
            }
            return new int[]{w, h};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static Bitmap ensureOpaqueSoftwareBitmap(Bitmap source) {
        if (source == null) return null;
        Bitmap working = source;
        if (working.getConfig() == Bitmap.Config.HARDWARE) {
            Bitmap copy = working.copy(Bitmap.Config.ARGB_8888, false);
            working.recycle();
            if (copy == null) {
                return null;
            }
            working = copy;
        }
        if (working.hasAlpha()) {
            Bitmap flattened = Bitmap.createBitmap(working.getWidth(), working.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(flattened);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(working, 0f, 0f, null);
            working.recycle();
            return flattened;
        }
        return working;
    }

    private static Bitmap decodeBitmap(Context context, Uri uri, int maxDimension) {

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return decodeWithImageDecoder(context, uri, maxDimension);
            }
            return decodeWithBitmapFactory(context, uri, maxDimension);
        } catch (IOException | RuntimeException e) {
            com.harsh.pdfstudio.utils.SafeLog.e(TAG, "Failed to decode image " + com.harsh.pdfstudio.utils.SafeLog.redactUri(uri), e);
            return null; // caller skips this image instead of crashing the batch
        }
    }

    @androidx.annotation.RequiresApi(api = Build.VERSION_CODES.P)
    private static Bitmap decodeWithImageDecoder(Context context, Uri uri, int maxDimension) throws IOException {

        ImageDecoder.Source source = ImageDecoder.createSource(context.getContentResolver(), uri);

        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            Size size = info.getSize();
            Size target = resizedDimension(size.getWidth(), size.getHeight(), maxDimension);
            decoder.setTargetSize(target.getWidth(), target.getHeight());
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        // ImageDecoder applies EXIF rotation automatically — no manual matrix needed here
    }

    private static Bitmap decodeWithBitmapFactory(Context context, Uri uri, int maxDimension) throws IOException {

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;

        try (InputStream boundsStream = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(boundsStream, null, bounds);
        }

        BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
        decodeOptions.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension);

        Bitmap bitmap;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(stream, null, decodeOptions);
        }

        // unlike ImageDecoder, BitmapFactory does NOT auto-rotate — apply EXIF manually
        return applyExifRotation(context, uri, bitmap);
    }

    private static int calculateInSampleSize(int width, int height, int maxDimension) {

        int sampleSize = 1;
        while ((width / sampleSize) > maxDimension || (height / sampleSize) > maxDimension) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    private static Bitmap applyExifRotation(Context context, Uri uri, Bitmap bitmap) {

        if (bitmap == null) return null;

        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) return bitmap;

            ExifInterface exif = new ExifInterface(input);
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Matrix matrix = matrixForExifOrientation(orientation);
            if (matrix == null) {
                return bitmap;
            }

            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) {
                bitmap.recycle();
            }
            return rotated;

        } catch (IOException | RuntimeException e) {
            com.harsh.pdfstudio.utils.SafeLog.e(TAG, "EXIF read failed for " + com.harsh.pdfstudio.utils.SafeLog.redactUri(uri), e);
            return bitmap;
        }
    }

    /**
     * Builds the transformation matrix for all 8 EXIF orientation values, or {@code null} for normal/identity.
     */
    public static Matrix matrixForExifOrientation(int orientation) {
        float[] params = exifTransformParams(orientation);
        if (params == null) {
            return null;
        }
        Matrix matrix = new Matrix();
        matrix.setRotate(params[0]);
        if (params[1] < 0f) {
            matrix.postScale(params[1], 1f);
        }
        return matrix;
    }

    /**
     * Pure JVM helper returning {@code {rotationDegrees, horizontalScale}} for all 8 EXIF orientations, or {@code null} for identity.
     */
    public static float[] exifTransformParams(int orientation) {

        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                return new float[]{0f, -1f};
            case ExifInterface.ORIENTATION_ROTATE_180:
                return new float[]{180f, 1f};
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                return new float[]{180f, -1f};
            case ExifInterface.ORIENTATION_TRANSPOSE:
                return new float[]{90f, -1f};
            case ExifInterface.ORIENTATION_ROTATE_90:
                return new float[]{90f, 1f};
            case ExifInterface.ORIENTATION_TRANSVERSE:
                return new float[]{-90f, -1f};
            case ExifInterface.ORIENTATION_ROTATE_270:
                return new float[]{270f, 1f};
            default:
                return null;

        }

    }

    public static Size resizedDimension(int width, int height, int maxSize) {
        int[] dims = computeResizedDimensions(width, height, maxSize);
        return new Size(dims[0], dims[1]);
    }

    /**
     * Pure JVM dimension scaler that guarantees both output dimensions are at least 1 pixel.
     */
    public static int[] computeResizedDimensions(int width, int height, int maxSize) {
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        int safeMax = Math.max(1, maxSize);
        if (safeW <= safeMax && safeH <= safeMax) {
            return new int[]{safeW, safeH};
        }

        float ratio = Math.min((float) safeMax / safeW, (float) safeMax / safeH);
        return new int[]{Math.max(1, Math.round(safeW * ratio)), Math.max(1, Math.round(safeH * ratio))};
    }
}