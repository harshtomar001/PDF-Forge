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

        toolbar.setBackgroundResource(R.drawable.doc_pdf_toolbar_bg);
        main_image.setImageResource(R.drawable.doc_img);
        pdfIcon.setImageResource(R.drawable.pdf_icon_white_blue);
        ViewGroup.LayoutParams params = pdfIcon.getLayoutParams();
        params.width = 150;
        params.height = 150;
        pdfIcon.setLayoutParams(params);
        another_task.setImageResource(R.drawable.rotate_arrow_bgless);
        share.setImageResource(R.drawable.share_icon_blue);
        viewPdfIcon.setImageResource(R.drawable.view_icon);
        downloadBtn.setBackgroundResource(R.drawable.down_pdf_doc_pdf_bg);
        sharePDF.setBackgroundResource(R.drawable.share_outline_doc_pdf);
        shareTextView.setTextColor(ContextCompat.getColor(requireContext(), R.color.docx_primary));
        rot_rev_another.setTextColor(ContextCompat.getColor(requireContext(), R.color.docx_primary));
        shield_image.setImageResource(R.drawable.blue_shield_icon);

        shield_mainText.setTextColor(ContextCompat.getColor(requireContext(), R.color.docx_primary));
        shieldLayout.setBackgroundResource(R.drawable.sheild_bg_doc_pdf);

        titleName.setText("Converted PDF");
        titleText.setVisibility(View.GONE);
        rot_rev_another.setText(R.string.convert_another_docx_to_pdf);
        pdf_rot_rev.setText(R.string.docx_to_pdf_converted_successfully);
        pdf_down.setText(R.string.your_docx_file_is_converted);
    }
}
