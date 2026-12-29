package com.harsh.pdfstudio.utils;

import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

/**
 * Ensures PDF tool output screens close their host Activity (returning to the parent screen)
 * when the toolbar back button or Android system back button/gesture is pressed.
 */
public final class FragmentBackNavigationHelper {

    private FragmentBackNavigationHelper() {
    }

    public static void finishActivityOnBack(@NonNull Fragment fragment, @Nullable View backButton) {
        if (backButton != null) {
            backButton.setOnClickListener(v -> fragment.requireActivity().finish());
        }
        fragment.requireActivity().getOnBackPressedDispatcher().addCallback(
                fragment.getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        fragment.requireActivity().finish();
                    }
                }
        );
    }
}
