package com.harsh.pdfstudio.fragments.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.custom_view.CropImageView;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.CropOperation;

import java.util.concurrent.CompletableFuture;

/**
 * Coordinates the Crop overlay UI inside {@code Edit_Pdf_Edit_Page} while leaving
 * shared undo/redo, overlay-stack, rendering, and export ownership on the host.
 */
public final class CropOverlayController {

    public interface Host {
        @Nullable
        Context getUiContext();

        boolean isUiAlive();

        @Nullable
        PageItem getCurrentPageItem();

        boolean isCurrentPageId(long itemId);

        boolean isPageModified(long itemId);

        @Nullable
        Bitmap getCachedModifiedBitmap(long itemId);

        void putCachedModifiedBitmap(long itemId, @NonNull Bitmap bitmap);

        @NonNull
        CompletableFuture<Bitmap> renderModifiedPage(long itemId);

        @NonNull
        CompletableFuture<Bitmap> generatePageBitmap(@NonNull PageItem item);

        void postToMain(@NonNull Runnable task);

        void pushOverlay(@NonNull View overlay);

        void popOverlayIfTop(@NonNull View overlay);

        void commitCropOperation(@NonNull CropOperation operation);
    }

    private final Host host;
    private final View cropOverlay;
    private final CropImageView cropImageView;
    private final ImageButton backArrowCropLayout;
    private final MaterialButton applyBtnCropLayout;
    private final TextView cropInfo;
    private final MaterialButton resetCrop;

    public CropOverlayController(@NonNull View rootView, @NonNull Host host) {
        this.host = host;
        this.cropOverlay = rootView.findViewById(R.id.cropOverlay);
        this.cropImageView = rootView.findViewById(R.id.cropImageView);
        this.backArrowCropLayout = rootView.findViewById(R.id.backBtnCropLayout);
        this.applyBtnCropLayout = rootView.findViewById(R.id.applyBtnCropLayout);
        this.cropInfo = rootView.findViewById(R.id.cropInfoText);
        this.resetCrop = rootView.findViewById(R.id.resetBtnCropLayout);
    }

    public void show() {
        PageItem item = host.getCurrentPageItem();
        if (item == null || cropOverlay == null || cropImageView == null) {
            return;
        }

        cropOverlay.setVisibility(View.VISIBLE);
        host.pushOverlay(cropOverlay);

        if (backArrowCropLayout != null) {
            backArrowCropLayout.setOnClickListener(v -> dismissOverlay());
        }

        final long targetItemId = item.getId();
        if (host.isPageModified(targetItemId)) {
            Bitmap bitmap = host.getCachedModifiedBitmap(targetItemId);
            if (bitmap != null && !item.isDirty() && !bitmap.isRecycled()) {
                cropImageView.setBitmap(bitmap);
            } else {
                host.renderModifiedPage(targetItemId)
                        .thenAccept(bitmap1 -> host.postToMain(() -> {
                            if (!host.isUiAlive()
                                    || cropOverlay.getVisibility() != View.VISIBLE
                                    || !host.isCurrentPageId(targetItemId)) {
                                return;
                            }
                            item.setDirty(false);
                            if (bitmap1 != null && !bitmap1.isRecycled()) {
                                host.putCachedModifiedBitmap(targetItemId, bitmap1);
                                cropImageView.setBitmap(bitmap1);
                            }
                        }))
                        .exceptionally(e -> {
                            host.postToMain(() -> showToast("Something Went Wrong!!", Toast.LENGTH_LONG));
                            return null;
                        });
            }
        } else {
            host.generatePageBitmap(item)
                    .thenAccept(bitmap -> host.postToMain(() -> {
                        if (!host.isUiAlive()
                                || cropOverlay.getVisibility() != View.VISIBLE
                                || !host.isCurrentPageId(targetItemId)
                                || bitmap == null
                                || bitmap.isRecycled()) {
                            return;
                        }
                        cropImageView.setBitmap(bitmap);
                    }))
                    .exceptionally(e -> {
                        host.postToMain(() -> showToast("Unable to load page for crop", Toast.LENGTH_SHORT));
                        return null;
                    });
        }

        cropImageView.setOnCropChangedListener(new CropImageView.OnCropChangedListener() {
            @Override
            public void onCropChanged(Rect rect) {
                if (cropInfo != null && rect != null) {
                    cropInfo.setText(rect.width() + " × " + rect.height() + " px");
                }
            }

            @Override
            public void isCropChanged(boolean isChanged) {
                if (resetCrop != null) {
                    resetCrop.setVisibility(isChanged ? View.VISIBLE : View.GONE);
                }
            }
        });

        if (resetCrop != null) {
            resetCrop.setOnClickListener(v -> cropImageView.resetCrop());
        }

        if (applyBtnCropLayout != null) {
            applyBtnCropLayout.setOnClickListener(v -> applyCrop());
        }
    }

    private void applyCrop() {
        if (cropImageView == null) {
            return;
        }
        Rect coordinates = cropImageView.getBitmapCropRect();
        if (coordinates == null || coordinates.width() <= 0 || coordinates.height() <= 0) {
            showToast("Invalid crop area", Toast.LENGTH_SHORT);
            return;
        }

        CropOperation cropOperation = new CropOperation(
                coordinates,
                cropImageView.getSourceBitmapWidth(),
                cropImageView.getSourceBitmapHeight()
        );
        host.commitCropOperation(cropOperation);
        dismissOverlay();
    }

    private void dismissOverlay() {
        if (cropOverlay != null) {
            host.popOverlayIfTop(cropOverlay);
            cropOverlay.setVisibility(View.GONE);
        }
    }

    private void showToast(@NonNull String message, int duration) {
        if (!host.isUiAlive()) {
            return;
        }
        Context context = host.getUiContext();
        if (context != null) {
            Toast.makeText(context, message, duration).show();
        }
    }

    public void release() {
        if (backArrowCropLayout != null) {
            backArrowCropLayout.setOnClickListener(null);
        }
        if (resetCrop != null) {
            resetCrop.setOnClickListener(null);
        }
        if (applyBtnCropLayout != null) {
            applyBtnCropLayout.setOnClickListener(null);
        }
        if (cropImageView != null) {
            cropImageView.releaseResources();
        }
    }
}
