package com.harsh.pdfstudio.fragments.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.Spanned;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.slider.Slider;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.FontAdapter;
import com.harsh.pdfstudio.custom_view.AddTextView;
import com.harsh.pdfstudio.managers.FontManager;
import com.harsh.pdfstudio.model.AddTextObject;
import com.harsh.pdfstudio.model.FontItem;
import com.harsh.pdfstudio.model.PageItem;
import com.harsh.pdfstudio.operations.EraseOperation;
import com.harsh.pdfstudio.utils.Dp_to_Px;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Coordinates the Text overlay UI inside {@code Edit_Pdf_Edit_Page} while leaving
 * shared undo/redo, overlay-stack, rendering, and export ownership on the host.
 */
public final class TextOverlayController {

    public interface Host {
        @Nullable
        Context getUiContext();

        @Nullable
        View getWindowDecorView();

        boolean isUiAlive();

        @Nullable
        PageItem getCurrentPageItem();

        boolean isCurrentPageId(long itemId);

        @NonNull
        CompletableFuture<Bitmap> loadPageBitmap(@NonNull PageItem item);

        void postToMain(@NonNull Runnable task);

        void pushOverlay(@NonNull View overlay);

        void popOverlayIfTop(@NonNull View overlay);

        void openColorPicker(int initialColor);

        void commitTextOperation(@NonNull EraseOperation operation);
    }

    private final Host host;
    private final View addTextOverlay;
    private final ImageView backArrowAddText;
    private final MaterialButton cancelAddText;
    private final MaterialButton applyAddText;
    private final View fontSelector;
    private final TextView fontName;
    private final MaterialCardView colorSelector;
    private final View styleSelector;
    private final TextView stylePreview;
    private final TextView styleTitle;
    private final AddTextView addTextView;
    private final EditText addTextEditText;
    private final Slider addTextOpacitySlider;
    private final Slider addTextSizeSlider;
    private final MaterialButton addMoreTextAddTextLayout;
    private final MaterialButton addTextResetBtn;

    private int addTextTextColor = Color.BLUE;
    private FontAdapter fontAdapter;
    private boolean isBold = false;
    private boolean isItalic = false;
    private boolean isUnderline = false;
    private boolean isStrike = false;
    private int selectedWeight = 400;
    private String addTextFontSelected = "Poppins";
    private boolean keyboardVisible = false;
    private boolean finishingTextEditing = false;
    private List<FontItem> fonts;
    private FontManager fontManager;
    private boolean updatingEditText = false;
    private AddTextObject editingObject = null;
    private boolean creatingNewText = false;
    private String originalText;
    private boolean maxTextSizeToastShown = false;
    private boolean addTextBoxListenersAttached = false;
    private PopupWindow fontPopup;

    public TextOverlayController(@NonNull View rootView, @NonNull Host host) {
        this.host = host;
        this.addTextOverlay = rootView.findViewById(R.id.addTextOverlay);
        this.backArrowAddText = addTextOverlay != null ? addTextOverlay.findViewById(R.id.back_arrow_addText) : null;
        this.cancelAddText = addTextOverlay != null ? addTextOverlay.findViewById(R.id.cancel_add_img) : null;
        this.applyAddText = addTextOverlay != null ? addTextOverlay.findViewById(R.id.apply_add_img) : null;
        this.fontSelector = rootView.findViewById(R.id.fontSelector);
        this.fontName = fontSelector != null ? fontSelector.findViewById(R.id.tvFontName) : null;
        this.colorSelector = rootView.findViewById(R.id.colorSelector);
        this.styleSelector = rootView.findViewById(R.id.weightSelector);
        this.stylePreview = styleSelector != null ? styleSelector.findViewById(R.id.tvPreview_add_font) : null;
        this.styleTitle = styleSelector != null ? styleSelector.findViewById(R.id.tvFontName) : null;
        this.addTextView = rootView.findViewById(R.id.addTextView);
        this.addTextEditText = rootView.findViewById(R.id.etTextEditor);
        this.addTextOpacitySlider = rootView.findViewById(R.id.sliderOpacity);
        this.addTextSizeSlider = rootView.findViewById(R.id.sliderTextSize);
        this.addMoreTextAddTextLayout = rootView.findViewById(R.id.addText_addtext);
        this.addTextResetBtn = rootView.findViewById(R.id.btnResetText);
        updateStylePreview();
    }

    @NonNull
    private Context getUiContextSafe() {
        Context ctx = host.getUiContext();
        if (ctx == null) {
            throw new IllegalStateException("UI context is unavailable");
        }
        return ctx;
    }

    private void showToast(@NonNull String message, int duration) {
        if (!host.isUiAlive()) {
            return;
        }
        Context ctx = host.getUiContext();
        if (ctx != null) {
            Toast.makeText(ctx, message, duration).show();
        }
    }

    public void applySelectedColor(int color) {
        addTextTextColor = color;
        if (addTextView != null) {
            AddTextObject object = addTextView.getSelectedTextObject();
            if (object != null) {
                object.setTextColor(addTextTextColor);
                addTextView.updateTextObject(object);
            }
        }
        if (colorSelector != null) {
            colorSelector.setCardBackgroundColor(addTextTextColor);
        }
    }

    public void onBackPressedCleanup() {
        closeKeyboard();
        if (addTextView != null) {
            addTextView.clearTextObjects();
        }
    }

    public void release() {
        if (fontPopup != null && fontPopup.isShowing()) {
            fontPopup.dismiss();
        }
        fontPopup = null;
        if (backArrowAddText != null) backArrowAddText.setOnClickListener(null);
        if (cancelAddText != null) cancelAddText.setOnClickListener(null);
        if (applyAddText != null) applyAddText.setOnClickListener(null);
        if (fontSelector != null) fontSelector.setOnClickListener(null);
        if (styleSelector != null) styleSelector.setOnClickListener(null);
        if (colorSelector != null) colorSelector.setOnClickListener(null);
        if (addTextOpacitySlider != null) addTextOpacitySlider.clearOnChangeListeners();
        if (addTextSizeSlider != null) addTextSizeSlider.clearOnChangeListeners();
        if (addMoreTextAddTextLayout != null) addMoreTextAddTextLayout.setOnClickListener(null);
        if (addTextResetBtn != null) addTextResetBtn.setOnClickListener(null);
        if (addTextView != null) {
            addTextView.setAddTextObjectListener(null);
            addTextView.releaseResources();
        }
    }

    public void close() {
        closeKeyboard();
        host.popOverlayIfTop(addTextOverlay);
        addTextView.clearTextObjects();
        addTextOverlay.setVisibility(View.GONE);
    }

    public void show() {
        PageItem item = host.getCurrentPageItem();
        if (item == null || addTextOverlay == null || addTextView == null) {
            return;
        }
        host.pushOverlay(addTextOverlay);

        addTextOverlay.setVisibility(View.VISIBLE);

        
        initializeFontAdapter();

        final long targetTextItemId = item.getId();
        host.loadPageBitmap(item)
                .thenAccept(bitmap -> host.postToMain(() -> {
                    if (!host.isUiAlive()
                            || addTextOverlay.getVisibility() != View.VISIBLE
                            || !host.isCurrentPageId(targetTextItemId)
                            || bitmap == null
                            || bitmap.isRecycled()) {
                        return;
                    }
                    if (!addTextBoxListenersAttached) {
                        setUpAddTextEditTextBox();
                        finishAddTextEditTextBox();
                        addTextBoxListenersAttached = true;
                    }
                    addTextView.setPageBitmap(bitmap);
                    addTextEditText.post(this::addNewText);
                }))
                .exceptionally(e -> {
                    host.postToMain(() -> showToast("Unable to load page for text", Toast.LENGTH_SHORT));
                    return null;
                });

        if (backArrowAddText != null) {
            backArrowAddText.setOnClickListener(v -> close());
        }
        if (cancelAddText != null) {
            cancelAddText.setOnClickListener(v -> close());
        }
        if (applyAddText != null) {
            applyAddText.setOnClickListener(v -> {
                if (addTextView.hasTextObjects()) {
                    Bitmap rendered = addTextView.exportTextOverlayBitmap();
                    if (rendered != null) {
                        try {
                            host.commitTextOperation(EraseOperation.fromOverlay(rendered));
                        } finally {
                            if (!rendered.isRecycled()) {
                                rendered.recycle();
                            }
                        }
                    }
                }
                close();
            });
        }


        fontSelector.setOnClickListener(v ->{

            showFontPopup(v);

        });

        stylePreview.setTextColor(
                 ContextCompat.getColorStateList(
                         getUiContextSafe(),
                         R.color.color_text_primary)
        );

        stylePreview.setTypeface(Typeface.DEFAULT);


        styleTitle.setTypeface(Typeface.DEFAULT);

        styleSelector.setOnClickListener(v -> {

            showStylesPopup(v);

        });

        colorSelector.setOnClickListener(v -> host.openColorPicker(Color.BLUE));



        addTextOpacitySlider.clearOnChangeListeners();
        addTextOpacitySlider.addOnChangeListener(
                (slider , value, fromUser) -> {


            DecimalFormat df = new DecimalFormat("0.00");

            float opacity = Float.parseFloat(df.format(value));

            AddTextObject addTextObject = addTextView.getSelectedTextObject();

            if(addTextObject ==  null) return;

            addTextObject.setOpacity(opacity);

            addTextView.updateTextObject(addTextObject);



        });


        addTextSizeSlider.setValue(Dp_to_Px.dpToPx(24));

        addTextSizeSlider.clearOnChangeListeners();
        addTextSizeSlider.addOnChangeListener(
                (slider, value, fromUser) -> {

                    if (!fromUser) return;

                    AddTextObject object = addTextView.getSelectedTextObject();

                    if (object == null) return;

                    float validSize = addTextView.getLargestFittingTextSize(
                                    object,
                                    value
                    );

                    boolean cannotIncrease =
                            value > object.getTextSize()
                                    && validSize <= object.getTextSize();

                    if (cannotIncrease && !maxTextSizeToastShown) {

                        Toast.makeText(
                                host.getUiContext(),
                                "Maximum text size reached!",
                                Toast.LENGTH_SHORT
                        ).show();

                        maxTextSizeToastShown = true;
                    }

                    // User moved the slider back down.
                    // Allow the toast to appear again when they try increasing.
                    if (value < object.getTextSize()) {
                        maxTextSizeToastShown = false;
                    }

                    object.setTextSize(validSize);

                    addTextView.updateTextObject(object);
                });

        addTextView.setAddTextObjectListener(
                new AddTextView.addTextObjectListener() {
                    @Override
                    public void onTextSizeChanged(float newSize) {

                       addTextSizeSlider.setValue( (int) newSize );

                    }

                    @Override
                    public void objectSelected(AddTextObject object) {

                        addTextEditText.requestFocus();

                        selectTextObjectForEditing(object);

                        updateAddTextObjHelpers(object);


                    }

                    @Override
                    public  void  onPencilClick(AddTextObject object){

                        if(object == null) return;

                        selectTextObjectForEditing(object);

                        openKeyboard();

                    }

                    @Override
                    public  void  onTouchOutsidePencil(boolean isInsideSameTextBox){

                        if(!isInsideSameTextBox)  closeKeyboard();


                    }

                });


        // if user add  more text
        addMoreTextAddTextLayout.setOnClickListener(v -> {

            if (addTextOverlay == null || addTextOverlay.getVisibility() != View.VISIBLE) return;

            addNewText();


        });

        addTextResetBtn.setOnClickListener(v -> {

         AddTextObject addTextObject = addTextView.getSelectedTextObject();

         if(addTextObject != null){

             addTextView.resetTextObject(addTextObject);

         }

        });

        setUpKeyboard();


    }

    private void setUpAddTextEditTextBox() {

        addTextEditText.addTextChangedListener(
                new TextWatcher() {

                    @Override
                    public void beforeTextChanged(
                            CharSequence s,
                            int start,
                            int count,
                            int after) {
                    }

                    @Override
                    public void onTextChanged(
                            CharSequence s,
                            int start,
                            int before,
                            int count) {

                        if (updatingEditText) {
                            return;
                        }

                        if (editingObject == null) {
                            return;
                        }

                        editingObject.setText(s.toString());
                        editingObject.setHint(false);

                        addTextView.updateTextObject(editingObject);
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                    }
                });



        addTextEditText.setFilters(
                new InputFilter[] {

                        new InputFilter() {

                            @Override
                            public CharSequence filter(
                                    CharSequence source,
                                    int start,
                                    int end,
                                    Spanned dest,
                                    int dstart,
                                    int dend) {

                                if (updatingEditText) {
                                    return null;
                                }

                                AddTextObject object = editingObject;

                                if (object == null) {
                                    return null;
                                }

                                // Always allow deletion
                                if (source.length() == 0) {
                                    return null;
                                }

                                String currentText =
                                        dest.toString();

                                String incomingText =
                                        source.subSequence(
                                                start,
                                                end
                                        ).toString();

                                String newText =
                                        currentText.substring(
                                                0,
                                                dstart
                                        )
                                                +
                                                incomingText
                                                +
                                                currentText.substring(
                                                        dend
                                                );

                                if (addTextView.canFitText(
                                        object,
                                        newText
                                )) {

                                    return null;
                                }

                                return "";
                            }
                        }
                });
    }

    private void finishAddTextEditTextBox() {

        addTextEditText.setOnEditorActionListener(
                (v, actionId, event) -> {

                    if (actionId == EditorInfo.IME_ACTION_DONE) {

                        finishTextEditing(editingObject);

                        return true;
                    }

                    return false;
                });
    }

    private void setUpKeyboard() {

        View root = host.getWindowDecorView();
        if (root == null) return;

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {

            boolean currentlyVisible = insets.isVisible(WindowInsetsCompat.Type.ime());

            // Keyboard changed from visible -> hidden
            if (keyboardVisible
                    && !currentlyVisible
                    && editingObject != null
                    && !finishingTextEditing) {

                AddTextObject object = editingObject;

                finishTextEditing(object);
            }

            keyboardVisible = currentlyVisible;

            return insets;
        });

        // Make sure the listener receives the current state.
        ViewCompat.requestApplyInsets(root);
    }

    private void selectTextObjectForEditing(AddTextObject object) {

        editingObject = object;

        updatingEditText = true;

        try {

            if (object == null) {

                addTextEditText.setText("");

                return;
            }

            String text = object.isHint()
                    ? ""
                    : object.getText();

            originalText = text;

            creatingNewText =  object.isHint() ? true : false;

            addTextEditText.setText(text);

            addTextEditText.setSelection(
                    addTextEditText.length()
            );

        } finally {

            updatingEditText = false;
        }
    }

    private void addNewText() {

        AddTextObject object = addTextView.addNewText();

        // Default font
        object.setFontFamily(addTextFontSelected);

        // Default weight
        object.setFontWeight(selectedWeight);

        // Default formatting
        object.setBold(isBold);
        object.setItalic(isItalic);
        object.setUnderline(isUnderline);
        object.setStrikeThrough(isStrike);

        addTextView.updateTextObject(object);


        addTextEditText.setSelection(addTextEditText.length());

        addTextEditText.setVisibility(View.VISIBLE);

        addTextEditText.requestFocus();

        selectTextObjectForEditing(object);

        updateAddTextObjHelpers(object);

        updatingEditText = false;

        openKeyboard();
    }

    private void openKeyboard() {

        addTextEditText.setVisibility(View.VISIBLE);

        addTextEditText.requestFocus();

        addTextEditText.post(() -> {

            InputMethodManager imm =
                    (InputMethodManager) getUiContextSafe()
                            .getSystemService(
                                    Context.INPUT_METHOD_SERVICE
                            );

            if (imm != null) {

                imm.showSoftInput(
                        addTextEditText,
                        InputMethodManager.SHOW_IMPLICIT
                );
            }
        });
    }

    private void closeKeyboard() {

        addTextEditText.clearFocus();

        InputMethodManager imm =
                (InputMethodManager) getUiContextSafe()
                        .getSystemService(
                                Context.INPUT_METHOD_SERVICE
                        );

        if (imm != null) {

            imm.hideSoftInputFromWindow(
                    addTextEditText.getWindowToken(),
                    0
            );
        }
    }

    private void finishTextEditing(AddTextObject object) {

        if (object == null || finishingTextEditing) {
            return;
        }

        finishingTextEditing = true;

        try {

            boolean wasCreatingNewText = creatingNewText;



            String text = object.getText();

            if (text == null || text.trim().isEmpty()) {

                if (wasCreatingNewText) {

                    // New empty textbox -> remove it
                    addTextView.removeTextObject(object);

                    Log.d("if block","");

                }

                else {

                    // Existing textbox -> restore original text
                    object.setText(
                            originalText != null
                                    ? originalText
                                    : ""
                    );

                    addTextView.updateTextObject(object);
                }
            }

            editingObject = null;
            creatingNewText = false;
            originalText = null;


            addTextEditText.clearFocus();


            addTextEditText.setVisibility(View.GONE);

            InputMethodManager imm =
                    (InputMethodManager)
                            getUiContextSafe()
                                    .getSystemService(
                                            Context.INPUT_METHOD_SERVICE
                                    );

            if (imm != null) {

                imm.hideSoftInputFromWindow(
                        addTextEditText.getWindowToken(),
                        0
                );
            }

        }
        finally {

            finishingTextEditing = false;
        }
    }

    private void showFontPopup(View anchor) {

        View view = LayoutInflater.from(getUiContextSafe())
                .inflate(R.layout.popup_font, null);

        RecyclerView recyclerView =
                view.findViewById(R.id.rvFonts);

        recyclerView.setLayoutManager(
                new LinearLayoutManager(getUiContextSafe())
        );

        recyclerView.setAdapter(fontAdapter);

        fontPopup = new PopupWindow(
                view,
                550,
                700,
                true
        );

        fontPopup.setElevation(10f);

        fontPopup.setOutsideTouchable(true);

        fontPopup.showAsDropDown(anchor);
    }

    private void initializeFontAdapter() {
        if (fontManager == null) {
            fontManager = new FontManager(getUiContextSafe());
        }

        fonts = new ArrayList<>();
        String[] supportedFonts = new String[]{
                "Poppins",
                "Inter",
                "Roboto",
                "Montserrat",
                "Lato",
                "Nunito",
                "Merriweather",
                "Playfair Display",
                "JetBrains Mono",
                "Roboto Mono",
                "Pacifico",
                "Inconsolata",
                "Source Code Pro",
                "Asul",
                "Bitcount Prop Double",
                "Sekuya"
        };

        for (String name : supportedFonts) {
            boolean local = fontManager.isFontAvailableLocally(name, 400);
            Typeface tf = local
                    ? fontManager.getFont(name, 400, false).getTypeface()
                    : Typeface.DEFAULT;
            fonts.add(new FontItem(name, tf, local));
        }

        fontAdapter = new FontAdapter(fonts, null);

        fontAdapter.setOnFontClickListener(item -> {
            if (item.isDownloaded()) {
                applySelectedFont(item.getFontName());
                if (fontPopup != null && fontPopup.isShowing()) {
                    fontPopup.dismiss();
                }
                return;
            }

            if (item.isDownloading()) {
                return;
            }

            item.setDownloading(true);
            fontAdapter.notifyFontUpdated(item.getFontName());
            addTextFontSelected = item.getFontName();
            fontName.setText(item.getFontName());

            AddTextObject activeObj = addTextView.getActiveOrSingleTextObject();
            int targetWeight = activeObj != null
                    ? (activeObj.isBold() ? 700 : activeObj.getFontWeight())
                    : (isBold ? 700 : selectedWeight);

            fontManager.ensureFontDownloaded(item.getFontName(), targetWeight, new FontManager.FontDownloadListener() {
                @Override
                public void onFontLoaded(String family, int weight, Typeface typeface) {
                    if (!host.isUiAlive()) return;
                    item.setDownloading(false);
                    item.setDownloaded(true);
                    item.setTypeface(typeface != null ? typeface : Typeface.DEFAULT);
                    fontAdapter.notifyFontUpdated(family);
                    applySelectedFont(family);
                    if (fontPopup != null && fontPopup.isShowing()) {
                        fontPopup.dismiss();
                    }
                }

                @Override
                public void onFontFailed(String family, int weight, String error) {
                    if (!host.isUiAlive()) return;
                    item.setDownloading(false);
                    fontAdapter.notifyFontUpdated(family);
                    Toast.makeText(getUiContextSafe(),
                            "Could not download " + family + ". Check internet connection.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void applySelectedFont(String fontFamilyName) {
        addTextFontSelected = fontFamilyName;
        AddTextObject object = addTextView.getActiveOrSingleTextObject();
        if (object != null) {
            addTextView.changeFont(object, addTextFontSelected);
            addTextView.updateTextObject(object);
        }
        fontName.setText(fontFamilyName);
    }

    private void showStylesPopup(View anchor) {

        View view = LayoutInflater.from(getUiContextSafe())
                    .inflate(R.layout.popup_styles, null);

        PopupWindow popup = new PopupWindow(
                view,
                550,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );

        popup.setOutsideTouchable(true);
        popup.setElevation(12f);



        MaterialCardView cardLight = view.findViewById(R.id.cardLight);

        MaterialCardView cardRegular = view.findViewById(R.id.cardRegular);

        MaterialCardView cardMedium = view.findViewById(R.id.cardMedium);

        MaterialCardView cardSemiBold = view.findViewById(R.id.cardSemiBold);

        MaterialCardView cardBold = view.findViewById(R.id.cardBold);


        cardLight.setTag(300);
        cardRegular.setTag(400);
        cardMedium.setTag(500);
        cardSemiBold.setTag(600);
        cardBold.setTag(700);


        AddTextObject selectedObject = addTextView.getSelectedTextObject();

        if (selectedObject != null) {

            selectedWeight = selectedObject.getFontWeight();

            isBold = selectedObject.isBold();

            isItalic = selectedObject.isItalic();

            isUnderline = selectedObject.isUnderline();

            isStrike = selectedObject.isStrikeThrough();

        }


        // Select the correct weight card
        updateWeightCardSelection(
                cardLight,
                cardRegular,
                cardMedium,
                cardSemiBold,
                cardBold
        );

        View.OnClickListener weightListener = v -> {

            int newWeight = (int) v.getTag();

            selectedWeight = newWeight;


            AddTextObject object = addTextView.getSelectedTextObject();

            if (object != null) {

                object.setFontWeight(newWeight);

                addTextView.updateTextObject(object);

            }

            // Update popup UI
            updateWeightCardSelection(
                    cardLight,
                    cardRegular,
                    cardMedium,
                    cardSemiBold,
                    cardBold
            );
        };


        cardLight.setOnClickListener(weightListener);
        cardRegular.setOnClickListener(weightListener);
        cardMedium.setOnClickListener(weightListener);
        cardSemiBold.setOnClickListener(weightListener);
        cardBold.setOnClickListener(weightListener);


        // ============================================================
        // FORMATTING CARDS
        // ============================================================

        MaterialCardView cardFmtBold = view.findViewById(R.id.cardFmtBold);

        MaterialCardView cardFmtItalic = view.findViewById(R.id.cardFmtItalic);

        MaterialCardView cardFmtUnderline = view.findViewById(R.id.cardFmtUnderline);

        MaterialCardView cardFmtStrike = view.findViewById(R.id.cardFmtStrike);


        TextView tvFmtBold = view.findViewById(R.id.tvFmtBold);

        TextView tvFmtItalic = view.findViewById(R.id.tvFmtItalic);

        TextView tvFmtUnderline = view.findViewById(R.id.tvFmtUnderline);

        TextView tvFmtStrike = view.findViewById(R.id.tvFmtStrike);


        // Initial selection
        setSelected(
                cardFmtBold,
                tvFmtBold,
                isBold
        );

        setSelected(
                cardFmtItalic,
                tvFmtItalic,
                isItalic
        );

        setSelected(
                cardFmtUnderline,
                tvFmtUnderline,
                isUnderline
        );

        setSelected(
                cardFmtStrike,
                tvFmtStrike,
                isStrike
        );


        cardFmtBold.setOnClickListener(v -> {

            isBold = !isBold;


            // Update default
            // isBold is now the default for new objects.


            // Update selected object
            AddTextObject object = addTextView.getSelectedTextObject();

            if (object != null) {

                object.setBold(isBold);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtBold,
                    tvFmtBold,
                    isBold
            );

            updateStylePreview();
        });

        cardFmtItalic.setOnClickListener(v -> {

            isItalic = !isItalic;


            AddTextObject object = addTextView.getSelectedTextObject();

            if (object != null) {

                object.setItalic(isItalic);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtItalic,
                    tvFmtItalic,
                    isItalic
            );

            updateStylePreview();

        });

        cardFmtUnderline.setOnClickListener(v -> {

            isUnderline = !isUnderline;


            AddTextObject object =
                    addTextView.getSelectedTextObject();

            if (object != null) {

                object.setUnderline(isUnderline);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtUnderline,
                    tvFmtUnderline,
                    isUnderline
            );

            updateStylePreview();
        });

        cardFmtStrike.setOnClickListener(v -> {

            isStrike = !isStrike;


            AddTextObject object =
                    addTextView.getSelectedTextObject();

            if (object != null) {

                object.setStrikeThrough(isStrike);

                addTextView.updateTextObject(object);
            }


            setSelected(
                    cardFmtStrike,
                    tvFmtStrike,
                    isStrike
            );

            updateStylePreview();
        });


        // Initial preview
        updateStylePreview();


        popup.showAsDropDown(anchor);
    }

    private void setSelected(MaterialCardView card, TextView tv, boolean selected) {

        if (selected) {

            card.setCardBackgroundColor(
                    ContextCompat.getColor(
                            getUiContextSafe(),
                            R.color.color_primary
                    )
            );

            card.setStrokeColor(
                    ContextCompat.getColor(
                            getUiContextSafe(),
                            R.color.color_primary
                    )
            );

            tv.setTextColor(ContextCompat.getColor(getUiContextSafe(), R.color.color_on_primary));

        } else {

            card.setCardBackgroundColor(
                    ContextCompat.getColor(
                            getUiContextSafe(),
                            R.color.color_surface
                    )
            );

            card.setStrokeColor(
                    ContextCompat.getColor(
                            getUiContextSafe(),
                            R.color.color_border
                    )
            );

            tv.setTextColor(ContextCompat.getColor(getUiContextSafe(), R.color.color_text_primary));
        }
    }

    private void updateWeightCardSelection(
            MaterialCardView cardLight,
            MaterialCardView cardRegular,
            MaterialCardView cardMedium,
            MaterialCardView cardSemiBold,
            MaterialCardView cardBold
    ) {

        // Remove selection from all cards

        setSelected(
                cardLight,
                (TextView) cardLight.getChildAt(0),
                false
        );

        setSelected(
                cardRegular,
                (TextView) cardRegular.getChildAt(0),
                false
        );

        setSelected(
                cardMedium,
                (TextView) cardMedium.getChildAt(0),
                false
        );

        setSelected(
                cardSemiBold,
                (TextView) cardSemiBold.getChildAt(0),
                false
        );

        setSelected(
                cardBold,
                (TextView) cardBold.getChildAt(0),
                false
        );


        MaterialCardView selectedCard;


        switch (selectedWeight) {

            case 300:
                selectedCard = cardLight;
                break;

            case 500:
                selectedCard = cardMedium;
                break;

            case 600:
                selectedCard = cardSemiBold;
                break;

            case 700:
                selectedCard = cardBold;
                break;

            case 400:
            default:
                selectedWeight = 400;
                selectedCard = cardRegular;
                break;
        }


        TextView selectedText =
                (TextView) selectedCard.getChildAt(0);


        setSelected(
                selectedCard,
                selectedText,
                true
        );
    }

    private void updateStylePreview() {

        int typefaceStyle = Typeface.NORMAL;


        if (isBold && isItalic) {

            typefaceStyle = Typeface.BOLD_ITALIC;

            stylePreview.setText("BI");
        }


        else if (isBold) {

            typefaceStyle = Typeface.BOLD;

            stylePreview.setText("B");
        }


        else if (isItalic) {

            typefaceStyle = Typeface.ITALIC;

            stylePreview.setText("I");
        }

        else {

            stylePreview.setText("D");

        }


        stylePreview.setTypeface(
                stylePreview.getTypeface(),
                typefaceStyle
        );




        int flags = stylePreview.getPaintFlags();

        flags &= ~Paint.UNDERLINE_TEXT_FLAG;
        flags &= ~Paint.STRIKE_THRU_TEXT_FLAG;


        if (isUnderline) {

            flags |= Paint.UNDERLINE_TEXT_FLAG;

        }

        if (isStrike) {

            flags |= Paint.STRIKE_THRU_TEXT_FLAG;

        }


        stylePreview.setPaintFlags(flags);


        // Same style for title

        styleTitle.setTypeface(
                styleTitle.getTypeface(),
                typefaceStyle
        );

        styleTitle.setPaintFlags(flags);

        if (isBold) {

            styleTitle.setText("Bold");

        }

        else if (isItalic) {

            styleTitle.setText("Italic");

        }

        else if (isUnderline) {

            styleTitle.setText("Underline");

        }

        else if (isStrike) {

            styleTitle.setText("Strikethrough");

        }

        else {

            styleTitle.setText("Default");
        }


    }

    private  void  updateAddTextObjHelpers(AddTextObject object){

        if(object == null) return;

        addTextOpacitySlider.setValue(object.getOpacity());
        addTextSizeSlider.setValue( (int)  object.getTextSize());
        colorSelector.setCardBackgroundColor(object.getTextColor());

        String fontFamily = object.getFontFamily() != null ?
                object.getFontFamily() :
                addTextFontSelected;

        fontAdapter.setFontItem(fontFamily);
        fontName.setText(fontFamily);

        selectedWeight = Objects.requireNonNullElse(
                object.getFontWeight(),
                400
        );

        addTextFontSelected = fontFamily;

        isBold = object.isBold();
        isItalic = object.isItalic();
        isUnderline = object.isUnderline();
        isStrike = object.isStrikeThrough();



        updateStylePreview();




    }

    private Typeface loadFont(String path) {
        try {
            return Typeface.createFromAsset(
                    getUiContextSafe().getAssets(),
                    "fonts/" + path
            );
        } catch (Exception e) {
            return Typeface.DEFAULT;
        }
    }
}
