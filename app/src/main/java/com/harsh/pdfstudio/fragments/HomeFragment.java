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
import com.harsh.pdfstudio.ui.UpgradeActivity;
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

        cardImage.add(new CardItem(R.drawable.ic_image_to_pdf_tool,"Images to PDF","Convert Images to PDF", CreatePDF.class));
        cardImage.add( new CardItem(R.drawable.ic_merge_pdf_tool ,"Merge PDF","Combine multiple PDF files", MergePdfActivity.class));
        cardImage.add( new CardItem(R.drawable.ic_compress_pdf_tool,"Compress PDF","Reduce PDF file size", CompressPDF.class));
        cardImage.add( new CardItem(R.drawable.ic_edit_pdf_tool,"Edit PDF","Edit PDF Pages", EditPDF.class));
        cardImage.add( new CardItem(R.drawable.ic_ocr_tool, "OCR", "Extract Text from PDF", OcrActivity.class));
        cardImage.add( new CardItem(R.drawable.ic_pdf_to_image_tool,"PDF to Images","Convert PDF  to Images", ImgFromPDF.class));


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
                                createNow.setText("Create Now  ›");
                                destinatedActivityForViewPager = CreatePDF.class;
                                break;

                            case 1:
                                createNow.setText("Merge Now  ›");
                                destinatedActivityForViewPager = MergePdfActivity.class;
                                break;

                            case 2:
                                createNow.setText("Scan Now  ›");
                                destinatedActivityForViewPager = OcrActivity.class;
                                break;

                            case 3:
                                createNow.setText("Compress Now  ›");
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

        loadRecentFiles(view);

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
        LinearLayout aboutDeveloper = requireActivity().findViewById(R.id.item_developer);
        LinearLayout feedback = requireActivity().findViewById(R.id.item_feedback);
        TextView userName = requireActivity().findViewById(R.id.tv_user_name);
        TextView userEmail = requireActivity().findViewById(R.id.tv_user_email);
        View btnSignIn = requireActivity().findViewById(R.id.btn_drawer_sign_in);
        updateDrawerHeader(userName, userEmail, btnSignIn);


        menuBtn.setOnClickListener(v -> {

           drawerLayout.openDrawer(GravityCompat.START);;

        });



        LinearLayout unlockPremiumBtn = view.findViewById(R.id.unlockPremiumBtn);

        if (unlockPremiumBtn != null) {
            if (!com.harsh.pdfstudio.repository.BillingAvailability.isPurchaseFlowAvailable()) {
                unlockPremiumBtn.setVisibility(View.GONE);
            } else {
                unlockPremiumBtn.setOnClickListener(v -> {
                    Intent intent = new Intent(requireContext(), UpgradeActivity.class);
                    startActivity(intent);
                });
            }
        }


        TextView seeAllTools = view.findViewById(R.id.seeAllTools);

        if (seeAllTools != null) {

            seeAllTools.setOnClickListener(v -> {
                BottomNavigationView bottomNav = requireActivity().findViewById(R.id.bottomNavigation);
                if (bottomNav != null) {
                    bottomNav.setSelectedItemId(R.id.nav_tools);
                }

            });
        }

        // "See All" on Recent Files -> jump to the History tab in the bottom nav
        TextView seeAllRecent = view.findViewById(R.id.seeAllRecent);

        if (seeAllRecent != null) {

            seeAllRecent.setOnClickListener(v -> {
                BottomNavigationView bottomNav = requireActivity().findViewById(R.id.bottomNavigation);
                if (bottomNav != null) {
                    bottomNav.setSelectedItemId(R.id.nav_history);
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

        aboutDeveloper.setOnClickListener(v -> {
            drawerLayout.closeDrawer(GravityCompat.START);
            openExternalUrl("https://about-developer-pdf-studio-web-page.netlify.app/");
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
    public void onResume() {
        super.onResume();
        View root = getView();
        if (root != null) {
            loadRecentFiles(root);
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
        if (user != null) {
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

    private void loadRecentFiles(View view) {

        if (!isAdded() || getView() != view) {
            return;
        }

        LinearLayout container =
                view.findViewById(R.id.linearLayout_recent_files);

        if (container == null) {
            return;
        }

        final int requestGeneration = ++recentFilesLoadGeneration;

        HistoryRepository.getInstance(requireContext())
                .getRecentFiles(
                        2,
                        new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {

                            @Override
                            public void onSuccess(ArrayList<RecentFileItem> files) {

                                if (!isAdded() ||
                                        getView() != view ||
                                        requestGeneration != recentFilesLoadGeneration) {
                                    return;
                                }

                                if (files == null) {
                                    files = new ArrayList<>();
                                }

                                container.removeAllViews();

                                int count = Math.min(2, files.size());

                                if (count == 0) {
                                    no_history_img.setVisibility(View.VISIBLE);
                                    no_history_text.setVisibility(View.VISIBLE);
                                } else {
                                    no_history_img.setVisibility(View.GONE);
                                    no_history_text.setVisibility(View.GONE);
                                }

                                for (int i = 0; i < count; i++) {

                                    RecentFileItem file = files.get(i);

                                    if (file.getPdfUri() == null ||
                                            file.getPdfUri().trim().isEmpty()) {
                                        continue;
                                    }

                                    Uri uri = Uri.parse(file.getPdfUri());

                                    View viewFile = LayoutInflater.from(requireContext())
                                            .inflate(
                                                    R.layout.pdf_item_file,
                                                    container,
                                                    false
                                            );

                                    final com.harsh.pdfstudio.utils.HistoryFileTypeHelper.FileKind kind =
                                            com.harsh.pdfstudio.utils.HistoryFileTypeHelper.detectKind(
                                                    file.getPdfName(),
                                                    file.getPdfUri()
                                            );

                                    ((TextView) viewFile.findViewById(R.id.pdfName))
                                            .setText(file.getPdfName());

                                    ((TextView) viewFile.findViewById(R.id.pdfSize))
                                            .setText(file.getPdfSize());

                                    ((TextView) viewFile.findViewById(R.id.pdfDate))
                                            .setText(file.getPdfDate());

                                    ((TextView) viewFile.findViewById(R.id.pdfPages))
                                            .setText(com.harsh.pdfstudio.utils.HistoryFileTypeHelper
                                                    .getSecondaryMetaLabel(
                                                            file.getPdfName(),
                                                            kind,
                                                            file.getPdfPages()
                                                    ));

                                    TextView opBadge = viewFile.findViewById(R.id.pdfOpBadge);
                                    if (opBadge != null) {
                                        opBadge.setText(com.harsh.pdfstudio.utils.HistorySourceStore.resolveSourceLabel(
                                                requireContext(), file.getPdfUri(), file.getPdfName()));
                                    }

                                    ImageView pagePreview = viewFile.findViewById(R.id.pagePreview);
                                    TextView cornerBadge = viewFile.findViewById(R.id.textPDF);
                                    if (pagePreview != null) {
                                        if (kind == com.harsh.pdfstudio.utils.HistoryFileTypeHelper.FileKind.IMAGE) {
                                            pagePreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                            pagePreview.setPadding(0, 0, 0, 0);
                                            com.bumptech.glide.Glide.with(requireContext())
                                                    .load(uri)
                                                    .thumbnail(0.25f)
                                                    .centerCrop()
                                                    .placeholder(R.drawable.ic_media_gallery)
                                                    .error(R.drawable.ic_media_gallery)
                                                    .into(pagePreview);
                                            if (cornerBadge != null) {
                                                cornerBadge.setText(com.harsh.pdfstudio.utils.HistoryFileTypeHelper
                                                        .getCornerBadgeText(file.getPdfName(), kind));
                                                cornerBadge.setVisibility(View.VISIBLE);
                                            }
                                        } else if (kind == com.harsh.pdfstudio.utils.HistoryFileTypeHelper.FileKind.TEXT) {
                                            int pad = Math.round(8f * getResources().getDisplayMetrics().density);
                                            pagePreview.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                                            pagePreview.setPadding(pad, pad, pad, pad);
                                            pagePreview.setImageResource(R.drawable.ic_txt_file_thumb);
                                            if (cornerBadge != null) {
                                                cornerBadge.setText("TXT");
                                                cornerBadge.setVisibility(View.VISIBLE);
                                            }
                                        }
                                    }

                                    ImageView pdfView =
                                            viewFile.findViewById(R.id.viewPDF);

                                    ImageView delete =
                                            viewFile.findViewById(R.id.deletePDF);

                                    viewFile.setOnClickListener(v -> pdfView.performClick());
                                    pdfView.setOnClickListener(v ->
                                            com.harsh.pdfstudio.utils.HistoryFileTypeHelper.openHistoryItem(
                                                    v.getContext(),
                                                    uri,
                                                    file.getPdfName(),
                                                    kind
                                            )
                                    );

                                    delete.setOnClickListener(v -> {

                                        long recordId = file.getId();

                                        if (recordId <= 0) {
                                            Toast.makeText(
                                                    requireContext(),
                                                    "Unable to identify this history record.",
                                                    Toast.LENGTH_SHORT
                                            ).show();

                                            return;
                                        }

                                        delete.setEnabled(false);

                                        HistoryRepository.getInstance(requireContext())
                                                .deleteRecentFile(
                                                        recordId,
                                                        new HistoryRepository.ResultCallback<Integer>() {

                                                            @Override
                                                            public void onSuccess(Integer deletedCount) {

                                                                if (!isAdded() ||
                                                                        getView() != view) {
                                                                    return;
                                                                }

                                                                if (deletedCount == null ||
                                                                        deletedCount == 0) {

                                                                    Toast.makeText(
                                                                            requireContext(),
                                                                            "History record was not found.",
                                                                            Toast.LENGTH_SHORT
                                                                    ).show();

                                                                    delete.setEnabled(true);
                                                                    return;
                                                                }

                                                                HistoryThumbnailCache.invalidate(
                                                                        HistoryThumbnailCache.buildCacheKey(file)
                                                                );

                                                                loadRecentFiles(view);
                                                            }

                                                            @Override
                                                            public void onError(Exception exception) {

                                                                if (!isAdded() ||
                                                                        getView() != view) {
                                                                    return;
                                                                }

                                                                delete.setEnabled(true);

                                                                Toast.makeText(
                                                                        requireContext(),
                                                                        "Unable to remove history record.",
                                                                        Toast.LENGTH_SHORT
                                                                ).show();
                                                            }
                                                        }
                                                );
                                    });

                                    if (kind == com.harsh.pdfstudio.utils.HistoryFileTypeHelper.FileKind.PDF) {
                                        final String cacheKey = HistoryThumbnailCache.buildCacheKey(file);
                                        final ImageView previewImg = viewFile.findViewById(R.id.pagePreview);
                                        final TextView waterMark = viewFile.findViewById(R.id.textPDF);

                                        Bitmap cachedThumb = HistoryThumbnailCache.get(cacheKey);
                                        if (cachedThumb != null && !cachedThumb.isRecycled()) {
                                            previewImg.setImageBitmap(cachedThumb);
                                            waterMark.setVisibility(View.VISIBLE);
                                        } else {
                                            previewImg.setImageResource(R.drawable.pdf_icon_2);
                                            waterMark.setVisibility(View.GONE);

                                            final Context appContext =
                                                    requireContext().getApplicationContext();

                                            executors.execute(() -> {

                                                Bitmap firstPage =
                                                        GetFirstPage.getFirstPageThumbnail(
                                                                appContext,
                                                                uri,
                                                                HistoryThumbnailCache.THUMBNAIL_MAX_DIM_PX
                                                        );

                                                if (firstPage != null && !firstPage.isRecycled()) {
                                                    HistoryThumbnailCache.put(cacheKey, firstPage);
                                                }

                                                handler.post(() -> {

                                                    if (!isAdded() ||
                                                            getView() != view ||
                                                            viewFile.getParent() != container) {
                                                        return;
                                                    }

                                                    if (firstPage != null && !firstPage.isRecycled()) {

                                                        previewImg.setImageBitmap(firstPage);
                                                        waterMark.setVisibility(View.VISIBLE);

                                                    } else {

                                                        previewImg.setImageResource(
                                                                R.drawable.pdf_icon_2
                                                        );
                                                        waterMark.setVisibility(View.GONE);
                                                    }
                                                });
                                            });
                                        }
                                    }

                                    container.addView(viewFile);
                                }
                            }

                            @Override
                            public void onError(Exception exception) {

                                if (!isAdded() ||
                                        getView() != view ||
                                        requestGeneration != recentFilesLoadGeneration) {
                                    return;
                                }

                                Log.e(
                                        "HomeFragment",
                                        "Unable to load recent PDF history.",
                                        exception
                                );

                                Toast.makeText(
                                        requireContext(),
                                        "Unable to load recent files.",
                                        Toast.LENGTH_SHORT
                                ).show();
                            }
                        }
                );
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private boolean isUserLoggedIn() {

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();


        return  user == null ? false : true;

    }

    public interface  homeActionListener{

        void  onProfileClicked();
        void  onSearchClicked();
        void  onLoginClicked();

    }

}