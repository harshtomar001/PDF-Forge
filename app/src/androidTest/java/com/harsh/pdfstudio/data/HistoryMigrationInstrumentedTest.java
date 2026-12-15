package com.harsh.pdfstudio.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.gson.Gson;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class HistoryMigrationInstrumentedTest {

    private static final String TEST_PREF_NAME = "files_test";
    private static final String PREF_KEY = "recent_files";
    private static final long TIMEOUT_SECONDS = 5L;

    private Context context;
    private SharedPreferences testPrefs;
    private PdfForgeDatabase testDatabase;
    private final Gson gson = new Gson();

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testPrefs = context.getSharedPreferences(TEST_PREF_NAME, Context.MODE_PRIVATE);
        testPrefs.edit().clear().commit();
        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);
    }

    @After
    public void tearDown() {
        HistoryRepository.resetForTests();
        if (testPrefs != null) {
            testPrefs.edit().clear().commit();
        }
        if (testDatabase != null && testDatabase.isOpen()) {
            testDatabase.close();
        }
    }

    @Test
    public void legacyJson_importsIntoRoomPreservingMetadataAndRemovesLegacyKey() throws Exception {
        ArrayList<RecentFileItem> legacy = new ArrayList<>();
        legacy.add(new RecentFileItem("first.pdf", "1.4 MB", "2026-12-15", 10, "content://test/first.pdf"));
        legacy.add(new RecentFileItem("second.pdf", "2.8 MB", "2026-12-14", 22, "content://test/second.pdf"));
        testPrefs.edit().putString(PREF_KEY, gson.toJson(legacy)).commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        ArrayList<RecentFileItem> loaded = awaitGetRecentFiles(HistoryRepository.getInstance(context));

        assertEquals(2, loaded.size());
        assertEquals("first.pdf", loaded.get(0).getPdfName());
        assertEquals("1.4 MB", loaded.get(0).getPdfSize());
        assertEquals("2026-12-15", loaded.get(0).getPdfDate());
        assertEquals(10, loaded.get(0).getPdfPages());
        assertEquals("content://test/first.pdf", loaded.get(0).getPdfUri());
        assertTrue(loaded.get(0).getId() > 0);

        assertEquals("second.pdf", loaded.get(1).getPdfName());
        assertEquals(22, loaded.get(1).getPdfPages());
        assertFalse(testPrefs.contains(PREF_KEY));
    }

    @Test
    public void repeatedReads_doNotDuplicateImportedRecords() throws Exception {
        ArrayList<RecentFileItem> legacy = new ArrayList<>();
        legacy.add(new RecentFileItem("single.pdf", "500 KB", "2026-12-16", 3, "content://test/single.pdf"));
        testPrefs.edit().putString(PREF_KEY, gson.toJson(legacy)).commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        HistoryRepository repo = HistoryRepository.getInstance(context);

        ArrayList<RecentFileItem> firstRead = awaitGetRecentFiles(repo);
        ArrayList<RecentFileItem> secondRead = awaitGetRecentFiles(repo);

        assertEquals(1, firstRead.size());
        assertEquals(1, secondRead.size());
        assertEquals(firstRead.get(0).getId(), secondRead.get(0).getId());
        assertEquals(1, testDatabase.recentFileDao().getRecordCount());
    }

    @Test
    public void duplicateUrisInLegacyJson_doNotCreateDuplicateDatabaseRows() throws Exception {
        ArrayList<RecentFileItem> legacy = new ArrayList<>();
        legacy.add(new RecentFileItem("dup_first.pdf", "100 KB", "2026-12-15", 1, "content://test/dup.pdf"));
        legacy.add(new RecentFileItem("dup_second.pdf", "200 KB", "2026-12-16", 2, "content://test/dup.pdf"));
        testPrefs.edit().putString(PREF_KEY, gson.toJson(legacy)).commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        ArrayList<RecentFileItem> loaded = awaitGetRecentFiles(HistoryRepository.getInstance(context));

        assertEquals(1, loaded.size());
        assertEquals(1, testDatabase.recentFileDao().getRecordCount());
        assertEquals("dup_second.pdf", loaded.get(0).getPdfName());
    }

    @Test
    public void emptyLegacyHistory_returnsEmptyAndClearsEmptyJsonArrayKey() throws Exception {
        testPrefs.edit().putString(PREF_KEY, "[]").commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        ArrayList<RecentFileItem> loaded = awaitGetRecentFiles(HistoryRepository.getInstance(context));

        assertTrue(loaded.isEmpty());
        assertEquals(0, testDatabase.recentFileDao().getRecordCount());
        assertFalse(testPrefs.contains(PREF_KEY));
    }

    @Test
    public void malformedLegacyJson_reportsErrorAndPreservesLegacyData() throws Exception {
        String brokenJson = "{not_valid_json_array";
        testPrefs.edit().putString(PREF_KEY, brokenJson).commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        Exception error = awaitGetRecentFilesError(HistoryRepository.getInstance(context));

        assertNotNull(error);
        assertEquals(brokenJson, testPrefs.getString(PREF_KEY, null));
        assertEquals(0, testDatabase.recentFileDao().getRecordCount());
    }

    @Test
    public void invalidIndividualRecords_areSkippedWhileValidRecordsImport() throws Exception {
        String mixedJson = "["
                + "null,"
                + "{\"pdfName\":\"missing_uri.pdf\",\"pdfSize\":\"10 KB\",\"pdfDate\":\"2026-12-16\",\"pdfPages\":1},"
                + "{\"pdfName\":\"blank_uri.pdf\",\"pdfSize\":\"10 KB\",\"pdfDate\":\"2026-12-16\",\"pdfPages\":1,\"pdfUri\":\"   \"},"
                + "{\"pdfName\":\"valid.pdf\",\"pdfSize\":\"900 KB\",\"pdfDate\":\"2026-12-16\",\"pdfPages\":7,\"pdfUri\":\"content://test/valid.pdf\"}"
                + "]";
        testPrefs.edit().putString(PREF_KEY, mixedJson).commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        ArrayList<RecentFileItem> loaded = awaitGetRecentFiles(HistoryRepository.getInstance(context));

        assertEquals(1, loaded.size());
        assertEquals("valid.pdf", loaded.get(0).getPdfName());
        assertEquals("content://test/valid.pdf", loaded.get(0).getPdfUri());
        assertFalse(testPrefs.contains(PREF_KEY));
    }

    @Test
    public void migrationFailure_preservesRecoverableLegacyDataForSubsequentSuccess() throws Exception {
        ArrayList<RecentFileItem> legacy = new ArrayList<>();
        legacy.add(new RecentFileItem("recover.pdf", "750 KB", "2026-12-16", 4, "content://test/recover.pdf"));
        String originalJson = gson.toJson(legacy);
        testPrefs.edit().putString(PREF_KEY, originalJson).commit();

        HistoryRepository.initializeForTests(context, testDatabase);
        // Simulate database unavailability during migration
        testDatabase.close();

        Exception failure = awaitGetRecentFilesError(HistoryRepository.getInstance(context));
        assertNotNull(failure);
        assertEquals(originalJson, testPrefs.getString(PREF_KEY, null));

        // Reset test singleton without wiping SharedPreferences by restoring the original JSON after reset
        HistoryRepository.resetForTests();
        testPrefs.edit().putString(PREF_KEY, originalJson).commit();
        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);
        HistoryRepository.initializeForTests(context, testDatabase);

        ArrayList<RecentFileItem> recovered = awaitGetRecentFiles(HistoryRepository.getInstance(context));
        assertEquals(1, recovered.size());
        assertEquals("recover.pdf", recovered.get(0).getPdfName());
        assertFalse(testPrefs.contains(PREF_KEY));
    }

    private static ArrayList<RecentFileItem> awaitGetRecentFiles(HistoryRepository repo) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ArrayList<RecentFileItem>> resultRef = new AtomicReference<>();
        AtomicReference<Exception> errorRef = new AtomicReference<>();

        repo.getRecentFiles(new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {
            @Override
            public void onSuccess(ArrayList<RecentFileItem> result) {
                resultRef.set(result);
                latch.countDown();
            }

            @Override
            public void onError(Exception exception) {
                errorRef.set(exception);
                latch.countDown();
            }
        });

        assertTrue("Timed out waiting for getRecentFiles", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        if (errorRef.get() != null) {
            throw errorRef.get();
        }
        return resultRef.get();
    }

    private static Exception awaitGetRecentFilesError(HistoryRepository repo) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Exception> errorRef = new AtomicReference<>();

        repo.getRecentFiles(new HistoryRepository.ResultCallback<ArrayList<RecentFileItem>>() {
            @Override
            public void onSuccess(ArrayList<RecentFileItem> result) {
                latch.countDown();
            }

            @Override
            public void onError(Exception exception) {
                errorRef.set(exception);
                latch.countDown();
            }
        });

        assertTrue("Timed out waiting for getRecentFiles error", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        return errorRef.get();
    }
}
