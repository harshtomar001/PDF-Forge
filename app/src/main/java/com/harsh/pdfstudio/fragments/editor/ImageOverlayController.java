package com.harsh.pdfstudio.fragments.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.custom_view.AddImageView;
import com.harsh.pdfstudio.custom_view.SignaturePadView;
import com.harsh.pdfstudio.model.AddImageObject;
import com.harsh.pdfstudio.model.ImageObject;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.SignatureOperation;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Coordinates the Image (and Signature placement) overlay UI inside {@code Edit_Pdf_Edit_Page}
 * while leaving shared undo/redo, overlay-stack, rendering, and export ownership on the host.
 */
public final class ImageOverlayController {

    public interface Host {
        @Nullable
        Context getUiContext();

        boolean isUiAlive();

        @Nullable
        PageItem getCurrentPageItem();

        @NonNull
        CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item);

        @NonNull
        CompletableFuture<Bitmap> generateImageBitmap(@NonNull PageItem item, @NonNull Uri imageUri);

        void postToMain(@NonNull Runnable task);

        void pushOverlay(@NonNull View overlay);

        void popOverlayIfTop(@NonNull View overlay);

        boolean hasUnsavedChanges();

        void markUnsavedChanges();

        void showSaveDiscardPrompt();

        void launchPickImage(boolean isReplace);

        void stageSignatureFile(@NonNull File file);

        void releaseStagedSignatureFiles();

        void commitSignatureOperation(SignatureOperation operation);

        @NonNull
        List<PageItem> getAddedImageUris();

        void commitAddImageOperation(@NonNull List<AddImageObject> objects);
    }

    private final Host host;
    private final View addImageOverlay;
    private final AddImageView addImageView;
    private final ImageView backArrowAddImage;
    private final MaterialButton cancelAddImage;
    private final MaterialButton applyAddImage;
    private final MaterialButton swapImgAddImg;
    private final MaterialButton flipHor;
    private final MaterialButton flipVer;

    private final List<AddImageObject> addImageObjectList = new ArrayList<>();

    public ImageOverlayController(@NonNull View rootView, @NonNull Host host) {
        this.host = host;
        this.addImageOverlay = rootView.findViewById(R.id.addImageOverlay);
        this.addImageView = rootView.findViewById(R.id.addImageView);
        this.backArrowAddImage = rootView.findViewById(R.id.back_arrow_addImage);
        this.cancelAddImage = rootView.findViewById(R.id.cancel_add_img);
        this.applyAddImage = rootView.findViewById(R.id.apply_add_img);
        this.swapImgAddImg = rootView.findViewById(R.id.swap_image);
        this.flipHor = rootView.findViewById(R.id.btnFlipHorizontal);
        this.flipVer = rootView.findViewById(R.id.btnFlipVertical);
    }

    public void open(
            @Nullable Uri preloadedImageUri,
            @Nullable SignaturePadView.VectorSignature vectorSig) {
        if (addImageOverlay == null || addImageView == null) {
            return;
        }

        host.releaseStagedSignatureFiles();
        host.getAddedImageUris().clear();
        addImageView.clearTrash();

        if (preloadedImageUri != null && "file".equalsIgnoreCase(preloadedImageUri.getScheme())) {
            String path = preloadedImageUri.getPath();
            if (path != null && !path.isEmpty()) {
                host.stageSignatureFile(new File(path));
            }
        }

        host.pushOverlay(addImageOverlay);

        boolean isSignatureMode = preloadedImageUri != null || vectorSig != null;
        addImageView.setSignatureMode(isSignatureMode);

        TextView addImageTitle = addImageOverlay.findViewById(R.id.title);
        if (addImageTitle != null) {
            addImageTitle.setText(isSignatureMode ? "Place Signature" : "Add Image");
        }
        View imageTools = addImageOverlay.findViewById(R.id.layoutImageTools);
        View signatureTools = addImageOverlay.findViewById(R.id.layoutSignatureTools);
        if (swapImgAddImg != null) {
            swapImgAddImg.setVisibility(isSignatureMode ? View.GONE : View.VISIBLE);
        }
        if (imageTools != null) {
            imageTools.setVisibility(isSignatureMode ? View.GONE : View.VISIBLE);
        }
        if (signatureTools != null) {
            signatureTools.setVisibility(isSignatureMode ? View.VISIBLE : View.GONE);
            if (isSignatureMode) {
                Context context = host.getUiContext();
                float density = context != null ? context.getResources().getDisplayMetrics().density : 1f;
                float moveStep = Math.max(1f, density * 2f);
                float sizeStep = Math.max(2f, density * 4f);
                View btnSizeMinus = addImageOverlay.findViewById(R.id.btnSignSizeMinus);
                View btnSizePlus = addImageOverlay.findViewById(R.id.btnSignSizePlus);
                View btnLeft = addImageOverlay.findViewById(R.id.btnSignMoveLeft);
                View btnUp = addImageOverlay.findViewById(R.id.btnSignMoveUp);
                View btnDown = addImageOverlay.findViewById(R.id.btnSignMoveDown);
                View btnRight = addImageOverlay.findViewById(R.id.btnSignMoveRight);
                if (btnSizeMinus != null) bindHoldRepeat(btnSizeMinus, () -> addImageView.resizeActiveImageByDelta(-sizeStep));
                if (btnSizePlus != null) bindHoldRepeat(btnSizePlus, () -> addImageView.resizeActiveImageByDelta(sizeStep));
                if (btnLeft != null) bindHoldRepeat(btnLeft, () -> addImageView.nudgeActiveImage(-moveStep, 0f));
                if (btnUp != null) bindHoldRepeat(btnUp, () -> addImageView.nudgeActiveImage(0f, -moveStep));
                if (btnDown != null) bindHoldRepeat(btnDown, () -> addImageView.nudgeActiveImage(0f, moveStep));
                if (btnRight != null) bindHoldRepeat(btnRight, () -> addImageView.nudgeActiveImage(moveStep, 0f));
            }
        }

        if (backArrowAddImage != null) {
            backArrowAddImage.setOnClickListener(v -> {
                if (host.hasUnsavedChanges()) {
                    host.showSaveDiscardPrompt();
                } else {
                    dismissOverlay();
                }
            });
        }

        addImageView.setOnImageSelectionListener(image -> {
            if (swapImgAddImg == null) {
                return;
            }
            if (image == null) {
                swapImgAddImg.setText("Add Image");
                swapImgAddImg.setIconResource(R.drawable.add_btn);
            } else {
                swapImgAddImg.setText("Replace");
                swapImgAddImg.setIconResource(R.drawable.replace_page);
            }
        });

        if (cancelAddImage != null) {
            cancelAddImage.setOnClickListener(v -> {
                clearPendingState();
                host.releaseStagedSignatureFiles();
                dismissOverlay();
            });
        }

        if (swapImgAddImg != null) {
            swapImgAddImg.setOnClickListener(v -> host.launchPickImage(addImageView.isImgSelected()));
        }

        addImageOverlay.setVisibility(View.VISIBLE);

        PageItem item = host.getCurrentPageItem();
        if (item != null) {
            host.loadPageBitmap(item)
                    .thenAccept(bitmap -> host.postToMain(() -> {
                        if (!host.isUiAlive()
                                || addImageOverlay.getVisibility() != View.VISIBLE
                                || bitmap == null
                                || bitmap.isRecycled()) {
                            return;
                        }
                        addImageView.setPageBitmap(bitmap);
                        if (vectorSig != null) {
                            addImageView.setVectorSignature(vectorSig, System.currentTimeMillis());
                        } else if (preloadedImageUri != null) {
                            List<PageItem> addedImageUri = host.getAddedImageUris();
                            PageItem sigItem = new PageItem(preloadedImageUri, addedImageUri.size());
                            addedImageUri.add(sigItem);
                            host.generateImageBitmap(sigItem, preloadedImageUri)
                                    .thenAccept(sigBitmap -> host.postToMain(() -> {
                                        if (!host.isUiAlive()
                                                || addImageOverlay.getVisibility() != View.VISIBLE
                                                || sigBitmap == null
                                                || sigBitmap.isRecycled()) {
                                            return;
                                        }
                                        addImageView.setImageBitmap(sigBitmap, sigItem.getId());
                                    }))
                                    .exceptionally(e -> {
                                        host.postToMain(() -> showToast("Failed to load image"));
                                        return null;
                                    });
                        }
                    }))
                    .exceptionally(e -> {
                        host.postToMain(() -> showToast("Unable to open image editor"));
                        return null;
                    });
        }

        if (flipHor != null) {
            flipHor.setOnClickListener(v -> addImageView.flipHorizontal());
        }
        if (flipVer != null) {
            flipVer.setOnClickListener(v -> addImageView.flipVertical());
        }

        if (applyAddImage != null) {
            applyAddImage.setOnClickListener(v -> applyOverlay());
        }
    }

    public void handlePickedImage(@NonNull PageItem item, boolean isReplace) {
        if (addImageView == null || item.getImageUri() == null) {
            return;
        }
        if (!isReplace) {
            host.getAddedImageUris().add(item);
            host.markUnsavedChanges();
            host.generateImageBitmap(item, item.getImageUri())
                    .thenAccept(bitmap -> host.postToMain(() -> {
                        if (!host.isUiAlive() || bitmap == null || bitmap.isRecycled()) {
                            return;
                        }
                        addImageView.setImageBitmap(bitmap, item.getId());
                    }));
        } else {
            ImageObject imgItem = addImageView.getActiveImage();
            if (imgItem == null) {
                return;
            }
            host.markUnsavedChanges();
            for (PageItem existing : host.getAddedImageUris()) {
                if (existing.getId() == imgItem.getId()) {
                    existing.setImageUri(item.getImageUri());
                }
            }
            host.generateImageBitmap(item, item.getImageUri())
                    .thenAccept(bitmap -> host.postToMain(() -> {
                        if (!host.isUiAlive() || bitmap == null || bitmap.isRecycled()) {
                            return;
                        }
                        addImageView.setReplaceBitmap(bitmap);
                    }));
        }
    }

    private void applyOverlay() {
        SignatureOperation vectorSigOp = addImageView.buildVectorSignatureOperation();
        if (vectorSigOp != null) {
            host.commitSignatureOperation(vectorSigOp);
            clearPendingState();
            host.releaseStagedSignatureFiles();
            dismissOverlay();
            return;
        }

        addImageObjectList.clear();
        List<ImageObject> imageList = addImageView.getImageList();
        if (imageList == null || imageList.isEmpty()) {
            dismissOverlay();
            return;
        }

        Map<Long, PageItem> pageItemMap = new HashMap<>();
        for (PageItem item : host.getAddedImageUris()) {
            pageItemMap.put(item.getId(), item);
        }

        for (int i = 0; i < imageList.size(); i++) {
            ImageObject obj = imageList.get(i);
            PageItem foundItem = pageItemMap.get(obj.getId());
            if (foundItem == null || foundItem.getImageUri() == null) {
                continue;
            }
            RectF normalizedBounds = addImageView.convertViewToNormalizedBounds(obj.getBounds());
            if (normalizedBounds.width() <= 0f || normalizedBounds.height() <= 0f) {
                continue;
            }
            addImageObjectList.add(new AddImageObject(
                    i,
                    foundItem.getImageUri(),
                    normalizedBounds,
                    obj.getRotation(),
                    obj.isFlipHorizontal(),
                    obj.isFlipVertical()
            ));
        }

        if (!addImageObjectList.isEmpty()) {
            host.commitAddImageOperation(new ArrayList<>(addImageObjectList));
        }

        clearPendingState();
        host.releaseStagedSignatureFiles();
        dismissOverlay();
    }

    public void clearPendingState() {
        host.getAddedImageUris().clear();
        addImageObjectList.clear();
        if (addImageView != null) {
            addImageView.clearTrash();
        }
    }

    private void dismissOverlay() {
        if (addImageOverlay != null) {
            host.popOverlayIfTop(addImageOverlay);
            addImageOverlay.setVisibility(View.GONE);
        }
    }

    private void showToast(@NonNull String message) {
        if (!host.isUiAlive()) {
            return;
        }
        Context context = host.getUiContext();
        if (context != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void bindHoldRepeat(@NonNull View button, @NonNull Runnable action) {
        final Handler repeatHandler = new Handler(Looper.getMainLooper());
        final Runnable repeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (!host.isUiAlive() || !button.isAttachedToWindow()) {
                    return;
                }
                action.run();
                repeatHandler.postDelayed(this, 45L);
            }
        };
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    repeatHandler.removeCallbacks(repeatRunnable);
                    action.run();
                    repeatHandler.postDelayed(repeatRunnable, 220L);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    repeatHandler.removeCallbacks(repeatRunnable);
                    return true;
                default:
                    return false;
            }
        });
    }

    public void release() {
        clearPendingState();
        if (backArrowAddImage != null) {
            backArrowAddImage.setOnClickListener(null);
        }
        if (cancelAddImage != null) {
            cancelAddImage.setOnClickListener(null);
        }
        if (applyAddImage != null) {
            applyAddImage.setOnClickListener(null);
        }
        if (swapImgAddImg != null) {
            swapImgAddImg.setOnClickListener(null);
        }
        if (flipHor != null) {
            flipHor.setOnClickListener(null);
        }
        if (flipVer != null) {
            flipVer.setOnClickListener(null);
        }
        if (addImageView != null) {
            addImageView.setOnImageSelectionListener(null);
            addImageView.releaseResources();
        }
    }
}
