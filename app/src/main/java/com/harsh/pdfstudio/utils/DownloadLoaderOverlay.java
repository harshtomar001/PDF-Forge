package com.harsh.pdfstudio.utils;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.controllers.PdfLoaderController;

/**
 * Reusable full-screen download loader overlay matching MergePdfResult's loaderLayout.
 */
public final class DownloadLoaderOverlay {

    private static final String TAG_OVERLAY = "pdf_forge_download_loader_overlay";

    private DownloadLoaderOverlay() {
    }

    public static void show(@Nullable Fragment fragment, @Nullable String message) {
        if (fragment == null || !fragment.isAdded()) return;
        show(fragment.getActivity(), message);
    }

    public static void show(@Nullable Activity activity, @Nullable String message) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        ViewGroup root = activity.findViewById(android.R.id.content);
        if (root == null) return;

        View overlay = root.findViewWithTag(TAG_OVERLAY);
        if (overlay == null) {
            overlay = LayoutInflater.from(activity).inflate(R.layout.view_download_loader_overlay, root, false);
            overlay.setTag(TAG_OVERLAY);
            root.addView(overlay);
        }

        TextView tv = overlay.findViewById(R.id.tvDownloadLoaderText);
        if (tv != null) {
            tv.setText(message != null && !message.trim().isEmpty() ? message : "Downloading File...");
        }

        ImageView ring = overlay.findViewById(R.id.downloadLoaderRing);
        Object existingController = overlay.getTag(R.id.downloadLoaderRing);
        PdfLoaderController controller = (existingController instanceof PdfLoaderController)
                ? (PdfLoaderController) existingController
                : new PdfLoaderController(ring);
        overlay.setTag(R.id.downloadLoaderRing, controller);

        overlay.bringToFront();
        overlay.setVisibility(View.VISIBLE);
        controller.showLoader();
    }

    public static void updateText(@Nullable Fragment fragment, @NonNull String message) {
        if (fragment == null || !fragment.isAdded()) return;
        updateText(fragment.getActivity(), message);
    }

    public static void updateText(@Nullable Activity activity, @NonNull String message) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        ViewGroup root = activity.findViewById(android.R.id.content);
        if (root == null) return;
        View overlay = root.findViewWithTag(TAG_OVERLAY);
        if (overlay == null) return;
        TextView tv = overlay.findViewById(R.id.tvDownloadLoaderText);
        if (tv != null) {
            tv.setText(message);
        }
    }

    public static void hide(@Nullable Fragment fragment) {
        if (fragment == null) return;
        hide(fragment.getActivity());
    }

    public static void hide(@Nullable Activity activity) {
        if (activity == null || activity.isDestroyed()) return;
        ViewGroup root = activity.findViewById(android.R.id.content);
        if (root == null) return;
        View overlay = root.findViewWithTag(TAG_OVERLAY);
        if (overlay == null) return;
        Object existingController = overlay.getTag(R.id.downloadLoaderRing);
        if (existingController instanceof PdfLoaderController) {
            ((PdfLoaderController) existingController).hideLoader();
        }
        overlay.setVisibility(View.GONE);
    }
}
