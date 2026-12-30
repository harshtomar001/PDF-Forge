package com.harsh.pdfstudio.fragments;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.CardAdapter;
import com.harsh.pdfstudio.adapter.SlideAdapter;
import com.harsh.pdfstudio.controllers.RateAppSheetController;
import com.harsh.pdfstudio.model.CardItem;
import com.harsh.pdfstudio.model.RecentFileItem;
import com.harsh.pdfstudio.ui.CompressPDF;
import com.harsh.pdfstudio.ui.CreatePDF;
import com.harsh.pdfstudio.ui.EditPDF;
import com.harsh.pdfstudio.ui.FeedBack;
import com.harsh.pdfstudio.ui.ImgFromPDF;
import com.harsh.pdfstudio.ui.MergePdfActivity;
import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.ui.PrivacyPolicy;
import com.harsh.pdfstudio.ui.OcrActivity;
import com.harsh.pdfstudio.utils.GetFirstPage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.utils.HistoryThumbnailCache;

public class HomeFragment extends Fragment {

    private int recentFilesLoadGeneration = 0;

    private static final int LIB_SORT_NEWEST = 0;
    private static final int LIB_SORT_OLDEST = 1;
    private static final int LIB_SORT_NAME_AZ = 2;
    private static final int LIB_SORT_NAME_ZA = 3;
    private static final int LIB_SORT_LARGEST = 4;
    private static final int LIB_SORT_SMALLEST = 5;

    private final List<com.harsh.pdfstudio.model.DevicePdfItem> allLibraryItems = new ArrayList<>();
    private final List<com.harsh.pdfstudio.storage.SafFolderStore.FolderStatus> currentFolders = new ArrayList<>();
    private final List<com.harsh.pdfstudio.storage.PickedPdfStore.PickedPdfStatus> currentPickedPdfs = new ArrayList<>();
    private com.harsh.pdfstudio.adapter.HomePdfLibraryAdapter libraryAdapter;
    private String currentLibraryQuery = "";
    private int currentLibrarySort = LIB_SORT_NEWEST;
    private Runnable pendingSearchRunnable;
    private Runnable pendingMediaRefreshRunnable;
    private android.database.ContentObserver mediaStoreObserver;

    private final androidx.activity.result.ActivityResultLauncher<Uri> folderPickerLauncher =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
                    treeUri -> {
                        if (!isAdded() || treeUri == null) return;
                        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                        boolean added = com.harsh.pdfstudio.storage.SafFolderStore.addFolder(
                                requireContext(), treeUri, flags
                        );
                        if (!added) {
                            Toast.makeText(requireContext(), "Could not persist folder permission", Toast.LENGTH_SHORT).show();
                        }
                        com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
                        if (getView() != null) {
                            loadDevicePdfLibrary(getView(), true, true);
                        }
                    }
            );

    private int pendingMediaStoreDeleteCount = 0;
    private int pendingDirectDeletedCount = 0;
    private int pendingDirectFailedCount = 0;

    private final androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest> mediaStoreDeleteLauncher =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        if (!isAdded()) return;
                        int mediaDeleted = result.getResultCode() == android.app.Activity.RESULT_OK
                                ? pendingMediaStoreDeleteCount
                                : 0;
                        int mediaCancelledOrFailed = result.getResultCode() == android.app.Activity.RESULT_OK
                                ? 0
                                : pendingMediaStoreDeleteCount;
                        int totalDeleted = pendingDirectDeletedCount + mediaDeleted;
                        int totalFailedOrCancelled = pendingDirectFailedCount + mediaCancelledOrFailed;
                        pendingMediaStoreDeleteCount = 0;
                        pendingDirectDeletedCount = 0;
                        pendingDirectFailedCount = 0;

                        if (totalDeleted > 0) {
                            com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
                            if (libraryAdapter != null) {
                                libraryAdapter.clearSelection();
                            }
                            if (getView() != null) {
                                loadDevicePdfLibrary(getView(), true, true);
                            }
                        }
                        showBulkDeleteSummary(totalDeleted, totalFailedOrCancelled,
                                result.getResultCode() != android.app.Activity.RESULT_OK);
                    }
            );

    private final androidx.activity.result.ActivityResultLauncher<String[]> pdfPickerLauncher =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
                    uris -> {
                        if (!isAdded() || uris == null || uris.isEmpty()) return;
                        for (android.net.Uri u : uris) {
                            if (u != null) {
                                com.harsh.pdfstudio.storage.LibraryHiddenStore.unhideUri(requireContext(), u);
                            }
                        }
                        int added = com.harsh.pdfstudio.storage.PickedPdfStore.addPdfs(
                                requireContext(), uris
                        );
                        if (added > 0) {
                            Toast.makeText(
                                    requireContext(),
                                    added == 1 ? "Added 1 PDF to library" : "Added " + added + " PDFs to library",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }
                        com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
                        if (getView() != null) {
                            loadDevicePdfLibrary(getView(), true, true);
                        }
                    }
            );

    ImageView no_history_img;
    TextView no_history_text;
    TextView title;
    ImageView menuBtn;
    private View rateApp;
    private  homeActionListener listener;


    @Override
    public void onAttach(@NonNull android.content.Context context) {
        super.onAttach(context);
        if (context instanceof homeActionListener) {
            listener = (homeActionListener) context;
        }
    }

    @Override
    public void onDetach() {
        super.onDetach();
        listener = null;
    }

    public void setOnHomeActionListener(homeActionListener listener){

        this.listener =  listener;

    }

    private final ExecutorService executors = com.harsh.pdfstudio.utils.AppExecutors.diskIo();
    Handler handler = new Handler(Looper.getMainLooper());

    Class<?> destinatedActivityForViewPager = CreatePDF.class;


    public HomeFragment(){
        super(R.layout.ui__controller);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedBundle){

        super.onViewCreated(view, savedBundle);

        menuBtn=view.findViewById(R.id.menuBtn);

        title=view.findViewById(R.id.toolbarTitle);

        DrawerLayout drawerLayout = requireActivity().findViewById(R.id.drawerLayout);

        View toolbarDrawerLayout =  requireActivity().findViewById(R.id.menu_container_toolbar);

        View toolbarHomePage  =  view.findViewById(R.id.toolbar_home_page);

        if (toolbarDrawerLayout != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbarDrawerLayout,
                    (v, insets) -> {

                        Insets systemBars =
                                insets.getInsets(WindowInsetsCompat.Type.statusBars());

                        v.setPadding(
                                v.getPaddingLeft(),
                                (int) (systemBars.top),
                                v.getPaddingRight(),
                                v.getPaddingBottom()
                        );

                        return insets;
                    });
        }

        if (toolbarHomePage != null) {
            ViewCompat.setOnApplyWindowInsetsListener(toolbarHomePage,
                    (v, insets) -> {

                        Insets systemBars =
                                insets.getInsets(WindowInsetsCompat.Type.statusBars());

                        v.setPadding(
                                v.getPaddingLeft(),
                                (int) (systemBars.top / 1.5f),
                                v.getPaddingRight(),
                                v.getPaddingBottom()
                        );

                        return insets;
                    });
        }



        ImageView searchBtn = view.findViewById(R.id.searchBtn);

        if (searchBtn != null) {

            searchBtn.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onSearchClicked();
                }
            });

        }


        View profile  = view.findViewById(R.id.profileBtn);

        profile.setOnClickListener(v -> {
            if (listener == null) return;
            if (isUserLoggedIn()) {
                listener.onProfileClicked();
            } else {
                listener.onLoginClicked();
            }
        });




        SpannableString text = new SpannableString("PDF Forge");

        text.setSpan(
                new ForegroundColorSpan(Color.WHITE),
                0, 3,                     // PDF
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );

        text.setSpan(
                new ForegroundColorSpan(
                        ContextCompat
                                .getColor(
                                        requireContext(),
                                        R.color.gold
                                )
                ),
                4,
                9,                    // Forge
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );

        title.setText(text);

        no_history_text=view.findViewById(R.id.no_recent_fileText);
        no_history_img=view.findViewById(R.id.no_recentFile_Img);

        ViewPager2 viewPager = view.findViewById(R.id.viewPager);

        List<CardItem> cardImage=new ArrayList<>();

        cardImage.add(new CardItem(R.drawable.ic_home_image_to_pdf,"Images to PDF","Convert Images to PDF", CreatePDF.class));
        cardImage.add( new CardItem(R.drawable.ic_home_merge_pdf ,"Merge PDF","Combine multiple PDF files", MergePdfActivity.class));
        cardImage.add( new CardItem(R.drawable.ic_home_compress_pdf,"Compress PDF","Reduce PDF file size", CompressPDF.class));
        cardImage.add( new CardItem(R.drawable.ic_home_edit_pdf,"Edit PDF","Edit PDF Pages", EditPDF.class));
        cardImage.add( new CardItem(R.drawable.ic_home_ocr, "OCR", "Extract Text from PDF", OcrActivity.class));
        cardImage.add( new CardItem(R.drawable.ic_home_pdf_to_image,"PDF to Images","Convert PDF  to Images", ImgFromPDF.class));


        RecyclerView recyclerView = view.findViewById(R.id.recycler_view_card);
        CardAdapter cardAdapter=new CardAdapter(cardImage);
        recyclerView.setClipToPadding(false);

        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(),3));

        recyclerView.setAdapter(cardAdapter);


        TextView createNow = view.findViewById(R.id.createNowBtnViewPager);


        List<Integer> images = Arrays.asList(
                R.drawable.create_pdf_,
                R.drawable.merge_pdf_,
                R.drawable.ocr_pdf_,
                R.drawable.compress_pdf_1
        );

        SlideAdapter adapter = new SlideAdapter(images, item -> {

            if (getContext() == null) return;
            startActivity(new Intent(requireContext(), destinatedActivityForViewPager));

        });

        viewPager.setAdapter(adapter);

        viewPager.registerOnPageChangeCallback(
                new ViewPager2.OnPageChangeCallback() {

                    @Override
                    public void onPageSelected(int position) {
                        super.onPageSelected(position);

                        switch (position) {

                            case 0:
                                createNow.setText("Create Now");
                                destinatedActivityForViewPager = CreatePDF.class;
                                break;

                            case 1:
                                createNow.setText("Merge Now");
                                destinatedActivityForViewPager = MergePdfActivity.class;
                                break;

                            case 2:
                                createNow.setText("Scan Now");
                                destinatedActivityForViewPager = OcrActivity.class;
                                break;

                            case 3:
                                createNow.setText("Compress Now");
                                destinatedActivityForViewPager = CompressPDF.class;
                                break;
                        }
                    }
                }
        );

        int pageMarginPx = 30;

        viewPager.setPageTransformer((page, position) -> {

            page.setTranslationX(pageMarginPx * position);

        });

        TabLayout tabLayout = view.findViewById(R.id.tabDots);



        new TabLayoutMediator(tabLayout, viewPager,
                (tab, position) -> {
                    View dot = LayoutInflater.from(requireContext())
                            .inflate(R.layout.dot_layout, null);
                    tab.setCustomView(dot);
                }
        ).attach();


        createNow.setOnClickListener(v -> {

            Intent intent = new Intent(requireContext() ,
                    destinatedActivityForViewPager
            );

            startActivity(intent);

        });


        TextView versionText=view.findViewById(R.id.versionText);

        initPdfLibrary(view);
        loadDevicePdfLibrary(view, true, false);

        try{

            String versionName = requireContext()
                    .getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0)
                    .versionName;

            versionText.setText("Version "+versionName);


        }

        catch (Exception e){
            e.printStackTrace();
        }


        LinearLayout help = requireActivity().findViewById(R.id.item_help);
        LinearLayout terms = requireActivity().findViewById(R.id.item_terms);
        LinearLayout privacyPolicy = requireActivity().findViewById(R.id.item_privacy);
        LinearLayout aboutPdfStudio = requireActivity().findViewById(R.id.item_about);
        LinearLayout feedback = requireActivity().findViewById(R.id.item_feedback);
        TextView userName = requireActivity().findViewById(R.id.tv_user_name);
        TextView userEmail = requireActivity().findViewById(R.id.tv_user_email);
        View btnSignIn = requireActivity().findViewById(R.id.btn_drawer_sign_in);
        updateDrawerHeader(userName, userEmail, btnSignIn);


        menuBtn.setOnClickListener(v -> {

           drawerLayout.openDrawer(GravityCompat.START);;

        });


        TextView seeAllTools = view.findViewById(R.id.seeAllTools);

        if (seeAllTools != null) {

            seeAllTools.setOnClickListener(v -> {
                BottomNavigationView bottomNav = requireActivity().findViewById(R.id.bottomNavigation);
                if (bottomNav != null) {
                    bottomNav.setSelectedItemId(R.id.nav_tools);
                }

            });
        }

        help.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            openExternalUrl("https://pdfstudioapp.github.io/pdfstudio.github.io/help.html");
        });

        terms.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            openExternalUrl("https://pdfstudioapp.github.io/pdfstudio.github.io/terms_services.html");
        });

        aboutPdfStudio.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            openExternalUrl("https://pdfstudioapp.github.io/pdfstudio.github.io/about_pdf_studio.html");
        });

        privacyPolicy.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            startActivity(new Intent(requireContext(), PrivacyPolicy.class));
        });

        feedback.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            startActivity(new Intent(requireContext(), FeedBack.class));
        });

        rateApp = requireActivity().findViewById(R.id.item_rate);

        RateAppSheetController rateAppSheetController = new RateAppSheetController(view);
        rateAppSheetController.setOnLowRatingListener(rating ->
                startActivity(new Intent(requireContext(), FeedBack.class)));

        rateApp.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            rateAppSheetController.show();
        });

    }

    @Override
    public void onStart() {
        super.onStart();
        registerMediaStoreObserver();
    }

    @Override
    public void onStop() {
        unregisterMediaStoreObserver();
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        View root = getView();
        if (root != null) {
            loadDevicePdfLibrary(root, false, false);
        }
        if (getActivity() != null) {
            TextView userName = getActivity().findViewById(R.id.tv_user_name);
            TextView userEmail = getActivity().findViewById(R.id.tv_user_email);
            View btnSignIn = getActivity().findViewById(R.id.btn_drawer_sign_in);
            updateDrawerHeader(userName, userEmail, btnSignIn);
        }
    }

    private void updateDrawerHeader(TextView userName, TextView userEmail, View btnSignIn) {
        if (userName == null || userEmail == null) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null && !user.isAnonymous()) {
            String name = user.getDisplayName();
            userName.setText(name != null && !name.trim().isEmpty() ? name : "PDF Forge User");
            userEmail.setText(user.getEmail() != null ? user.getEmail() : "");
            if (btnSignIn != null) {
                btnSignIn.setVisibility(View.GONE);
            }
        } else {
            userName.setText(R.string.drawer_default_user_name);
            userEmail.setText(R.string.drawer_default_user_email);
            if (btnSignIn != null) {
                btnSignIn.setVisibility(View.VISIBLE);
                btnSignIn.setOnClickListener(v -> {
                    DrawerLayout dl = getActivity() != null ? getActivity().findViewById(R.id.drawerLayout) : null;
                    if (dl != null) {
                        dl.closeDrawer(GravityCompat.START);
                    }
                    startActivity(new Intent(requireContext(), com.harsh.pdfstudio.ui.AuthActivity.class));
                });
            }
        }
    }

    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            if (getContext() != null) {
                Toast.makeText(requireContext(), "No browser app found to open link", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void initPdfLibrary(@NonNull View view) {
        RecyclerView rvLibrary = view.findViewById(R.id.rvDevicePdfLibrary);
        if (rvLibrary != null) {
            rvLibrary.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(requireContext()));
            libraryAdapter = new com.harsh.pdfstudio.adapter.HomePdfLibraryAdapter(
                    new com.harsh.pdfstudio.adapter.HomePdfLibraryAdapter.ItemActionListener() {
                        @Override
                        public void onOpen(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
                            openLibraryPdf(item);
                        }

                        @Override
                        public void onShare(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
                            shareLibraryPdf(item);
                        }

                        @Override
                        public void onRename(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
                            promptRenameLibraryPdf(item);
                        }

                        @Override
                        public void onDelete(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
                            confirmDeleteLibraryPdf(item);
                        }

                        @Override
                        public void onRemoveFromLibrary(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
                            com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.removeFromLibrary(
                                    requireContext(),
                                    java.util.Collections.singletonList(item)
                            );
                            Toast.makeText(requireContext(), "Removed from library (original file kept)", Toast.LENGTH_SHORT).show();
                            loadDevicePdfLibrary(view, false, true);
                        }

                        @Override
                        public void onSelectionChanged(int selectedCount, boolean selectionMode) {
                            updateSelectionToolbar(view, selectedCount, selectionMode);
                        }
                    }
            );
            rvLibrary.setAdapter(libraryAdapter);
        }

        android.widget.CheckBox cbSelectAll = view.findViewById(R.id.cbLibrarySelectAll);
        if (cbSelectAll != null) {
            cbSelectAll.setOnClickListener(v -> {
                if (libraryAdapter == null) return;
                if (libraryAdapter.areAllSelected()) {
                    libraryAdapter.clearSelection();
                } else {
                    libraryAdapter.selectAll();
                }
            });
        }

        View btnBulkClear = view.findViewById(R.id.btnBulkClearSelection);
        View btnBulkShare = view.findViewById(R.id.btnBulkShare);
        View btnBulkRemove = view.findViewById(R.id.btnBulkRemoveLibrary);
        View btnBulkDelete = view.findViewById(R.id.btnBulkDeleteDevice);
        if (btnBulkClear != null) {
            btnBulkClear.setOnClickListener(v -> {
                if (libraryAdapter != null) libraryAdapter.clearSelection();
            });
        }
        if (btnBulkShare != null) {
            btnBulkShare.setOnClickListener(v -> shareSelectedLibraryPdfs());
        }
        if (btnBulkRemove != null) {
            btnBulkRemove.setOnClickListener(v -> confirmBulkRemoveFromLibrary());
        }
        if (btnBulkDelete != null) {
            btnBulkDelete.setOnClickListener(v -> confirmBulkDeleteFromDevice());
        }

        // Tapping empty space outside items clears multi-selection without interfering with buttons/dialogs.
        View scrollContent = view.findViewById(R.id.Linealayout);
        if (scrollContent instanceof android.view.ViewGroup && ((android.view.ViewGroup) scrollContent).getChildCount() > 0) {
            View inner = ((android.view.ViewGroup) scrollContent).getChildAt(0);
            inner.setOnClickListener(v -> {
                if (libraryAdapter != null && libraryAdapter.isSelectionMode()) {
                    libraryAdapter.clearSelection();
                }
            });
        }

        View.OnClickListener openFolderPicker = v -> folderPickerLauncher.launch(null);
        View.OnClickListener openPdfPicker = v -> pdfPickerLauncher.launch(new String[]{"application/pdf"});
        View btnEmptySelectFolder = view.findViewById(R.id.btnEmptySelectFolder);
        View btnEmptyBrowsePdfs = view.findViewById(R.id.btnEmptyBrowsePdfs);
        View btnEmptyRefresh = view.findViewById(R.id.btnEmptyRefreshLibrary);
        View btnRegrantFolder = view.findViewById(R.id.btnRegrantFolder);
        View btnAddLibrarySource = view.findViewById(R.id.btnAddLibrarySource);
        if (btnEmptySelectFolder != null) btnEmptySelectFolder.setOnClickListener(openFolderPicker);
        if (btnEmptyBrowsePdfs != null) btnEmptyBrowsePdfs.setOnClickListener(openPdfPicker);
        if (btnRegrantFolder != null) btnRegrantFolder.setOnClickListener(openFolderPicker);
        if (btnAddLibrarySource != null) {
            btnAddLibrarySource.setOnClickListener(v ->
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Add to PDF Library")
                            .setItems(new CharSequence[]{"Add Folder", "Browse PDFs"}, (dialog, which) -> {
                                if (which == 0) {
                                    folderPickerLauncher.launch(null);
                                } else if (which == 1) {
                                    pdfPickerLauncher.launch(new String[]{"application/pdf"});
                                }
                            })
                            .show()
            );
        }

        View btnRefresh = view.findViewById(R.id.btnRefreshLibrary);
        if (btnRefresh != null) {
            btnRefresh.setOnClickListener(v -> loadDevicePdfLibrary(view, true, true));
        }
        if (btnEmptyRefresh != null) {
            btnEmptyRefresh.setOnClickListener(v -> loadDevicePdfLibrary(view, true, true));
        }

        android.widget.EditText etSearch = view.findViewById(R.id.etLibrarySearch);
        View btnClearSearch = view.findViewById(R.id.btnClearLibrarySearch);
        if (btnClearSearch != null && etSearch != null) {
            btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        }
        if (etSearch != null) {
            etSearch.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentLibraryQuery = s != null ? s.toString().trim() : "";
                    if (btnClearSearch != null) {
                        btnClearSearch.setVisibility(currentLibraryQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    if (pendingSearchRunnable != null) {
                        handler.removeCallbacks(pendingSearchRunnable);
                    }
                    pendingSearchRunnable = () -> {
                        if (isAdded() && getView() != null) {
                            applyLibraryFiltersAndSort(getView(), null);
                        }
                    };
                    handler.postDelayed(pendingSearchRunnable, 250L);
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {}
            });
        }

        com.google.android.material.button.MaterialButton btnSort = view.findViewById(R.id.btnLibrarySort);
        if (btnSort != null) {
            btnSort.setOnClickListener(anchor -> {
                android.widget.PopupMenu popup = new android.widget.PopupMenu(
                        requireContext(),
                        anchor,
                        android.view.Gravity.END,
                        0,
                        R.style.PopupMenuStyle
                );
                popup.getMenu().add(0, LIB_SORT_NEWEST, 0, "Newest First");
                popup.getMenu().add(0, LIB_SORT_OLDEST, 1, "Oldest First");
                popup.getMenu().add(0, LIB_SORT_NAME_AZ, 2, "Name Aâ€“Z");
                popup.getMenu().add(0, LIB_SORT_NAME_ZA, 3, "Name Zâ€“A");
                popup.getMenu().add(0, LIB_SORT_LARGEST, 4, "Largest Size");
                popup.getMenu().add(0, LIB_SORT_SMALLEST, 5, "Smallest Size");
                popup.setOnMenuItemClickListener(menuItem -> {
                    currentLibrarySort = menuItem.getItemId();
                    btnSort.setText(shortSortLabel(currentLibrarySort));
                    if (getView() != null) {
                        applyLibraryFiltersAndSort(getView(), null);
                    }
                    return true;
                });
                popup.show();
            });
        }
    }

    private static String shortSortLabel(int sortMode) {
        switch (sortMode) {
            case LIB_SORT_OLDEST: return "Oldest";
            case LIB_SORT_NAME_AZ: return "Aâ€“Z";
            case LIB_SORT_NAME_ZA: return "Zâ€“A";
            case LIB_SORT_LARGEST: return "Largest";
            case LIB_SORT_SMALLEST: return "Smallest";
            case LIB_SORT_NEWEST:
            default: return "Newest";
        }
    }

    private void registerMediaStoreObserver() {
        if (mediaStoreObserver != null || getContext() == null) return;
        try {
            android.net.Uri uri = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                    ? android.provider.MediaStore.Files.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
                    : android.provider.MediaStore.Files.getContentUri("external");
            mediaStoreObserver = new android.database.ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
                    if (!isAdded() || !isResumed() || getView() == null) return;
                    if (pendingMediaRefreshRunnable != null) {
                        handler.removeCallbacks(pendingMediaRefreshRunnable);
                    }
                    pendingMediaRefreshRunnable = () -> {
                        if (isAdded() && getView() != null) {
                            loadDevicePdfLibrary(getView(), false, true);
                        }
                    };
                    handler.postDelayed(pendingMediaRefreshRunnable, 600L);
                }
            };
            requireContext().getContentResolver().registerContentObserver(uri, true, mediaStoreObserver);
        } catch (Exception ignored) {
            mediaStoreObserver = null;
        }
    }

    private void unregisterMediaStoreObserver() {
        if (mediaStoreObserver != null && getContext() != null) {
            try {
                requireContext().getContentResolver().unregisterContentObserver(mediaStoreObserver);
            } catch (Exception ignored) {
            }
        }
        mediaStoreObserver = null;
    }

    private void loadDevicePdfLibrary(@NonNull View view, boolean showLoading, boolean forceRefresh) {
        if (!isAdded() || getView() != view) return;

        View loadingView = view.findViewById(R.id.layoutLibraryLoading);
        if (showLoading && loadingView != null && allLibraryItems.isEmpty()) {
            loadingView.setVisibility(View.VISIBLE);
        }

        final int requestGeneration = ++recentFilesLoadGeneration;
        com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.loadLibrary(
                requireContext(),
                forceRefresh,
                snapshot -> {
                    if (!isAdded() || getView() != view || requestGeneration != recentFilesLoadGeneration) {
                        return;
                    }
                    if (loadingView != null) {
                        loadingView.setVisibility(View.GONE);
                    }

                    allLibraryItems.clear();
                    allLibraryItems.addAll(snapshot.items);
                    currentFolders.clear();
                    currentFolders.addAll(snapshot.folders);
                    currentPickedPdfs.clear();
                    currentPickedPdfs.addAll(snapshot.pickedPdfs);

                    renderFolderChips(view, snapshot.folders);

                    View permBanner = view.findViewById(R.id.layoutLibraryPermissionBanner);
                    TextView bannerTv = view.findViewById(R.id.tvPermissionBannerText);
                    TextView bannerAction = view.findViewById(R.id.btnRegrantFolder);
                    if (permBanner != null) {
                        if (snapshot.hasRevokedFolder) {
                            permBanner.setVisibility(View.VISIBLE);
                            if (bannerTv != null) bannerTv.setText("A selected folder's permission was revoked. Re-select or remove it.");
                            if (bannerAction != null) {
                                bannerAction.setText("Select");
                                bannerAction.setOnClickListener(v -> folderPickerLauncher.launch(null));
                            }
                        } else if (snapshot.hasRevokedPickedPdf) {
                            permBanner.setVisibility(View.VISIBLE);
                            if (bannerTv != null) bannerTv.setText("One or more added PDFs are no longer accessible.");
                            if (bannerAction != null) {
                                bannerAction.setText("Clean up");
                                bannerAction.setOnClickListener(v -> {
                                    for (com.harsh.pdfstudio.storage.PickedPdfStore.PickedPdfStatus st : currentPickedPdfs) {
                                        if (!st.accessible) {
                                            com.harsh.pdfstudio.storage.PickedPdfStore.removePdf(requireContext(), st.uri);
                                        }
                                    }
                                    com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
                                    loadDevicePdfLibrary(view, false, true);
                                });
                            }
                        } else if (snapshot.mediaStoreUnavailable && snapshot.items.isEmpty()) {
                            permBanner.setVisibility(View.VISIBLE);
                            if (bannerTv != null) bannerTv.setText("Device MediaStore query is restricted. Use Add Folder or Add PDFs.");
                            if (bannerAction != null) {
                                bannerAction.setText("Add PDFs");
                                bannerAction.setOnClickListener(v -> pdfPickerLauncher.launch(new String[]{"application/pdf"}));
                            }
                        } else {
                            permBanner.setVisibility(View.GONE);
                        }
                    }

                    applyLibraryFiltersAndSort(view, snapshot.errorMessage);
                }
        );
    }

    private void renderFolderChips(
            @NonNull View root,
            @NonNull List<com.harsh.pdfstudio.storage.SafFolderStore.FolderStatus> folders
    ) {
        View scroll = root.findViewById(R.id.hsSafFolders);
        LinearLayout chips = root.findViewById(R.id.layoutSafFolderChips);
        if (scroll == null || chips == null) return;
        chips.removeAllViews();
        if (folders.isEmpty()) {
            scroll.setVisibility(View.GONE);
            return;
        }
        scroll.setVisibility(View.VISIBLE);
        float density = getResources().getDisplayMetrics().density;
        for (com.harsh.pdfstudio.storage.SafFolderStore.FolderStatus folder : folders) {
            com.google.android.material.chip.Chip chip = new com.google.android.material.chip.Chip(requireContext());
            chip.setText(folder.accessible ? folder.displayName : folder.displayName + " (Revoked)");
            chip.setCloseIconVisible(true);
            chip.setCheckable(false);
            chip.setTextSize(12f);
            if (!folder.accessible) {
                chip.setChipStrokeColorResource(R.color.color_error);
                chip.setChipStrokeWidth(1.2f * density);
            }
            chip.setOnCloseIconClickListener(v -> {
                com.harsh.pdfstudio.storage.SafFolderStore.removeFolder(requireContext(), folder.treeUri);
                com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
                loadDevicePdfLibrary(root, false, true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMarginEnd(Math.round(6f * density));
            chip.setLayoutParams(lp);
            chips.addView(chip);
        }
    }

    private void applyLibraryFiltersAndSort(@NonNull View view, @Nullable String errorMessage) {
        List<com.harsh.pdfstudio.model.DevicePdfItem> filtered = new ArrayList<>();
        String q = currentLibraryQuery.toLowerCase(java.util.Locale.US);
        for (com.harsh.pdfstudio.model.DevicePdfItem item : allLibraryItems) {
            boolean matchesName = item.getName().toLowerCase(java.util.Locale.US).contains(q);
            boolean matchesPath = item.getRelativePath() != null
                    && item.getRelativePath().toLowerCase(java.util.Locale.US).contains(q);
            boolean matchesLabel = item.getSourceLabel().toLowerCase(java.util.Locale.US).contains(q);
            if (q.isEmpty() || matchesName || matchesPath || matchesLabel) {
                filtered.add(item);
            }
        }

        java.util.Collections.sort(filtered, (a, b) -> {
            switch (currentLibrarySort) {
                case LIB_SORT_OLDEST:
                    return Long.compare(a.getLastModifiedMs(), b.getLastModifiedMs());
                case LIB_SORT_NAME_AZ:
                    return a.getName().compareToIgnoreCase(b.getName());
                case LIB_SORT_NAME_ZA:
                    return b.getName().compareToIgnoreCase(a.getName());
                case LIB_SORT_LARGEST:
                    return Long.compare(b.getSizeBytes(), a.getSizeBytes());
                case LIB_SORT_SMALLEST:
                    return Long.compare(a.getSizeBytes(), b.getSizeBytes());
                case LIB_SORT_NEWEST:
                default:
                    return Long.compare(b.getLastModifiedMs(), a.getLastModifiedMs());
            }
        });

        if (libraryAdapter != null) {
            libraryAdapter.submitList(filtered);
        }

        TextView countTv = view.findViewById(R.id.tvLibraryCount);
        if (countTv != null) {
            int total = filtered.size();
            countTv.setText(total == 1 ? "1 PDF document" : total + " PDF documents");
        }
        View btnAddLibrarySource = view.findViewById(R.id.btnAddLibrarySource);
        if (btnAddLibrarySource != null) {
            btnAddLibrarySource.setVisibility(allLibraryItems.isEmpty() ? View.GONE : View.VISIBLE);
        }

        RecyclerView rvLibrary = view.findViewById(R.id.rvDevicePdfLibrary);
        View emptyLayout = view.findViewById(R.id.layoutLibraryEmpty);
        TextView emptyTitle = view.findViewById(R.id.no_recent_fileText);
        TextView emptySubtitle = view.findViewById(R.id.tvLibraryEmptySubtitle);
        View btnEmptySelect = view.findViewById(R.id.btnEmptySelectFolder);

        if (filtered.isEmpty()) {
            if (rvLibrary != null) rvLibrary.setVisibility(View.GONE);
            if (emptyLayout != null) emptyLayout.setVisibility(View.VISIBLE);
            if (errorMessage != null) {
                if (emptyTitle != null) emptyTitle.setText("Storage access error");
                if (emptySubtitle != null) emptySubtitle.setText(errorMessage);
                if (btnEmptySelect != null) btnEmptySelect.setVisibility(View.VISIBLE);
            } else if (!currentLibraryQuery.isEmpty()) {
                if (emptyTitle != null) emptyTitle.setText("No matching PDFs");
                if (emptySubtitle != null) emptySubtitle.setText("Try another filename or clear your search.");
                if (btnEmptySelect != null) btnEmptySelect.setVisibility(View.GONE);
            } else if (currentFolders.isEmpty()) {
                if (emptyTitle != null) emptyTitle.setText("No PDFs in library yet");
                if (emptySubtitle != null) emptySubtitle.setText("Select a folder to browse PDFs on your phone, or create one using the tools above.");
                if (btnEmptySelect != null) btnEmptySelect.setVisibility(View.VISIBLE);
            } else {
                if (emptyTitle != null) emptyTitle.setText("No PDFs found");
                if (emptySubtitle != null) emptySubtitle.setText("The selected folder(s) do not contain any PDF files.");
                if (btnEmptySelect != null) btnEmptySelect.setVisibility(View.VISIBLE);
            }
        } else {
            if (rvLibrary != null) rvLibrary.setVisibility(View.VISIBLE);
            if (emptyLayout != null) emptyLayout.setVisibility(View.GONE);
        }
    }

    private void openLibraryPdf(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
        if (!com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.isItemReadable(requireContext(), item)) {
            Toast.makeText(requireContext(), "File is no longer accessible", Toast.LENGTH_SHORT).show();
            com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.invalidateCache();
            if (getView() != null) loadDevicePdfLibrary(getView(), false, true);
            return;
        }
        Intent intent = new Intent(requireContext(), PdfViewerActivity.class);
        intent.putExtra("pdf_uri", item.getUri());
        intent.putExtra("mode", "view");
        intent.setData(item.getUri());
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(intent);
    }

    private void shareLibraryPdf(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
        try {
            Intent share = com.harsh.pdfstudio.utils.ShareFiles.sharePDF();
            share.putExtra(Intent.EXTRA_STREAM, item.getUri());
            com.harsh.pdfstudio.utils.ShareFiles.attachClipData(share, item.getUri());
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share PDF"));
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Unable to share PDF", Toast.LENGTH_SHORT).show();
        }
    }

    private void promptRenameLibraryPdf(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
        android.widget.EditText input = new android.widget.EditText(requireContext());
        String base = item.getName().replaceFirst("(?i)\\.pdf$", "");
        input.setText(base);
        input.setSelection(base.length());
        int pad = Math.round(20f * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(requireContext());
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Rename PDF")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Rename", (d, w) -> {
                    String newName = input.getText().toString().trim();
                    com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.renameDocument(
                            requireContext(),
                            item,
                            newName,
                            (success, msg) -> {
                                if (!isAdded()) return;
                                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
                                if (success && getView() != null) {
                                    loadDevicePdfLibrary(getView(), false, true);
                                }
                            }
                    );
                })
                .show();
    }

    private void updateSelectionToolbar(@NonNull View root, int selectedCount, boolean selectionMode) {
        View toolbar = root.findViewById(R.id.layoutLibrarySelectionToolbar);
        android.widget.CheckBox cbSelectAll = root.findViewById(R.id.cbLibrarySelectAll);
        TextView tvCount = root.findViewById(R.id.tvLibrarySelectionCount);
        View btnShare = root.findViewById(R.id.btnBulkShare);
        View btnRemove = root.findViewById(R.id.btnBulkRemoveLibrary);
        View btnDelete = root.findViewById(R.id.btnBulkDeleteDevice);

        if (toolbar != null) {
            toolbar.setVisibility(selectionMode && selectedCount > 0 ? View.VISIBLE : View.GONE);
        }
        if (cbSelectAll != null) {
            cbSelectAll.setChecked(libraryAdapter != null && libraryAdapter.areAllSelected());
        }
        if (tvCount != null) {
            tvCount.setText(selectedCount == 1 ? "1 selected" : selectedCount + " selected");
        }
        boolean hasSelection = selectedCount > 0;
        if (btnShare != null) btnShare.setEnabled(hasSelection);
        if (btnRemove != null) btnRemove.setEnabled(hasSelection);
        if (btnDelete != null) btnDelete.setEnabled(hasSelection);
    }

    private void shareSelectedLibraryPdfs() {
        if (libraryAdapter == null) return;
        List<com.harsh.pdfstudio.model.DevicePdfItem> selected = libraryAdapter.getSelectedItems();
        if (selected.isEmpty()) return;

        ArrayList<android.net.Uri> uris = new ArrayList<>();
        for (com.harsh.pdfstudio.model.DevicePdfItem item : selected) {
            if (com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.isItemReadable(requireContext(), item)) {
                uris.add(item.getUri());
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(requireContext(), "Selected PDFs are no longer accessible", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent share = com.harsh.pdfstudio.utils.ShareFiles.shareMultiplesPDFs();
            share.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            com.harsh.pdfstudio.utils.ShareFiles.attachClipData(share, uris);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, uris.size() == 1 ? "Share PDF" : "Share " + uris.size() + " PDFs"));
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Unable to share selected PDFs", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmBulkRemoveFromLibrary() {
        if (libraryAdapter == null) return;
        List<com.harsh.pdfstudio.model.DevicePdfItem> selected = libraryAdapter.getSelectedItems();
        if (selected.isEmpty()) return;

        int count = selected.size();
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Remove from library?")
                .setMessage("Remove " + count + (count == 1 ? " PDF" : " PDFs")
                        + " from PDF Forge's library? The original files will stay on your device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d, w) -> {
                    com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.removeFromLibrary(
                            requireContext(),
                            selected
                    );
                    libraryAdapter.clearSelection();
                    if (getView() != null) {
                        loadDevicePdfLibrary(getView(), true, true);
                    }
                    Toast.makeText(
                            requireContext(),
                            "Removed " + count + (count == 1 ? " PDF" : " PDFs") + " from library (original files kept)",
                            Toast.LENGTH_SHORT
                    ).show();
                })
                .show();
    }

    private void confirmBulkDeleteFromDevice() {
        if (libraryAdapter == null) return;
        List<com.harsh.pdfstudio.model.DevicePdfItem> selected = libraryAdapter.getSelectedItems();
        if (selected.isEmpty()) return;

        int count = selected.size();
        androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete from device?")
                .setMessage(count + (count == 1 ? " original PDF file" : " original PDF files")
                        + " will be permanently deleted from device storage. This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete Permanently", (d, w) -> executeDeviceDeletion(selected))
                .create();
        dialog.show();
        android.widget.Button positive = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        if (positive != null) {
            positive.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.color_error));
        }
    }

    private void executeDeviceDeletion(@NonNull List<com.harsh.pdfstudio.model.DevicePdfItem> items) {
        if (items.isEmpty() || !isAdded()) return;
        final android.content.Context appCtx = requireContext().getApplicationContext();
        final List<com.harsh.pdfstudio.model.DevicePdfItem> directItems = new ArrayList<>();
        final List<android.net.Uri> mediaStoreConsentUris = new ArrayList<>();

        for (com.harsh.pdfstudio.model.DevicePdfItem item : items) {
            if (com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.isMediaStoreDeleteConsentRequired(item)) {
                mediaStoreConsentUris.add(item.getUri());
            } else {
                directItems.add(item);
            }
        }

        com.harsh.pdfstudio.utils.AppExecutors.diskIo().execute(() -> {
            int deleted = 0;
            int failed = 0;
            for (com.harsh.pdfstudio.model.DevicePdfItem item : directItems) {
                if (com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.deleteDocumentSync(appCtx, item)) {
                    deleted++;
                } else {
                    failed++;
                }
            }
            final int finalDeleted = deleted;
            final int finalFailed = failed;

            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (!isAdded()) return;
                if (!mediaStoreConsentUris.isEmpty()
                        && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    try {
                        pendingDirectDeletedCount = finalDeleted;
                        pendingDirectFailedCount = finalFailed;
                        pendingMediaStoreDeleteCount = mediaStoreConsentUris.size();
                        android.app.PendingIntent pi = android.provider.MediaStore.createDeleteRequest(
                                requireContext().getContentResolver(),
                                mediaStoreConsentUris
                        );
                        mediaStoreDeleteLauncher.launch(
                                new androidx.activity.result.IntentSenderRequest.Builder(pi.getIntentSender()).build()
                        );
                        return;
                    } catch (Exception e) {
                        pendingMediaStoreDeleteCount = 0;
                        pendingDirectDeletedCount = 0;
                        pendingDirectFailedCount = 0;
                        int totalFailed = finalFailed + mediaStoreConsentUris.size();
                        if (finalDeleted > 0 && getView() != null) {
                            if (libraryAdapter != null) libraryAdapter.clearSelection();
                            loadDevicePdfLibrary(getView(), true, true);
                        }
                        showBulkDeleteSummary(finalDeleted, totalFailed, false);
                        return;
                    }
                }

                if (finalDeleted > 0) {
                    if (libraryAdapter != null) libraryAdapter.clearSelection();
                    if (getView() != null) {
                        loadDevicePdfLibrary(getView(), true, true);
                    }
                }
                showBulkDeleteSummary(finalDeleted, finalFailed, false);
            });
        });
    }

    private void showBulkDeleteSummary(int deleted, int failedOrCancelled, boolean wasCancelled) {
        if (!isAdded()) return;
        String msg;
        if (deleted > 0 && failedOrCancelled == 0) {
            msg = deleted == 1 ? "Deleted 1 PDF from device" : "Deleted " + deleted + " PDFs from device";
        } else if (deleted > 0) {
            msg = "Deleted " + deleted + " PDF(s); " + failedOrCancelled + " failed or cancelled";
        } else if (wasCancelled) {
            msg = "Device deletion cancelled";
        } else {
            msg = "Unable to delete selected PDF(s) from device";
        }
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }

    private void confirmDeleteLibraryPdf(@NonNull com.harsh.pdfstudio.model.DevicePdfItem item) {
        androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete from device?")
                .setMessage("\"" + item.getName() + "\" will be permanently deleted from device storage. This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete Permanently", (d, w) ->
                        executeDeviceDeletion(java.util.Collections.singletonList(item))
                )
                .create();
        dialog.show();
        android.widget.Button positive = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        if (positive != null) {
            positive.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.color_error));
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private boolean isUserLoggedIn() {

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();


        return user != null && !user.isAnonymous();

    }

    public interface  homeActionListener{

        void  onProfileClicked();
        void  onSearchClicked();
        void  onLoginClicked();

    }

}
