package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.managers.SettingsManager;
import com.harsh.pdfstudio.processing.PdfNotificationHelper;
import com.harsh.pdfstudio.storage.AppStorageManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class FinalSettingsAndOutputInstrumentedTest {

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("pdf_studio_settings", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
    }

    @Test
    public void freshInstall_hasAllRequiredDefaults() {
        SettingsManager settings = new SettingsManager(context);

        assertFalse(settings.isOpenPdfAfterCreationEnabled());
        assertFalse(settings.isSaveGeneratedPdfsEnabled());
        assertTrue(settings.isAskBeforeOverwriteEnabled());
        assertFalse(settings.isNotificationSoundEnabled());
        assertTrue(settings.isPdfCompletionNotificationEnabled());
        assertTrue(settings.isErrorNotificationEnabled());
        assertTrue(settings.isAutomaticCleanupEnabled());
        assertEquals(SettingsManager.PageSize.ORIGINAL, settings.getDefaultPageSize());
        assertEquals(SettingsManager.PageMargin.NONE, settings.getDefaultMargin());
    }

    @Test
    public void changedSettings_persistAcrossInstances() {
        SettingsManager first = new SettingsManager(context);
        first.setOpenPdfAfterCreationEnabled(true);
        first.setSaveGeneratedPdfsEnabled(true);
        first.setAskBeforeOverwriteEnabled(false);
        first.setNotificationSoundEnabled(true);
        first.setPdfCompletionNotificationEnabled(false);
        first.setErrorNotificationEnabled(false);
        first.setAutomaticCleanupEnabled(false);
        first.setDefaultPageSize(SettingsManager.PageSize.A4);
        first.setDefaultMargin(SettingsManager.PageMargin.MEDIUM);

        SettingsManager second = new SettingsManager(context);
        assertTrue(second.isOpenPdfAfterCreationEnabled());
        assertTrue(second.isSaveGeneratedPdfsEnabled());
        assertFalse(second.isAskBeforeOverwriteEnabled());
        assertTrue(second.isNotificationSoundEnabled());
        assertFalse(second.isPdfCompletionNotificationEnabled());
        assertFalse(second.isErrorNotificationEnabled());
        assertFalse(second.isAutomaticCleanupEnabled());
        assertEquals(SettingsManager.PageSize.A4, second.getDefaultPageSize());
        assertEquals(SettingsManager.PageMargin.MEDIUM, second.getDefaultMargin());
    }

    @Test
    public void migration_removesLegacyAccentAndPreservesUserPrefs() {
        SharedPreferences prefs = context.getSharedPreferences("pdf_studio_settings", Context.MODE_PRIVATE);
        prefs.edit()
                .putString("key_accent_color", "PURPLE")
                .putString("key_default_page_size", "LETTER")
                .putBoolean("key_open_pdf_after_creation", true)
                .commit();

        SettingsManager migrated = new SettingsManager(context);

        assertFalse(prefs.contains("key_accent_color"));
        assertEquals(SettingsManager.PageSize.LETTER, migrated.getDefaultPageSize());
        assertTrue(migrated.isOpenPdfAfterCreationEnabled());
    }

    @Test
    public void fileLocks_protectOpenFilesFromCleanup() {
        String fakePath = context.getCacheDir().getAbsolutePath() + "/locked_test.pdf";
        assertFalse(AppStorageManager.isFileLockedForCleanup(fakePath));

        AppStorageManager.acquireFileLock(fakePath);
        AppStorageManager.acquireFileLock(fakePath);
        assertTrue(AppStorageManager.isFileLockedForCleanup(fakePath));

        AppStorageManager.releaseFileLock(fakePath);
        assertTrue(AppStorageManager.isFileLockedForCleanup(fakePath));

        AppStorageManager.releaseFileLock(fakePath);
        assertFalse(AppStorageManager.isFileLockedForCleanup(fakePath));
    }

    @Test
    public void notificationChannels_configureSilentAndSoundChannels() {
        PdfNotificationHelper.ensureChannels(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            assertNotNull(nm);
            NotificationChannel soundChannel = nm.getNotificationChannel(PdfNotificationHelper.CHANNEL_RESULTS);
            NotificationChannel silentChannel = nm.getNotificationChannel(PdfNotificationHelper.CHANNEL_RESULTS_SILENT);
            assertNotNull(soundChannel);
            assertNotNull(silentChannel);
            assertNull(silentChannel.getSound());
        }
    }
}
