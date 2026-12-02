package com.harsh.pdfstudio.utils;

import android.view.View;
import android.view.ViewGroup;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Utility for applying edge-to-edge status and navigation bar insets to views without clobbering XML padding/margins.
 */
public final class WindowInsetsHelper {

    private WindowInsetsHelper() {
    }

    /**
     * Applies top status-bar inset padding to {@code topBar} and optional bottom navigation-bar margin to {@code bottomView}.
     */
    public static void applyEdgeToEdge(View root, View topBar, View bottomView) {
        applyInternal(root, topBar, 1.0f, bottomView, false);
    }

    /**
     * Applies scaled status-bar inset padding ({@code bars.top / topInsetDivisor}) to {@code topBar}
     * and optional bottom navigation-bar margin to {@code bottomView}.
     */
    public static void applyEdgeToEdge(View root, View topBar, float topInsetDivisor, View bottomView) {
        applyInternal(root, topBar, topInsetDivisor, bottomView, false);
    }

    /**
     * Applies scaled status-bar inset padding to {@code topBar} and bottom navigation-bar padding to {@code bottomPaddingView}.
     */
    public static void applyEdgeToEdgeWithBottomPadding(View root, View topBar, float topInsetDivisor, View bottomPaddingView) {
        applyInternal(root, topBar, topInsetDivisor, bottomPaddingView, true);
    }

    private static void applyInternal(View root, View topBar, float topInsetDivisor, View bottomView, boolean usePaddingForBottom) {
        final float divisor = topInsetDivisor > 0f ? topInsetDivisor : 1.0f;
        final int baseTopPadding = topBar != null ? topBar.getPaddingTop() : 0;
        final int baseBottomPadding = (usePaddingForBottom && bottomView != null)
                ? bottomView.getPaddingBottom()
                : 0;
        final int baseBottomMargin;
        if (!usePaddingForBottom && bottomView != null && bottomView.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            baseBottomMargin = ((ViewGroup.MarginLayoutParams) bottomView.getLayoutParams()).bottomMargin;
        } else {
            baseBottomMargin = 0;
        }

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (topBar != null) {
                topBar.setPadding(
                        topBar.getPaddingLeft(),
                        baseTopPadding + (int) (bars.top / divisor),
                        topBar.getPaddingRight(),
                        topBar.getPaddingBottom()
                );
            }
            if (bottomView != null) {
                if (usePaddingForBottom) {
                    bottomView.setPadding(
                            bottomView.getPaddingLeft(),
                            bottomView.getPaddingTop(),
                            bottomView.getPaddingRight(),
                            baseBottomPadding + bars.bottom
                    );
                } else if (bottomView.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) bottomView.getLayoutParams();
                    lp.bottomMargin = baseBottomMargin + bars.bottom;
                    bottomView.setLayoutParams(lp);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }
}
