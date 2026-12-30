package com.harsh.pdfstudio.ui;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.print.PrintManager;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.MenuCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.harsh.pdfstudio.viewer.NativePdfViewerView;
import com.harsh.pdfstudio.viewer.PdfPageAdapter;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.PdfBookmarkAdapter;
import com.harsh.pdfstudio.adapter.PdfThumbnailAdapter;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.GetFileName;
import com.harsh.pdfstudio.utils.Page_Count;
import com.harsh.pdfstudio.utils.PdfBookmarkStore;
import com.harsh.pdfstudio.utils.PdfPrintDocumentAdapter;
import com.harsh.pdfstudio.utils.SaveFile;
import com.harsh.pdfstudio.utils.ShareFiles;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PdfViewerActivity extends FontBaseActivity {

    private static final String STATE_CURRENT_PAGE = "state_current_page";
    private static final long INDICATOR_HIDE_DELAY_MS = 1800L;
    private static final long CONTROLS_HIDE_DELAY_MS = 2500L;
    private static final float ZOOM_STEP = 0.5f;
    private static final float MIN_ZOOM = 0.5f;
    private static final float MID_ZOOM = 1.75f;
    private static final float MAX_ZOOM = 4.0f;

    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private NativePdfViewerView pdfView;
    private View topAppBarContainer;
    private View bottomFloatingToolbar;
    private TextView tvPdfTitle;
    private MaterialCardView pageIndicatorCard;
    private TextView tvPageIndicator;
    private MaterialCardView centerPageOverlayCard;
    private TextView tvCenterPageOverlay;
    private View fastScrollTrackContainer;
    private View fastScrollTrackLine;
    private MaterialCardView fastScrollThumb;
    private View loadingOverlay;
    private TextView progressText;

    private Uri sourceUri;
    private Uri renderUri;
    private File rotatedTempFile;
    private String currentFileName = "Document.pdf";
    private int currentPage = 0;
    private int totalPages = 0;
    private PdfPageAdapter.FitMode currentFitMode = PdfPageAdapter.FitMode.WIDTH;

    private boolean controlsVisible = true;
    private boolean isDraggingFastScroll = false;
    private boolean isModalOpen = false;
    private int lastFastScrollPage = -1;
    private float fastScrollDragOffset = 0f;

    private PdfBookmarkStore bookmarkStore;
    private BottomSheetDialog activeBottomSheet;

    private final Runnable hideIndicatorRunnable = () -> {
        if (pageIndicatorCard == null || isFinishing() || isDestroyed()) return;
        pageIndicatorCard.animate()
                .alpha(0f)
                .setDuration(250L)
                .withEndAction(() -> {
                    if (pageIndicatorCard != null) {
                        pageIndicatorCard.setVisibility(View.GONE);
                    }
                })
                .start();
    };

    private final Runnable hideControlsRunnable = this::hideControls;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.pdf_viewer);

        if (savedInstanceState != null) {
            currentPage = savedInstanceState.getInt(STATE_CURRENT_PAGE, 0);
        }

        View root = findViewById(R.id.pdfViewerRoot);
        View topAppBar = findViewById(R.id.topAppBar);
        topAppBarContainer = findViewById(R.id.topAppBarContainer);
        bottomFloatingToolbar = findViewById(R.id.bottomFloatingToolbar);
        WindowInsetsHelper.applyEdgeToEdge(root, topAppBar, bottomFloatingToolbar);

        pdfView = findViewById(R.id.pdfView);
        tvPdfTitle = findViewById(R.id.tvPdfTitle);
        pageIndicatorCard = findViewById(R.id.pageIndicatorCard);
        tvPageIndicator = findViewById(R.id.tvPageIndicator);
        centerPageOverlayCard = findViewById(R.id.centerPageOverlayCard);
        tvCenterPageOverlay = findViewById(R.id.tvCenterPageOverlay);
        fastScrollTrackContainer = findViewById(R.id.fastScrollTrackContainer);
        fastScrollTrackLine = findViewById(R.id.fastScrollTrackLine);
        fastScrollThumb = findViewById(R.id.fastScrollThumb);
        loadingOverlay = findViewById(R.id.loading_overlay);
        progressText = findViewById(R.id.text_LoadingBar);

        ImageButton btnBack = findViewById(R.id.btnBack);
        ImageButton btnMore = findViewById(R.id.btnMore);

        applyTopOverlayInsets(root);

        Intent launchIntent = getIntent();
        if (launchIntent != null) {
            sourceUri = launchIntent.getParcelableExtra("pdf_uri");
            if (sourceUri == null) {
                sourceUri = launchIntent.getData();
            }
        }
        if (sourceUri == null) {
            Toast.makeText(this, "Failed to open PDF", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        renderUri = sourceUri;
        com.harsh.pdfstudio.storage.AppStorageManager.acquireFileLock(this, sourceUri);
        bookmarkStore = new PdfBookmarkStore(this);

        pdfView.setBackgroundColor(ContextCompat.getColor(this, R.color.pdf_viewer_canvas_bg));

        resolveFileNameAsync(sourceUri);
        loadPdf(renderUri, currentPage, currentFitMode);

        btnBack.setOnClickListener(v -> finish());
        btnMore.setOnClickListener(this::showOverflowMenu);

        setupBottomToolbar();
        setupFastScrollControls();
        scheduleControlsAutoHide();
    }

    private void applyTopOverlayInsets(View root) {
        final int baseTrackBottom = getMarginBottom(fastScrollTrackContainer);

        ViewCompat.setOnApplyWindowInsetsListener(fastScrollTrackContainer, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            setMarginBottom(fastScrollTrackContainer, baseTrackBottom + bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private int getMarginTop(View view) {
        if (view != null && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            return ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).topMargin;
        }
        return 0;
    }

    private int getMarginBottom(View view) {
        if (view != null && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            return ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).bottomMargin;
        }
        return 0;
    }

    private void setMarginTop(View view, int topMargin) {
        if (view != null && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            lp.topMargin = topMargin;
            view.setLayoutParams(lp);
        }
    }

    private void setMarginBottom(View view, int bottomMargin) {
        if (view != null && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            lp.bottomMargin = bottomMargin;
            view.setLayoutParams(lp);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_PAGE, currentPage);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!controlsVisible) {
                showControls();
            }
            handler.removeCallbacks(hideControlsRunnable);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (!isDraggingFastScroll && !isModalOpen) {
                scheduleControlsAutoHide();
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void scheduleControlsAutoHide() {
        handler.removeCallbacks(hideControlsRunnable);
        if (!isModalOpen && !isDraggingFastScroll) {
            handler.postDelayed(hideControlsRunnable, CONTROLS_HIDE_DELAY_MS);
        }
    }

    private void showControls() {
        if (controlsVisible) return;
        controlsVisible = true;
        fadeInView(topAppBarContainer);
        fadeInView(bottomFloatingToolbar);
        if (totalPages > 1) {
            fadeInView(fastScrollTrackContainer);
        }
    }

    private void hideControls() {
        if (!controlsVisible || isModalOpen || isDraggingFastScroll || isFinishing() || isDestroyed()) {
            return;
        }
        controlsVisible = false;
        fadeOutView(topAppBarContainer);
        fadeOutView(bottomFloatingToolbar);
        if (fastScrollTrackContainer.getVisibility() == View.VISIBLE) {
            fadeOutView(fastScrollTrackContainer);
        }
    }

    private void fadeInView(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.setVisibility(View.VISIBLE);
        view.setAlpha(0f);
        view.animate()
                .alpha(1f)
                .setDuration(180L)
                .start();
    }

    private void fadeOutView(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        view.animate().cancel();
        view.animate()
                .alpha(0f)
                .setDuration(220L)
                .withEndAction(() -> {
                    if (!controlsVisible && view != null) {
                        view.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupFastScrollControls() {
        final float touchSlopPx = 12f * getResources().getDisplayMetrics().density;
        fastScrollTrackContainer.setOnTouchListener((v, event) -> {
            if (totalPages <= 1 || fastScrollTrackContainer.getVisibility() != View.VISIBLE) {
                return false;
            }

            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                float thumbTop = fastScrollThumb.getTranslationY();
                float thumbBottom = thumbTop + fastScrollThumb.getHeight();
                float y = event.getY();
                if (y < thumbTop - touchSlopPx || y > thumbBottom + touchSlopPx) {
                    return false;
                }
                isDraggingFastScroll = true;
                fastScrollDragOffset = Math.max(0f, Math.min(fastScrollThumb.getHeight(), y - thumbTop));
                if (v.getParent() != null) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                }
                setFastScrollActiveStyle(true);
                handler.removeCallbacks(hideControlsRunnable);
                showCenterPageOverlay(currentPage);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (!isDraggingFastScroll) {
                    return false;
                }
                handler.removeCallbacks(hideControlsRunnable);

                int trackHeight = fastScrollTrackContainer.getHeight();
                int thumbHeight = fastScrollThumb.getHeight();
                int usableHeight = Math.max(1, trackHeight - thumbHeight);
                float rawY = event.getY() - fastScrollDragOffset;
                float clampedY = Math.max(0f, Math.min(usableHeight, rawY));
                fastScrollThumb.setTranslationY(clampedY);

                float fraction = clampedY / usableHeight;
                int targetPage = Math.max(0, Math.min(totalPages - 1, Math.round(fraction * (totalPages - 1))));

                showCenterPageOverlay(targetPage);
                if (targetPage != lastFastScrollPage) {
                    lastFastScrollPage = targetPage;
                    currentPage = targetPage;
                    pdfView.jumpTo(targetPage, false);
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (!isDraggingFastScroll) {
                    return false;
                }
                if (v.getParent() != null) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                isDraggingFastScroll = false;
                lastFastScrollPage = -1;
                setFastScrollActiveStyle(false);
                hideCenterPageOverlay();
                showPageIndicatorBriefly();
                scheduleControlsAutoHide();
                return true;
            }
            return false;
        });
    }

    private void setFastScrollActiveStyle(boolean active) {
        if (fastScrollTrackLine != null) {
            fastScrollTrackLine.animate().cancel();
            fastScrollTrackLine.animate().alpha(active ? 1f : 0f).setDuration(120L).start();
        }
        if (fastScrollThumb != null) {
            int bgColor = active
                    ? com.google.android.material.color.MaterialColors.getColor(
                            this, androidx.appcompat.R.attr.colorPrimary, ContextCompat.getColor(this, R.color.color_primary))
                    : ContextCompat.getColor(this, R.color.color_surface_elevated);
            fastScrollThumb.setCardBackgroundColor(bgColor);
        }
    }

    private void syncFastScrollThumbPosition() {
        float fraction = totalPages > 1 ? (float) currentPage / (totalPages - 1) : 0f;
        syncFastScrollThumbPosition(fraction);
    }

    private void syncFastScrollThumbPosition(float fraction) {
        if (isDraggingFastScroll || totalPages <= 1) return;
        if (controlsVisible && fastScrollTrackContainer.getVisibility() != View.VISIBLE) {
            fastScrollTrackContainer.setVisibility(View.VISIBLE);
            fastScrollTrackContainer.setAlpha(1f);
        }
        float clampedFraction = Math.max(0f, Math.min(1f, fraction));
        if (fastScrollTrackContainer.getHeight() > 0 && fastScrollThumb.getHeight() > 0) {
            int usableHeight = Math.max(1, fastScrollTrackContainer.getHeight() - fastScrollThumb.getHeight());
            fastScrollThumb.setTranslationY(clampedFraction * usableHeight);
        } else {
            fastScrollTrackContainer.post(() -> {
                if (isFinishing() || isDestroyed() || isDraggingFastScroll) return;
                int usableHeight = Math.max(1, fastScrollTrackContainer.getHeight() - fastScrollThumb.getHeight());
                fastScrollThumb.setTranslationY(clampedFraction * usableHeight);
            });
        }
    }

    private void showCenterPageOverlay(int pageIndex) {
        if (totalPages <= 0 || centerPageOverlayCard == null || tvCenterPageOverlay == null) return;
        tvCenterPageOverlay.setText(getString(
                R.string.pdf_viewer_page_indicator,
                pageIndex + 1,
                totalPages
        ));
        if (centerPageOverlayCard.getVisibility() != View.VISIBLE || centerPageOverlayCard.getAlpha() < 1f) {
            centerPageOverlayCard.animate().cancel();
            centerPageOverlayCard.setVisibility(View.VISIBLE);
            centerPageOverlayCard.animate().alpha(1f).setDuration(120L).start();
        }
    }

    private void hideCenterPageOverlay() {
        if (centerPageOverlayCard == null || centerPageOverlayCard.getVisibility() != View.VISIBLE) return;
        centerPageOverlayCard.animate().cancel();
        centerPageOverlayCard.animate()
                .alpha(0f)
                .setDuration(200L)
                .withEndAction(() -> {
                    if (!isDraggingFastScroll && centerPageOverlayCard != null) {
                        centerPageOverlayCard.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void setupBottomToolbar() {
        ImageButton btnZoomOut = findViewById(R.id.btnZoomOut);
        ImageButton btnZoomIn = findViewById(R.id.btnZoomIn);
        ImageButton btnFitWidth = findViewById(R.id.btnFitWidth);
        ImageButton btnFitPage = findViewById(R.id.btnFitPage);
        ImageButton btnThumbnails = findViewById(R.id.btnThumbnails);
        ImageButton btnBookmarks = findViewById(R.id.btnBookmarks);

        btnZoomOut.setOnClickListener(v -> {
            float target = Math.max(MIN_ZOOM, pdfView.getZoom() - ZOOM_STEP);
            pdfView.zoomWithAnimation(target);
            scheduleControlsAutoHide();
        });

        btnZoomIn.setOnClickListener(v -> {
            float target = Math.min(MAX_ZOOM, pdfView.getZoom() + ZOOM_STEP);
            pdfView.zoomWithAnimation(target);
            scheduleControlsAutoHide();
        });

        btnFitWidth.setOnClickListener(v -> {
            if (currentFitMode != PdfPageAdapter.FitMode.WIDTH) {
                currentFitMode = PdfPageAdapter.FitMode.WIDTH;
                pdfView.setFitMode(currentFitMode);
            } else {
                pdfView.resetZoomWithAnimation();
            }
            scheduleControlsAutoHide();
        });

        btnFitPage.setOnClickListener(v -> {
            if (currentFitMode != PdfPageAdapter.FitMode.PAGE) {
                currentFitMode = PdfPageAdapter.FitMode.PAGE;
                pdfView.setFitMode(currentFitMode);
            } else {
                pdfView.resetZoomWithAnimation();
            }
            scheduleControlsAutoHide();
        });

        btnThumbnails.setOnClickListener(v -> showPagesBottomSheet(0));
        btnBookmarks.setOnClickListener(v -> showPagesBottomSheet(1));
    }

    private void loadPdf(Uri uri, int targetPage, PdfPageAdapter.FitMode fitMode) {
        if (uri == null || pdfView == null) {
            handlePdfLoadError(new IllegalArgumentException("Missing PDF URI"));
            return;
        }
        try {
            pdfView.setEnabled(false);
            pdfView.loadUri(
                    uri,
                    Math.max(0, targetPage),
                    activePassword,
                    fitMode,
                    new NativePdfViewerView.ViewerListener() {
                        @Override
                        public void onLoad(int nbPages) {
                            if (isFinishing() || isDestroyed()) return;
                            pdfView.setEnabled(true);
                            totalPages = nbPages;
                            if (currentPage >= nbPages && nbPages > 0) {
                                currentPage = nbPages - 1;
                            }
                            showPageIndicatorBriefly();
                            syncFastScrollThumbPosition();
                        }

                        @Override
                        public void onPageChange(int page, int pageCount) {
                            if (isFinishing() || isDestroyed()) return;
                            totalPages = pageCount;
                            currentPage = page;
                            if (!isDraggingFastScroll) {
                                showPageIndicatorBriefly();
                                syncFastScrollThumbPosition();
                            }
                        }

                        @Override
                        public void onPageScroll(int page, float overallFraction) {
                            if (isFinishing() || isDestroyed()) return;
                            currentPage = page;
                            if (!isDraggingFastScroll) {
                                showPageIndicatorBriefly();
                                syncFastScrollThumbPosition(overallFraction);
                            }
                        }

                        @Override
                        public void onError(@NonNull Throwable error) {
                            handlePdfLoadError(error);
                        }
                    }
            );
        } catch (Exception e) {
            handlePdfLoadError(e);
        }
    }

    private String activePassword;

    private void handlePdfLoadError(Throwable error) {
        android.util.Log.e("PdfViewerActivity", "Unable to render PDF", error);
        if (isFinishing() || isDestroyed()) return;
        if (isPasswordError(error)) {
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                showPasswordPromptDialog(activePassword != null);
            } else {
                Toast.makeText(
                        this,
                        "This PDF is password-protected. Unlock it via Unlock PDF first.",
                        Toast.LENGTH_LONG
                ).show();
                if (totalPages <= 0) {
                    finish();
                }
            }
            return;
        }
        Toast.makeText(this, "Unable to open PDF", Toast.LENGTH_SHORT).show();
        if (totalPages <= 0) {
            finish();
        }
    }

    private boolean isPasswordError(Throwable error) {
        Throwable cur = error;
        while (cur != null) {
            if (cur instanceof SecurityException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null && msg.toLowerCase(java.util.Locale.ROOT).contains("password")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private void showPasswordPromptDialog(boolean wrongPassword) {
        if (isFinishing() || isDestroyed()) return;

        isModalOpen = true;
        handler.removeCallbacks(hideControlsRunnable);

        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padTop = Math.round(8 * density);

        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(padH, padTop, padH, 0);

        com.google.android.material.textfield.TextInputLayout til =
                new com.google.android.material.textfield.TextInputLayout(this);
        til.setEndIconMode(com.google.android.material.textfield.TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        til.setHint("PDF Password");
        if (wrongPassword) {
            til.setError("Incorrect password. Please try again.");
        }

        com.google.android.material.textfield.TextInputEditText input =
                new com.google.android.material.textfield.TextInputEditText(til.getContext());
        input.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        );
        input.setSingleLine(true);
        til.addView(input);
        container.addView(til);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Password Required")
                .setMessage("This PDF is encrypted. Enter the password to view it.")
                .setView(container)
                .setCancelable(false)
                .setNegativeButton("Cancel", (d, which) -> {
                    isModalOpen = false;
                    if (totalPages <= 0) {
                        finish();
                    }
                })
                .setPositiveButton("Open", null)
                .create();

        dialog.setOnShowListener(d -> {
            android.widget.Button openBtn = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
            openBtn.setOnClickListener(v -> {
                String entered = input.getText() != null ? input.getText().toString() : "";
                if (entered.isEmpty()) {
                    til.setError("Please enter the password");
                    return;
                }
                isModalOpen = false;
                activePassword = entered;
                dialog.dismiss();
                loadPdf(renderUri, currentPage, currentFitMode);
            });
        });

        dialog.show();
    }

    private int resolveEffectivePage(int reportedPage, int pageCount, float positionOffset) {
        if (pageCount <= 0) return 0;
        if (positionOffset <= 0.002f) {
            return 0;
        }
        if (positionOffset >= 0.998f) {
            return pageCount - 1;
        }
        return Math.max(0, Math.min(pageCount - 1, reportedPage));
    }

    private void showPageIndicatorBriefly() {
        if (totalPages <= 0 || pageIndicatorCard == null || tvPageIndicator == null) return;

        String label = getString(
                R.string.pdf_viewer_page_indicator,
                currentPage + 1,
                totalPages
        );
        if (!label.contentEquals(tvPageIndicator.getText())) {
            tvPageIndicator.setText(label);
        }

        handler.removeCallbacks(hideIndicatorRunnable);
        if (pageIndicatorCard.getVisibility() != View.VISIBLE || pageIndicatorCard.getAlpha() < 1f) {
            pageIndicatorCard.animate().cancel();
            pageIndicatorCard.setVisibility(View.VISIBLE);
            pageIndicatorCard.animate().alpha(1f).setDuration(150L).start();
        }
        handler.postDelayed(hideIndicatorRunnable, INDICATOR_HIDE_DELAY_MS);
    }

    private void resolveFileNameAsync(Uri uri) {
        Context appCtx = getApplicationContext();
        executorService.execute(() -> {
            String resolved = GetFileName.getFileName(appCtx, uri);
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (resolved != null && !resolved.trim().isEmpty()) {
                    currentFileName = resolved;
                }
                tvPdfTitle.setText(currentFileName);
            });
        });
    }

    private void showOverflowMenu(View anchor) {
        isModalOpen = true;
        handler.removeCallbacks(hideControlsRunnable);

        PopupMenu popup = new PopupMenu(
                this,
                anchor,
                android.view.Gravity.END,
                0,
                R.style.PopupMenuStyle
        );
        popup.inflate(R.menu.pdf_viewer_menu);
        popup.setForceShowIcon(true);
        Menu menu = popup.getMenu();
        MenuCompat.setGroupDividerEnabled(menu, true);

        MenuItem renameItem = menu.findItem(R.id.action_rename_pdf);
        if (renameItem != null) {
            renameItem.setVisible(canRenameUri(sourceUri));
        }

        boolean bookmarked = bookmarkStore.isBookmarked(sourceUri, currentPage);
        MenuItem addBm = menu.findItem(R.id.action_add_bookmark);
        MenuItem removeBm = menu.findItem(R.id.action_remove_bookmark);
        if (addBm != null) addBm.setVisible(!bookmarked);
        if (removeBm != null) removeBm.setVisible(bookmarked);

        popup.setOnMenuItemClickListener(this::handleMenuItemClick);
        popup.setOnDismissListener(p -> {
            isModalOpen = false;
            scheduleControlsAutoHide();
        });
        popup.show();
    }

    private boolean handleMenuItemClick(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_share_pdf) {
            sharePdf();
            return true;
        } else if (id == R.id.action_save_copy) {
            savePdfCopy(false);
            return true;
        } else if (id == R.id.action_print_pdf) {
            printPdf();
            return true;
        } else if (id == R.id.action_open_with) {
            openWithExternalApp();
            return true;
        } else if (id == R.id.action_rename_pdf) {
            showRenameDialog();
            return true;
        } else if (id == R.id.action_rotate_document) {
            rotateDocumentClockwise();
            return true;
        } else if (id == R.id.action_pdf_properties) {
            showDocumentInfoBottomSheet();
            return true;
        } else if (id == R.id.action_add_bookmark) {
            if (bookmarkStore.addBookmark(sourceUri, currentPage)) {
                Toast.makeText(
                        this,
                        getString(R.string.pdf_bookmark_added, currentPage + 1),
                        Toast.LENGTH_SHORT
                ).show();
            }
            return true;
        } else if (id == R.id.action_remove_bookmark) {
            if (bookmarkStore.removeBookmark(sourceUri, currentPage)) {
                Toast.makeText(
                        this,
                        getString(R.string.pdf_bookmark_removed, currentPage + 1),
                        Toast.LENGTH_SHORT
                ).show();
            }
            return true;
        } else if (id == R.id.action_close_document) {
            confirmCloseDocument();
            return true;
        }
        return false;
    }

    private void sharePdf() {
        Uri shareable = toShareableUri(renderUri);
        if (shareable == null) {
            Toast.makeText(this, "Unable to share this PDF", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent shareIntent = ShareFiles.sharePDF();
        shareIntent.putExtra(Intent.EXTRA_STREAM, shareable);
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, currentFileName);
        startActivity(Intent.createChooser(shareIntent, getString(R.string.menu_share_pdf)));
    }

    private void openWithExternalApp() {
        Uri shareable = toShareableUri(renderUri);
        if (shareable == null) {
            Toast.makeText(this, "Unable to open this PDF", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent viewIntent = new Intent(Intent.ACTION_VIEW);
        viewIntent.setDataAndType(shareable, "application/pdf");
        viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(viewIntent, getString(R.string.menu_open_with)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to open PDF", Toast.LENGTH_SHORT).show();
        }
    }

    private Uri toShareableUri(Uri uri) {
        if (uri == null) return null;
        if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
            try {
                File file = new File(uri.getPath());
                return FileProvider.getUriForFile(
                        this,
                        getPackageName() + ".provider",
                        file
                );
            } catch (IllegalArgumentException e) {
                return uri;
            }
        }
        return uri;
    }

    private void savePdfCopy(boolean isPreviewDownload) {
        showLoading(isPreviewDownload ? "Downloading File..." : getString(R.string.pdf_saving_copy));
        Context appCtx = getApplicationContext();
        Uri targetUri = renderUri;
        String fileName = currentFileName;
        executorService.execute(() -> {
            SaveFile.savePDF(
                    appCtx,
                    targetUri,
                    fileName,
                    totalPages > 0 ? totalPages : Page_Count.getPdfPageCount(appCtx, targetUri),
                    Byte_MB.convertByte(File_Size.getFileSize(appCtx, targetUri)),
                    false
            );
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                hideLoading();
                Toast.makeText(this, "PDF saved to Downloads", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void printPdf() {
        PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (printManager == null) {
            Toast.makeText(this, "Printing is not supported on this device", Toast.LENGTH_SHORT).show();
            return;
        }
        PdfPrintDocumentAdapter adapter = new PdfPrintDocumentAdapter(
                this,
                renderUri,
                currentFileName,
                totalPages
        );
        printManager.print(currentFileName, adapter, null);
    }

    private boolean canRenameUri(Uri uri) {
        if (uri == null) return false;
        if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath());
            File parent = file.getParentFile();
            return file.exists() && parent != null && parent.canWrite();
        }
        if ("content".equalsIgnoreCase(uri.getScheme()) && DocumentsContract.isDocumentUri(this, uri)) {
            try (Cursor cursor = getContentResolver().query(
                    uri,
                    new String[]{DocumentsContract.Document.COLUMN_FLAGS},
                    null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS);
                    if (idx != -1) {
                        int flags = cursor.getInt(idx);
                        return (flags & DocumentsContract.Document.FLAG_SUPPORTS_RENAME) != 0;
                    }
                }
            } catch (Exception ignored) {
                return false;
            }
        }
        return false;
    }

    private void showRenameDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        String baseName = currentFileName;
        if (baseName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        }
        input.setText(baseName);
        input.setSelection(baseName.length());

        FrameLayout container = new FrameLayout(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        isModalOpen = true;
        handler.removeCallbacks(hideControlsRunnable);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.pdf_rename_title)
                .setView(container)
                .setNegativeButton(R.string.pdf_cancel, null)
                .setPositiveButton(R.string.pdf_rename_confirm, (dialog, which) -> {
                    String entered = input.getText().toString().trim();
                    if (entered.isEmpty()) {
                        Toast.makeText(this, R.string.pdf_rename_failed, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String targetName = entered.toLowerCase(Locale.ROOT).endsWith(".pdf")
                            ? entered
                            : entered + ".pdf";
                    performRename(targetName);
                })
                .setOnDismissListener(d -> {
                    isModalOpen = false;
                    scheduleControlsAutoHide();
                })
                .show();
    }

    private void performRename(String newFileName) {
        Uri oldUri = sourceUri;
        executorService.execute(() -> {
            Uri renamedUri = null;
            try {
                if ("file".equalsIgnoreCase(oldUri.getScheme()) && oldUri.getPath() != null) {
                    File oldFile = new File(oldUri.getPath());
                    File newFile = new File(oldFile.getParentFile(), newFileName);
                    if (!newFile.exists() && oldFile.renameTo(newFile)) {
                        renamedUri = Uri.fromFile(newFile);
                    }
                } else if ("content".equalsIgnoreCase(oldUri.getScheme())
                        && DocumentsContract.isDocumentUri(this, oldUri)) {
                    renamedUri = DocumentsContract.renameDocument(
                            getContentResolver(),
                            oldUri,
                            newFileName
                    );
                }
            } catch (Exception ignored) {
                renamedUri = null;
            }

            final Uri finalUri = renamedUri;
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalUri != null) {
                    bookmarkStore.migrateUri(oldUri, finalUri);
                    if (renderUri.equals(sourceUri)) {
                        renderUri = finalUri;
                    }
                    sourceUri = finalUri;
                    currentFileName = newFileName;
                    tvPdfTitle.setText(newFileName);
                    Toast.makeText(this, R.string.pdf_rename_success, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, R.string.pdf_rename_failed, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void rotateDocumentClockwise() {
        if (pdfView == null) return;
        pdfView.rotateClockwise90();
        scheduleControlsAutoHide();
    }

    private void showPagesBottomSheet(int initialTab) {
        dismissActiveBottomSheet();
        isModalOpen = true;
        handler.removeCallbacks(hideControlsRunnable);

        BottomSheetDialog sheet = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_pdf_pages, null);
        sheet.setContentView(sheetView);

        TabLayout tabLayout = sheetView.findViewById(R.id.tabLayoutPdfPages);
        RecyclerView rvThumbnails = sheetView.findViewById(R.id.rvThumbnails);
        RecyclerView rvBookmarks = sheetView.findViewById(R.id.rvBookmarks);
        View emptyBookmarks = sheetView.findViewById(R.id.emptyBookmarksView);

        rvThumbnails.setLayoutManager(new GridLayoutManager(this, 3));
        PdfThumbnailAdapter thumbAdapter = new PdfThumbnailAdapter(
                this,
                renderUri,
                totalPages,
                currentPage,
                pageIndex -> {
                    pdfView.jumpTo(pageIndex, true);
                    sheet.dismiss();
                }
        );
        rvThumbnails.setAdapter(thumbAdapter);
        if (currentPage >= 0 && currentPage < totalPages) {
            rvThumbnails.scrollToPosition(currentPage);
        }

        rvBookmarks.setLayoutManager(new LinearLayoutManager(this));
        List<PdfBookmarkStore.BookmarkItem> bookmarks = bookmarkStore.getBookmarks(sourceUri);
        final PdfBookmarkAdapter[] bmAdapterHolder = new PdfBookmarkAdapter[1];
        bmAdapterHolder[0] = new PdfBookmarkAdapter(
                bookmarks,
                new PdfBookmarkAdapter.BookmarkActionListener() {
                    @Override
                    public void onBookmarkClicked(int pageIndex) {
                        if (pageIndex >= 0 && pageIndex < totalPages) {
                            pdfView.jumpTo(pageIndex, true);
                        }
                        sheet.dismiss();
                    }

                    @Override
                    public void onBookmarkDeleted(int pageIndex) {
                        bookmarkStore.removeBookmark(sourceUri, pageIndex);
                        List<PdfBookmarkStore.BookmarkItem> updated = bookmarkStore.getBookmarks(sourceUri);
                        bmAdapterHolder[0].updateItems(updated);
                        updateBookmarkEmptyState(rvBookmarks, emptyBookmarks, updated.isEmpty());
                    }
                }
        );
        rvBookmarks.setAdapter(bmAdapterHolder[0]);

        Runnable showPagesTab = () -> {
            rvThumbnails.setVisibility(View.VISIBLE);
            rvBookmarks.setVisibility(View.GONE);
            emptyBookmarks.setVisibility(View.GONE);
        };
        Runnable showBookmarksTab = () -> {
            rvThumbnails.setVisibility(View.GONE);
            List<PdfBookmarkStore.BookmarkItem> latest = bookmarkStore.getBookmarks(sourceUri);
            bmAdapterHolder[0].updateItems(latest);
            updateBookmarkEmptyState(rvBookmarks, emptyBookmarks, latest.isEmpty());
        };

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (tab.getPosition() == 0) {
                    showPagesTab.run();
                } else {
                    showBookmarksTab.run();
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });

        if (initialTab == 1) {
            TabLayout.Tab bmTab = tabLayout.getTabAt(1);
            if (bmTab != null) bmTab.select();
            showBookmarksTab.run();
        } else {
            showPagesTab.run();
        }

        sheet.setOnDismissListener(d -> {
            thumbAdapter.release();
            if (activeBottomSheet == sheet) {
                activeBottomSheet = null;
            }
            isModalOpen = false;
            scheduleControlsAutoHide();
        });

        activeBottomSheet = sheet;
        sheet.show();
    }

    private void updateBookmarkEmptyState(RecyclerView rvBookmarks, View emptyView, boolean isEmpty) {
        rvBookmarks.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    private void showDocumentInfoBottomSheet() {
        dismissActiveBottomSheet();
        isModalOpen = true;
        handler.removeCallbacks(hideControlsRunnable);

        BottomSheetDialog sheet = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_pdf_info, null);
        sheet.setContentView(sheetView);

        LinearLayout container = sheetView.findViewById(R.id.infoRowsContainer);
        long sizeBytes = File_Size.getFileSize(this, sourceUri);
        String sizeText = sizeBytes > 0 ? Byte_MB.convertByte(sizeBytes) : getString(R.string.pdf_unknown);
        String pagesText = totalPages > 0 ? String.valueOf(totalPages) : getString(R.string.pdf_unknown);

        addInfoRow(container, getString(R.string.pdf_info_filename), currentFileName);
        addInfoRow(container, getString(R.string.pdf_info_size), sizeText);
        addInfoRow(container, getString(R.string.pdf_info_pages), pagesText);

        String location = resolveLocationDisplay(sourceUri);
        if (location != null) {
            addInfoRow(container, getString(R.string.pdf_info_location), location);
        }

        final Context appCtx = getApplicationContext();
        final Uri targetUri = renderUri;
        final String password = activePassword;
        executorService.execute(() -> {
            String title = null;
            String author = null;
            String subject = null;
            String creator = null;
            String producer = null;
            try {
                com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(appCtx);
                try (InputStream is = appCtx.getContentResolver().openInputStream(targetUri);
                     PDDocument doc = password != null
                             ? PDDocument.load(is, password, MemoryUsageSetting.setupTempFileOnly())
                             : PDDocument.load(is, MemoryUsageSetting.setupTempFileOnly())) {
                    com.tom_roush.pdfbox.pdmodel.PDDocumentInformation info = doc.getDocumentInformation();
                    if (info != null) {
                        title = info.getTitle();
                        author = info.getAuthor();
                        subject = info.getSubject();
                        creator = info.getCreator();
                        producer = info.getProducer();
                    }
                }
            } catch (Exception ignored) {
            }
            final String fTitle = title;
            final String fAuthor = author;
            final String fSubject = subject;
            final String fCreator = creator;
            final String fProducer = producer;
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || !sheet.isShowing()) return;
                addInfoRowIfPresent(container, getString(R.string.pdf_info_doc_title), fTitle);
                addInfoRowIfPresent(container, getString(R.string.pdf_info_author), fAuthor);
                addInfoRowIfPresent(container, getString(R.string.pdf_info_subject), fSubject);
                addInfoRowIfPresent(container, getString(R.string.pdf_info_creator), fCreator);
                addInfoRowIfPresent(container, getString(R.string.pdf_info_producer), fProducer);
            });
        });

        sheet.setOnDismissListener(d -> {
            if (activeBottomSheet == sheet) {
                activeBottomSheet = null;
            }
            isModalOpen = false;
            scheduleControlsAutoHide();
        });

        activeBottomSheet = sheet;
        sheet.show();
    }

    private void addInfoRowIfPresent(ViewGroup container, String label, String value) {
        if (value == null || value.trim().isEmpty()) return;
        addInfoRow(container, label, value.trim());
    }

    private void addInfoRow(ViewGroup container, String label, String value) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_pdf_info_row, container, false);
        ((TextView) row.findViewById(R.id.tvInfoLabel)).setText(label);
        ((TextView) row.findViewById(R.id.tvInfoValue)).setText(value);
        container.addView(row);
    }

    private String resolveLocationDisplay(Uri uri) {
        if (uri == null) return null;
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return uri.getPath();
        }
        String path = uri.getPath();
        if (path != null && !path.trim().isEmpty()) {
            return path;
        }
        return uri.getAuthority();
    }

    private void confirmCloseDocument() {
        isModalOpen = true;
        handler.removeCallbacks(hideControlsRunnable);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.pdf_close_title)
                .setMessage(R.string.pdf_close_message)
                .setNegativeButton(R.string.pdf_cancel, null)
                .setPositiveButton(R.string.pdf_close_confirm, (dialog, which) -> finish())
                .setOnDismissListener(d -> {
                    isModalOpen = false;
                    scheduleControlsAutoHide();
                })
                .show();
    }

    private void showLoading(String message) {
        if (progressText != null) {
            progressText.setText(message);
        }
        if (loadingOverlay != null) {
            loadingOverlay.setVisibility(View.VISIBLE);
            loadingOverlay.bringToFront();
        }
    }

    private void hideLoading() {
        if (loadingOverlay != null) {
            loadingOverlay.setVisibility(View.GONE);
        }
    }

    private void dismissActiveBottomSheet() {
        if (activeBottomSheet != null && activeBottomSheet.isShowing()) {
            activeBottomSheet.dismiss();
        }
        activeBottomSheet = null;
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (pdfView != null) {
            pdfView.onTrimMemory();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executorService.shutdownNow();
        dismissActiveBottomSheet();
        cancelViewAnimation(topAppBarContainer);
        cancelViewAnimation(bottomFloatingToolbar);
        cancelViewAnimation(pageIndicatorCard);
        cancelViewAnimation(centerPageOverlayCard);
        cancelViewAnimation(fastScrollTrackContainer);
        cancelViewAnimation(fastScrollTrackLine);
        if (pdfView != null) {
            long now = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent cancelEvent = android.view.MotionEvent.obtain(
                    now, now, android.view.MotionEvent.ACTION_CANCEL, 0f, 0f, 0
            );
            pdfView.dispatchTouchEvent(cancelEvent);
            cancelEvent.recycle();
            pdfView.setEnabled(false);
            pdfView.recycle();
        }
        if (rotatedTempFile != null && rotatedTempFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            rotatedTempFile.delete();
        }
        if (sourceUri != null) {
            com.harsh.pdfstudio.storage.AppStorageManager.releaseFileLock(this, sourceUri);
        }
        super.onDestroy();
    }

    private void cancelViewAnimation(View view) {
        if (view != null) {
            view.animate().cancel();
        }
    }
}
