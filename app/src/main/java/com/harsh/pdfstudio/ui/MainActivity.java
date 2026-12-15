package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;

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
import com.harsh.pdfstudio.notifications.NotificationActivity;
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

        viewPager_nav_bottom=findViewById(R.id.viewPager_nav_bottom);

        viewPager_nav_bottom.setAdapter(new MainPagerAdapter(this,this));

        viewPager_nav_bottom.setCurrentItem(0,false);

        bottomNav = findViewById(R.id.bottomNavigation);

        viewPager_nav_bottom.setUserInputEnabled(false);

        viewPager_nav_bottom.setOffscreenPageLimit(3);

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
    public void  onNotificationClicked(){

        Intent intent = new Intent(this , NotificationActivity.class);
        startActivity(intent);


    };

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

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);

        int pad = (int) (
                16 * getResources().getDisplayMetrics().density
        );

        container.setPadding(pad, pad / 2, pad, 0);

        EditText searchInput = new EditText(this);
        searchInput.setHint("Search PDFs or tools...");
        searchInput.setSingleLine(true);

        container.addView(searchInput);

        List<String> filteredLabels = new ArrayList<>(labels);
        List<Runnable> filteredActions = new ArrayList<>(actions);

        ArrayAdapter<String> listAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_1,
                filteredLabels
        );

        ListView listView = new ListView(this);
        listView.setAdapter(listAdapter);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (260 * getResources().getDisplayMetrics().density)
        );

        lp.topMargin = pad / 2;

        container.addView(listView, lp);

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Search PDF Studio")
                        .setView(container)
                        .setNegativeButton("Close", null)
                        .create();

        searchInput.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after
            ) {}

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count
            ) {}

            @Override
            public void afterTextChanged(Editable s) {

                String q = s.toString().trim().toLowerCase(Locale.ROOT);

                filteredLabels.clear();
                filteredActions.clear();

                for (int i = 0; i < labels.size(); i++) {

                    if (q.isEmpty() ||
                            labels.get(i).toLowerCase(Locale.ROOT).contains(q)) {

                        filteredLabels.add(labels.get(i));
                        filteredActions.add(actions.get(i));
                    }
                }

                listAdapter.notifyDataSetChanged();
            }
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {

            if (position >= 0 && position < filteredActions.size()) {

                dialog.dismiss();
                filteredActions.get(position).run();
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
    }


}