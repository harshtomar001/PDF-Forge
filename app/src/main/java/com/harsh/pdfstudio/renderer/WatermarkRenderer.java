package com.harsh.pdfstudio.renderer;

import static com.harsh.pdfstudio.fragments.Edit_Pdf_Edit_Page.WatermarkPosition;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.Log;
import android.util.TypedValue;
import com.harsh.pdfstudio.model.Coordinates;
import com.harsh.pdfstudio.operations.WatermarkOperation;
import com.harsh.pdfstudio.utils.Dp_to_Px;
import com.harsh.pdfstudio.utils.GenerateBitmapFromImgUri;
import java.io.IOException;


public class WatermarkRenderer {

    public static void applyWatermark(
            Bitmap pageBitmap,
            Canvas canvas,
            WatermarkOperation operation) throws IOException {
        if (pageBitmap == null || pageBitmap.isRecycled() || canvas == null || operation == null) {
            return;
        }

        Bitmap watermarkBitmap = null;

        try {

            float pageWidth = pageBitmap.getWidth();
            float pageHeight = pageBitmap.getHeight();
            float margin = Math.min(Dp_to_Px.dpToPx(8), Math.min(pageWidth, pageHeight) * 0.02f);
            float availW = Math.max(1f, pageWidth - 2f * margin);
            float availH = Math.max(1f, pageHeight - 2f * margin);

            if (operation.isImageWatermark()) {

                watermarkBitmap = getScaledImageBitmap(
                        operation.getContext(),
                        operation.getWatermarkImageUri(),
                        pageWidth,
                        availW,
                        availH,
                        operation.getSize(),
                        operation.getRotation()
                );

                if (watermarkBitmap == null || watermarkBitmap.isRecycled()) {
                    throw new IOException("Failed to decode watermark image.");
                }
            } else {
                String text = operation.getWatermarkText();
                if (text == null || text.trim().isEmpty()) {
                    return;
                }
            }

            float effectiveTextSizePx = 0f;
            if (!operation.isImageWatermark()) {
                effectiveTextSizePx = resolveFittedTextSizePx(
                        operation, pageWidth, pageHeight, availW, availH);
            }

            Coordinates coordinates = getPositionCoordinates(
                    pageWidth,
                    pageHeight,
                    margin,
                    availW,
                    operation.getCurrentPosition(),
                    operation.isImageWatermark(),
                    watermarkBitmap,
                    operation.getWatermarkText(),
                    effectiveTextSizePx,
                    operation.isMultiLine(),
                    operation.getRotation(),
                    operation.getCustomXRatio(),
                    operation.getCustomYRatio()
            );

            drawWatermark(
                    canvas,
                    operation.getWatermarkText(),
                    operation.isImageWatermark(),
                    watermarkBitmap,
                    effectiveTextSizePx,
                    operation.isMultiLine(),
                    operation.getRotation(),
                    operation.getOpacity(),
                    coordinates
            );

        } finally {

            if (watermarkBitmap != null && !watermarkBitmap.isRecycled()) {
                watermarkBitmap.recycle();
            }

        }
    }


    private static float resolveFittedTextSizePx(WatermarkOperation operation,
                                                 float pageWidth,
                                                 float pageHeight,
                                                 float availW,
                                                 float availH) {
        float requestedPdfPx;
        if (operation.getEffectiveTextSizePx() > 0f
                && operation.getPreviewContentWidth() > 0f
                && operation.getPreviewContentHeight() > 0f) {
            requestedPdfPx = WatermarkLayoutMath.previewTextPxToPdfPx(
                    operation.getEffectiveTextSizePx(),
                    operation.getPreviewContentWidth(),
                    operation.getPreviewContentHeight(),
                    pageWidth,
                    pageHeight
            );
        } else {
            requestedPdfPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    operation.getSize(),
                    operation.getContext().getResources().getDisplayMetrics()
            );
        }
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        return WatermarkLayoutMath.fitTextSizePx(
                operation.getWatermarkText(),
                paint,
                requestedPdfPx,
                1f,
                availW,
                availH,
                operation.getRotation(),
                operation.isMultiLine()
        );
    }

    private static Coordinates getPositionCoordinates(float width, float height,
                                                      float margin,
                                                      float availW,
                                                      WatermarkPosition position,
                                                      boolean isImageWatermark,
                                                      Bitmap watermarkBitmap,
                                                      String watermarkText,
                                                      float effectiveTextSizePx,
                                                      boolean multiLine,
                                                      int rotation,
                                                      float customXRatio,
                                                      float customYRatio) {

        float watermarkHeight = 0f;
        float watermarkWidth = 0f;

        if (isImageWatermark) {

            watermarkHeight = watermarkBitmap.getHeight();
            watermarkWidth = watermarkBitmap.getWidth();

        } else {

            TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setTextSize(effectiveTextSizePx);
            WatermarkLayoutMath.SizeF measured =
                    WatermarkLayoutMath.measureTextBounds(watermarkText, textPaint, availW, multiLine);
            watermarkWidth = measured.width;
            watermarkHeight = measured.height;
        }

        float rawX;
        float rawY;

        switch (position) {
            case TOP_LEFT:
                rawX = margin;
                rawY = margin;
                break;

            case TOP_CENTER:
                rawX = (width / 2f) - (watermarkWidth / 2f);
                rawY = margin;
                break;

            case TOP_RIGHT:
                rawX = width - watermarkWidth - margin;
                rawY = margin;
                break;

            case CENTER_LEFT:
                rawX = margin;
                rawY = (height / 2f) - (watermarkHeight / 2f);
                break;

            case CENTER:
                rawX = (width / 2f) - (watermarkWidth / 2f);
                rawY = (height / 2f) - (watermarkHeight / 2f);
                break;

            case CENTER_RIGHT:
                rawX = width - watermarkWidth - margin;
                rawY = (height / 2f) - (watermarkHeight / 2f);
                break;

            case BOTTOM_LEFT:
                rawX = margin;
                rawY = height - watermarkHeight - margin;
                break;

            case BOTTOM_CENTER:
                rawX = (width / 2f) - (watermarkWidth / 2f);
                rawY = height - watermarkHeight - margin;
                break;

            case BOTTOM_RIGHT:
                rawX = width - watermarkWidth - margin;
                rawY = height - watermarkHeight - margin;
                break;

            case CUSTOM:
                rawX = (width * customXRatio) - (watermarkWidth / 2f);
                rawY = (height * customYRatio) - (watermarkHeight / 2f);
                break;

            default:
                rawX = margin;
                rawY = margin;
                break;
        }

        float[] clamped = WatermarkLayoutMath.clampPositionInsidePage(
                rawX, rawY, watermarkWidth, watermarkHeight, width, height, margin, rotation
        );
        Coordinates coordinates = new Coordinates(clamped[0], clamped[1]);

        coordinates.setWatermarkHeight(watermarkHeight);
        coordinates.setWatermarkWidth(watermarkWidth);

        Log.d("Watermark",
                "w=" + watermarkWidth +
                        " h=" + watermarkHeight +
                        " x=" + coordinates.getX_coor() +
                        " y=" + coordinates.getY_coor());

        return coordinates;
    }


    private static void drawWatermark(Canvas canvas,
                                      String watermarkText,
                                      boolean isImageWatermark,
                                      Bitmap iconBitmap,
                                      float effectiveTextSizePx,
                                      boolean multiLine,
                                      int rotation,
                                      float opacity,
                                      Coordinates coordinates) {

        // x, y here represent the TOP-LEFT of the watermark's bounding box

        float x = coordinates.getX_coor();

        float y = coordinates.getY_coor();

        float watermarkWidth = coordinates.getWatermarkWidth();

        float watermarkHeight = coordinates.getWatermarkHeight();

        // Center of the watermark's bounding box — used as a consistent rotation pivot

        float pivotX = x + watermarkWidth / 2f;

        float pivotY = y + watermarkHeight / 2f;

        if (isImageWatermark) {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setAlpha((int) (opacity * 255));

            canvas.save();

            canvas.rotate(rotation, pivotX, pivotY);

            if (iconBitmap != null && !iconBitmap.isRecycled()) {
                canvas.drawBitmap(iconBitmap, x, y, paint);
            }

            canvas.restore();

        } else {

            int color = Color.BLACK;
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.argb(
                    (int) (opacity * 255),
                    Color.red(color),
                    Color.green(color),
                    Color.blue(color)
            ));
            paint.setTextSize(effectiveTextSizePx);

            String renderText = multiLine ? watermarkText : watermarkText.replaceAll("\\r?\\n", " ");
            int layoutWidth = Math.max(1, (int) Math.ceil(watermarkWidth));
            StaticLayout layout = StaticLayout.Builder.obtain(
                    renderText, 0, renderText.length(), paint, layoutWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setIncludePad(false)
                    .build();

            canvas.save();
            canvas.rotate(rotation, pivotX, pivotY);
            canvas.translate(x, y);
            layout.draw(canvas);
            canvas.restore();
        }

    }

    private static Bitmap getScaledImageBitmap(Context context,
                                               Uri iconImage,
                                               float originalBitmapWidth,
                                               float availW,
                                               float availH,
                                               float size,
                                               int rotation) throws IOException {
        if (context == null || iconImage == null) {
            throw new IOException("Invalid watermark context or URI");
        }
        float desiredWidth = Math.max(1f, originalBitmapWidth * (size / 100f));
        Bitmap decoded = GenerateBitmapFromImgUri.generateBitmapForTargetWidth(
                context, iconImage, Math.max(1, Math.round(desiredWidth)));
        if (decoded == null || decoded.isRecycled()
                || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
            throw new IOException("Failed to decode watermark image.");
        }

        Bitmap scaled = null;
        try {
            WatermarkLayoutMath.SizeF fitted = WatermarkLayoutMath.fitImageDimensions(
                    decoded.getWidth(),
                    decoded.getHeight(),
                    desiredWidth,
                    availW,
                    availH,
                    rotation
            );
            int targetWidth = Math.max(1, Math.round(fitted.width));
            int targetHeight = Math.max(1, Math.round(fitted.height));
            scaled = Bitmap.createScaledBitmap(
                    decoded,
                    targetWidth,
                    targetHeight,
                    true
            );
            return scaled;
        } finally {
            if (scaled != decoded && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }



}
