package com.harsh.pdfstudio.fragments;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.harsh.pdfstudio.R;

public class Pptx_Pdf_Out_Frag extends BaseOutFragment_rev_rot_pdf {

    public Pptx_Pdf_Out_Frag() {
        super(R.layout.office_pdf_out_frag);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle saved) {
        super.onViewCreated(view, saved);

        View scrollView = view.findViewById(R.id.scrollView);
        com.harsh.pdfstudio.utils.WindowInsetsHelper.applyEdgeToEdge(
                view, toolbar, 2.0f, scrollView);

        int orange = ContextCompat.getColor(requireContext(), R.color.pptx_primary);
        toolbar.setBackgroundResource(R.drawable.ppt_pdf_toolbar_bg);
        main_image.setImageResource(R.drawable.ppt_to_pdf_icon);
        pdfIcon.setImageResource(R.drawable.ic_pdf_file_badge);
        another_task.setImageResource(R.drawable.ic_refresh);
        another_task.setColorFilter(orange);
        share.setImageResource(R.drawable.ic_share);
        share.setColorFilter(orange);
        viewPdfIcon.setImageResource(R.drawable.ic_open_pdf);
        viewPdfIcon.setColorFilter(orange);
        downloadBtn.setBackgroundResource(R.drawable.down_pdf_ppt_pdf_bg);
        sharePDF.setBackgroundResource(R.drawable.share_outline_ppt_pdf);
        shareTextView.setTextColor(orange);
        rot_rev_another.setTextColor(orange);
        shield_image.setImageResource(R.drawable.ic_shield_check);
        shield_image.setColorFilter(orange);
        shield_mainText.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_text_secondary));
        shieldLayout.setBackgroundResource(R.drawable.bg_card_surface_rounded);

        titleName.setText("Converted PDF");
        titleText.setVisibility(View.VISIBLE);
        titleText.setText("PPTX to PDF completed");
        rot_rev_another.setText("Convert Another PPT to PDF");
        pdf_rot_rev.setText("Converted to PDF!");
        pdf_down.setText("Your presentation is converted and ready to download.");
    }
}