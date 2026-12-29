package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.viewpager2.widget.ViewPager2;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.MainPagerAdapter;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.fragments.HomeFragment;
import com.harsh.pdfstudio.model.RecentFileItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends FontBaseActivity implements HomeFragment.homeActionListener {

    public static final String EXTRA_OPEN_SETTINGS = "open_settings";
    public static final String EXTRA_FROM_PROFILE = "from_profile";
    public static final String EXTRA_OPEN_HOME = "open_home";
    private static final String STATE_OPENED_SETTINGS_FROM_PROFILE = "state_opened_settings_from_profile";

    ViewPager2 viewPager_nav_bottom;
    private BottomNavigationView bottomNav;
    private boolean openedSettingsFromProfile = false;

    /**
     * Builds an Intent that brings the existing MainActivity to front on its Home tab.
     */
    public static Intent createOpenHomeIntent(@NonNull Context context) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.putExtra(EXTRA_OPEN_HOME, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    /**
     * Builds an Intent that opens MainActivity directly on the Settings tab from ProfileActivity.
     */
    public static Intent createOpenSettingsFromProfileIntent(@NonNull Context context) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.putExtra(EXTRA_OPEN_SETTINGS, true);
        intent.putExtra(EXTRA_FROM_PROFILE, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        openedSettingsFromProfile = savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_OPENED_SETTINGS_FROM_PROFILE, false);

        setContentView(R.layout.home_main_page);

        if (savedInstanceState == null) {
            com.harsh.pdfstudio.managers.SettingsManager settingsManager =
                    new com.harsh.pdfstudio.managers.SettingsManager(this);
            if (settingsManager.isAutomaticCleanupEnabled()) {
                new com.harsh.pdfstudio.storage.AppStorageManager(this)
                        .runAutomaticCleanup(settingsManager.getCleanupDurationMillis(), null);
            }
        }

        viewPager_nav_bottom=findViewById(R.id.viewPager_nav_bottom);

        viewPager_nav_bottom.setAdapter(new MainPagerAdapter(this,this));

        viewPager_nav_bottom.setCurrentItem(0,false);

        bottomNav = findViewById(R.id.bottomNavigation);

        viewPager_nav_bottom.setUserInputEnabled(false);

        viewPager_nav_bottom.setPageTransformer(null);

        bottomNav.setItemActiveIndicatorEnabled(false);

        ViewCompat.setOnApplyWindowInsetsListener(
                bottomNav,
                (v, insets) -> {
                    Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), bars.bottom);
                    return insets;
                });

        bottomNav.setOnItemSelectedListener(item -> {

            openedSettingsFromProfile = false;
            int id = item.getItemId();

            if (id == R.id.nav_home) {

                viewPager_nav_bottom.setCurrentItem(0, false);
                return true;
            }

            if (id == R.id.nav_tools) {

                viewPager_nav_bottom.setCurrentItem(1, false);

                return true;
            }

            if (id == R.id.nav_history) {

                viewPager_nav_bottom.setCurrentItem(2, false);
                return true;
            }

            if (id == R.id.nav_settings) {

                viewPager_nav_bottom.setCurrentItem(3 , false);
                return true;

            }

            return false;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                DrawerLayout drawerLayout = findViewById(R.id.drawerLayout);
                if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                    return;
                }

                int currentTab = viewPager_nav_bottom.getCurrentItem();
                if (currentTab == 3 && openedSettingsFromProfile) {
                    openedSettingsFromProfile = false;
                    viewPager_nav_bottom.setCurrentItem(0, false);
                    bottomNav.setSelectedItemId(R.id.nav_home);
                    startActivity(new Intent(MainActivity.this, ProfileActivity.class));
                    return;
                }

                if (currentTab != 0) {
                    viewPager_nav_bottom.setCurrentItem(0, false);
                    bottomNav.setSelectedItemId(R.id.nav_home);
                    return;
                }

                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });

        handleIntent(getIntent());


    }

    @Override
    protected void onNewIntent(Intent intent) {

        super.onNewIntent(intent);

        setIntent(intent);

        handleIntent(intent);
    }


    @Override
    public void  onLoginClicked(){

        Intent intent = new Intent(this ,  AuthActivity.class);
        startActivity(intent);

    };

    @Override
    public void onProfileClicked() {

        Intent intent = new Intent(
                MainActivity.this,
                ProfileActivity.class
        );

        startActivity(intent);
    }


    @Override
    public void onSearchClicked() {
        showQuickSearchDialog();
    }

    private void showQuickSearchDialog() {

        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        addToolTarget(labels, actions, "Tool: Images to PDF", CreatePDF.class);
        addToolTarget(labels, actions, "Tool: Merge PDF", MergePdfActivity.class);
        addToolTarget(labels, actions, "Tool: Compress PDF", CompressPDF.class);
        addToolTarget(labels, actions, "Tool: Edit PDF", EditPDF.class);
        addToolTarget(labels, actions, "Tool: OCR", OcrActivity.class);
        addToolTarget(labels, actions, "Tool: Rotate PDF", RotatePDF.class);
        addToolTarget(labels, actions, "Tool: PDF to Images (Extract)", ImgFromPDF.class);
        addToolTarget(labels, actions, "Tool: Split PDF", SplitPDF.class);
        addToolTarget(labels, actions, "Tool: Reverse PDF", ReversePDF.class);
        addToolTarget(labels, actions, "Tool: PPT to PDF", Pptx_To_Pdf.class);
        addToolTarget(labels, actions, "Tool: DOC to PDF", Docx_to_Pdf.class);
        addToolTarget(labels, actions, "Tool: Convert Image Format", EditImage.class);

        HistoryRepository.getInstance(getApplicationContext())
                .getRecentFiles(
                        new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {

                            @Override
                            public void onSuccess(ArrayList<RecentFileItem> recent) {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                if (recent != null) {

                                    for (RecentFileItem item : recent) {

                                        if (item == null ||
                                                item.getPdfName() == null ||
                                                item.getPdfUri() == null ||
                                                item.getPdfUri().trim().isEmpty()) {
                                            continue;
                                        }

                                        final Uri uri = Uri.parse(item.getPdfUri());

                                        labels.add("Recent: " + item.getPdfName());

                                        actions.add(() -> {

                                            Intent intent = new Intent(
                                                    MainActivity.this,
                                                    PdfViewerActivity.class
                                            );

                                            intent.putExtra("pdf_uri", uri);
                                            intent.putExtra("mode", "view");
                                            intent.setData(uri);
                                            intent.addFlags(
                                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                            );

                                            startActivity(intent);
                                        });
                                    }
                                }

                                showQuickSearchResults(labels, actions);
                            }

                            @Override
                            public void onError(Exception exception) {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                showQuickSearchResults(labels, actions);
                            }
                        }
                );
    }

    private void showQuickSearchResults(
            List<String> labels,
            List<Runnable> actions
    ) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_quick_search, null);
        EditText searchInput = dialogView.findViewById(R.id.etQuickSearch);
        ImageView clearBtn = dialogView.findViewById(R.id.btnClearQuickSearch);
        TextView countView = dialogView.findViewById(R.id.tvQuickSearchCount);
        androidx.recyclerview.widget.RecyclerView recyclerView = dialogView.findViewById(R.id.rvQuickSearchResults);
        TextView emptyView = dialogView.findViewById(R.id.tvQuickSearchEmpty);

        List<String> filteredLabels = new ArrayList<>(labels);
        List<Runnable> filteredActions = new ArrayList<>(actions);

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Search PDF Studio")
                        .setView(dialogView)
                        .setNegativeButton("Close", null)
                        .create();

        recyclerView.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));
        androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder> adapter =
                new androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                    @NonNull
                    @Override
                    public androidx.recyclerview.widget.RecyclerView.ViewHolder onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
                        View itemView = getLayoutInflater().inflate(R.layout.item_quick_search_result, parent, false);
                        return new androidx.recyclerview.widget.RecyclerView.ViewHolder(itemView) {};
                    }

                    @Override
                    public void onBindViewHolder(@NonNull androidx.recyclerview.widget.RecyclerView.ViewHolder holder, int position) {
                        String raw = filteredLabels.get(position);
                        boolean isTool = raw.startsWith("Tool: ");
                        String title = raw.replaceFirst("^(Tool|Recent):\\s*", "");
                        TextView tvTitle = holder.itemView.findViewById(R.id.tvSearchResultTitle);
                        TextView tvType = holder.itemView.findViewById(R.id.tvSearchResultType);
                        ImageView ivIcon = holder.itemView.findViewById(R.id.ivSearchResultIcon);
                        tvTitle.setText(title);
                        tvType.setText(isTool ? "Tool" : "Recent PDF");
                        ivIcon.setImageResource(isTool ? R.drawable.ic_search : R.drawable.pdf_fevicon);
                        holder.itemView.setOnClickListener(v -> {
                            int pos = holder.getBindingAdapterPosition();
                            if (pos >= 0 && pos < filteredActions.size()) {
                                dialog.dismiss();
                                filteredActions.get(pos).run();
                            }
                        });
                    }

                    @Override
                    public int getItemCount() {
                        return filteredLabels.size();
                    }
                };
        recyclerView.setAdapter(adapter);

        Runnable updateState = () -> {
            int count = filteredLabels.size();
            countView.setText(count + (count == 1 ? " result" : " results"));
            recyclerView.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            emptyView.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        };
        updateState.run();

        clearBtn.setOnClickListener(v -> searchInput.setText(""));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                clearBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);

                filteredLabels.clear();
                filteredActions.clear();

                for (int i = 0; i < labels.size(); i++) {
                    if (q.isEmpty() || labels.get(i).toLowerCase(Locale.ROOT).contains(q)) {
                        filteredLabels.add(labels.get(i));
                        filteredActions.add(actions.get(i));
                    }
                }

                adapter.notifyDataSetChanged();
                updateState.run();
            }
        });

        dialog.show();
    }

    private void addToolTarget(List<String> labels, List<Runnable> actions, String label, Class<?> cls) {
        labels.add(label);
        actions.add(() -> startActivity(new Intent(this, cls)));
    }


    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_OPENED_SETTINGS_FROM_PROFILE, openedSettingsFromProfile);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;

        DrawerLayout drawerLayout = findViewById(R.id.drawerLayout);
        if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
        }

        if (intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            boolean fromProfile = intent.getBooleanExtra(EXTRA_FROM_PROFILE, false);
            viewPager_nav_bottom.setCurrentItem(3, false);
            bottomNav.setSelectedItemId(R.id.nav_settings);
            openedSettingsFromProfile = fromProfile;
            intent.removeExtra(EXTRA_OPEN_SETTINGS);
            intent.removeExtra(EXTRA_FROM_PROFILE);
        } else if (intent.getBooleanExtra(EXTRA_OPEN_HOME, false)) {
            viewPager_nav_bottom.setCurrentItem(0, false);
            bottomNav.setSelectedItemId(R.id.nav_home);
            openedSettingsFromProfile = false;
            intent.removeExtra(EXTRA_OPEN_HOME);
        }

        String jobId = intent.getStringExtra(com.harsh.pdfstudio.processing.PdfProcessingContract.KEY_JOB_ID);
        if (jobId != null && !jobId.trim().isEmpty()) {
            intent.removeExtra(com.harsh.pdfstudio.processing.PdfProcessingContract.KEY_JOB_ID);
            routeNotificationToJobResult(jobId);
        }
    }

    private void routeNotificationToJobResult(String jobId) {
        com.harsh.pdfstudio.utils.AppExecutors.diskIo().execute(() -> {
            com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity job =
                    com.harsh.pdfstudio.data.repository.ProcessingJobRepository.getInstance(this).getByIdSync(jobId);
            if (job == null) return;
            Class<?> targetActivity = resolveActivityForOperation(job.getOperationType());
            if (targetActivity == null) return;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Intent resultIntent = new Intent(MainActivity.this, targetActivity);
                resultIntent.putExtra(
                        com.harsh.pdfstudio.processing.PdfProcessingContract.EXTRA_RESULT_JOB_ID,
                        jobId
                );
                resultIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(resultIntent);
            });
        });
    }

    private Class<?> resolveActivityForOperation(String opType) {
        if (opType == null) return null;
        switch (opType) {
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_MERGE:
                return MergePdfActivity.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_COMPRESS:
                return CompressPDF.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_ROTATE:
                return RotatePDF.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_REVERSE:
                return ReversePDF.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_SPLIT:
                return SplitPDF.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_EXTRACT_IMAGES:
                return ImgFromPDF.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_IMAGE_TO_PDF:
                return CreatePDF.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_DOCX_TO_PDF:
                return Docx_to_Pdf.class;
            case com.harsh.pdfstudio.processing.PdfProcessingContract.OP_PPTX_TO_PDF:
                return Pptx_To_Pdf.class;
            default:
                return null;
        }
    }


}