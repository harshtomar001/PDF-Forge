package com.harsh.pdfstudio.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;

import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.dao.ProcessingJobDao;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.PdfNotificationHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashSet;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class ProcessingJobDaoAndMigrationInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private ProcessingJobDao jobDao;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        database = PdfForgeDatabase.createInMemoryForTest(context);
        jobDao = database.processingJobDao();
    }

    @After
    public void tearDown() {
        if (database != null && database.isOpen()) {
            database.close();
        }
    }

    @Test
    public void insertReadUpdateAndTransitionsWorkCorrectly() {
        ProcessingJobEntity job = new ProcessingJobEntity(
                "job-1",
                "MERGE",
                "[{\"uriString\":\"content://a.pdf\"}]",
                "{}",
                ProcessingJobEntity.STATUS_QUEUED,
                1000L
        );
        assertTrue(jobDao.insert(job) != -1L);
        assertEquals(1, jobDao.updateWorkRequestId("job-1", "req-1"));
        assertEquals(1, jobDao.markRunningIfEligible("job-1", 2000L, 1));
        assertEquals(1, jobDao.updateProgress("job-1", 55, 5, 10));

        ProcessingJobEntity running = jobDao.getByIdSync("job-1");
        assertNotNull(running);
        assertEquals(ProcessingJobEntity.STATUS_RUNNING, running.getStatus());
        assertEquals(55, running.getProgress());
        assertEquals(5, running.getPagesDone());
        assertEquals(10, running.getTotalPages());

        assertEquals(1, jobDao.markCompleted("job-1", "content://out.pdf", 3000L, 10));
        ProcessingJobEntity completed = jobDao.getByIdSync("job-1");
        assertNotNull(completed);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, completed.getStatus());
        assertEquals(100, completed.getProgress());
        assertEquals("content://out.pdf", completed.getOutputReference());
    }

    @Test
    public void terminalStatesAreImmutable() {
        ProcessingJobEntity completedJob = new ProcessingJobEntity(
                "job-done", "COMPRESS", "[]", null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        completedJob.setNotificationBaseId(10000);
        jobDao.insert(completedJob);
        assertEquals(1, jobDao.markCompleted("job-done", "content://final.pdf", 200L, 4));

        // Attempt to mutate terminal COMPLETED state
        assertEquals(0, jobDao.markRunningIfEligible("job-done", 300L, 2));
        assertEquals(0, jobDao.markFailed("job-done", "ERR", "fail", 300L));
        assertEquals(0, jobDao.markCancelled("job-done", 300L));
        assertEquals(0, jobDao.updateProgress("job-done", 10, 1, 4));

        ProcessingJobEntity reloaded = jobDao.getByIdSync("job-done");
        assertNotNull(reloaded);
        assertEquals(ProcessingJobEntity.STATUS_COMPLETED, reloaded.getStatus());
        assertEquals("content://final.pdf", reloaded.getOutputReference());

        ProcessingJobEntity cancelledJob = new ProcessingJobEntity(
                "job-cancel", "ROTATE", "[]", null, ProcessingJobEntity.STATUS_QUEUED, 100L
        );
        cancelledJob.setNotificationBaseId(10002);
        jobDao.insert(cancelledJob);
        assertEquals(1, jobDao.markCancelled("job-cancel", 150L));
        assertEquals(0, jobDao.markRunningIfEligible("job-cancel", 200L, 1));
        assertEquals(0, jobDao.markCompleted("job-cancel", "content://bad.pdf", 250L, 1));
    }

    @Test
    public void migration1To2PreservesExistingRecentFilesAndCreatesProcessingJobs() throws Exception {
        String dbName = "migration_1_2_test_" + System.currentTimeMillis() + ".db";
        context.deleteDatabase(dbName);

        // 1. Create a v1 database matching Phase 3 schema and insert a recent_files row
        SupportSQLiteOpenHelper.Configuration config = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(new SupportSQLiteOpenHelper.Callback(1) {
                    @Override
                    public void onCreate(SupportSQLiteDatabase db) {
                        db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `recent_files` ("
                                        + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                                        + "`pdfUri` TEXT NOT NULL, "
                                        + "`pdfName` TEXT NOT NULL, "
                                        + "`pdfSize` TEXT NOT NULL, "
                                        + "`pdfDate` TEXT NOT NULL, "
                                        + "`pdfPages` INTEGER NOT NULL, "
                                        + "`createdAt` INTEGER NOT NULL)"
                        );
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_recent_files_pdfUri` ON `recent_files` (`pdfUri`)");
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recent_files_createdAt` ON `recent_files` (`createdAt`)");
                    }

                    @Override
                    public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                    }
                })
                .build();

        SupportSQLiteOpenHelper helper = new FrameworkSQLiteOpenHelperFactory().create(config);
        SupportSQLiteDatabase v1Db = helper.getWritableDatabase();
        v1Db.execSQL(
                "INSERT INTO recent_files (pdfUri, pdfName, pdfSize, pdfDate, pdfPages, createdAt) "
                        + "VALUES ('content://sample/1.pdf', 'Sample.pdf', '1.2 MB', 'Today', 5, 123456)"
        );
        v1Db.close();
        helper.close();

        // 2. Re-open with Room v3 + MIGRATION_1_2 + MIGRATION_2_3
        PdfForgeDatabase migratedDb = Room.databaseBuilder(context, PdfForgeDatabase.class, dbName)
                .addMigrations(PdfForgeDatabase.MIGRATION_1_2, PdfForgeDatabase.MIGRATION_2_3)
                .build();

        try {
            Cursor c = migratedDb.getOpenHelper().getReadableDatabase()
                    .query("SELECT pdfName, pdfPages FROM recent_files WHERE pdfUri = 'content://sample/1.pdf'");
            assertTrue(c.moveToFirst());
            assertEquals("Sample.pdf", c.getString(0));
            assertEquals(5, c.getInt(1));
            c.close();

            ProcessingJobEntity job = new ProcessingJobEntity(
                    "mig-job-1", "SPLIT", "[]", null, ProcessingJobEntity.STATUS_QUEUED, 999L
            );
            job.setNotificationBaseId(10000);
            assertTrue(migratedDb.processingJobDao().insert(job) != -1L);
            assertNotNull(migratedDb.processingJobDao().getByIdSync("mig-job-1"));
        } finally {
            migratedDb.close();
            context.deleteDatabase(dbName);
        }
    }

    @Test
    public void migration2To3BackfillsDistinctIdsPreservesJobsAndEnforcesUniqueIndex() throws Exception {
        String dbName = "migration_2_3_test_" + System.currentTimeMillis() + ".db";
        context.deleteDatabase(dbName);

        // 1. Create a genuine Phase 4B v2 database (without notificationBaseId)
        SupportSQLiteOpenHelper.Configuration config = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(new SupportSQLiteOpenHelper.Callback(2) {
                    @Override
                    public void onCreate(SupportSQLiteDatabase db) {
                        db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `recent_files` ("
                                        + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                                        + "`pdfUri` TEXT NOT NULL, `pdfName` TEXT NOT NULL, "
                                        + "`pdfSize` TEXT NOT NULL, `pdfDate` TEXT NOT NULL, "
                                        + "`pdfPages` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
                        );
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_recent_files_pdfUri` ON `recent_files` (`pdfUri`)");
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recent_files_createdAt` ON `recent_files` (`createdAt`)");
                        PdfForgeDatabase.MIGRATION_1_2.migrate(db);
                    }

                    @Override
                    public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                    }
                })
                .build();

        SupportSQLiteOpenHelper helper = new FrameworkSQLiteOpenHelperFactory().create(config);
        SupportSQLiteDatabase v2Db = helper.getWritableDatabase();
        v2Db.execSQL(
                "INSERT INTO processing_jobs (jobId, operationType, inputReferencesJson, optionsJson, outputReference, "
                        + "tempOutputPath, status, progress, pagesDone, totalPages, createdAt, startedAt, completedAt, "
                        + "errorCode, errorMessage, workRequestId, attemptCount) "
                        + "VALUES ('v2-queued', 'MERGE', '[]', '{}', NULL, NULL, 'QUEUED', 0, 0, 0, 100, 0, 0, NULL, NULL, 'w1', 0)"
        );
        v2Db.execSQL(
                "INSERT INTO processing_jobs (jobId, operationType, inputReferencesJson, optionsJson, outputReference, "
                        + "tempOutputPath, status, progress, pagesDone, totalPages, createdAt, startedAt, completedAt, "
                        + "errorCode, errorMessage, workRequestId, attemptCount) "
                        + "VALUES ('v2-running', 'COMPRESS', '[]', '{}', NULL, '/tmp/a', 'RUNNING', 45, 4, 10, 200, 210, 0, NULL, NULL, 'w2', 1)"
        );
        v2Db.execSQL(
                "INSERT INTO processing_jobs (jobId, operationType, inputReferencesJson, optionsJson, outputReference, "
                        + "tempOutputPath, status, progress, pagesDone, totalPages, createdAt, startedAt, completedAt, "
                        + "errorCode, errorMessage, workRequestId, attemptCount) "
                        + "VALUES ('v2-done', 'ROTATE', '[]', '{}', 'content://done.pdf', NULL, 'COMPLETED', 100, 8, 8, 300, 310, 350, NULL, NULL, 'w3', 1)"
        );
        v2Db.close();
        helper.close();

        // 2. Open with v3 Room config + MIGRATION_2_3
        PdfForgeDatabase migratedDb = Room.databaseBuilder(context, PdfForgeDatabase.class, dbName)
                .addMigrations(PdfForgeDatabase.MIGRATION_1_2, PdfForgeDatabase.MIGRATION_2_3)
                .build();

        try {
            ProcessingJobDao dao = migratedDb.processingJobDao();
            ProcessingJobEntity j1 = dao.getByIdSync("v2-queued");
            ProcessingJobEntity j2 = dao.getByIdSync("v2-running");
            ProcessingJobEntity j3 = dao.getByIdSync("v2-done");
            assertNotNull(j1);
            assertNotNull(j2);
            assertNotNull(j3);

            // Original fields & statuses preserved
            assertEquals(ProcessingJobEntity.STATUS_QUEUED, j1.getStatus());
            assertEquals(ProcessingJobEntity.STATUS_RUNNING, j2.getStatus());
            assertEquals(45, j2.getProgress());
            assertEquals(ProcessingJobEntity.STATUS_COMPLETED, j3.getStatus());
            assertEquals("content://done.pdf", j3.getOutputReference());

            // Distinct valid even base IDs + non-colliding progress/terminal IDs
            Set<Integer> allNotifIds = new HashSet<>();
            for (ProcessingJobEntity e : new ProcessingJobEntity[]{j1, j2, j3}) {
                int base = e.getNotificationBaseId();
                assertTrue(base >= 10000);
                assertEquals(0, base % 2);
                assertTrue(allNotifIds.add(PdfNotificationHelper.progressNotificationId(base)));
                assertTrue(allNotifIds.add(PdfNotificationHelper.terminalNotificationId(base)));
            }
            assertEquals(6, allNotifIds.size());

            // Unique index rejects duplicate notificationBaseId at SQLite level
            boolean constraintThrown = false;
            try {
                migratedDb.getOpenHelper().getWritableDatabase().execSQL(
                        "INSERT INTO processing_jobs (jobId, operationType, inputReferencesJson, status, progress, "
                                + "pagesDone, totalPages, createdAt, startedAt, completedAt, attemptCount, notificationBaseId) "
                                + "VALUES ('dup-notif', 'SPLIT', '[]', 'QUEUED', 0, 0, 0, 400, 0, 0, 0, " + j1.getNotificationBaseId() + ")"
                );
            } catch (SQLiteConstraintException expected) {
                constraintThrown = true;
            }
            assertTrue("Unique index must reject duplicate notificationBaseId", constraintThrown);

            // New allocations continue strictly above existing maximum
            ProcessingJobRepository repo = new ProcessingJobRepository(migratedDb);
            ProcessingJobEntity newJob = new ProcessingJobEntity(
                    "v3-new", "SPLIT", "[]", null, ProcessingJobEntity.STATUS_QUEUED, 500L
            );
            assertTrue(repo.insertSync(newJob));
            ProcessingJobEntity reloadedNew = dao.getByIdSync("v3-new");
            assertNotNull(reloadedNew);
            assertTrue(reloadedNew.getNotificationBaseId() > j3.getNotificationBaseId());
        } finally {
            migratedDb.close();
            context.deleteDatabase(dbName);
        }
    }
}
