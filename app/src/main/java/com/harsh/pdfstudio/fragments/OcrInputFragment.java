package com.harsh.pdfstudio.fragments;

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
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ocr.MlKitOcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngine;
import com.harsh.pdfstudio.ocr.OcrEngineType;
import com.harsh.pdfstudio.ocr.OcrOptions;
import com.harsh.pdfstudio.ocr.OcrResult;
import com.harsh.pdfstudio.ocr.OcrViewModel;
import com.harsh.pdfstudio.ocr.PaddleOcrEngine;
import com.harsh.pdfstudio.ocr.PaddleOcrManager;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.Page_Count;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Future;

/**
 * Input & configuration fragment for OCR:
 * - File selection (PDF / Gallery Image / Camera Scan)
 * - Engine choice: Standard ML Kit vs on-demand downloaded Advanced PaddleOCR
 * - Preprocessing options (contrast enhancement & Otsu binarization)
 */
public class OcrInputFragment extends Fragment {

    private OcrViewModel viewModel;
    private PaddleOcrManager paddleManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private View selectedFileCard;
    private ImageView ivSelectedIcon;
    private TextView tvSelectedName;
    private TextView tvSelectedMeta;

    private TextView tvLanguageValue;
    private TextView tvOutputFormatValue;
    private View rowPageRange;
    private View dividerPageRange;
    private TextView tvPageRangeValue;
    private MaterialSwitch switchEnhance;
    private MaterialSwitch switchBinarize;

    private View loaderOverlay;
    private com.harsh.pdfstudio.custom_view.PdfOperationLoaderView ocrLoaderView;
    private TextView tvLoaderProgress;

    @Nullable
    private Uri pendingCameraUri;
    @Nullable
    private Future<?> activeTask;
    private volatile boolean cancelled = false;
    private boolean isDownloadingPaddle = false;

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

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.ocr_input_frag, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(requireActivity()).get(OcrViewModel.class);
        paddleManager = new PaddleOcrManager(requireContext());

        View toolbar = view.findViewById(R.id.ocr_input_toolbar);
        View bottomBar = view.findViewById(R.id.ocr_bottom_bar);
        if (toolbar != null) {
            View back = toolbar.findViewById(R.id.back_arrow_ocr);
            if (back != null) {
                back.setOnClickListener(v -> requireActivity().finish());
            }
        }
        applyEdgeToEdgeInsets(view, toolbar, bottomBar);

        selectedFileCard = view.findViewById(R.id.ocr_selected_file_card);
        ivSelectedIcon = view.findViewById(R.id.ocr_iv_selected_icon);
        tvSelectedName = view.findViewById(R.id.ocr_tv_selected_name);
        tvSelectedMeta = view.findViewById(R.id.ocr_tv_selected_meta);

        view.findViewById(R.id.ocr_btn_pick_pdf).setOnClickListener(
                v -> pdfPickerLauncher.launch(new String[]{"application/pdf"}));
        view.findViewById(R.id.ocr_btn_pick_image).setOnClickListener(
                v -> imagePickerLauncher.launch("image/*"));
        view.findViewById(R.id.ocr_btn_camera).setOnClickListener(v -> launchCameraCapture());
        view.findViewById(R.id.ocr_btn_clear_file).setOnClickListener(v -> {
            viewModel.clearSource();
            syncSelectedFileUi();
        });
        selectedFileCard.setOnClickListener(v -> openSelectedSourcePreview());

        // Settings & Preprocessing
        tvLanguageValue = view.findViewById(R.id.ocr_tv_language_value);
        tvOutputFormatValue = view.findViewById(R.id.ocr_tv_output_format_value);
        rowPageRange = view.findViewById(R.id.ocr_row_page_range);
        dividerPageRange = view.findViewById(R.id.ocr_divider_page_range);
        tvPageRangeValue = view.findViewById(R.id.ocr_tv_page_range_value);
        switchEnhance = view.findViewById(R.id.ocr_switch_enhance);
        switchBinarize = view.findViewById(R.id.ocr_switch_binarize);

        view.findViewById(R.id.ocr_row_language).setOnClickListener(v -> showChoiceDialog(
                "Select Language",
                new String[]{"English", "Hindi", "Spanish", "French", "German", "Italian", "Portuguese"},
                viewModel.getLanguage(),
                choice -> {
                    viewModel.setLanguage(choice);
                    tvLanguageValue.setText(choice);
                }
        ));

        view.findViewById(R.id.ocr_row_output_format).setOnClickListener(v -> showChoiceDialog(
                "Output Format",
                new String[]{"Searchable PDF", "Plain Text (.txt)"},
                viewModel.getOutputFormat(),
                choice -> {
                    viewModel.setOutputFormat(choice);
                    tvOutputFormatValue.setText(choice);
                }
        ));

        rowPageRange.setOnClickListener(v -> showChoiceDialog(
                "Page Range",
                new String[]{"All Pages", "First Page Only"},
                viewModel.getPageRange(),
                choice -> {
                    viewModel.setPageRange(choice);
                    tvPageRangeValue.setText(choice);
                }
        ));

        switchEnhance.setChecked(viewModel.isEnhanceContrast());
        switchEnhance.setOnCheckedChangeListener((btn, checked) -> viewModel.setEnhanceContrast(checked));
        switchBinarize.setChecked(viewModel.isBinarizeScan());
        switchBinarize.setOnCheckedChangeListener((btn, checked) -> viewModel.setBinarizeScan(checked));

        tvLanguageValue.setText(viewModel.getLanguage());
        tvOutputFormatValue.setText(viewModel.getOutputFormat());
        tvPageRangeValue.setText(viewModel.getPageRange());

        // Start CTA + Loader
        loaderOverlay = view.findViewById(R.id.ocr_loader_overlay);
        ocrLoaderView = view.findViewById(R.id.ocr_loader_view);
        if (ocrLoaderView != null) {
            ocrLoaderView.setLoaderType(
                    com.harsh.pdfstudio.custom_view.PdfOperationLoaderView.LoaderType.OCR_1
            );
        }
        tvLoaderProgress = view.findViewById(R.id.ocr_tv_loader_progress);
        view.findViewById(R.id.ocr_btn_cancel_processing).setOnClickListener(v -> cancelOcr());
        view.findViewById(R.id.ocr_btn_start).setOnClickListener(v -> onStartOcrClicked());

        syncSelectedFileUi();
    }

    private void openSelectedSourcePreview() {
        Uri uri = viewModel.getSourceUri();
        if (uri == null) {
            return;
        }
        if (viewModel.isSourcePdf()) {
            Intent intent = new Intent(requireContext(), com.harsh.pdfstudio.ui.PdfViewerActivity.class);
            intent.putExtra("pdf_uri", uri);
            intent.putExtra("pdf_name", viewModel.getSourceFileName());
            startActivity(intent);
        } else {
            Intent intent = new Intent(requireContext(), com.harsh.pdfstudio.ui.ImageViewActivity.class);
            intent.putExtra("image_uri", uri);
            startActivity(intent);
        }
    }

    private void onStartOcrClicked() {
        if (viewModel.getSourceUri() == null) {
            Toast.makeText(requireContext(), "Please choose a PDF or image first", Toast.LENGTH_SHORT).show();
            return;
        }
        showEnginePickerSheet();
    }

    private void showEnginePickerSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View sheetView = LayoutInflater.from(requireContext())
                .inflate(R.layout.ocr_engine_picker_sheet, null, false);
        sheet.setContentView(sheetView);

        View cardMlkit = sheetView.findViewById(R.id.ocr_sheet_card_mlkit);
        View cardPaddle = sheetView.findViewById(R.id.ocr_sheet_card_paddle);
        TextView badgePaddle = sheetView.findViewById(R.id.ocr_sheet_badge_paddle);
        LinearProgressIndicator progressPaddle = sheetView.findViewById(R.id.ocr_sheet_paddle_progress);

        final String selectedLang = viewModel.getLanguage();
        if (paddleManager.isModelBundleReady(selectedLang)) {
            badgePaddle.setText("Ready");
            badgePaddle.setBackgroundResource(R.drawable.quality_90_bg);
            badgePaddle.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_success));
        } else {
            badgePaddle.setText("Get");
            badgePaddle.setBackgroundResource(R.drawable.ocr_badge_pro);
            badgePaddle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ocr_gold));
        }

        cardMlkit.setOnClickListener(v -> {
            if (isDownloadingPaddle) return;
            viewModel.setEngineType(OcrEngineType.ML_KIT);
            sheet.dismiss();
            startOcr();
        });

        cardPaddle.setOnClickListener(v -> {
            if (paddleManager.isModelBundleReady(selectedLang)) {
                viewModel.setEngineType(OcrEngineType.PADDLE_OCR);
                sheet.dismiss();
                startOcr();
                return;
            }
            if (isDownloadingPaddle) {
                return;
            }
            isDownloadingPaddle = true;
            progressPaddle.setVisibility(View.VISIBLE);
            progressPaddle.setProgress(0);
            badgePaddle.setText("0%");

            paddleManager.downloadModelsIfNeeded(selectedLang, new PaddleOcrManager.DownloadListener() {
                @Override
                public void onProgress(int percent) {
                    if (!isAdded()) return;
                    progressPaddle.setProgress(percent);
                    badgePaddle.setText(percent + "%");
                }

                @Override
                public void onReady() {
                    isDownloadingPaddle = false;
                    if (!isAdded()) return;
                    progressPaddle.setVisibility(View.GONE);
                    badgePaddle.setText("Ready");
                    badgePaddle.setBackgroundResource(R.drawable.quality_90_bg);
                    badgePaddle.setTextColor(ContextCompat.getColor(requireContext(), R.color.color_success));
                    viewModel.setEngineType(OcrEngineType.PADDLE_OCR);
                    if (sheet.isShowing()) {
                        sheet.dismiss();
                    }
                    startOcr();
                }

                @Override
                public void onFailed(String error) {
                    isDownloadingPaddle = false;
                    if (!isAdded()) return;
                    progressPaddle.setVisibility(View.GONE);
                    badgePaddle.setText("Get");
                    badgePaddle.setBackgroundResource(R.drawable.ocr_badge_pro);
                    badgePaddle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ocr_gold));
                    Toast.makeText(requireContext(), "Download failed: " + error, Toast.LENGTH_LONG).show();
                }
            });
        });

        sheet.setOnDismissListener(d -> isDownloadingPaddle = false);
        sheet.show();
    }

    private void syncSelectedFileUi() {
        Uri uri = viewModel.getSourceUri();
        if (uri == null) {
            selectedFileCard.setVisibility(View.GONE);
            rowPageRange.setVisibility(View.VISIBLE);
            dividerPageRange.setVisibility(View.VISIBLE);
            return;
        }
        selectedFileCard.setVisibility(View.VISIBLE);
        tvSelectedName.setText(viewModel.getSourceFileName());
        if (viewModel.isSourcePdf()) {
            ivSelectedIcon.setImageResource(R.drawable.ocr_ic_pdf);
            int pages = viewModel.getSourcePageCount();
            tvSelectedMeta.setText(String.format(Locale.getDefault(), "%s • %d %s",
                    Byte_MB.convertByte(viewModel.getSourceFileSizeBytes()),
                    pages,
                    pages == 1 ? "page" : "pages"));
            rowPageRange.setVisibility(View.VISIBLE);
            dividerPageRange.setVisibility(View.VISIBLE);
        } else {
            ivSelectedIcon.setImageResource(R.drawable.ocr_ic_image);
            tvSelectedMeta.setText(Byte_MB.convertByte(viewModel.getSourceFileSizeBytes()));
            rowPageRange.setVisibility(View.GONE);
            dividerPageRange.setVisibility(View.GONE);
        }
    }

    private void launchCameraCapture() {
        try {
            File dir = new File(requireContext().getCacheDir(), "ocr_camera");
            if (!dir.exists() && !dir.mkdirs()) {
                Toast.makeText(requireContext(), "Unable to open camera cache", Toast.LENGTH_SHORT).show();
                return;
            }
            File photo = new File(dir, "ocr_scan_" + System.currentTimeMillis() + ".jpg");
            pendingCameraUri = FileProvider.getUriForFile(
                    requireContext(),
                    requireContext().getPackageName() + ".provider",
                    photo
            );
            cameraLauncher.launch(pendingCameraUri);
        } catch (IllegalArgumentException e) {
            Toast.makeText(requireContext(), "Unable to launch camera", Toast.LENGTH_SHORT).show();
        }
    }

    private final java.util.concurrent.atomic.AtomicInteger pickGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void onSourceSelected(@NonNull Uri uri, boolean isPdf) {
        Context ctx = requireContext();
        if (isPdf) {
            try {
                ctx.getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            com.harsh.pdfstudio.utils.PdfMetadataLoader.loadAsync(
                    ctx,
                    uri,
                    pickGeneration,
                    metadata -> {
                        if (!isAdded() || isRemoving() || getView() == null) return;
                        String name = (metadata.displayName != null && !metadata.displayName.trim().isEmpty())
                                ? metadata.displayName
                                : "Document.pdf";
                        viewModel.setSource(uri, true, name, metadata.sizeBytes, Math.max(1, metadata.pageCount));
                        syncSelectedFileUi();
                    }
            );
            return;
        }
        String name = resolveDisplayName(ctx, uri, "Image.jpg");
        long size = resolveFileSize(ctx, uri);
        viewModel.setSource(uri, false, name, size, 1);
        // Camera/photo scans benefit from binarization by default
        viewModel.setBinarizeScan(true);
        switchBinarize.setChecked(true);
        syncSelectedFileUi();
    }

    private void startOcr() {
        Uri targetUri = viewModel.getSourceUri();
        if (targetUri == null) {
            Toast.makeText(requireContext(), "Please choose a PDF or image first", Toast.LENGTH_SHORT).show();
            return;
        }
        final OcrOptions options = viewModel.buildOptions();
        if (options.getEngineType() == OcrEngineType.PADDLE_OCR
                && !paddleManager.isModelBundleReady(options.getLanguage())) {
            Toast.makeText(requireContext(), "Please download PaddleOCR first", Toast.LENGTH_SHORT).show();
            return;
        }

        cancelled = false;
        final boolean isPdf = viewModel.isSourcePdf();
        final int totalPages = (isPdf && !"First Page Only".equals(options.getPageRange()))
                ? Math.max(1, viewModel.getSourcePageCount())
                : 1;
        tvLoaderProgress.setText(String.format(Locale.getDefault(), "0 / %d pages processed", totalPages));
        loaderOverlay.setVisibility(View.VISIBLE);
        if (ocrLoaderView != null) {
            ocrLoaderView.startAnimation();
        }

        final Context appContext = requireContext().getApplicationContext();
        activeTask = AppExecutors.cpu().submit(() -> {
            StringBuilder extracted = new StringBuilder();
            List<Bitmap> previewPages = new ArrayList<>();
            int processedCount = 0;

            try (OcrEngine engine = options.getEngineType() == OcrEngineType.PADDLE_OCR
                    ? new PaddleOcrEngine()
                    : new MlKitOcrEngine()) {
                if (isPdf) {
                    try (ParcelFileDescriptor pfd = appContext.getContentResolver().openFileDescriptor(targetUri, "r")) {
                        if (pfd != null) {
                            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                                int count = Math.min(totalPages, renderer.getPageCount());
                                for (int i = 0; i < count; i++) {
                                    if (cancelled || Thread.currentThread().isInterrupted()) {
                                        recycleList(previewPages);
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
                                                Bitmap.Config.ARGB_8888
                                        );
                                        pageBmp.eraseColor(android.graphics.Color.WHITE);
                                        page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                    }
                                    try {
                                        String text = engine.recognizePage(appContext, pageBmp, options);
                                        if (text != null && !text.trim().isEmpty()) {
                                            if (extracted.length() > 0) extracted.append("\n\n");
                                            extracted.append(text.trim());
                                        }
                                        processedCount = i + 1;
                                    } finally {
                                        Bitmap scaledPreview = createPreviewThumbnail(pageBmp, 1100);
                                        if (scaledPreview != null) {
                                            previewPages.add(scaledPreview);
                                        }
                                        if (pageBmp != null && pageBmp != scaledPreview && !pageBmp.isRecycled()) {
                                            pageBmp.recycle();
                                        }
                                    }
                                    final int done = processedCount;
                                    mainHandler.post(() -> {
                                        if (isAdded()) {
                                            tvLoaderProgress.setText(String.format(
                                                    Locale.getDefault(), "%d / %d pages processed", done, count));
                                        }
                                    });
                                }
                            }
                        }
                    }
                } else {
                    Bitmap imgBmp = null;
                    try (InputStream is = appContext.getContentResolver().openInputStream(targetUri)) {
                        if (is != null) {
                            imgBmp = BitmapFactory.decodeStream(is);
                        }
                    }
                    if (imgBmp != null) {
                        String text = engine.recognizePage(appContext, imgBmp, options);
                        if (text != null) {
                            extracted.append(text.trim());
                        }
                        processedCount = 1;
                        Bitmap scaledPreview = createPreviewThumbnail(imgBmp, 1280);
                        if (scaledPreview != null) {
                            previewPages.add(scaledPreview);
                        }
                        if (scaledPreview != imgBmp && !imgBmp.isRecycled()) {
                            imgBmp.recycle();
                        }
                    }
                    mainHandler.post(() -> {
                        if (isAdded()) {
                            tvLoaderProgress.setText("1 / 1 pages processed");
                        }
                    });
                }
            } catch (IOException | RuntimeException e) {
                final String msg = e.getMessage() != null ? e.getMessage() : "OCR failed";
                recycleList(previewPages);
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    if (ocrLoaderView != null) ocrLoaderView.stopAnimation();
                    loaderOverlay.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                });
                return;
            }

            if (cancelled) {
                recycleList(previewPages);
                return;
            }

            String finalText = extracted.toString().trim();
            if (finalText.isEmpty()) {
                finalText = "No readable text detected in this document.";
            }
            final OcrResult ocrResult = new OcrResult(finalText, Math.max(1, processedCount), options.getEngineType());

            mainHandler.post(() -> {
                if (!isAdded() || cancelled) {
                    recycleList(previewPages);
                    return;
                }
                if (ocrLoaderView != null) ocrLoaderView.stopAnimation();
                loaderOverlay.setVisibility(View.GONE);
                viewModel.setPreviewPages(previewPages);
                viewModel.setLastResult(ocrResult);

                getParentFragmentManager()
                        .beginTransaction()
                        .replace(R.id.ocr_fragment_container, new OcrOutputFragment())
                        .addToBackStack("ocr_output")
                        .commit();
            });
        });
    }

    private void cancelOcr() {
        cancelled = true;
        if (activeTask != null) {
            activeTask.cancel(true);
            activeTask = null;
        }
        if (ocrLoaderView != null) {
            ocrLoaderView.stopAnimation();
        }
        if (loaderOverlay != null) {
            loaderOverlay.setVisibility(View.GONE);
        }
    }

    private void showChoiceDialog(
            String title,
            String[] options,
            String current,
            java.util.function.Consumer<String> onSelected) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View sheetView = inflater.inflate(R.layout.ocr_option_picker_sheet, null, false);
        sheet.setContentView(sheetView);

        TextView tvTitle = sheetView.findViewById(R.id.ocr_sheet_option_title);
        LinearLayout list = sheetView.findViewById(R.id.ocr_sheet_option_list);
        tvTitle.setText(title);

        int blueColor = ContextCompat.getColor(requireContext(), R.color.blue_color);
        int borderColor = ContextCompat.getColor(requireContext(), R.color.color_border);
        float density = getResources().getDisplayMetrics().density;

        for (String option : options) {
            com.google.android.material.card.MaterialCardView itemCard =
                    (com.google.android.material.card.MaterialCardView) inflater.inflate(
                            R.layout.ocr_option_picker_item, list, false);
            TextView tvLabel = itemCard.findViewById(R.id.ocr_option_item_label);
            TextView tvDesc = itemCard.findViewById(R.id.ocr_option_item_desc);
            ImageView ivCheck = itemCard.findViewById(R.id.ocr_option_item_check);
            tvLabel.setText(option);
            if (tvDesc != null) {
                if ("Searchable PDF".equals(option)) {
                    tvDesc.setText("Creates a PDF with selectable OCR text layer & page preview");
                    tvDesc.setVisibility(View.VISIBLE);
                } else if ("Plain Text (.txt)".equals(option)) {
                    tvDesc.setText("Extracts clean raw text for copying, editing, or .txt export");
                    tvDesc.setVisibility(View.VISIBLE);
                } else {
                    tvDesc.setVisibility(View.GONE);
                }
            }

            boolean selected = option.equals(current);
            ivCheck.setVisibility(selected ? View.VISIBLE : View.GONE);
            itemCard.setStrokeColor(selected ? blueColor : borderColor);
            itemCard.setStrokeWidth(Math.round((selected ? 1.5f : 1f) * density));
            tvLabel.setTextColor(selected
                    ? blueColor
                    : ContextCompat.getColor(requireContext(), R.color.color_text_primary));

            itemCard.setOnClickListener(v -> {
                onSelected.accept(option);
                sheet.dismiss();
            });
            list.addView(itemCard);
        }

        sheet.show();
    }

    private static String resolveDisplayName(Context ctx, Uri uri, String fallback) {
        try (Cursor cursor = ctx.getContentResolver().query(uri, null, null, null, null)) {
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

    private static long resolveFileSize(Context ctx, Uri uri) {
        try (Cursor cursor = ctx.getContentResolver().query(uri, null, null, null, null)) {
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

    private static Bitmap createPreviewThumbnail(@Nullable Bitmap src, int maxDim) {
        if (src == null || src.isRecycled()) {
            return null;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        int maxSide = Math.max(w, h);
        if (maxSide <= maxDim) {
            return src.copy(Bitmap.Config.ARGB_8888, false);
        }
        float scale = maxDim / (float) maxSide;
        return Bitmap.createScaledBitmap(
                src,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)),
                true
        );
    }

    private static void recycleList(List<Bitmap> bitmaps) {
        for (Bitmap bmp : bitmaps) {
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
        }
        bitmaps.clear();
    }

    private static void applyEdgeToEdgeInsets(View root, @Nullable View toolbar, @Nullable View bottomBar) {
        final int baseBottomPad = bottomBar != null ? bottomBar.getPaddingBottom() : 0;
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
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
        ViewCompat.requestApplyInsets(root);
    }

    @Override
    public void onDestroyView() {
        cancelOcr();
        super.onDestroyView();
    }
}
