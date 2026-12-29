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

public class WatermarkPdfOutputFragment extends Fragment {

    private static final String ARG_URI = "arg_uri";
    private static final String ARG_NAME = "arg_name";
    private static final String ARG_SIZE = "arg_size";
    private static final String ARG_PAGES = "arg_pages";

    public WatermarkPdfOutputFragment() {
        super(R.layout.fragment_pdf_security_output);
    }

    public static WatermarkPdfOutputFragment newInstance(
            Uri outputUri,
            String fileName,
            String fileSize,
            int pageCount
    ) {
        WatermarkPdfOutputFragment frag = new WatermarkPdfOutputFragment();
        Bundle args = new Bundle();
        args.putString(ARG_URI, outputUri.toString());
        args.putString(ARG_NAME, fileName);
        args.putString(ARG_SIZE, fileSize);
        args.putInt(ARG_PAGES, pageCount);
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
        if (args == null || args.getString(ARG_URI) == null) return;

        Uri outputUri = Uri.parse(args.getString(ARG_URI));
        String fileName = args.getString(ARG_NAME, "watermarked.pdf");
        String fileSize = args.getString(ARG_SIZE, "0 MB");
        int pageCount = args.getInt(ARG_PAGES, 1);

        TextView toolbarTitle = view.findViewById(R.id.sec_out_toolbar_title);
        TextView toolbarSub = view.findViewById(R.id.sec_out_toolbar_sub);
        ImageView heroIcon = view.findViewById(R.id.sec_out_hero_icon);
        TextView heading = view.findViewById(R.id.sec_out_heading);
        TextView subheading = view.findViewById(R.id.sec_out_subheading);
        TextView nameTv = view.findViewById(R.id.sec_out_file_name);
        TextView metaTv = view.findViewById(R.id.sec_out_file_meta);

        if (toolbarTitle != null) toolbarTitle.setText("Watermark PDF");
        if (toolbarSub != null) toolbarSub.setText("Watermark applied successfully");
        if (heroIcon != null) heroIcon.setImageResource(R.drawable.ic_watermark_pdf_tool);
        if (heading != null) heading.setText("Watermark Added!");
        if (subheading != null) subheading.setText("Your watermarked PDF is ready to preview, download, or share.");
        TextView shieldTv = view.findViewById(R.id.sec_out_shield_text);
        if (shieldTv != null) {
            shieldTv.setText("Watermark processing happens locally on your device. Original PDF stays untouched.");
        }
        if (nameTv != null) nameTv.setText(fileName);
        if (metaTv != null) metaTv.setText(fileSize + " • " + pageCount + " Pages");
        com.harsh.pdfstudio.utils.PdfOutputSettingsHelper.applyOnOutputReady(
                this, outputUri, fileName, pageCount, fileSize, "Watermark PDF"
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
                            SaveFile.savePDF(appCtx, outputUri, finalFileName, pageCount, fileSize, true, "Watermark PDF");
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
                startActivity(Intent.createChooser(shareIntent, "Share PDF"));
            });
        }

        View anotherBtn = view.findViewById(R.id.sec_out_another_btn);
        if (anotherBtn != null) anotherBtn.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
    }
}
