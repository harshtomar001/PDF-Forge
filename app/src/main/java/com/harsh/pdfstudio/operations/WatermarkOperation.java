package com.harsh.pdfstudio.operations;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import com.harsh.pdfstudio.renderer.WatermarkRenderer;
import com.harsh.pdfstudio.fragments.Edit_Pdf_Edit_Page;
import java.io.IOException;

public class WatermarkOperation implements PageOperation {

    private final Context context;
    private final Uri iconImage;
    private final boolean isImageWatermark;
    private final String text;
    private final Edit_Pdf_Edit_Page.WatermarkPosition position;
    private final int rotation;
    private final float size;
    private final float opacity;
    private final float customXRatio;
    private final float customYRatio;
    private final float previewContentWidth;
    private final float previewContentHeight;
    private final float effectiveTextSizePx;
    private final boolean multiLine;

    public WatermarkOperation(Context context,
                              Uri iconImage,
                              boolean isImageWatermark,
                              String text,
                              Edit_Pdf_Edit_Page.WatermarkPosition position,
                              float size,
                              int rotation,
                              float opacity) {
        this(context, iconImage, isImageWatermark, text, position, size, rotation, opacity, 0.5f, 0.5f);
    }

    public WatermarkOperation(Context context,
                              Uri iconImage,
                              boolean isImageWatermark,
                              String text,
                              Edit_Pdf_Edit_Page.WatermarkPosition position,
                              float size,
                              int rotation,
                              float opacity,
                              float customXRatio,
                              float customYRatio) {
        this(context, iconImage, isImageWatermark, text, position, size, rotation, opacity,
                customXRatio, customYRatio, 0f, 0f, 0f);
    }

    public WatermarkOperation(Context context,
                              Uri iconImage,
                              boolean isImageWatermark,
                              String text,
                              Edit_Pdf_Edit_Page.WatermarkPosition position,
                              float size,
                              int rotation,
                              float opacity,
                              float customXRatio,
                              float customYRatio,
                              float previewContentWidth,
                              float previewContentHeight,
                              float effectiveTextSizePx) {
        this(context, iconImage, isImageWatermark, text, position, size, rotation, opacity,
                customXRatio, customYRatio, previewContentWidth, previewContentHeight, effectiveTextSizePx, false);
    }

    public WatermarkOperation(Context context,
                              Uri iconImage,
                              boolean isImageWatermark,
                              String text,
                              Edit_Pdf_Edit_Page.WatermarkPosition position,
                              float size,
                              int rotation,
                              float opacity,
                              float customXRatio,
                              float customYRatio,
                              float previewContentWidth,
                              float previewContentHeight,
                              float effectiveTextSizePx,
                              boolean multiLine) {

        this.context = context;
        this.iconImage = iconImage;
        this.isImageWatermark = isImageWatermark;
        this.text = text;
        this.position = position;
        this.rotation = rotation;
        this.size =  size;
        this.opacity = opacity;
        this.customXRatio = Math.max(0f, Math.min(1f, customXRatio));
        this.customYRatio = Math.max(0f, Math.min(1f, customYRatio));
        this.previewContentWidth = Math.max(0f, previewContentWidth);
        this.previewContentHeight = Math.max(0f, previewContentHeight);
        this.effectiveTextSizePx = Math.max(0f, effectiveTextSizePx);
        this.multiLine = multiLine;
    }

    public boolean isImageWatermark() {
        return isImageWatermark;
    }

    public Uri getWatermarkImageUri() {
        return iconImage;
    }

    public String getWatermarkText() {
        return text;
    }

    public Edit_Pdf_Edit_Page.WatermarkPosition getCurrentPosition() {
        return position;
    }


    public int getRotation() {
        return rotation;
    }

    public float getOpacity() {
        return opacity;
    }

    public float getSize() {
        return size;
    }

    public float getCustomXRatio() {
        return customXRatio;
    }

    public float getCustomYRatio() {
        return customYRatio;
    }

    public float getPreviewContentWidth() {
        return previewContentWidth;
    }

    public float getPreviewContentHeight() {
        return previewContentHeight;
    }

    public float getEffectiveTextSizePx() {
        return effectiveTextSizePx;
    }

    public boolean isMultiLine() {
        return multiLine;
    }


    public Context getContext() {
        return context;
    }

    @Override
    public void apply(PageRenderContext renderContext) throws IOException {


        Bitmap pageBitmap = renderContext.getBitmap();

        Canvas canvas = renderContext.getCanvas();

        WatermarkRenderer.applyWatermark(pageBitmap,canvas,this);



    }


}
