package com.harsh.pdfstudio.fragments;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ocr.OcrResult;
import com.harsh.pdfstudio.ocr.OcrViewModel;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.SaveFile;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Output & export fragment for OCR results:
 * - Displays engine used, pages processed, and word count
 * - Text / Preview toggle, inline editing, Copy, Save as TXT, Save as PDF
 */
public class OcrOutputFragment extends Fragment {

    private OcrViewModel viewModel;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private MaterialButton tabText;
    private MaterialButton tabPreview;
    private View textScroll;
    private View previewContainer;
    private com.github.chrisbanes.photoview.PhotoView ivPreview;
    private EditText etResultText;
    private MaterialButton btnEdit;
    private boolean isEditing = false;
    private int previewPageIndex = 0;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.ocr_output_frag, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity()).get(OcrViewModel.class);

        View toolbar = view.findViewById(R.id.ocr_output_toolbar);
        View bottomBar = view.findViewById(R.id.ocr_bottom_bar);
        TextView toolbarSub = null;
        if (toolbar != null) {
            TextView title = toolbar.findViewById(R.id.ocr_toolbar_title);
            toolbarSub = toolbar.findViewById(R.id.ocr_toolbar_subtitle);
            if (title != null) title.setText(R.string.ocr_result_title);
            if (toolbarSub != null) toolbarSub.setText("Review, edit, copy, or export extracted text");
            View back = toolbar.findViewById(R.id.back_arrow_ocr);
            com.harsh.pdfstudio.utils.FragmentBackNavigationHelper.finishActivityOnBack(this, back);
        }
        final int baseBottomPad = bottomBar != null ? bottomBar.getPaddingBottom() : 0;
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (toolbar != null) {
                toolbar.setPadding(toolbar.getPaddingLeft(), sys.top / 2, toolbar.getPaddingRight(), toolbar.getPaddingBottom());
            }
            if (bottomBar != null) {
                bottomBar.setPadding(bottomBar.getPaddingLeft(), bottomBar.getPaddingTop(),
                        bottomBar.getPaddingRight(), baseBottomPad + sys.bottom);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        TextView tvStats = view.findViewById(R.id.ocr_tv_result_stats);
        tabText = view.findViewById(R.id.ocr_tab_text);
        tabPreview = view.findViewById(R.id.ocr_tab_preview);
        textScroll = view.findViewById(R.id.ocr_text_scroll);
        previewContainer = view.findViewById(R.id.ocr_preview_container);
        ivPreview = view.findViewById(R.id.ocr_iv_preview);
        etResultText = view.findViewById(R.id.ocr_et_result_text);
        btnEdit = view.findViewById(R.id.ocr_btn_edit);

        OcrResult result = viewModel.getLastResult();
        if (result != null) {
            etResultText.setText(result.getText());
            int pages = result.getPagesProcessed();
            tvStats.setText(String.format(
                    Locale.getDefault(),
                    "%s • %s • %d %s • %d words",
                    result.getEngineUsed().getDisplayName(),
                    viewModel.getLanguage(),
                    pages,
                    pages == 1 ? "page" : "pages",
                    result.getWordCount()
            ));
        }

        final List<Bitmap> previewPages = viewModel.getPreviewPages();
        View previewPager = view.findViewById(R.id.ocr_preview_pager);
        TextView tvPreviewPage = view.findViewById(R.id.ocr_tv_preview_page);
        View btnPrevPreview = view.findViewById(R.id.ocr_btn_prev_preview);
        View btnNextPreview = view.findViewById(R.id.ocr_btn_next_preview);

        if (!previewPages.isEmpty()) {
            previewPageIndex = 0;
            ivPreview.setMinimumScale(1f);
            ivPreview.setMediumScale(2.5f);
            ivPreview.setMaximumScale(6f);
            ivPreview.setImageBitmap(previewPages.get(0));
            if (previewPages.size() > 1 && previewPager != null) {
                previewPager.setVisibility(View.VISIBLE);
                tvPreviewPage.setText(String.format(Locale.getDefault(), "1 / %d", previewPages.size()));
                btnPrevPreview.setOnClickListener(v -> {
                    if (previewPageIndex > 0) {
                        previewPageIndex--;
                        ivPreview.setImageBitmap(previewPages.get(previewPageIndex));
                        tvPreviewPage.setText(String.format(
                                Locale.getDefault(), "%d / %d", previewPageIndex + 1, previewPages.size()));
                    }
                });
                btnNextPreview.setOnClickListener(v -> {
                    if (previewPageIndex < previewPages.size() - 1) {
                        previewPageIndex++;
                        ivPreview.setImageBitmap(previewPages.get(previewPageIndex));
                        tvPreviewPage.setText(String.format(
                                Locale.getDefault(), "%d / %d", previewPageIndex + 1, previewPages.size()));
                    }
                });
            }
        }

        tabText.setOnClickListener(v -> switchTab(true));
        tabPreview.setOnClickListener(v -> switchTab(false));

        btnEdit.setOnClickListener(v -> {
            isEditing = !isEditing;
            etResultText.setEnabled(isEditing);
            btnEdit.setText(isEditing ? "Done" : getString(R.string.ocr_edit));
            if (isEditing) {
                etResultText.requestFocus();
                etResultText.setSelection(etResultText.getText().length());
            }
        });

        view.findViewById(R.id.ocr_btn_copy).setOnClickListener(v -> {
            ClipboardManager cb = (ClipboardManager) requireContext()
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (cb != null) {
                cb.setPrimaryClip(ClipData.newPlainText("OCR Text", etResultText.getText().toString()));
                Toast.makeText(requireContext(), "Copied to clipboard", Toast.LENGTH_SHORT).show();
            }
        });

        MaterialButton btnSaveTxt = view.findViewById(R.id.ocr_btn_save_txt);
        MaterialButton btnSavePdf = view.findViewById(R.id.ocr_btn_save_pdf);
        btnSaveTxt.setOnClickListener(v -> exportTxt());
        btnSavePdf.setOnClickListener(v -> exportPdf());

        boolean isPlainText = "Plain Text (.txt)".equalsIgnoreCase(viewModel.getOutputFormat());
        if (isPlainText) {
            btnSaveTxt.setVisibility(View.VISIBLE);
            btnSavePdf.setVisibility(View.GONE);
            btnSaveTxt.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.blue_color));
            btnSaveTxt.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_on_primary));
            btnSaveTxt.setIconTint(ContextCompat.getColorStateList(requireContext(), R.color.color_on_primary));
            if (toolbarSub != null) {
                toolbarSub.setText("Plain Text (.txt) — edit, copy, or save as .txt");
            }
        } else {
            btnSaveTxt.setVisibility(View.GONE);
            btnSavePdf.setVisibility(View.VISIBLE);
            if (toolbarSub != null) {
                toolbarSub.setText("Searchable PDF — review text or save as PDF");
            }
        }

        switchTab(true);
    }

    private void switchTab(boolean showText) {
        textScroll.setVisibility(showText ? View.VISIBLE : View.GONE);
        btnEdit.setVisibility(showText ? View.VISIBLE : View.GONE);
        previewContainer.setVisibility(showText ? View.GONE : View.VISIBLE);

        tabText.setBackgroundTintList(ContextCompat.getColorStateList(
                requireContext(), showText ? R.color.blue_color : android.R.color.transparent));
        tabText.setTextColor(ContextCompat.getColor(
                requireContext(), showText ? R.color.color_on_primary : R.color.color_text_secondary));

        tabPreview.setBackgroundTintList(ContextCompat.getColorStateList(
                requireContext(), !showText ? R.color.blue_color : android.R.color.transparent));
        tabPreview.setTextColor(ContextCompat.getColor(
                requireContext(), !showText ? R.color.color_on_primary : R.color.color_text_secondary));
    }

    private void exportTxt() {
        final String text = etResultText.getText().toString();
        final Context appCtx = requireContext().getApplicationContext();
        final String fileName = baseFileName() + "_ocr_" + System.currentTimeMillis() + ".txt";
        AppExecutors.diskIo().execute(() -> {
            Uri savedUri = SaveFile.saveTextFile(appCtx, fileName, text, "OCR");
            mainHandler.post(() -> {
                if (!isAdded()) return;
                if (savedUri != null) {
                    Toast.makeText(requireContext(), "Saved TXT to Downloads: " + fileName, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(requireContext(), "Failed to save TXT", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void exportPdf() {
        final String text = etResultText.getText().toString();
        final String base = baseFileName();
        com.harsh.pdfstudio.utils.SavePdfDialogHelper.show(
                requireContext(),
                base + "_ocr.pdf",
                finalFileName -> {
                    if (!isAdded()) return;
                    final Context appCtx = requireContext().getApplicationContext();
                    com.harsh.pdfstudio.utils.DownloadLoaderOverlay.show(this, "Downloading File...");
                    AppExecutors.diskIo().execute(() -> {
                        try {
                            com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(appCtx);
                            File outDir = new File(appCtx.getCacheDir(), "ocr_exports");
                            if (!outDir.exists() && !outDir.mkdirs()) {
                                throw new IOException("Unable to create export directory");
                            }
                            File outFile = new File(outDir, finalFileName);

                try (PDDocument doc = new PDDocument(MemoryUsageSetting.setupTempFileOnly())) {
                    PDPage page = new PDPage(PDRectangle.A4);
                    doc.addPage(page);

                    float margin = 48f;
                    float y = page.getMediaBox().getHeight() - margin;
                    float maxWidth = page.getMediaBox().getWidth() - margin * 2f;
                    float fontSize = 11f;
                    float leading = 16f;
                    PDType1Font font = PDType1Font.HELVETICA;

                    PDPageContentStream cs = new PDPageContentStream(doc, page);
                    cs.beginText();
                    cs.setFont(font, fontSize);
                    cs.newLineAtOffset(margin, y);

                    for (String line : wrapLines(text, font, fontSize, maxWidth)) {
                        if (y < margin + leading) {
                            cs.endText();
                            cs.close();
                            page = new PDPage(PDRectangle.A4);
                            doc.addPage(page);
                            y = page.getMediaBox().getHeight() - margin;
                            cs = new PDPageContentStream(doc, page);
                            cs.beginText();
                            cs.setFont(font, fontSize);
                            cs.newLineAtOffset(margin, y);
                        }
                        cs.showText(sanitizePdfText(line));
                        cs.newLineAtOffset(0, -leading);
                        y -= leading;
                    }
                    cs.endText();
                    cs.close();
                    doc.save(outFile);
                }

                Uri uri = FileProvider.getUriForFile(appCtx, appCtx.getPackageName() + ".provider", outFile);
                int pages = Math.max(1, Page_Count.getPdfPageCount(appCtx, uri));
                SaveFile.savePDF(appCtx, uri, outFile.getName(), pages, Byte_MB.convertByte(outFile.length()), false, "OCR PDF");

                mainHandler.post(() -> {
                    com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this);
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), "Saved PDF: " + outFile.getName(), Toast.LENGTH_SHORT).show();
                    Intent viewer = new Intent(requireContext(), PdfViewerActivity.class);
                    viewer.putExtra("pdf_uri", uri);
                    viewer.putExtra("pdf_name", outFile.getName());
                    startActivity(viewer);
                });
            } catch (IOException e) {
                mainHandler.post(() -> {
                    com.harsh.pdfstudio.utils.DownloadLoaderOverlay.hide(this);
                    if (isAdded()) {
                        Toast.makeText(requireContext(), "Failed to save PDF", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
                });
    }

    private String baseFileName() {
        String name = viewModel.getSourceFileName();
        if (name == null || name.trim().isEmpty()) {
            return "ocr_document";
        }
        String clean = name.replaceFirst("(?i)\\.[^.]+$", "").replaceAll("[\\\\/:*?\"<>|]", "_");
        return clean.isEmpty() ? "ocr_document" : clean;
    }

    private static List<String> wrapLines(String text, PDType1Font font, float fontSize, float maxWidth)
            throws IOException {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\\r?\\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (String word : paragraph.split("\\s+")) {
                String candidate = current.length() == 0 ? word : current + " " + word;
                float width = font.getStringWidth(sanitizePdfText(candidate)) / 1000f * fontSize;
                if (width > maxWidth && current.length() > 0) {
                    lines.add(current.toString());
                    current = new StringBuilder(word);
                } else {
                    current = new StringBuilder(candidate);
                }
            }
            if (current.length() > 0) {
                lines.add(current.toString());
            }
        }
        return lines;
    }

    private static String sanitizePdfText(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            sb.append(ch >= 32 && ch <= 255 ? ch : ' ');
        }
        return sb.toString();
    }
}
