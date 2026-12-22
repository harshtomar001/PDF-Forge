package com.harsh.pdfstudio.ui;

import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.fragments.OcrInputFragment;

/**
 * Multi-fragment host Activity for the OCR tool, matching {@code CompressPDF},
 * {@code MergePdfActivity}, and {@code CreatePDF}.
 */

public class OcrActivity extends FontBaseActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.ocr_main);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.ocr_fragment_container, new OcrInputFragment())
                    .commit();
        }
    }
}
