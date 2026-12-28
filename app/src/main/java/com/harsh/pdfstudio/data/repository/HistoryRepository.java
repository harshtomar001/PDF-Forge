package com.harsh.pdfstudio.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.dao.RecentFileDao;
import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;
import com.harsh.pdfstudio.model.RecentFileItem;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HistoryRepository {

    private static final String TAG = "HistoryRepository";

    private static final String PREF_NAME = "files";
    private static final String PREF_KEY = "recent_files";

    private static final String TEST_PREF_NAME = "files_test";

    private static final int MAX_HISTORY_SIZE = 200;

    private static volatile HistoryRepository INSTANCE;
    private static volatile HistoryRepository TEST_INSTANCE;

    private final RecentFileDao recentFileDao;

    private final Context appContext;
    private final PdfForgeDatabase database;
    private final boolean testInstance;

    private final SharedPreferences preferences;
    private final Gson gson;

    private final ExecutorService executor;
    private final Handler mainHandler;

    private boolean migrationCompleted;

    public interface ResultCallback<T> {
        void onSuccess(T result);
        void onError(Exception exception);
    }

    private HistoryRepository(Context context) {
        this(
                context,
                PdfForgeDatabase.getInstance(context),
                PREF_NAME,
                false
        );
    }

    private HistoryRepository(
            Context context,
            PdfForgeDatabase database,
            String preferenceName,
            boolean testInstance
    ) {

        Context appContext = context.getApplicationContext();

        this.appContext = appContext;
        this.database = database;
        this.testInstance = testInstance;

        recentFileDao = database.recentFileDao();

        preferences = appContext.getSharedPreferences(
                preferenceName,
                Context.MODE_PRIVATE
        );

        gson = new Gson();

        executor = Executors.newSingleThreadExecutor();

        mainHandler = new Handler(Looper.getMainLooper());
    }

    public static HistoryRepository getInstance(Context context) {

        HistoryRepository testOverride = TEST_INSTANCE;
        if (testOverride != null) {
            return testOverride;
        }

        if (INSTANCE == null) {

            synchronized (HistoryRepository.class) {

                if (INSTANCE == null) {

                    INSTANCE = new HistoryRepository(context);

                }

            }
        }

        return INSTANCE;
    }

    /**
     * Installs an isolated repository for instrumented tests without
     * modifying or closing any existing production singleton.
     *
     * Must be called before launching Activities or invoking SaveFile.
     */
    public static synchronized void initializeForTests(
            Context context,
            PdfForgeDatabase testDatabase
    ) {

        if (TEST_INSTANCE != null) {
            throw new IllegalStateException(
                    "HistoryRepository test instance already initialized. "
                            + "Reset the previous test instance first."
            );
        }

        TEST_INSTANCE = new HistoryRepository(
                context,
                testDatabase,
                TEST_PREF_NAME,
                true
        );
    }

    public static boolean isTestInstanceActive() {
        return TEST_INSTANCE != null;
    }

    /**
     * Shuts down and closes the isolated test repository.
     * Production database instances are never closed or reset here.
     */
    public static synchronized void resetForTests() {

        if (TEST_INSTANCE == null) {
            if (INSTANCE != null && !INSTANCE.testInstance) {
                throw new IllegalStateException(
                        "Cannot reset the production HistoryRepository."
                );
            }
            return;
        }

        HistoryRepository oldInstance = TEST_INSTANCE;

        TEST_INSTANCE = null;

        oldInstance.executor.shutdownNow();

        oldInstance.database.close();

        oldInstance.preferences.edit()
                .clear()
                .apply();
    }

    /**
     * Ensures that legacy history is migrated before
     * performing any Room operation.
     *
     * Must only be called from the repository executor.
     */
    private void ensureLegacyMigrated() throws Exception {

        if (migrationCompleted) {
            return;
        }

        String legacyJson = preferences.getString(PREF_KEY, null);

        if (legacyJson == null || legacyJson.trim().isEmpty()) {
            migrationCompleted = true;
            return;
        }

        Type listType = new TypeToken<ArrayList<RecentFileItem>>() {
        }.getType();

        ArrayList<RecentFileItem> legacyItems;

        try {

            legacyItems = gson.fromJson(legacyJson, listType);

        }
        catch (Exception exception) {

            throw new IllegalStateException(
                    "Legacy history could not be parsed. Original data preserved.",
                    exception
            );

        }

        if (legacyItems == null || legacyItems.isEmpty()) {

            preferences.edit().remove(PREF_KEY).apply();
            migrationCompleted = true;
            return;

        }

        List<RecentFileEntity> entities = new ArrayList<>();

        long migrationTime = System.currentTimeMillis();

        for (int i = 0; i < legacyItems.size(); i++) {

            RecentFileItem item = legacyItems.get(i);

            if (item == null
                    || item.getPdfUri() == null
                    || item.getPdfUri().trim().isEmpty()) {
                continue;
            }

            entities.add(new RecentFileEntity(
                    item.getPdfUri(),
                    item.getPdfName() == null ? "" : item.getPdfName(),
                    item.getPdfSize() == null ? "" : item.getPdfSize(),
                    item.getPdfDate() == null ? "" : item.getPdfDate(),
                    item.getPdfPages(),
                    migrationTime - i
            ));
        }

        if (!entities.isEmpty()) {
            recentFileDao.importLegacy(entities);
        }

        // Remove legacy data only after Room import succeeds.
        preferences.edit().remove(PREF_KEY).apply();

        migrationCompleted = true;

        Log.d(TAG, "Legacy history migration completed.");
    }

    /**
     * Saves a PDF in Room history.
     */
    public void saveRecentFile(
            @NonNull RecentFileItem item,
            @NonNull ResultCallback<Long> callback
    ) {

        executor.execute(() -> {

            try {

                ensureLegacyMigrated();

                RecentFileEntity entity = new RecentFileEntity(
                        item.getPdfUri(),
                        item.getPdfName(),
                        item.getPdfSize(),
                        item.getPdfDate(),
                        item.getPdfPages(),
                        System.currentTimeMillis()
                );

                long id = recentFileDao.saveOrUpdateAndTrim(entity);

                mainHandler.post(() -> callback.onSuccess(id));

            } catch (Exception exception) {

                Log.e(TAG, "Failed to save recent file.", exception);

                mainHandler.post(() -> callback.onError(exception));
            }
        });
    }

    /**
     * Retrieves history newest-first.
     */
    public void getRecentFiles(
            @NonNull ResultCallback<ArrayList<RecentFileItem>> callback
    ) {
        getRecentFiles(0, callback);
    }

    /**
     * Retrieves up to {@code limit} newest history records (or all if {@code limit <= 0}).
     */
    public void getRecentFiles(
            int limit,
            @NonNull ResultCallback<ArrayList<RecentFileItem>> callback
    ) {

        executor.execute(() -> {

            try {
                ensureLegacyMigrated();

                List<RecentFileEntity> entities = limit > 0
                        ? recentFileDao.getRecentNewestFirst(limit)
                        : recentFileDao.getAllNewestFirst();

                ArrayList<RecentFileItem> items = mapEntitiesToItems(entities);

                mainHandler.post(() -> callback.onSuccess(items));

            } catch (Exception exception) {

                Log.e(TAG, "Failed to load recent files.", exception);

                mainHandler.post(() -> callback.onError(exception));
            }
        });
    }

    private static ArrayList<RecentFileItem> mapEntitiesToItems(List<RecentFileEntity> entities) {
        ArrayList<RecentFileItem> items = new ArrayList<>();
        if (entities == null) {
            return items;
        }
        for (RecentFileEntity entity : entities) {
            items.add(new RecentFileItem(
                    entity.getId(),
                    entity.getPdfName(),
                    entity.getPdfSize(),
                    entity.getPdfDate(),
                    entity.getPdfPages(),
                    entity.getPdfUri()
            ));
        }
        return items;
    }

    /**
     * Deletes one history record by stable Room ID.
     */
    public void deleteRecentFile(
            long id,
            @NonNull ResultCallback<Integer> callback
    ) {

        executor.execute(() -> {

            try {
                ensureLegacyMigrated();

                RecentFileEntity existing = recentFileDao.getById(id);
                int deleted = recentFileDao.deleteById(id);
                if (!testInstance && existing != null) {
                    com.harsh.pdfstudio.storage.AppStorageManager
                            .deleteDownloadedByHistoryUri(appContext, existing.getPdfUri());
                }

                mainHandler.post(() -> callback.onSuccess(deleted));

            } catch (Exception exception) {

                Log.e(TAG, "Failed to delete recent file.", exception);

                mainHandler.post(() -> callback.onError(exception));
            }
        });
    }

    /**
     * Clears history records without deleting physical PDFs.
     */
    public void clearHistory(
            @NonNull ResultCallback<Integer> callback
    ) {

        executor.execute(() -> {

            try {
                ensureLegacyMigrated();

                int deleted = recentFileDao.clearAll();
                if (!testInstance) {
                    com.harsh.pdfstudio.storage.AppStorageManager.deleteAllDownloadedPdfs(appContext);
                }

                mainHandler.post(() -> callback.onSuccess(deleted));

            } catch (Exception exception) {

                Log.e(TAG, "Failed to clear history.", exception);

                mainHandler.post(() -> callback.onError(exception));
            }
        });
    }

}