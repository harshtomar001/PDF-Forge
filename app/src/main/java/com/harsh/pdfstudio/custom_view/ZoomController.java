package com.harsh.pdfstudio.custom_view;

import android.graphics.Matrix;
import android.graphics.PointF;

public class ZoomController {

    private final Matrix matrix = new Matrix();
    private final Matrix inverseMatrix = new Matrix();

    private float zoom = 1f;

    private float panX = 0f;
    private float panY = 0f;

    private float minZoom = 1f;
    private float maxZoom = 5f;
    private float basePanX = 0f;
    private float basePanY = 0f;

    public void setBaseFit(float baseScale, float basePanX, float basePanY) {
        if (baseScale <= 0f) {
            return;
        }
        this.minZoom = baseScale;
        this.maxZoom = baseScale * 5f;
        this.basePanX = basePanX;
        this.basePanY = basePanY;
        this.zoom = baseScale;
        this.panX = basePanX;
        this.panY = basePanY;
        updateMatrix();
    }


    public Matrix getMatrix() {
        return matrix;
    }


    public float getZoom() {
        return zoom;
    }


    public float getPanX() {
        return panX;
    }


    public float getPanY() {
        return panY;
    }


    public void zoomAt(
            float scaleFactor,
            float focusX,
            float focusY
    ) {

        float oldZoom = zoom;

        float newZoom =
                oldZoom * scaleFactor;

        newZoom = Math.max(
                minZoom,
                Math.min(maxZoom, newZoom)
        );

        // Actual zoom change
        float actualScale =
                newZoom / oldZoom;

        /*
         * Keep the page point underneath
         * the user's fingers stationary.
         */
        panX =
                focusX
                        - actualScale
                        * (focusX - panX);

        panY =
                focusY
                        - actualScale
                        * (focusY - panY);

        zoom = newZoom;


        /*
         * When returning to the original zoom,
         * remove accumulated zoom translation.
         */
        if (Math.abs(zoom - minZoom) < 0.001f) {

            zoom = minZoom;

            panX = basePanX;
            panY = basePanY;
        }


        updateMatrix();
    }


    public void pan(
            float dx,
            float dy
    ) {

        panX += dx;
        panY += dy;

        updateMatrix();
    }


    private void updateMatrix() {

        matrix.reset();

        matrix.postScale(
                zoom,
                zoom
        );

        matrix.postTranslate(
                panX,
                panY
        );
    }


    public PointF screenToPage(
            float screenX,
            float screenY
    ) {

        matrix.invert(inverseMatrix);

        float[] point = {
                screenX,
                screenY
        };

        inverseMatrix.mapPoints(point);

        return new PointF(
                point[0],
                point[1]
        );
    }


    public PointF pageToScreen(
            float pageX,
            float pageY
    ) {

        float[] point = {
                pageX,
                pageY
        };

        matrix.mapPoints(point);

        return new PointF(
                point[0],
                point[1]
        );
    }


    public void reset() {

        zoom = minZoom;

        panX = basePanX;
        panY = basePanY;

        updateMatrix();
    }
}

