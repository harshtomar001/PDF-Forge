package com.harsh.pdfstudio.fragments;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;

public class PdfSecurityOutputFragment extends Fragment {

    private static final String ARG_URI = "arg_uri";
    private static final String ARG_NAME = "arg_name";
    private static final String ARG_SIZE = "arg_size";
    private static final String ARG_PAGES = "arg_pages";
    private static final String ARG_IS_LOCK = "arg_is_lock";

    public PdfSecurityOutputFragment() {
        super(R.layout.fragment_pdf_security_output);
    }

    public static PdfSecurityOutputFragment newInstance(
            Uri outputUri,
            String fileName,
            String fileSize,
            int pageCount,
            boolean isLockMode
    ) {
        PdfSecurityOutputFragment frag = new PdfSecurityOutputFragment();
        Bundle args = new Bundle();
        args.putString(ARG_URI, outputUri.toString());
        args.putString(ARG_NAME, fileName);
        args.putString(ARG_SIZE, fileSize);
        args.putInt(ARG_PAGES, pageCount);
        args.putBoolean(ARG_IS_LOCK, isLockMode);
        frag.setArguments(args);
        return frag;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View toolbar = view.findViewById(R.id.sec_out_toolbar);
        if (toolbar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbar, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), (int) (bars.top / 2f), v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }

        Bundle args = getArguments();
        if (args == null || args.getString(ARG_URI) == null) {
            return;
        }
        Uri outputUri = Uri.parse(args.getString(ARG_URI));
        String fileName = args.getString(ARG_NAME, "secured.pdf");
        String fileSize = args.getString(ARG_SIZE, "0 MB");
        int pageCount = args.getInt(ARG_PAGES, 1);
        boolean isLockMode = args.getBoolean(ARG_IS_LOCK, true);

        TextView toolbarTitle = view.findViewById(R.id.sec_out_toolbar_title);
        TextView toolbarSub = view.findViewById(R.id.sec_out_toolbar_sub);
        ImageView heroIcon = view.findViewById(R.id.sec_out_hero_icon);
        TextView heading = view.findViewById(R.id.sec_out_heading);
        TextView subheading = view.findViewById(R.id.sec_out_subheading);
        TextView nameTv = view.findViewById(R.id.sec_out_file_name);
        TextView metaTv = view.findViewById(R.id.sec_out_file_meta);

        if (isLockMode) {
            if (toolbarTitle != null) toolbarTitle.setText("Lock PDF");
            if (toolbarSub != null) toolbarSub.setText("Password protection applied");
            if (heroIcon != null) heroIcon.setImageResource(R.drawable.ic_lock_pdf);
            if (heading != null) heading.setText("PDF Locked!");
            if (subheading != null) subheading.setText("Your PDF is now encrypted with password protection.");
        } else {
            if (toolbarTitle != null) toolbarTitle.setText("Unlock PDF");
            if (toolbarSub != null) toolbarSub.setText("Password protection removed");
            if (heroIcon != null) heroIcon.setImageResource(R.drawable.ic_unlock_pdf);
            if (heading != null) heading.setText("PDF Unlocked!");
            if (subheading != null) subheading.setText("Password protection has been permanently removed.");
        }

        if (nameTv != null) nameTv.setText(fileName);
        if (metaTv != null) metaTv.setText(fileSize + " • " + pageCount + " Pages");
        com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                this, outputUri, fileName, pageCount, fileSize, isLockMode ? "Lock PDF" : "Unlock PDF"
        );

        View backBtn = view.findViewById(R.id.sec_out_back_btn);
        com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, backBtn);

        View previewBtn = view.findViewById(R.id.sec_out_preview_btn);
        if (previewBtn != null) {
            previewBtn.setOnClickListener(v -> {
                Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
                intent.putExtra("pdf_uri", outputUri);
                intent.putExtra("mode", "view");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(intent);
            });
        }

        View saveBtn = view.findViewById(R.id.sec_out_save_btn);
        if (saveBtn != null) {
            saveBtn.setOnClickListener(v -> com.harsh.pdfstudio.utils.SavePdfDialogHelper.show(
                    requireContext(),
                    fileName,
                    finalFileName -> {
                        if (!isAdded()) return;
                        android.content.Context appCtx = requireContext().getApplicationContext();
                        com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(this, "Downloading File...");
                        com.harsh.pdfstudio.utils.AppExecutors.diskIo().execute(() -> {
                            SaveFile.savePDF(appCtx, outputUri, finalFileName, pageCount, fileSize, true, isLockMode ? "Lock PDF" : "Unlock PDF");
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() -> com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this));
                            }
                        });
                    }
            ));
        }

        View shareBtn = view.findViewById(R.id.sec_out_share_btn);
        if (shareBtn != null) {
            shareBtn.setOnClickListener(v -> {
                Intent shareIntent = ShareFiles.sharePDF();
                shareIntent.putExtra(Intent.EXTRA_STREAM, outputUri);
                com.harsh.pdfstudio.utils.ShareFiles.attachClipData(shareIntent, outputUri);
                startActivity(Intent.createChooser(shareIntent, "Share PDF"));
            });
        }

        View anotherBtn = view.findViewById(R.id.sec_out_another_btn);
        if (anotherBtn != null) {
            anotherBtn.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
        }
    }
}
