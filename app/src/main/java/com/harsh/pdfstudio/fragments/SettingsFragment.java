package com.harsh.pdfstudio.fragments;

import android.content.res.ColorStateList;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;

import com.harsh.pdfstudio.BuildConfig;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

// NOTE: adjust these two imports to match your app's real namespace/applicationId.
// ViewBinding generates FragmentSettingsBinding from fragment_settings.xml and
// ItemSettingRowBinding from item_setting_row.xml under "<namespace>.databinding".
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.databinding.FragmentSettingsBinding;
import com.harsh.pdfstudio.databinding.ItemSettingRowBinding;
import com.harsh.pdfstudio.managers.SettingsManager;
import com.harsh.pdfstudio.utils.WindowInsetsHelper;


public class SettingsFragment extends Fragment {

    private static final String NOTIFICATION_PERMISSION_PREFS = "notification_permission_state";
    private static final String KEY_PERMISSION_REQUESTED = "post_notifications_requested";
    private static final String KEY_PERMISSION_REQUEST_COUNT = "post_notifications_request_count";

    private FragmentSettingsBinding binding;
    private SettingsManager settingsManager;
    private boolean pendingCompletionNotificationPreference;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (getContext() == null) return;
                if (granted) {
                    if (pendingCompletionNotificationPreference) {
                        settingsManager.setPdfCompletionNotificationEnabled(true);
                    } else {
                        settingsManager.setErrorNotificationEnabled(true);
                    }
                    refreshNotificationSwitches();
                } else {
                    if (pendingCompletionNotificationPreference) {
                        settingsManager.setPdfCompletionNotificationEnabled(false);
                    } else {
                        settingsManager.setErrorNotificationEnabled(false);
                    }
                    refreshNotificationSwitches();
                    if (isNotificationPermissionPermanentlyDenied()) {
                        showNotificationSettingsDialog();
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {

        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();

    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);
        WindowInsetsHelper.applyEdgeToEdge(view, binding.settingsHeader, 1.3f, null);
        settingsManager = new SettingsManager(requireContext());

        setupAppearanceSection();
        setupPdfSettingsSection();
        setupStorageSection();
        setupNotificationsSection();
        setupPdfOperationsSection();
        setupAboutSection();
        setupResetSettings();

    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null; // avoid leaking the view tree
    }



    private void setupAppearanceSection() {

        refreshThemeRow();
        binding.rowTheme.rowRoot.setOnClickListener(v -> showThemeDialog());

    }

    private void refreshThemeRow() {

        setupValueRow(binding.rowTheme, R.drawable.ic_dark_mode,
                R.string.row_theme_title, R.string.row_theme_desc,
                getString(themeLabelRes(settingsManager.getTheme())));

    }

    private void showThemeDialog() {

        SettingsManager.Theme[] values = SettingsManager.Theme.values();
        String[] labels = new String[values.length];

        int checked = 0;

        for (int i = 0; i < values.length; i++) {

            labels[i] = getString(themeLabelRes(values[i]));
            if (values[i] == settingsManager.getTheme()) checked = i;

        }

        showModernOptionSheet(
                getString(R.string.dialog_theme_title),
                labels,
                null,
                checked,
                which -> {
                    SettingsManager.Theme selectedTheme = values[which];
                    settingsManager.setTheme(selectedTheme);
                    SettingsManager.applyTheme(selectedTheme);
                    refreshThemeRow();
                }
        );

    }

    @StringRes
    private int themeLabelRes(SettingsManager.Theme theme) {

        switch (theme) {
            case LIGHT: return R.string.theme_light;
            case DARK: return R.string.theme_dark;
            case SYSTEM_DEFAULT:
            default: return R.string.theme_system_default;
        }

    }

    // =====================================================================
    // PDF SETTINGS
    // =====================================================================

    private void setupPdfSettingsSection() {
        refreshPageSizeRow();
        binding.rowPageSize.rowRoot.setOnClickListener(v -> showPageSizeDialog());

        refreshPageMarginRow();
        binding.rowPageMargin.rowRoot.setOnClickListener(v -> showPageMarginDialog());

        setupSwitchRow(binding.rowRememberLastSettings, R.drawable.ic_history,
                R.string.row_remember_last_title, R.string.row_remember_last_desc,
                settingsManager.isRememberLastSettingsEnabled(),
                (btn, isChecked) -> settingsManager.setRememberLastSettingsEnabled(isChecked));
    }

    private void refreshPageSizeRow() {
        setupValueRow(binding.rowPageSize, R.drawable.ic_picture_as_pdf,
                R.string.row_page_size_title, R.string.row_page_size_desc,
                getString(pageSizeLabelRes(settingsManager.getDefaultPageSize())));
    }

    private void showPageSizeDialog() {
        SettingsManager.PageSize[] values = SettingsManager.PageSize.values();
        String[] labels = new String[values.length];
        String[] descs = new String[values.length];
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = getString(pageSizeLabelRes(values[i]));
            descs[i] = getString(pageSizeDescRes(values[i]));
            if (values[i] == settingsManager.getDefaultPageSize()) checked = i;
        }
        showModernOptionSheet(
                getString(R.string.dialog_page_size_title),
                labels,
                descs,
                checked,
                which -> {
                    settingsManager.setDefaultPageSize(values[which]);
                    refreshPageSizeRow();
                }
        );
    }

    @StringRes
    private int pageSizeLabelRes(SettingsManager.PageSize size) {
        switch (size) {
            case A4: return R.string.page_size_a4;
            case A3: return R.string.page_size_a3;
            case LETTER: return R.string.page_size_letter;
            case LEGAL: return R.string.page_size_legal;
            case ORIGINAL:
            default: return R.string.page_size_original;
        }
    }

    @StringRes
    private int pageSizeDescRes(SettingsManager.PageSize size) {
        switch (size) {
            case A4: return R.string.page_size_a4_desc;
            case A3: return R.string.page_size_a3_desc;
            case LETTER: return R.string.page_size_letter_desc;
            case LEGAL: return R.string.page_size_legal_desc;
            case ORIGINAL:
            default: return R.string.page_size_original_desc;
        }
    }

    private void refreshPageMarginRow() {
        setupValueRow(binding.rowPageMargin, R.drawable.ic_border_style,
                R.string.row_page_margin_title, R.string.row_page_margin_desc,
                getString(marginLabelRes(settingsManager.getDefaultMargin())));
    }

    private void showPageMarginDialog() {
        SettingsManager.PageMargin[] values = SettingsManager.PageMargin.values();
        String[] labels = new String[values.length];
        String[] descs = new String[values.length];
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = getString(marginLabelRes(values[i]));
            descs[i] = getString(marginDescRes(values[i]));
            if (values[i] == settingsManager.getDefaultMargin()) checked = i;
        }
        showModernOptionSheet(
                getString(R.string.dialog_page_margin_title),
                labels,
                descs,
                checked,
                which -> {
                    settingsManager.setDefaultMargin(values[which]);
                    refreshPageMarginRow();
                }
        );
    }

    @StringRes
    private int marginLabelRes(SettingsManager.PageMargin margin) {
        switch (margin) {
            case SMALL: return R.string.margin_small;
            case MEDIUM: return R.string.margin_medium;
            case LARGE: return R.string.margin_large;
            case NONE:
            default: return R.string.margin_none;
        }
    }

    @StringRes
    private int marginDescRes(SettingsManager.PageMargin margin) {
        switch (margin) {
            case SMALL: return R.string.page_margin_small_desc;
            case MEDIUM: return R.string.page_margin_medium_desc;
            case LARGE: return R.string.page_margin_large_desc;
            case NONE:
            default: return R.string.page_margin_none_desc;
        }
    }

    // =====================================================================
    // STORAGE
    // =====================================================================

    private void setupStorageSection() {
        setupNavRow(binding.rowAppStorage, R.drawable.ic_storage,
                R.string.row_app_storage_title, R.string.row_app_storage_desc);
        binding.rowAppStorage.rowRoot.setOnClickListener(v -> openAppStorageScreen());

        setupNavRow(binding.rowDownloadedResources, R.drawable.ocr_ic_export,
                R.string.row_downloaded_resources_title, R.string.row_downloaded_resources_desc);
        binding.rowDownloadedResources.rowRoot.setOnClickListener(
                v -> startActivity(com.harsh.pdfstudio.ui.DownloadedResourcesActivity.newIntent(requireContext())));

        setupSwitchRow(binding.rowAutoCleanup, R.drawable.ic_delete_sweep,
                R.string.row_auto_cleanup_title, R.string.row_auto_cleanup_desc,
                settingsManager.isAutomaticCleanupEnabled(),
                (btn, isChecked) -> {
                    settingsManager.setAutomaticCleanupEnabled(isChecked);
                    setCleanupAfterRowEnabled(isChecked);
                });

        refreshCleanupAfterRow();
        setCleanupAfterRowEnabled(settingsManager.isAutomaticCleanupEnabled());
        binding.rowCleanupAfter.rowRoot.setOnClickListener(v -> showCleanupDurationDialog());
    }

    /** Opens the app's existing storage-management screen. */
    private void openAppStorageScreen() {
        startActivity(com.harsh.pdfstudio.ui.AppStorageActivity.newIntent(requireContext()));
    }

    private void refreshCleanupAfterRow() {
        setupValueRow(binding.rowCleanupAfter, R.drawable.ic_schedule,
                R.string.row_cleanup_after_title, R.string.row_cleanup_after_desc,
                getString(cleanupLabelRes(settingsManager.getCleanupDuration())));
    }

    private void showCleanupDurationDialog() {
        SettingsManager.CleanupDuration[] values = SettingsManager.CleanupDuration.values();
        String[] labels = new String[values.length];
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = getString(cleanupLabelRes(values[i]));
            if (values[i] == settingsManager.getCleanupDuration()) checked = i;
        }
        showModernOptionSheet(
                getString(R.string.dialog_cleanup_after_title),
                labels,
                null,
                checked,
                which -> {
                    settingsManager.setCleanupDuration(values[which]);
                    refreshCleanupAfterRow();
                }
        );
    }

    private void showModernOptionSheet(
            String title,
            String[] labels,
            @Nullable String[] descriptions,
            int checkedIndex,
            java.util.function.IntConsumer onSelected
    ) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View sheetView = LayoutInflater.from(requireContext())
                .inflate(R.layout.bottom_sheet_settings_option, null, false);
        android.widget.TextView titleTv = sheetView.findViewById(R.id.tvSheetTitle);
        android.widget.LinearLayout container = sheetView.findViewById(R.id.optionsContainer);
        titleTv.setText(title);

        int selectedStroke = ContextCompat.getColor(requireContext(), R.color.blue_color);
        int defaultStroke = ContextCompat.getColor(requireContext(), R.color.color_border);
        int selectedBg = ContextCompat.getColor(requireContext(), R.color.color_surface);
        int defaultBg = ContextCompat.getColor(requireContext(), R.color.color_surface_variant);
        float density = getResources().getDisplayMetrics().density;

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            View row = inflater.inflate(R.layout.item_settings_sheet_option, container, false);
            MaterialCardView card = row.findViewById(R.id.optionCard);
            android.widget.TextView rowTitle = row.findViewById(R.id.tvOptionTitle);
            android.widget.TextView rowDesc = row.findViewById(R.id.tvOptionDesc);
            android.widget.ImageView checkIcon = row.findViewById(R.id.ivOptionCheck);

            rowTitle.setText(labels[i]);
            if (descriptions != null && i < descriptions.length && descriptions[i] != null && !descriptions[i].isEmpty()) {
                rowDesc.setText(descriptions[i]);
                rowDesc.setVisibility(View.VISIBLE);
            }

            boolean isSelected = (i == checkedIndex);
            card.setStrokeColor(isSelected ? selectedStroke : defaultStroke);
            card.setStrokeWidth(Math.round((isSelected ? 1.8f : 1f) * density));
            card.setCardBackgroundColor(isSelected ? selectedBg : defaultBg);
            checkIcon.setVisibility(isSelected ? View.VISIBLE : View.GONE);

            card.setOnClickListener(v -> {
                onSelected.accept(index);
                sheet.dismiss();
            });
            container.addView(row);
        }

        sheet.setContentView(sheetView);
        sheet.show();
    }

    @StringRes
    private int cleanupLabelRes(SettingsManager.CleanupDuration duration) {
        switch (duration) {
            case MIN_30: return R.string.cleanup_30_minutes;
            case HOUR_1: return R.string.cleanup_1_hour;
            case HOUR_6: return R.string.cleanup_6_hours;
            case HOUR_24: return R.string.cleanup_24_hours;
            case HOUR_2:
            default: return R.string.cleanup_2_hours;
        }
    }

    /** Dims and disables the "Cleanup After" row when Automatic Cleanup is off. */
    private void setCleanupAfterRowEnabled(boolean enabled) {
        binding.rowCleanupAfter.rowRoot.setEnabled(enabled);
        binding.rowCleanupAfter.rowRoot.setAlpha(enabled ? 1f : 0.4f);
    }

    // =====================================================================
    // NOTIFICATIONS
    // =====================================================================

    private void setupNotificationsSection() {
        setupSwitchRow(binding.rowPdfCompletionNotif, R.drawable.ic_notifications,
                R.string.row_pdf_completion_notif_title, R.string.row_pdf_completion_notif_desc,
                settingsManager.isPdfCompletionNotificationEnabled(),
                (btn, isChecked) -> {
                    if (isChecked) enableNotificationPreference(true);
                    else settingsManager.setPdfCompletionNotificationEnabled(false);
                });

        setupSwitchRow(binding.rowErrorNotif, R.drawable.ic_error_outline,
                R.string.row_error_notif_title, R.string.row_error_notif_desc,
                settingsManager.isErrorNotificationEnabled(),
                (btn, isChecked) -> {
                    if (isChecked) enableNotificationPreference(false);
                    else settingsManager.setErrorNotificationEnabled(false);
                });

        setupSwitchRow(binding.rowNotificationSound, R.drawable.ic_volume_up,
                R.string.row_notification_sound_title, R.string.row_notification_sound_desc,
                settingsManager.isNotificationSoundEnabled(),
                (btn, isChecked) -> settingsManager.setNotificationSoundEnabled(isChecked));
    }

    private void enableNotificationPreference(boolean completion) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            if (completion) settingsManager.setPdfCompletionNotificationEnabled(true);
            else settingsManager.setErrorNotificationEnabled(true);
            return;
        }

        android.content.SharedPreferences prefs = requireContext().getSharedPreferences(
                NOTIFICATION_PERMISSION_PREFS, android.content.Context.MODE_PRIVATE);
        boolean requestedBefore = prefs.getBoolean(KEY_PERMISSION_REQUESTED, false);
        if (requestedBefore && isNotificationPermissionPermanentlyDenied()) {
            showNotificationSettingsDialog();
            refreshNotificationSwitches();
            return;
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Allow PDF notifications?")
                .setMessage("PDF Forge uses notifications to show progress and tell you when a background PDF job finishes. You can keep using PDF tools if you decline.")
                .setNegativeButton("Not now", (dialog, which) -> refreshNotificationSwitches())
                .setPositiveButton("Continue", (dialog, which) -> {
                    prefs.edit()
                            .putBoolean(KEY_PERMISSION_REQUESTED, true)
                            .putInt(KEY_PERMISSION_REQUEST_COUNT,
                                    prefs.getInt(KEY_PERMISSION_REQUEST_COUNT, 0) + 1)
                            .apply();
                    pendingCompletionNotificationPreference = completion;
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                })
                .show();
    }

    private boolean isNotificationPermissionPermanentlyDenied() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false;
        android.content.SharedPreferences prefs = requireContext().getSharedPreferences(
                NOTIFICATION_PERMISSION_PREFS, android.content.Context.MODE_PRIVATE);
        return prefs.getInt(KEY_PERMISSION_REQUEST_COUNT, 0) >= 2
                && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS);
    }

    private void showNotificationSettingsDialog() {
        if (!isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Notifications are turned off")
                .setMessage("To receive PDF progress and completion notifications, allow them in Android app settings. PDF processing still works without notifications.")
                .setNegativeButton("Not now", (dialog, which) -> refreshNotificationSwitches())
                .setPositiveButton("Open settings", (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName());
                    startActivity(intent);
                })
                .show();
    }

    private void refreshNotificationSwitches() {
        if (binding == null) return;
        binding.rowPdfCompletionNotif.rowSwitch.setOnCheckedChangeListener(null);
        binding.rowPdfCompletionNotif.rowSwitch.setChecked(settingsManager.isPdfCompletionNotificationEnabled());
        binding.rowPdfCompletionNotif.rowSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) enableNotificationPreference(true);
            else settingsManager.setPdfCompletionNotificationEnabled(false);
        });
        binding.rowErrorNotif.rowSwitch.setOnCheckedChangeListener(null);
        binding.rowErrorNotif.rowSwitch.setChecked(settingsManager.isErrorNotificationEnabled());
        binding.rowErrorNotif.rowSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) enableNotificationPreference(false);
            else settingsManager.setErrorNotificationEnabled(false);
        });
    }

    // =====================================================================
    // PDF OPERATIONS
    // =====================================================================

    private void setupPdfOperationsSection() {
        setupSwitchRow(binding.rowOpenAfterCreation, R.drawable.ic_picture_as_pdf,
                R.string.row_open_after_creation_title, R.string.row_open_after_creation_desc,
                settingsManager.isOpenPdfAfterCreationEnabled(),
                (btn, isChecked) -> settingsManager.setOpenPdfAfterCreationEnabled(isChecked));

        setupSwitchRow(binding.rowSaveGeneratedPdfs, R.drawable.ic_save,
                R.string.row_save_generated_title, R.string.row_save_generated_desc,
                settingsManager.isSaveGeneratedPdfsEnabled(),
                (btn, isChecked) -> settingsManager.setSaveGeneratedPdfsEnabled(isChecked));

        setupSwitchRow(binding.rowAskBeforeOverwrite, R.drawable.ic_warning,
                R.string.row_ask_overwrite_title, R.string.row_ask_overwrite_desc,
                settingsManager.isAskBeforeOverwriteEnabled(),
                (btn, isChecked) -> settingsManager.setAskBeforeOverwriteEnabled(isChecked));
    }

    // =====================================================================
    // ABOUT
    // =====================================================================

    private void setupAboutSection() {
        setupNavRow(binding.rowAboutApp, R.drawable.ic_info,
                R.string.row_about_app_title, R.string.row_about_app_desc);
        binding.rowAboutApp.rowRoot.setOnClickListener(v ->
                openExternalUrl("https://pdfstudioapp.github.io/pdfstudio.github.io/about_pdf_studio.html"));

        setupNavRow(binding.rowHelpSupport, R.drawable.ic_help_outline,
                R.string.row_help_support_title, R.string.row_help_support_desc);
        binding.rowHelpSupport.rowRoot.setOnClickListener(v ->
                openExternalUrl("https://pdfstudioapp.github.io/pdfstudio.github.io/help.html"));

        setupNavRow(binding.rowTerms, R.drawable.ic_description,
                R.string.row_terms_title, R.string.row_terms_desc);
        binding.rowTerms.rowRoot.setOnClickListener(v ->
                openExternalUrl("https://pdfstudioapp.github.io/pdfstudio.github.io/terms_services.html"));

        setupNavRow(binding.rowPrivacyPolicy, R.drawable.ic_privacy_tip,
                R.string.row_privacy_title, R.string.row_privacy_desc);
        binding.rowPrivacyPolicy.rowRoot.setOnClickListener(v ->
                startActivity(new android.content.Intent(requireContext(), com.harsh.pdfstudio.ui.PrivacyPolicy.class)));

        // Static, non-interactive: show BuildConfig.VERSION_NAME, never a hardcoded string.

        setupValueRow(binding.rowAppVersion, R.drawable.ic_info_outline,
                R.string.row_app_version_title, R.string.row_app_version_desc,
                BuildConfig.VERSION_NAME);

        binding.rowAppVersion.rowRoot.setClickable(false);
        binding.rowAppVersion.rowRoot.setFocusable(false);
        binding.rowAppVersion.rowRoot.setBackground(null);
    }

    private void openExternalUrl(String url) {
        try {
            startActivity(new android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(url)
            ));
        } catch (android.content.ActivityNotFoundException e) {
            if (getContext() != null) {
                Toast.makeText(requireContext(), "No browser app found to open link", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // =====================================================================
    // RESET SETTINGS
    // =====================================================================

    private void setupResetSettings() {

        binding.resetSettingsRow.setOnClickListener(v -> showResetConfirmationDialog());

    }

    private void showResetConfirmationDialog() {

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.reset_dialog_title)
                .setMessage(R.string.reset_dialog_message)
                .setNegativeButton(R.string.reset_dialog_cancel, null)
                .setPositiveButton(R.string.reset_dialog_confirm, (dialog, which) -> {
                    settingsManager.resetToDefaults();
                    SettingsManager.applyTheme(settingsManager.getTheme());
                    reloadAllRows();
                    Toast.makeText(requireContext(),
                            R.string.reset_settings_confirmation_toast, Toast.LENGTH_SHORT).show();
                })
                .show();

    }

    /** Re-reads every value from SettingsManager and refreshes the whole screen after a reset. */
    private void reloadAllRows() {

        refreshThemeRow();
        refreshPageSizeRow();
        refreshPageMarginRow();
        binding.rowRememberLastSettings.rowSwitch.setChecked(settingsManager.isRememberLastSettingsEnabled());

        binding.rowAutoCleanup.rowSwitch.setChecked(settingsManager.isAutomaticCleanupEnabled());
        refreshCleanupAfterRow();
        setCleanupAfterRowEnabled(settingsManager.isAutomaticCleanupEnabled());

        binding.rowPdfCompletionNotif.rowSwitch.setChecked(settingsManager.isPdfCompletionNotificationEnabled());
        binding.rowErrorNotif.rowSwitch.setChecked(settingsManager.isErrorNotificationEnabled());
        binding.rowNotificationSound.rowSwitch.setChecked(settingsManager.isNotificationSoundEnabled());

        binding.rowOpenAfterCreation.rowSwitch.setChecked(settingsManager.isOpenPdfAfterCreationEnabled());
        binding.rowSaveGeneratedPdfs.rowSwitch.setChecked(settingsManager.isSaveGeneratedPdfsEnabled());
        binding.rowAskBeforeOverwrite.rowSwitch.setChecked(settingsManager.isAskBeforeOverwriteEnabled());
    }

    // =====================================================================
    // ROW HELPERS -- these keep every card's setup code above to one line
    // per row instead of repeating this boilerplate seven sections in a row.
    // =====================================================================

    private void setupValueRow(ItemSettingRowBinding row, @DrawableRes int icon,
                                @StringRes int title, @StringRes int desc, String value) {
        row.rowIcon.setImageResource(icon);
        row.rowTitle.setText(title);
        row.rowDescription.setText(desc);
        row.rowValue.setText(value);
        row.rowValue.setVisibility(View.VISIBLE);
        row.rowSwitch.setVisibility(View.GONE);
        row.rowChevron.setVisibility(View.GONE);
        row.rowColorDot.setVisibility(View.GONE);
    }

    private void setupSwitchRow(ItemSettingRowBinding row, @DrawableRes int icon,
                                 @StringRes int title, @StringRes int desc, boolean checked,
                                 android.widget.CompoundButton.OnCheckedChangeListener listener) {
        row.rowIcon.setImageResource(icon);
        row.rowTitle.setText(title);
        row.rowDescription.setText(desc);
        row.rowValue.setVisibility(View.GONE);
        row.rowChevron.setVisibility(View.GONE);
        row.rowColorDot.setVisibility(View.GONE);
        row.rowSwitch.setVisibility(View.VISIBLE);
        row.rowSwitch.setOnCheckedChangeListener(null); // avoid firing while we set state
        row.rowSwitch.setChecked(checked);
        row.rowSwitch.setOnCheckedChangeListener(listener);
        // Tapping anywhere on the row toggles it too, not just the switch itself.
        row.rowRoot.setOnClickListener(v -> row.rowSwitch.toggle());
    }

    private void setupNavRow(ItemSettingRowBinding row, @DrawableRes int icon,
                              @StringRes int title, @StringRes int desc) {
        row.rowIcon.setImageResource(icon);
        row.rowTitle.setText(title);
        row.rowDescription.setText(desc);
        row.rowValue.setVisibility(View.GONE);
        row.rowSwitch.setVisibility(View.GONE);
        row.rowColorDot.setVisibility(View.GONE);
        row.rowChevron.setVisibility(View.VISIBLE);
    }

    private void setupColorRow(ItemSettingRowBinding row, @DrawableRes int icon,
                                @StringRes int title, @StringRes int desc, @ColorInt int colorInt) {
        row.rowIcon.setImageResource(icon);
        row.rowTitle.setText(title);
        row.rowDescription.setText(desc);
        row.rowValue.setVisibility(View.GONE);
        row.rowSwitch.setVisibility(View.GONE);
        row.rowChevron.setVisibility(View.GONE);
        row.rowColorDot.setVisibility(View.VISIBLE);
        row.rowColorDot.setBackgroundTintList(ColorStateList.valueOf(colorInt));

    }
}
