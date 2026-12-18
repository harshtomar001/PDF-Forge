package com.harsh.pdfstudio.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.harsh.pdfstudio.R;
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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Binds the 4-state OCR UI (`ocr_state_empty`, `ocr_state_settings`,
 * `ocr_state_processing`, `ocr_state_result`) and handles PDF/Image/Camera input,
 * OCR settings, progress, text editing, copy, and TXT/PDF export.
 */
public class OcrActivity extends FontBaseActivity {

    private enum State {
        EMPTY,
        SETTINGS,
        PROCESSING,
        RESULT
    }

    private State currentState = State.EMPTY;

    private View emptyView;
    private View settingsView;
    private View processingView;
    private View resultView;

    // Settings views
    private TextView tvFileName;
    private TextView tvFileMeta;
    private ImageView ivFileIcon;
    private View rowPageRange;
    private TextView tvLanguageValue;
    private TextView tvOutputFormatValue;
    private TextView tvPageRangeValue;

    // Processing views
    private TextView tvProgress;

    // Result views
    private MaterialButton tabText;
    private MaterialButton tabPreview;
    private View textScroll;
    private View previewContainer;
    private ImageView ivPreview;
    private EditText etResultText;
    private MaterialButton btnEdit;

    // Selected source & settings
    @Nullable
    private Uri selectedUri;
    private boolean selectedIsPdf = true;
    private String selectedFileName = "Sample_Document.pdf";
    private int selectedPageCount = 1;
    private String selectedLanguage = "English";
    private String selectedOutputFormat = "Searchable PDF";
    private String selectedPageRange = "All Pages";

    @Nullable
    private Uri pendingCameraUri;
    @Nullable
    private Bitmap previewBitmap;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Future<?> activeTask;
    private volatile boolean cancelled = false;
    private boolean isEditingResult = false;

    private final ActivityResultLauncher<String[]> pdfPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    onSourceSelected(uri, true);
                }
            });

    private final ActivityResultLauncher<String> imagePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    onSourceSelected(uri, false);
                }
            });

    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (Boolean.TRUE.equals(success) && pendingCameraUri != null) {
                    onSourceSelected(pendingCameraUri, false);
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.ocr_background));

        LayoutInflater inflater = LayoutInflater.from(this);
        emptyView = inflater.inflate(R.layout.ocr_state_empty, root, false);
        settingsView = inflater.inflate(R.layout.ocr_state_settings, root, false);
        processingView = inflater.inflate(R.layout.ocr_state_processing, root, false);
        resultView = inflater.inflate(R.layout.ocr_state_result, root, false);

        root.addView(emptyView);
        root.addView(settingsView);
        root.addView(processingView);
        root.addView(resultView);
        setContentView(root);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });

        bindEmptyState();
        bindSettingsState();
        bindProcessingState();
        bindResultState();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });

        showState(State.EMPTY);
    }

    private void bindEmptyState() {
        View back = emptyView.findViewById(R.id.ocr_btn_back);
        if (back != null) {
            back.setOnClickListener(v -> finish());
        }
        View pro = emptyView.findViewById(R.id.ocr_badge_pro);
        if (pro != null) {
            pro.setOnClickListener(v -> startActivity(new Intent(this, UpgradeActivity.class)));
        }
        emptyView.findViewById(R.id.ocr_card_select_pdf).setOnClickListener(
                v -> pdfPickerLauncher.launch(new String[]{"application/pdf"}));
        emptyView.findViewById(R.id.ocr_card_scan_camera).setOnClickListener(v -> launchCameraCapture());
        emptyView.findViewById(R.id.ocr_card_select_image).setOnClickListener(
                v -> imagePickerLauncher.launch("image/*"));
    }

    private void bindSettingsState() {
        View back = settingsView.findViewById(R.id.ocr_btn_back);
        if (back != null) {
            back.setOnClickListener(v -> showState(State.EMPTY));
        }
        View pro = settingsView.findViewById(R.id.ocr_badge_pro);
        if (pro != null) {
            pro.setOnClickListener(v -> startActivity(new Intent(this, UpgradeActivity.class)));
        }

        tvFileName = settingsView.findViewById(R.id.ocr_tv_file_name);
        tvFileMeta = settingsView.findViewById(R.id.ocr_tv_file_meta);
        ivFileIcon = settingsView.findViewById(R.id.ocr_iv_file_icon);
        rowPageRange = settingsView.findViewById(R.id.ocr_row_page_range);
        tvLanguageValue = settingsView.findViewById(R.id.ocr_tv_language_value);
        tvOutputFormatValue = settingsView.findViewById(R.id.ocr_tv_output_format_value);
        tvPageRangeValue = settingsView.findViewById(R.id.ocr_tv_page_range_value);

        settingsView.findViewById(R.id.ocr_btn_remove_file).setOnClickListener(v -> {
            selectedUri = null;
            clearPreviewBitmap();
            showState(State.EMPTY);
        });

        settingsView.findViewById(R.id.ocr_row_language).setOnClickListener(v -> showChoiceDialog(
                "Select Language",
                new String[]{"English", "Spanish", "French", "German", "Italian", "Portuguese"},
                selectedLanguage,
                choice -> {
                    selectedLanguage = choice;
                    tvLanguageValue.setText(choice);
                }
        ));

        settingsView.findViewById(R.id.ocr_row_output_format).setOnClickListener(v -> showChoiceDialog(
                "Output Format",
                new String[]{"Searchable PDF", "Plain Text (.txt)"},
                selectedOutputFormat,
                choice -> {
                    selectedOutputFormat = choice;
                    tvOutputFormatValue.setText(choice);
                }
        ));

        rowPageRange.setOnClickListener(v -> showChoiceDialog(
                "Page Range",
                new String[]{"All Pages", "First Page Only"},
                selectedPageRange,
                choice -> {
                    selectedPageRange = choice;
                    tvPageRangeValue.setText(choice);
                }
        ));

        settingsView.findViewById(R.id.ocr_btn_start).setOnClickListener(v -> startOcrProcessing());
    }

    private void bindProcessingState() {
        View back = processingView.findViewById(R.id.ocr_btn_back);
        if (back != null) {
            back.setOnClickListener(v -> cancelProcessing());
        }
        tvProgress = processingView.findViewById(R.id.ocr_tv_progress);
        processingView.findViewById(R.id.ocr_btn_cancel).setOnClickListener(v -> cancelProcessing());
    }

    private void bindResultState() {
        resultView.findViewById(R.id.ocr_btn_back).setOnClickListener(v -> showState(State.SETTINGS));

        tabText = resultView.findViewById(R.id.ocr_tab_text);
        tabPreview = resultView.findViewById(R.id.ocr_tab_preview);
        textScroll = resultView.findViewById(R.id.ocr_text_scroll);
        previewContainer = resultView.findViewById(R.id.ocr_preview_container);
        ivPreview = resultView.findViewById(R.id.ocr_iv_preview);
        etResultText = resultView.findViewById(R.id.ocr_tv_result_text);
        btnEdit = resultView.findViewById(R.id.ocr_btn_edit);

        tabText.setOnClickListener(v -> switchResultTab(true));
        tabPreview.setOnClickListener(v -> switchResultTab(false));

        btnEdit.setOnClickListener(v -> {
            isEditingResult = !isEditingResult;
            etResultText.setEnabled(isEditingResult);
            btnEdit.setText(isEditingResult ? "Done" : getString(R.string.ocr_edit));
            if (isEditingResult) {
                etResultText.requestFocus();
                etResultText.setSelection(etResultText.getText().length());
            }
        });

        resultView.findViewById(R.id.ocr_btn_copy).setOnClickListener(v -> {
            String text = etResultText.getText().toString();
            ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cb != null) {
                cb.setPrimaryClip(ClipData.newPlainText("OCR Text", text));
                Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show();
            }
        });

        resultView.findViewById(R.id.ocr_btn_save_txt).setOnClickListener(v -> exportTextFile());
        resultView.findViewById(R.id.ocr_btn_save_pdf).setOnClickListener(v -> exportPdfFile());

        View moreBtn = resultView.findViewById(R.id.ocr_btn_more);
        moreBtn.setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(this, moreBtn);
            popup.getMenu().add(0, 1, 0, "Share Text");
            popup.getMenu().add(0, 2, 1, "New OCR");
            popup.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) {
                    Intent share = new Intent(Intent.ACTION_SEND);
                    share.setType("text/plain");
                    share.putExtra(Intent.EXTRA_TEXT, etResultText.getText().toString());
                    startActivity(Intent.createChooser(share, "Share OCR Text"));
                    return true;
                } else if (item.getItemId() == 2) {
                    selectedUri = null;
                    clearPreviewBitmap();
                    showState(State.EMPTY);
                    return true;
                }
                return false;
            });
            popup.show();
        });
    }

    private void showState(State state) {
        currentState = state;
        emptyView.setVisibility(state == State.EMPTY ? View.VISIBLE : View.GONE);
        settingsView.setVisibility(state == State.SETTINGS ? View.VISIBLE : View.GONE);
        processingView.setVisibility(state == State.PROCESSING ? View.VISIBLE : View.GONE);
        resultView.setVisibility(state == State.RESULT ? View.VISIBLE : View.GONE);
    }

    private void handleBackNavigation() {
        switch (currentState) {
            case PROCESSING:
                cancelProcessing();
                break;
            case RESULT:
                showState(State.SETTINGS);
                break;
            case SETTINGS:
                showState(State.EMPTY);
                break;
            case EMPTY:
            default:
                finish();
                break;
        }
    }

    private void launchCameraCapture() {
        try {
            File dir = new File(getCacheDir(), "ocr_camera");
            if (!dir.exists() && !dir.mkdirs()) {
                Toast.makeText(this, "Unable to open camera cache", Toast.LENGTH_SHORT).show();
                return;
            }
            File photo = new File(dir, "ocr_scan_" + System.currentTimeMillis() + ".jpg");
            pendingCameraUri = FileProvider.getUriForFile(
                    this, getPackageName() + ".provider", photo);
            cameraLauncher.launch(pendingCameraUri);
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, "Unable to launch camera", Toast.LENGTH_SHORT).show();
        }
    }

    private void onSourceSelected(@NonNull Uri uri, boolean isPdf) {
        if (isPdf) {
            try {
                getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
        }
        selectedUri = uri;
        selectedIsPdf = isPdf;
        selectedFileName = resolveDisplayName(uri, isPdf ? "Document.pdf" : "Image.jpg");
        long byteSize = resolveFileSize(uri);
        selectedPageCount = isPdf ? Math.max(1, Page_Count.getPdfPageCount(this, uri)) : 1;

        tvFileName.setText(selectedFileName);
        if (isPdf) {
            ivFileIcon.setImageResource(R.drawable.ocr_ic_pdf);
            tvFileMeta.setText(String.format(Locale.getDefault(), "%s • %d %s",
                    Byte_MB.convertByte(byteSize),
                    selectedPageCount,
                    selectedPageCount == 1 ? "page" : "pages"));
            rowPageRange.setVisibility(View.VISIBLE);
        } else {
            ivFileIcon.setImageResource(R.drawable.ocr_ic_image);
            tvFileMeta.setText(Byte_MB.convertByte(byteSize));
            rowPageRange.setVisibility(View.GONE);
        }
        showState(State.SETTINGS);
    }

    private void startOcrProcessing() {
        if (selectedUri == null) {
            Toast.makeText(this, "Please select a PDF or image first", Toast.LENGTH_SHORT).show();
            return;
        }
        cancelled = false;
        isEditingResult = false;
        etResultText.setEnabled(false);
        btnEdit.setText(getString(R.string.ocr_edit));

        final int totalPages = (selectedIsPdf && !"First Page Only".equals(selectedPageRange))
                ? Math.max(1, selectedPageCount)
                : 1;
        tvProgress.setText(String.format(Locale.getDefault(), "0 / %d pages processed", totalPages));
        showState(State.PROCESSING);

        final Uri targetUri = selectedUri;
        final boolean isPdf = selectedIsPdf;
        activeTask = executor.submit(() -> {
            String extractedText = "";
            Bitmap thumb = null;
            TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            try {
                if (isPdf) {
                    StringBuilder sb = new StringBuilder();
                    try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(targetUri, "r")) {
                        if (pfd != null) {
                            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                                int count = Math.min(totalPages, renderer.getPageCount());
                                for (int i = 0; i < count; i++) {
                                    if (cancelled || Thread.currentThread().isInterrupted()) {
                                        return;
                                    }
                                    Bitmap pageBmp = null;
                                    try (PdfRenderer.Page page = renderer.openPage(i)) {
                                        int pw = Math.max(1, page.getWidth());
                                        int ph = Math.max(1, page.getHeight());
                                        float scale = Math.min(2.5f, 2000f / Math.max(pw, ph));
                                        pageBmp = Bitmap.createBitmap(
                                                Math.max(1, Math.round(pw * scale)),
                                                Math.max(1, Math.round(ph * scale)),
                                                Bitmap.Config.ARGB_8888);
                                        pageBmp.eraseColor(android.graphics.Color.WHITE);
                                        page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                    }
                                    try {
                                        Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(pageBmp, 0)));
                                        String pageText = result != null ? result.getText() : "";
                                        if (pageText != null && !pageText.trim().isEmpty()) {
                                            if (sb.length() > 0) sb.append("\n\n");
                                            sb.append(pageText.trim());
                                        }
                                    } finally {
                                        if (i == 0) {
                                            thumb = pageBmp;
                                        } else if (pageBmp != null && !pageBmp.isRecycled()) {
                                            pageBmp.recycle();
                                        }
                                    }
                                    final int done = i + 1;
                                    mainHandler.post(() -> {
                                        if (!isFinishing() && !isDestroyed()) {
                                            tvProgress.setText(String.format(
                                                    Locale.getDefault(),
                                                    "%d / %d pages processed", done, count));
                                        }
                                    });
                                }
                            }
                        }
                    }
                    extractedText = sb.toString();
                } else {
                    InputImage image = InputImage.fromFilePath(this, targetUri);
                    Text result = Tasks.await(recognizer.process(image));
                    extractedText = result != null ? result.getText() : "";
                    mainHandler.post(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            tvProgress.setText("1 / 1 pages processed");
                        }
                    });
                    try (InputStream is = getContentResolver().openInputStream(targetUri)) {
                        if (is != null) {
                            thumb = BitmapFactory.decodeStream(is);
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                recognizer.close();
            }

            if (cancelled) {
                if (thumb != null && !thumb.isRecycled()) thumb.recycle();
                return;
            }

            final String finalText = (extractedText == null || extractedText.trim().isEmpty())
                    ? "No readable text detected in this document."
                    : extractedText.trim();
            final Bitmap finalThumb = thumb;

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || cancelled) {
                    if (finalThumb != null && !finalThumb.isRecycled()) finalThumb.recycle();
                    return;
                }
                clearPreviewBitmap();
                previewBitmap = finalThumb;
                if (finalThumb != null) {
                    ivPreview.setImageBitmap(finalThumb);
                }
                etResultText.setText(finalText);
                switchResultTab(true);
                showState(State.RESULT);
            });
        });
    }

    private void cancelProcessing() {
        cancelled = true;
        if (activeTask != null) {
            activeTask.cancel(true);
            activeTask = null;
        }
        showState(State.SETTINGS);
    }

    private void switchResultTab(boolean showText) {
        textScroll.setVisibility(showText ? View.VISIBLE : View.GONE);
        btnEdit.setVisibility(showText ? View.VISIBLE : View.GONE);
        previewContainer.setVisibility(showText ? View.GONE : View.VISIBLE);

        tabText.setBackgroundTintList(ContextCompat.getColorStateList(
                this, showText ? R.color.ocr_blue : android.R.color.transparent));
        tabText.setTextColor(ContextCompat.getColor(
                this, showText ? R.color.ocr_text : R.color.ocr_muted));

        tabPreview.setBackgroundTintList(ContextCompat.getColorStateList(
                this, !showText ? R.color.ocr_blue : android.R.color.transparent));
        tabPreview.setTextColor(ContextCompat.getColor(
                this, !showText ? R.color.ocr_text : R.color.ocr_muted));
    }

    private void exportTextFile() {
        String text = etResultText.getText().toString();
        executor.execute(() -> {
            try {
                File outDir = new File(getCacheDir(), "ocr_exports");
                if (!outDir.exists() && !outDir.mkdirs()) {
                    throw new IOException("Unable to create export directory");
                }
                String base = selectedFileName.replaceFirst("(?i)\\.[^.]+$", "");
                File outFile = new File(outDir, base + "_ocr_" + System.currentTimeMillis() + ".txt");
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(text.getBytes(StandardCharsets.UTF_8));
                }
                mainHandler.post(() -> Toast.makeText(
                        this, "Saved TXT: " + outFile.getName(), Toast.LENGTH_LONG).show());
            } catch (IOException e) {
                mainHandler.post(() -> Toast.makeText(
                        this, "Failed to save TXT", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void exportPdfFile() {
        String text = etResultText.getText().toString();
        executor.execute(() -> {
            try {
                PDFBoxResourceLoader.init(getApplicationContext());
                File outDir = new File(getCacheDir(), "ocr_exports");
                if (!outDir.exists() && !outDir.mkdirs()) {
                    throw new IOException("Unable to create export directory");
                }
                String base = selectedFileName.replaceFirst("(?i)\\.[^.]+$", "");
                File outFile = new File(outDir, base + "_ocr_" + System.currentTimeMillis() + ".pdf");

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

                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", outFile);
                int pages = Math.max(1, Page_Count.getPdfPageCount(this, uri));
                SaveFile.savePDF(this, uri, outFile.getName(), pages, Byte_MB.convertByte(outFile.length()), false);

                mainHandler.post(() -> {
                    Toast.makeText(this, "Saved PDF: " + outFile.getName(), Toast.LENGTH_SHORT).show();
                    Intent viewer = new Intent(this, PdfViewerActivity.class);
                    viewer.putExtra("pdf_uri", uri.toString());
                    viewer.putExtra("pdf_name", outFile.getName());
                    startActivity(viewer);
                });
            } catch (IOException e) {
                mainHandler.post(() -> Toast.makeText(
                        this, "Failed to save PDF", Toast.LENGTH_SHORT).show());
            }
        });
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

    @Nullable
    private Bitmap renderPdfFirstPage(Uri uri) {
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) return null;
            try (PdfRenderer renderer = new PdfRenderer(pfd);
                 PdfRenderer.Page page = renderer.openPage(0)) {
                int w = Math.max(1, page.getWidth());
                int h = Math.max(1, page.getHeight());
                float scale = Math.min(2f, 1080f / Math.max(w, h));
                Bitmap bmp = Bitmap.createBitmap(
                        Math.max(1, Math.round(w * scale)),
                        Math.max(1, Math.round(h * scale)),
                        Bitmap.Config.ARGB_8888);
                bmp.eraseColor(android.graphics.Color.WHITE);
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bmp;
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void showChoiceDialog(
            String title,
            String[] options,
            String current,
            java.util.function.Consumer<String> onSelected) {
        int checked = 0;
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(current)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(options, checked, (d, which) -> {
                    onSelected.accept(options[which]);
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String resolveDisplayName(Uri uri, String fallback) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = cursor.getString(idx);
                    if (name != null && !name.trim().isEmpty()) {
                        return name;
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        return fallback;
    }

    private long resolveFileSize(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return 0L;
    }

    private void clearPreviewBitmap() {
        if (ivPreview != null) {
            ivPreview.setImageDrawable(null);
        }
        if (previewBitmap != null && !previewBitmap.isRecycled()) {
            previewBitmap.recycle();
        }
        previewBitmap = null;
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        if (activeTask != null) {
            activeTask.cancel(true);
        }
        executor.shutdownNow();
        clearPreviewBitmap();
        super.onDestroy();
    }
}
