package com.harsh.pdfstudio.fragments.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.custom_view.EraserView;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.EraseOperation;

import java.text.DecimalFormat;
import java.util.concurrent.CompletableFuture;

/**
 * Coordinates the Eraser overlay UI inside {@code Edit_Pdf_Edit_Page} while leaving
 * shared undo/redo, overlay-stack, rendering, and export ownership on the host.
 */
public final class EraserOverlayController {

    public interface Host {
        @Nullable
        Context getUiContext();

        boolean isUiAlive();

        @Nullable
        PageItem getCurrentPageItem();

        boolean isCurrentPageId(long itemId);

        @NonNull
        CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item);

        void postToMain(@NonNull Runnable task);

        void pushOverlay(@NonNull View overlay);

        void popOverlayIfTop(@NonNull View overlay);

        void openColorPicker(int currentColor);

        @NonNull
        String describeColorName(int color);

        void commitEraseOperation(@NonNull EraseOperation operation);
    }

    private final Host host;
    private final View eraserOverlay;
    private final ImageView backArrowEraser;
    private final ImageButton eraserUndoBtn;
    private final ImageButton eraserRedoBtn;
    private final EraserView eraserView;
    private final MaterialButton resetEraser;
    private final TextView eraseSizetv;
    private final Slider eraserSizeSlider;
    private final View eraserColorPreview;
    private final TextView applyEraserbtn;
    private final TextView cancelEraserBtn;
    private final DecimalFormat sizeFormat = new DecimalFormat("0.##");

    public EraserOverlayController(@NonNull View rootView, @NonNull Host host) {
        this.host = host;
        this.eraserOverlay = rootView.findViewById(R.id.eraserOverLay);
        this.backArrowEraser = rootView.findViewById(R.id.back_arrow_eraser);
        this.eraserUndoBtn = rootView.findViewById(R.id.btnEraserUndo);
        this.eraserRedoBtn = rootView.findViewById(R.id.btnEraserRedo);
        this.eraserView = rootView.findViewById(R.id.eraserView);
        this.resetEraser = rootView.findViewById(R.id.btnResetEraser);
        this.eraseSizetv = rootView.findViewById(R.id.tvEraserSizeValue);
        this.eraserSizeSlider = rootView.findViewById(R.id.eraserSizeSlider);
        this.eraserColorPreview = rootView.findViewById(R.id.eraserColorPreview);
        this.applyEraserbtn = rootView.findViewById(R.id.btnApplyEraser);
        this.cancelEraserBtn = rootView.findViewById(R.id.btnCancelEraser);
    }

    public void show() {
        if (eraserOverlay == null) {
            return;
        }
        host.pushOverlay(eraserOverlay);
        eraserOverlay.setVisibility(View.VISIBLE);

        PageItem item = host.getCurrentPageItem();
        if (item != null) {
            final long targetEraserItemId = item.getId();
            host.loadPageBitmap(item)
                    .thenAccept(bitmap -> host.postToMain(() -> {
                        if (!host.isUiAlive()
                                || eraserOverlay.getVisibility() != View.VISIBLE
                                || !host.isCurrentPageId(targetEraserItemId)
                                || bitmap == null
                                || bitmap.isRecycled()
                                || eraserView == null) {
                            return;
                        }
                        eraserView.setPageBitmap(bitmap);
                    }))
                    .exceptionally(e -> {
                        host.postToMain(() -> showToast("Unable to load page for eraser", Toast.LENGTH_SHORT));
                        return null;
                    });
        }

        if (backArrowEraser != null) {
            backArrowEraser.setOnClickListener(v -> close());
        }
        if (eraserUndoBtn != null && eraserView != null) {
            eraserUndoBtn.setOnClickListener(v -> eraserView.undo());
        }
        if (eraserRedoBtn != null && eraserView != null) {
            eraserRedoBtn.setOnClickListener(v -> eraserView.redo());
        }
        if (resetEraser != null && eraserView != null) {
            resetEraser.setOnClickListener(v -> eraserView.resetEraser());
        }

        if (eraserSizeSlider != null) {
            eraserSizeSlider.clearOnChangeListeners();
            eraserSizeSlider.addOnChangeListener((slider, value, fromUser) -> {
                int intVal = (int) value;
                if (eraseSizetv != null) {
                    eraseSizetv.setText(sizeFormat.format(intVal));
                }
                if (eraserView != null) {
                    eraserView.setEraserSize(intVal);
                }
            });
        }

        updateColorSelection(Color.WHITE);

        if (eraserColorPreview != null) {
            eraserColorPreview.setOnClickListener(v -> {
                int currentColor = eraserView != null ? eraserView.getEraserColor() : Color.WHITE;
                host.openColorPicker(currentColor);
            });
        }

        if (applyEraserbtn != null) {
            applyEraserbtn.setOnClickListener(v -> {
                if (eraserView != null && eraserView.hasEdits()) {
                    EraseOperation eraseOp = eraserView.createEraseOperation();
                    if (eraseOp != null) {
                        host.commitEraseOperation(eraseOp);
                    }
                }
                close();
            });
        }

        if (cancelEraserBtn != null) {
            cancelEraserBtn.setOnClickListener(v -> close());
        }
    }

    public void close() {
        if (eraserOverlay != null) {
            host.popOverlayIfTop(eraserOverlay);
            eraserOverlay.setVisibility(View.GONE);
        }
        if (eraserView != null) {
            eraserView.releaseResources();
        }
    }

    public void updateColorSelection(int color) {
        if (eraserView != null) {
            eraserView.setEraserColor(color);
        }
        if (eraserColorPreview != null) {
            eraserColorPreview.setBackgroundColor(color);
        }
        if (eraserOverlay != null) {
            TextView tvColorName = eraserOverlay.findViewById(R.id.tvEraserColorName);
            if (tvColorName != null) {
                tvColorName.setText(host.describeColorName(color));
            }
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
        if (backArrowEraser != null) {
            backArrowEraser.setOnClickListener(null);
        }
        if (eraserUndoBtn != null) {
            eraserUndoBtn.setOnClickListener(null);
        }
        if (eraserRedoBtn != null) {
            eraserRedoBtn.setOnClickListener(null);
        }
        if (resetEraser != null) {
            resetEraser.setOnClickListener(null);
        }
        if (eraserSizeSlider != null) {
            eraserSizeSlider.clearOnChangeListeners();
        }
        if (eraserColorPreview != null) {
            eraserColorPreview.setOnClickListener(null);
        }
        if (applyEraserbtn != null) {
            applyEraserbtn.setOnClickListener(null);
        }
        if (cancelEraserBtn != null) {
            cancelEraserBtn.setOnClickListener(null);
        }
        if (eraserView != null) {
            eraserView.releaseResources();
        }
    }
}
