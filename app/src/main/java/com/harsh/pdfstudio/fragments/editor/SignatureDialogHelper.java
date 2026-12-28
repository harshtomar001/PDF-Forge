package com.harsh.pdfstudio.fragments.editor;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.custom_view.SignaturePadView;

/**
 * Builds and manages the Vector Signature pad dialog for {@code Edit_Pdf_Edit_Page}
 * while leaving {@code activeSignatureDialog}, {@code activeSignatureHandle},
 * {@code SignatureOperation} registration, and export ownership on the host.
 */
public final class SignatureDialogHelper {

    public interface Host {
        @Nullable
        Context getUiContext();

        boolean isUiAlive();

        boolean isBackgroundExecutorAvailable();

        boolean isCurrentDialog(@NonNull AlertDialog dialog);

        void onDialogCreated(@NonNull AlertDialog dialog);

        void onCancelActiveHandle();

        void onDialogDismissed(@NonNull AlertDialog dialog);

        void onSignatureExported(SignaturePadView.VectorSignature vectorSignature);
    }

    private SignatureDialogHelper() {
    }

    @Nullable
    public static AlertDialog show(@NonNull Host host) {
        Context context = host.getUiContext();
        if (context == null || !host.isUiAlive()) {
            return null;
        }

        View dialogView = LayoutInflater.from(context)
                .inflate(R.layout.dialog_signature_pad, null, false);

        SignaturePadView signaturePad = dialogView.findViewById(R.id.signature_pad_view);
        MaterialButton undoStrokeBtn = dialogView.findViewById(R.id.btn_signature_undo);
        MaterialButton clearBtn = dialogView.findViewById(R.id.btn_signature_clear);
        MaterialCardView inkBlack = dialogView.findViewById(R.id.btn_ink_black);
        MaterialCardView inkBlue = dialogView.findViewById(R.id.btn_ink_blue);
        MaterialCardView inkRed = dialogView.findViewById(R.id.btn_ink_red);
        MaterialButton cancelBtn = dialogView.findViewById(R.id.btn_signature_cancel);
        MaterialButton applyBtn = dialogView.findViewById(R.id.btn_signature_apply);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setView(dialogView)
                .setCancelable(true)
                .create();
        host.onDialogCreated(dialog);

        undoStrokeBtn.setOnClickListener(v -> signaturePad.undoLastStroke());
        clearBtn.setOnClickListener(v -> signaturePad.clear());

        inkBlack.setOnClickListener(v -> {
            signaturePad.setInkColor(Color.BLACK);
            updateInkSelection(context, inkBlack, inkBlue, inkRed, inkBlack);
        });
        inkBlue.setOnClickListener(v -> {
            signaturePad.setInkColor(Color.parseColor("#1554B7"));
            updateInkSelection(context, inkBlack, inkBlue, inkRed, inkBlue);
        });
        inkRed.setOnClickListener(v -> {
            signaturePad.setInkColor(Color.parseColor("#D32F2F"));
            updateInkSelection(context, inkBlack, inkBlue, inkRed, inkRed);
        });

        cancelBtn.setOnClickListener(v -> {
            host.onCancelActiveHandle();
            dialog.cancel();
        });

        dialog.setOnCancelListener(d -> host.onCancelActiveHandle());

        applyBtn.setOnClickListener(v -> {
            if (!host.isUiAlive() || !host.isCurrentDialog(dialog) || !dialog.isShowing()) {
                return;
            }
            if (!signaturePad.hasSignature()) {
                Context uiContext = host.getUiContext();
                if (uiContext != null) {
                    Toast.makeText(uiContext, "Please draw a signature first", Toast.LENGTH_SHORT).show();
                }
                return;
            }
            if (!host.isBackgroundExecutorAvailable()) {
                return;
            }

            SignaturePadView.VectorSignature vectorSig = signaturePad.exportVectorSignature();
            if (vectorSig == null) {
                Context uiContext = host.getUiContext();
                if (uiContext != null) {
                    Toast.makeText(uiContext, "Unable to export signature", Toast.LENGTH_SHORT).show();
                }
                return;
            }

            dialog.dismiss();
            host.onSignatureExported(vectorSig);
        });

        dialog.setOnDismissListener(d -> host.onDialogDismissed(dialog));
        dialog.show();
        return dialog;
    }

    private static void updateInkSelection(
            @NonNull Context context,
            @NonNull MaterialCardView blackCard,
            @NonNull MaterialCardView blueCard,
            @NonNull MaterialCardView redCard,
            @NonNull MaterialCardView selectedCard) {
        int activeStroke = ContextCompat.getColor(context, R.color.color_primary);
        int inactiveStroke = ContextCompat.getColor(context, R.color.color_border);
        int activeWidth = Math.round(3 * context.getResources().getDisplayMetrics().density);
        int inactiveWidth = Math.round(1 * context.getResources().getDisplayMetrics().density);

        MaterialCardView[] cards = new MaterialCardView[]{blackCard, blueCard, redCard};
        for (MaterialCardView card : cards) {
            boolean isSelected = card == selectedCard;
            card.setStrokeColor(isSelected ? activeStroke : inactiveStroke);
            card.setStrokeWidth(isSelected ? activeWidth : inactiveWidth);
        }
    }
}
