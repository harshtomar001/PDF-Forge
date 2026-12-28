package com.harsh.pdfstudio.fragments;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ui.LockPdfActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;

public class LockPdfInputFragment extends Fragment {

    private Uri selectedPdfUri;
    private TextView fileNameTv;
    private TextView fileMetaTv;
    private TextView pickPdfBtn;
    private TextInputEditText passwordInput;
    private TextInputEditText confirmInput;
    private TextView strengthLabel;
    private MaterialSwitch allowPrintSwitch;
    private MaterialSwitch allowCopySwitch;

    private final ActivityResultLauncher<String[]> pdfPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null && isAdded()) {
                    try {
                        requireContext().getContentResolver().takePersistableUriPermission(
                                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        );
                    } catch (Exception ignored) {
                    }
                    onPdfSelected(uri);
                }
            });

    public LockPdfInputFragment() {
        super(R.layout.fragment_lock_pdf_input);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        applySystemInsets(view);

        View backBtn = view.findViewById(R.id.lock_back_btn);
        if (backBtn != null) {
            backBtn.setOnClickListener(v -> requireActivity().finish());
        }

        fileNameTv = view.findViewById(R.id.lock_file_name);
        fileMetaTv = view.findViewById(R.id.lock_file_meta);
        pickPdfBtn = view.findViewById(R.id.lock_pick_pdf_btn);
        passwordInput = view.findViewById(R.id.lock_password_input);
        confirmInput = view.findViewById(R.id.lock_confirm_input);
        strengthLabel = view.findViewById(R.id.lock_strength_label);
        allowPrintSwitch = view.findViewById(R.id.lock_allow_print_switch);
        allowCopySwitch = view.findViewById(R.id.lock_allow_copy_switch);

        View.OnClickListener pickClick = v -> pdfPickerLauncher.launch(new String[]{"application/pdf"});
        if (pickPdfBtn != null) pickPdfBtn.setOnClickListener(pickClick);
        View fileCard = view.findViewById(R.id.lock_file_card);
        if (fileCard != null) {
            fileCard.setOnClickListener(v -> {
                if (selectedPdfUri == null) {
                    pickClick.onClick(v);
                } else {
                    Intent viewerIntent = new Intent(requireContext(), com.harsh.pdfstudio.ui.PdfViewerActivity.class);
                    viewerIntent.putExtra("pdf_uri", selectedPdfUri);
                    viewerIntent.putExtra("mode", "preview");
                    viewerIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(viewerIntent);
                }
            });
        }

        if (passwordInput != null) {
            passwordInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    updateStrengthLabel(s != null ? s.toString() : "");
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        View applyBtn = view.findViewById(R.id.lock_apply_btn);
        if (applyBtn != null) {
            applyBtn.setOnClickListener(v -> submitLock());
        }
    }

    private void applySystemInsets(View root) {
        View toolbar = root.findViewById(R.id.lock_toolbar);
        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), (int) (bars.top / 2f), v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }
        View bottomBar = root.findViewById(R.id.lock_bottom_bar);
        if (bottomBar != null) {
            final int baseBottom = bottomBar.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(bottomBar, (v, insets) -> {
                Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + nav.bottom);
                return insets;
            });
        }
    }

    private final java.util.concurrent.atomic.AtomicInteger pickGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void onPdfSelected(Uri uri) {
        selectedPdfUri = uri;
        if (fileNameTv != null) fileNameTv.setText("Loading PDF...");
        if (fileMetaTv != null) fileMetaTv.setText("");
        if (pickPdfBtn != null) pickPdfBtn.setText("Change");

        com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                requireContext(),
                uri,
                pickGeneration,
                metadata -> {
                    if (!isAdded() || isRemoving() || getView() == null) return;
                    if (fileNameTv != null) {
                        fileNameTv.setText(metadata.displayName != null ? metadata.displayName : "Selected PDF");
                    }
                    if (fileMetaTv != null) {
                        String pageStr = metadata.pageCount > 0 ? (" • " + metadata.pageCount + " Pages") : "";
                        fileMetaTv.setText(Byte_MB.convertByte(metadata.sizeBytes) + pageStr);
                    }
                }
        );
    }

    private void updateStrengthLabel(String pwd) {
        if (strengthLabel == null || !isAdded()) return;
        if (pwd.isEmpty()) {
            strengthLabel.setText("Use at least 6 characters for stronger protection");
            strengthLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_text_secondary));
        } else if (pwd.length() < 6) {
            strengthLabel.setText("Strength: Weak (minimum 6 recommended)");
            strengthLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_error));
        } else if (pwd.length() < 10) {
            strengthLabel.setText("Strength: Fair");
            strengthLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_warning));
        } else {
            strengthLabel.setText("Strength: Strong");
            strengthLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_success));
        }
    }

    private void submitLock() {
        if (selectedPdfUri == null) {
            Toast.makeText(requireContext(), "Please select a PDF first.", Toast.LENGTH_SHORT).show();
            return;
        }
        String pwd = passwordInput != null && passwordInput.getText() != null
                ? passwordInput.getText().toString()
                : "";
        String confirm = confirmInput != null && confirmInput.getText() != null
                ? confirmInput.getText().toString()
                : "";

        if (pwd.isEmpty()) {
            Toast.makeText(requireContext(), "Enter a password.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!pwd.equals(confirm)) {
            Toast.makeText(requireContext(), "Passwords do not match.", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean allowPrint = allowPrintSwitch == null || allowPrintSwitch.isChecked();
        boolean allowCopy = allowCopySwitch != null && allowCopySwitch.isChecked();

        if (getActivity() instanceof LockPdfActivity) {
            ((LockPdfActivity) getActivity()).lockPdf(selectedPdfUri, pwd, allowPrint, allowCopy);
        }
    }
}
