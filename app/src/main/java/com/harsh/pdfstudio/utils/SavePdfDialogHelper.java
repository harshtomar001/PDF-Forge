package com.harsh.pdfstudio.utils;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.harsh.pdfstudio.R;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Modern Material 3 "Save PDF" filename prompt with live validation constraints.
 */
public final class SavePdfDialogHelper {

    public interface OnConfirmListener {
        void onConfirm(@NonNull String finalFileName);
    }

    private static final int MAX_BASE_LENGTH = 100;
    private static final Pattern INVALID_CHARS = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");

    private SavePdfDialogHelper() {
    }

    public static void show(
            @NonNull Context context,
            @Nullable String defaultFileName,
            @NonNull OnConfirmListener listener
    ) {
        show(context, defaultFileName, ContextCompat.getColor(context, R.color.blue_color), listener);
    }

    public static void show(
            @NonNull Context context,
            @Nullable String defaultFileName,
            @ColorInt int accentColor,
            @NonNull OnConfirmListener listener
    ) {
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_save_pdf, null, false);
        TextInputLayout inputLayout = root.findViewById(R.id.save_pdf_input_layout);
        TextInputEditText editText = root.findViewById(R.id.save_pdf_edit_text);
        MaterialButton cancelBtn = root.findViewById(R.id.save_pdf_cancel_btn);
        MaterialButton confirmBtn = root.findViewById(R.id.save_pdf_confirm_btn);
        ImageView icon = root.findViewById(R.id.save_pdf_icon);

        if (icon != null) {
            icon.setColorFilter(accentColor);
        }
        inputLayout.setBoxStrokeColor(accentColor);
        confirmBtn.setBackgroundTintList(ColorStateList.valueOf(accentColor));

        String baseName = stripPdfExtension(defaultFileName);
        if (baseName.isEmpty()) {
            baseName = "Document_" + System.currentTimeMillis();
        }
        if (baseName.length() > MAX_BASE_LENGTH) {
            baseName = baseName.substring(0, MAX_BASE_LENGTH);
        }
        editText.setText(baseName);
        editText.setSelection(baseName.length());

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(root);
        dialog.setCancelable(true);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int horizontalMargin = Math.round(24f * context.getResources().getDisplayMetrics().density);
            int width = context.getResources().getDisplayMetrics().widthPixels - horizontalMargin * 2;
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                inputLayout.setError(null);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        Runnable submit = () -> {
            String raw = editText.getText() != null ? editText.getText().toString() : "";
            String error = validateBaseName(raw);
            if (error != null) {
                inputLayout.setError(error);
                editText.requestFocus();
                return;
            }
            String finalName = normalizePdfFileName(raw);
            com.harsh.pdfstudio.managers.SettingsManager settingsManager =
                    new com.harsh.pdfstudio.managers.SettingsManager(context);
            if (settingsManager.isAskBeforeOverwriteEnabled()
                    && SaveFile.doesDownloadExist(context, finalName)) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                        .setTitle("Replace existing file?")
                        .setMessage("\"" + finalName + "\" already exists in Downloads. Do you want to replace it?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Replace", (d, w) -> {
                            SaveFile.markPendingOverwrite(finalName);
                            dialog.dismiss();
                            listener.onConfirm(finalName);
                        })
                        .show();
                return;
            }
            dialog.dismiss();
            listener.onConfirm(finalName);
        };

        confirmBtn.setOnClickListener(v -> submit.run());
        cancelBtn.setOnClickListener(v -> dialog.dismiss());
        editText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });

        dialog.show();
    }

    @Nullable
    public static String validateBaseName(@Nullable String rawInput) {
        String base = stripPdfExtension(rawInput);
        if (base.isEmpty()) {
            return "File name cannot be empty";
        }
        if (base.equals(".") || base.equals("..")) {
            return "Enter a valid file name";
        }
        if (base.length() > MAX_BASE_LENGTH) {
            return "File name must be " + MAX_BASE_LENGTH + " characters or fewer";
        }
        if (INVALID_CHARS.matcher(base).find()) {
            return "Avoid characters: \\ / : * ? \" < > |";
        }
        return null;
    }

    @NonNull
    public static String normalizePdfFileName(@Nullable String rawInput) {
        String base = stripPdfExtension(rawInput);
        if (base.isEmpty()) {
            base = "Document_" + System.currentTimeMillis();
        }
        return base + ".pdf";
    }

    @NonNull
    private static String stripPdfExtension(@Nullable String name) {
        if (name == null) {
            return "";
        }
        String trimmed = name.trim();
        if (trimmed.toLowerCase(Locale.US).endsWith(".pdf")) {
            return trimmed.substring(0, trimmed.length() - 4).trim();
        }
        return trimmed;
    }
}
