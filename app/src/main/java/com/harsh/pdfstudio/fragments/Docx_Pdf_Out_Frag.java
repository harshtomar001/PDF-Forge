package com.harsh.pdfstudio.fragments;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.harsh.pdfstudio.R;

public class Docx_Pdf_Out_Frag extends Pptx_Pdf_Out_Frag {

    @Override
    public void onViewCreated(@NonNull View view, Bundle saved) {
        super.onViewCreated(view, saved);

        int blue = ContextCompat.getColor(requireContext(), R.color.docx_primary);
        toolbar.setBackgroundResource(R.drawable.doc_pdf_toolbar_bg);
        main_image.setImageResource(R.drawable.doc_to_pdf_icon);
        pdfIcon.setImageResource(R.drawable.ic_pdf_file_badge);
        another_task.setImageResource(R.drawable.ic_refresh);
        another_task.setColorFilter(blue);
        share.setImageResource(R.drawable.ic_share);
        share.setColorFilter(blue);
        viewPdfIcon.setImageResource(R.drawable.ic_open_pdf);
        viewPdfIcon.setColorFilter(blue);
        downloadBtn.setBackgroundResource(R.drawable.down_pdf_doc_pdf_bg);
        sharePDF.setBackgroundResource(R.drawable.share_outline_doc_pdf);
        shareTextView.setTextColor(blue);
        rot_rev_another.setTextColor(blue);
        shield_image.setImageResource(R.drawable.ic_shield_check);
        shield_image.setColorFilter(blue);
        shield_mainText.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_text_secondary));
        shieldLayout.setBackgroundResource(R.drawable.bg_card_surface_rounded);

        titleName.setText("Converted PDF");
        titleText.setVisibility(View.VISIBLE);
        titleText.setText("DOCX to PDF completed");
        rot_rev_another.setText(R.string.convert_another_docx_to_pdf);
        pdf_rot_rev.setText("Converted to PDF!");
        pdf_down.setText("Your Word document is converted and ready to download.");
    }
}
