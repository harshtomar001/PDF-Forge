package com.harsh.pdfstudio.operations;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;

import com.harsh.pdfstudio.renderer.CropRenderer;

public class CropOperation implements PageOperation {

    private final Rect coordinates;
    private final RectF normalizedCoordinates;

    public CropOperation(Rect coordinates) {
        this(coordinates, 0, 0);
    }

    public CropOperation(Rect coordinates, int sourceWidth, int sourceHeight) {
        this.coordinates = coordinates != null ? new Rect(coordinates) : null;
        if (coordinates != null && sourceWidth > 0 && sourceHeight > 0) {
            this.normalizedCoordinates = new RectF(
                    coordinates.left / (float) sourceWidth,
                    coordinates.top / (float) sourceHeight,
                    coordinates.right / (float) sourceWidth,
                    coordinates.bottom / (float) sourceHeight
            );
        } else {
            this.normalizedCoordinates = null;
        }
    }

    public Rect getCoordinates() {
        return coordinates;
    }

    public RectF getNormalizedCoordinates() {
        return normalizedCoordinates != null ? new RectF(normalizedCoordinates) : null;
    }

    @Override
    public void apply(PageRenderContext renderContext) {
        Bitmap bitmap = (normalizedCoordinates != null)
                ? CropRenderer.getCroppedBitmap(renderContext.getBitmap(), normalizedCoordinates)
                : CropRenderer.getCroppedBitmap(renderContext.getBitmap(), coordinates);

        renderContext.replaceBitmap(bitmap);
    }

}
