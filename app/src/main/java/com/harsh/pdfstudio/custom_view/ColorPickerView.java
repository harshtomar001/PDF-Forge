package com.harsh.pdfstudio.custom_view;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import com.harsh.pdfstudio.adapter.RecentColorsAdapter;
import com.harsh.pdfstudio.databinding.ColorPickerViewBinding;
import java.util.ArrayList;
import java.util.List;


/*
 * Production fixes applied to the original version:
 *
 * 1. SEVERE BUG: attachRgbWatcher() was called from inside updateFromColor(), which
 *    runs on *every single color change* (every drag frame, every button tap). Each
 *    call added three brand-new TextWatchers to the R/G/B fields without ever removing
 *    the old ones. After a short interaction the fields would accumulate dozens of
 *    stacked watchers, each firing on every keystroke - causing runaway
 *    afterTextChanged() calls, visible jank, and increasingly wrong behavior the longer
 *    the picker was used. Watchers are now attached exactly once, in connectViews().
 *
 * 2. BUG: only color changes that came from dragging the hue/saturation views notified
 *    the external OnColorChangedListener. Typing a hex value, using the R/G/B steppers,
 *    or (previously) tapping a "recent color" never told the host app the color had
 *    changed, even though the picker's own UI updated - a host reacting to color
 *    changes (e.g. applying it to a document) would silently miss those updates.
 *    Listener notification is now centralized inside updateFromColor(), so every
 *    code path notifies exactly once, consistently.
 *
 * 3. MISSING FEATURE: the hex field had a copy button but no way to actually type a
 *    hex code and apply it. Added commit-on-focus-lost / commit-on-IME-done handling
 *    with validation (invalid input reverts to the last valid hex instead of crashing
 *    or applying garbage).
 *
 * 4. BUG: parseValue() called Integer.parseInt() with no exception handling - any
 *    non-numeric input in the R/G/B fields (e.g. from a stray character) would crash
 *    the app. Now caught safely.
 *
 * 5. The "recent colors" row was a hardcoded, non-functional mock: tapping a swatch did
 *    nothing, and nothing was ever actually added to it. Implemented a real recent-color
 *    list (de-duplicated, capped, most-recent-first) that applies the color on tap.
 *    Note: this assumes RecentColorsAdapter reads its color list live from the same
 *    List reference passed into its constructor (the common RecyclerView.Adapter
 *    pattern) - if it copies the list internally instead, swap notifyDataSetChanged()
 *    for whatever update method the adapter exposes.
 *
 * 6. Removed duplicate view lookups (findViewById() for views ViewBinding already
 *    exposes with the correct custom-view type) and an unused `context` field in favor
 *    of getContext() - fewer places for the two references to drift apart.
 *
 * 7. Programmatic updates (updateFromColor) now skip re-setting the text of whichever
 *    EditText currently has focus, so typing in one field doesn't get its cursor
 *    reset mid-keystroke by the picker syncing itself.
 */

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import com.harsh.pdfstudio.adapter.RecentColorsAdapter;
import com.harsh.pdfstudio.databinding.ColorPickerViewBinding;

import java.util.ArrayList;
import java.util.List;

public class ColorPickerView extends FrameLayout {

    private static final int MAX_RECENT_COLORS = 14;

    private ColorPickerViewBinding binding;

    private int selectedColor;
    private final float[] hsv = new float[3];
    private boolean updating = false;

    private final List<Integer> recentColors = new ArrayList<>();
    private RecentColorsAdapter recentColorsAdapter;

    public interface OnColorChangedListener {
        void onColorChanged(int color);
        void getHex(String hex);
    }

    private OnColorChangedListener listener;

    public void setOnColorChangedListener(OnColorChangedListener listener) {
        this.listener = listener;
    }

    public ColorPickerView(Context context) {
        super(context);
        init(context);
    }

    public ColorPickerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ColorPickerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {

        binding = ColorPickerViewBinding.inflate(LayoutInflater.from(context), this, true);

        connectViews();
        initRecentColors();

        selectedColor = binding.saturationSlider.getSelectedColor();
        updateFromColor(selectedColor, true); // populate hex/RGB/HSV fields on first load
    }

    private void connectViews() {

        binding.hueSlider.setOnHueChangeListener(hue -> {
            if (updating) return;
            binding.saturationSlider.setHue(hue);
        });

        binding.saturationSlider.setOnColorChangedListener(new SaturationGLView.OnColorChangedListener() {
            @Override
            public void onColorChanged(int color) {
                if (updating) return;
                updateFromColor(color,  true);
            }

            @Override
            public void getHex(String hex) {
                // No-op: updateFromColor() derives and applies the hex itself.
            }
        });

        binding.tilHex.setEndIconOnClickListener(v -> {

            String hex = binding.etHex.getText() != null ? binding.etHex.getText().toString().trim() : "";

            ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);

            if (clipboard != null) {

                clipboard.setPrimaryClip(ClipData.newPlainText("HEX", hex));

                Toast.makeText(getContext(), "Copied", Toast.LENGTH_SHORT).show();

            }

        });

        binding.etHex.setOnEditorActionListener((v, actionId, event) -> {

            if (actionId == EditorInfo.IME_ACTION_DONE) {
                applyHexInput();
                return true;
            }
            return false;
        });

        binding.etHex.setOnFocusChangeListener((v, hasFocus) -> {

            if (!hasFocus) applyHexInput();

        });

        binding.tvClearRecent.setOnClickListener(v -> {
            recentColors.clear();
            saveRecentColors();
            if (recentColorsAdapter != null) {
                recentColorsAdapter.notifyDataSetChanged();
            }
        });

        binding.sliderOpacity.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser || updating) return;
            applyOpacityPercent(Math.round(value));
        });

        binding.btnOpacityUp.setOnClickListener(v -> {
            int pct = Math.round(Color.alpha(selectedColor) * 100f / 255f);
            applyOpacityPercent(pct + 1);
        });

        binding.btnOpacityDown.setOnClickListener(v -> {
            int pct = Math.round(Color.alpha(selectedColor) * 100f / 255f);
            applyOpacityPercent(pct - 1);
        });

        binding.etOpacityPercent.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                if (updating) return;
                String txt = s.toString().trim();
                if (txt.isEmpty()) return;
                try {
                    applyOpacityPercent(Integer.parseInt(txt));
                } catch (NumberFormatException ignored) {
                }
            }
        });

    }

    private void applyHexInput() {

        if (updating) return;

        String raw = binding.etHex.getText() != null ? binding.etHex.getText().toString().trim() : "";

        String hex = raw.startsWith("#") ? raw.substring(1) : raw;

        if (!hex.matches("[0-9a-fA-F]{6}")) {
            // Invalid input - revert to the last valid color instead of applying garbage.

            binding.etHex.setText(getSelectedHex(selectedColor));

            return;
        }

        int color = Color.parseColor("#" + hex);

        setColor(color);
        pushRecentColor(color); // a typed hex is a deliberate, discrete choice
    }

    public int getSelectedColor() {
        return selectedColor;
    }

    /** Sets the picker's color programmatically (e.g. "edit existing element" flows). */

    public void setColor(int color) {

        updating = true;

        float[] targetHsv = new float[3];
        Color.colorToHSV(color, targetHsv);

        binding.hueSlider.setHue(targetHsv[0]);
        binding.saturationSlider.setHue(targetHsv[0]);

        updating = false;

        updateFromColor(color ,  false); // single authoritative update + listener notification
    }

    private static final String RECENT_COLORS_PREFS = "pdf_studio_recent_colors";
    private static final String KEY_RECENT_COLORS = "recent_colors_csv";
    private static final String KEY_RECENT_INITIALIZED = "recent_colors_initialized";

    private void initRecentColors() {
        recentColors.clear();
        android.content.SharedPreferences prefs = getContext().getApplicationContext()
                .getSharedPreferences(RECENT_COLORS_PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_RECENT_INITIALIZED, false)) {
            recentColors.add(Color.WHITE);
            recentColors.add(Color.BLACK);
            recentColors.add(Color.RED);
            recentColors.add(Color.parseColor("#2962FF"));
            recentColors.add(Color.parseColor("#00C853"));
            recentColors.add(Color.parseColor("#FFD600"));
            saveRecentColors();
        } else {
            String csv = prefs.getString(KEY_RECENT_COLORS, "");
            if (csv != null && !csv.isEmpty()) {
                for (String token : csv.split(",")) {
                    try {
                        recentColors.add(Integer.parseInt(token.trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }

        recentColorsAdapter = new RecentColorsAdapter(recentColors, (color, position) -> setColor(color));
        binding.rvRecentColors.setAdapter(recentColorsAdapter);
    }

    private void saveRecentColors() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < recentColors.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(recentColors.get(i));
        }
        getContext().getApplicationContext()
                .getSharedPreferences(RECENT_COLORS_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_RECENT_INITIALIZED, true)
                .putString(KEY_RECENT_COLORS, sb.toString())
                .apply();
    }

    /**
     * Call this when the user commits to a color (e.g. tapping "Done" on a picker
     * dialog hosting this view), so it gets remembered for next time.
     */
    public void commitCurrentColorToRecents() {

        pushRecentColor(selectedColor);

    }

    private void pushRecentColor(int color) {

        recentColors.remove((Integer) color); // de-dupe if already present

        recentColors.add(0, color);

        while (recentColors.size() > MAX_RECENT_COLORS) {

            recentColors.remove(recentColors.size() - 1);

        }

        saveRecentColors();

        if (recentColorsAdapter != null) {
            recentColorsAdapter.notifyDataSetChanged();
        }
    }

    private void applyOpacityPercent(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        int alpha = Math.round(clamped * 255f / 100f);
        int updated = Color.argb(
                alpha,
                Color.red(selectedColor),
                Color.green(selectedColor),
                Color.blue(selectedColor)
        );
        updateFromColor(updated, false);
    }

    private void updateFromColor(int color, boolean force) {

        if (updating) return;

        updating = true;

        selectedColor = color;
        Color.colorToHSV(color, hsv);

        binding.hueSlider.setHue(hsv[0]);
        binding.saturationSlider.setHSV(hsv[0], hsv[1], hsv[2]);
        binding.selectedColorPreview.setBackgroundColor(color);

        int opacityPct = Math.round(Color.alpha(color) * 100f / 255f);
        binding.sliderOpacity.setValue(opacityPct);
        setTextIfNotFocused(binding.etOpacityPercent, String.valueOf(opacityPct), force);

        String hex = getSelectedHex(color);
        setTextIfNotFocused(binding.etHex, hex, force);

        updating = false;

        if (listener != null) {
            listener.onColorChanged(color);
            listener.getHex(hex);
        }
    }

    /** Avoids clobbering text/cursor position in whichever field the user is actively editing. */
    private void setTextIfNotFocused(EditText editText, String value, boolean force) {

        if ( !force && editText.hasFocus()) return;

        String current = editText.getText() == null
                ? ""
                : editText.getText().toString();

        if (!current.equals(value)) {
            editText.setText(value);
        }
    }

    public String getSelectedHex(int color) {
        return String.format("#%06X", (0xFFFFFF & color));
    }

    public  int  getColor(){

        return  selectedColor;
    }

    /**
     * Releases listener references held by this color picker and its child sliders.
     * Safe to invoke multiple times.
     */
    public void releaseResources() {
        this.listener = null;
        if (binding != null) {
            binding.hueSlider.releaseResources();
            binding.saturationSlider.releaseResources();
        }
    }

    private abstract static class SimpleTextWatcher implements TextWatcher {

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public abstract void afterTextChanged(Editable s);

    }
}