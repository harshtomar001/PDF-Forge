package com.harsh.pdfstudio.fragments;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.textfield.TextInputEditText;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.PdfSecurityHelper;
import com.harsh.pdfstudio.ui.UnlockPdfActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UnlockPdfInputFragment extends Fragment {

    private Uri selectedPdfUri;
    private TextView fileNameTv;
    private TextView fileMetaTv;
    private TextView pickPdfBtn;
    private TextView statusPill;
    private TextInputEditText passwordInput;

    private final ExecutorService checkExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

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

    public UnlockPdfInputFragment() {
        super(R.layout.fragment_unlock_pdf_input);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        applySystemInsets(view);

        View backBtn = view.findViewById(R.id.unlock_back_btn);
        if (backBtn != null) {
            backBtn.setOnClickListener(v -> requireActivity().finish());
        }

        fileNameTv = view.findViewById(R.id.unlock_file_name);
        fileMetaTv = view.findViewById(R.id.unlock_file_meta);
        pickPdfBtn = view.findViewById(R.id.unlock_pick_pdf_btn);
        statusPill = view.findViewById(R.id.unlock_status_pill);
        passwordInput = view.findViewById(R.id.unlock_password_input);

        View.OnClickListener pickClick = v -> pdfPickerLauncher.launch(new String[]{"application/pdf"});
        if (pickPdfBtn != null) pickPdfBtn.setOnClickListener(pickClick);
        View fileCard = view.findViewById(R.id.unlock_file_card);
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

        View applyBtn = view.findViewById(R.id.unlock_apply_btn);
        if (applyBtn != null) {
            applyBtn.setOnClickListener(v -> submitUnlock());
        }
    }

    private void applySystemInsets(View root) {
        View toolbar = root.findViewById(R.id.unlock_toolbar);
        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), (int) (bars.top / 2f), v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }
        View bottomBar = root.findViewById(R.id.unlock_bottom_bar);
        if (bottomBar != null) {
            final int baseBottom = bottomBar.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(bottomBar, (v, insets) -> {
                Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), baseBottom + nav.bottom);
                return insets;
            });
        }
    }

    private void onPdfSelected(Uri uri) {
        selectedPdfUri = uri;
        String name = GetFileName.getFileName(requireContext(), uri);
        long bytes = File_Size.getFileSize(requireContext(), uri);

        if (fileNameTv != null) fileNameTv.setText(name != null ? name : "Selected PDF");
        if (fileMetaTv != null) fileMetaTv.setText(Byte_MB.convertByte(bytes));
        if (pickPdfBtn != null) pickPdfBtn.setText("Change");

        if (statusPill != null) {
            statusPill.setVisibility(View.VISIBLE);
            statusPill.setText("Checking encryption...");
        }
        checkExecutor.execute(() -> {
            boolean encrypted = PdfSecurityHelper.isPdfEncrypted(requireContext(), uri);
            mainHandler.post(() -> {
                if (isAdded() && statusPill != null) {
                    statusPill.setText(encrypted
                            ? "Encrypted PDF • Password required"
                            : "Not encrypted • No password set");
                }
            });
        });
    }

    private void submitUnlock() {
        if (selectedPdfUri == null) {
            Toast.makeText(requireContext(), "Please select a PDF first.", Toast.LENGTH_SHORT).show();
            return;
        }
        String pwd = passwordInput != null && passwordInput.getText() != null
                ? passwordInput.getText().toString()
                : "";
        if (getActivity() instanceof UnlockPdfActivity) {
            ((UnlockPdfActivity) getActivity()).unlockPdf(selectedPdfUri, pwd);
        }
    }

    @Override
    public void onDestroyView() {
        checkExecutor.shutdownNow();
        super.onDestroyView();
    }
}
