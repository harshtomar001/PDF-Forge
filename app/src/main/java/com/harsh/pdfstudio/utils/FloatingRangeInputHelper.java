package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Rect;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Locale;

/**
 * Links two range EditTexts (From / To) to a floating EditText pinned above the soft keyboard.
 * Keeps both fields synchronized live so users can view and edit values even when the inline
 * inputs are covered by the keyboard.
 */
public final class FloatingRangeInputHelper {

    public interface MaxPageSupplier {
        int getMaxPages();
    }

    private final View rootView;
    private final View floatingContainer;
    private final EditText floatingEdit;
    private final TextView floatingLabel;
    private final View doneButton;
    private final EditText fromEdit;
    private final EditText toEdit;
    private final MaxPageSupplier maxPageSupplier;
    @Nullable
    private final Runnable onRangeChanged;

    private EditText activeTarget = null;
    private boolean isSyncing = false;
    private boolean wasImeVisible = false;
    private boolean openingPending = false;
    private ViewTreeObserver.OnGlobalLayoutListener globalLayoutListener;

    private FloatingRangeInputHelper(
            @NonNull View rootView,
            @NonNull View floatingContainer,
            @NonNull EditText floatingEdit,
            @NonNull TextView floatingLabel,
            @NonNull View doneButton,
            @NonNull EditText fromEdit,
            @NonNull EditText toEdit,
            @NonNull MaxPageSupplier maxPageSupplier,
            @Nullable Runnable onRangeChanged
    ) {
        this.rootView = rootView;
        this.floatingContainer = floatingContainer;
        this.floatingEdit = floatingEdit;
        this.floatingLabel = floatingLabel;
        this.doneButton = doneButton;
        this.fromEdit = fromEdit;
        this.toEdit = toEdit;
        this.maxPageSupplier = maxPageSupplier;
        this.onRangeChanged = onRangeChanged;
    }

    /**
     * Attaches live floating range editing and keyboard tracking to the given views.
     */
    @NonNull
    public static FloatingRangeInputHelper attach(
            @NonNull View rootView,
            @NonNull View floatingContainer,
            @NonNull EditText floatingEdit,
            @NonNull TextView floatingLabel,
            @NonNull View doneButton,
            @NonNull EditText fromEdit,
            @NonNull EditText toEdit,
            @NonNull MaxPageSupplier maxPageSupplier,
            @Nullable Runnable onRangeChanged
    ) {
        FloatingRangeInputHelper helper = new FloatingRangeInputHelper(
                rootView,
                floatingContainer,
                floatingEdit,
                floatingLabel,
                doneButton,
                fromEdit,
                toEdit,
                maxPageSupplier,
                onRangeChanged
        );
        helper.bind();
        return helper;
    }

    private void bind() {
        bindTargetInput(fromEdit);
        bindTargetInput(toEdit);

        floatingEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (isSyncing || activeTarget == null) return;
                isSyncing = true;
                try {
                    String raw = s.toString().trim();
                    String synced = clampPageText(raw);
                    if (!synced.equals(s.toString())) {
                        floatingEdit.setText(synced);
                        floatingEdit.setSelection(synced.length());
                    }
                    activeTarget.setText(synced);
                    activeTarget.setSelection(synced.length());
                } finally {
                    isSyncing = false;
                }
                notifyRangeChanged();
            }
        });

        floatingEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                dismiss();
                return true;
            }
            return false;
        });

        doneButton.setOnClickListener(v -> dismiss());

        globalLayoutListener = this::updateFloatingPosition;
        rootView.getViewTreeObserver().addOnGlobalLayoutListener(globalLayoutListener);

        rootView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {}

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                detach();
            }
        });
    }

    private void bindTargetInput(@NonNull EditText target) {
        target.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                openForTarget(target, true);
            }
        });

        target.setOnClickListener(v -> openForTarget(target, false));

        target.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (isSyncing) return;
                isSyncing = true;
                try {
                    String raw = s.toString().trim();
                    String clamped = clampPageText(raw);
                    if (!clamped.equals(s.toString())) {
                        target.setText(clamped);
                        target.setSelection(clamped.length());
                    }
                    if (activeTarget == target && floatingContainer.getVisibility() == View.VISIBLE) {
                        String existingFloating = floatingEdit.getText() != null
                                ? floatingEdit.getText().toString()
                                : "";
                        if (!clamped.equals(existingFloating)) {
                            floatingEdit.setText(clamped);
                            floatingEdit.setSelection(clamped.length());
                        }
                    }
                } finally {
                    isSyncing = false;
                }
                notifyRangeChanged();
            }
        });
    }

    private void openForTarget(@NonNull EditText target, boolean fromFocusChange) {
        boolean alreadyEditingSame = activeTarget == target && floatingEdit.hasFocus();
        if (!alreadyEditingSame) {
            activeTarget = target;
            updateLabel();
            syncFromTargetToFloating();
        } else if (fromFocusChange) {
            updateLabel();
        }

        openingPending = true;
        if (floatingContainer.getVisibility() != View.VISIBLE) {
            floatingContainer.setVisibility(View.VISIBLE);
        }
        floatingEdit.requestFocus();
        InputMethodManager imm = (InputMethodManager) rootView.getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(floatingEdit, InputMethodManager.SHOW_IMPLICIT);
        }
        updateFloatingPosition();
        rootView.postDelayed(() -> {
            if (openingPending && !wasImeVisible) {
                openingPending = false;
                updateFloatingPosition();
            }
        }, 400);
    }

    private void updateLabel() {
        String prefix = activeTarget == fromEdit ? "FROM" : "TO";
        int maxPages = maxPageSupplier.getMaxPages();
        if (maxPages > 0) {
            floatingLabel.setText(String.format(Locale.getDefault(), "%s (1–%d)", prefix, maxPages));
        } else {
            floatingLabel.setText(prefix);
        }
    }

    private void syncFromTargetToFloating() {
        if (activeTarget == null) return;
        isSyncing = true;
        try {
            String current = activeTarget.getText() != null
                    ? activeTarget.getText().toString().trim()
                    : "";
            floatingEdit.setText(current);
            floatingEdit.setSelection(current.length());
            floatingEdit.setHint(current.isEmpty() ? "1" : current);
        } finally {
            isSyncing = false;
        }
    }

    private void updateFloatingPosition() {
        Rect visibleFrame = new Rect();
        rootView.getWindowVisibleDisplayFrame(visibleFrame);

        boolean imeVisible;
        WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(rootView);
        if (rootInsets != null) {
            imeVisible = rootInsets.isVisible(WindowInsetsCompat.Type.ime());
        } else {
            int screenHeight = rootView.getRootView().getHeight();
            imeVisible = (screenHeight - visibleFrame.bottom) > screenHeight * 0.15f;
        }

        if (imeVisible && activeTarget != null) {
            openingPending = false;
            wasImeVisible = true;
            updateLabel();
            int[] rootLocation = new int[2];
            rootView.getLocationInWindow(rootLocation);
            int rootBottom = rootLocation[1] + rootView.getHeight();
            int overlap = Math.max(0, rootBottom - visibleFrame.bottom);
            floatingContainer.setTranslationY(-overlap);
            if (floatingContainer.getVisibility() != View.VISIBLE) {
                floatingContainer.setVisibility(View.VISIBLE);
            }
        } else if (openingPending && activeTarget != null) {
            floatingContainer.setTranslationY(0f);
            if (floatingContainer.getVisibility() != View.VISIBLE) {
                floatingContainer.setVisibility(View.VISIBLE);
            }
        } else {
            if (wasImeVisible && !imeVisible) {
                wasImeVisible = false;
                activeTarget = null;
                floatingEdit.clearFocus();
                fromEdit.clearFocus();
                toEdit.clearFocus();
            }
            floatingContainer.setTranslationY(0f);
            if (floatingContainer.getVisibility() != View.GONE) {
                floatingContainer.setVisibility(View.GONE);
            }
        }
    }

    /**
     * Hides the soft keyboard and dismisses the floating range editor.
     */
    public void dismiss() {
        InputMethodManager imm = (InputMethodManager) rootView.getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(floatingEdit.getWindowToken(), 0);
        }
        openingPending = false;
        wasImeVisible = false;
        activeTarget = null;
        floatingEdit.clearFocus();
        fromEdit.clearFocus();
        toEdit.clearFocus();
        floatingContainer.setTranslationY(0f);
        floatingContainer.setVisibility(View.GONE);
    }

    /**
     * Removes the global layout listener when the host view is detached or destroyed.
     */
    public void detach() {
        if (globalLayoutListener != null && rootView.getViewTreeObserver().isAlive()) {
            rootView.getViewTreeObserver().removeOnGlobalLayoutListener(globalLayoutListener);
            globalLayoutListener = null;
        }
    }

    private String clampPageText(String raw) {
        if (raw.isEmpty()) return "";
        int maxPages = maxPageSupplier.getMaxPages();
        if (maxPages <= 0) return raw;
        try {
            int value = Integer.parseInt(raw);
            if (value < 1) return "1";
            if (value > maxPages) return String.valueOf(maxPages);
            return String.valueOf(value);
        } catch (NumberFormatException e) {
            return "";
        }
    }

    private void notifyRangeChanged() {
        if (onRangeChanged != null) {
            onRangeChanged.run();
        }
    }
}
