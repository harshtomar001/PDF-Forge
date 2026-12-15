package com.harsh.pdfstudio.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.dao.RecentFileDao;
import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class RecentFileDaoInstrumentedTest {

    private Context context;
    private PdfForgeDatabase database;
    private RecentFileDao dao;
    private File testDir;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        database = PdfForgeDatabase.createInMemoryForTest(context);
        dao = database.recentFileDao();
        testDir = new File(context.getCacheDir(), "batch2g_dao_test_" + System.currentTimeMillis());
        assertTrue(testDir.mkdirs());
    }

    @After
    public void tearDown() {
        if (database != null && database.isOpen()) {
            database.close();
        }
        deleteRecursive(testDir);
    }

    @Test
    public void insertNewRecord_generatesPositiveStableIdAndPersistsFields() {
        RecentFileEntity entity = new RecentFileEntity(
                "content://com.harsh.pdfstudio.test/doc_1.pdf",
                "doc_1.pdf",
                "1.2 MB",
                "2026-12-16",
                5,
                1_000L
        );

        long id = dao.saveOrUpdateAndTrim(entity);
        assertTrue(id > 0);

        List<RecentFileEntity> all = dao.getAllNewestFirst();
        assertEquals(1, all.size());
        RecentFileEntity saved = all.get(0);
        assertEquals(id, saved.getId());
        assertEquals("content://com.harsh.pdfstudio.test/doc_1.pdf", saved.getPdfUri());
        assertEquals("doc_1.pdf", saved.getPdfName());
        assertEquals("1.2 MB", saved.getPdfSize());
        assertEquals("2026-12-16", saved.getPdfDate());
        assertEquals(5, saved.getPdfPages());
        assertEquals(1_000L, saved.getCreatedAt());
    }

    @Test
    public void duplicateUri_updatesExistingRecordAndRetainsOriginalId() {
        String sharedUri = "content://com.harsh.pdfstudio.test/shared.pdf";
        long firstId = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                sharedUri, "old_name.pdf", "500 KB", "2026-12-15", 2, 1_000L
        ));
        long secondId = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                sharedUri, "updated_name.pdf", "950 KB", "2026-12-16", 4, 2_000L
        ));

        assertEquals(firstId, secondId);
        assertEquals(1, dao.getRecordCount());

        RecentFileEntity updated = dao.getAllNewestFirst().get(0);
        assertEquals(firstId, updated.getId());
        assertEquals("updated_name.pdf", updated.getPdfName());
        assertEquals("950 KB", updated.getPdfSize());
        assertEquals("2026-12-16", updated.getPdfDate());
        assertEquals(4, updated.getPdfPages());
        assertEquals(2_000L, updated.getCreatedAt());
    }

    @Test
    public void historyLimit200_evictsOldestRecordsWhenExceeded() {
        for (int i = 1; i <= 205; i++) {
            dao.saveOrUpdateAndTrim(new RecentFileEntity(
                    "content://com.harsh.pdfstudio.test/file_" + i + ".pdf",
                    "file_" + i + ".pdf",
                    "100 KB",
                    "2026-12-16",
                    i,
                    i * 10L
            ));
        }

        assertEquals(200, dao.getRecordCount());
        List<RecentFileEntity> all = dao.getAllNewestFirst();
        assertEquals(200, all.size());
        assertEquals("file_205.pdf", all.get(0).getPdfName());
        assertEquals("file_6.pdf", all.get(all.size() - 1).getPdfName());
        for (RecentFileEntity entity : all) {
            assertTrue(entity.getCreatedAt() >= 60L);
        }
    }

    @Test
    public void getAllNewestFirst_ordersByCreatedAtDescThenIdDesc() {
        long id1 = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/a.pdf", "a.pdf", "10 KB", "2026-12-16", 1, 1_000L
        ));
        long id2 = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/b.pdf", "b.pdf", "10 KB", "2026-12-16", 1, 3_000L
        ));
        long id3 = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/c.pdf", "c.pdf", "10 KB", "2026-12-16", 1, 3_000L
        ));

        assertNotEquals(id2, id3);
        List<RecentFileEntity> ordered = dao.getAllNewestFirst();
        assertEquals(3, ordered.size());
        assertEquals(id3, ordered.get(0).getId());
        assertEquals(id2, ordered.get(1).getId());
        assertEquals(id1, ordered.get(2).getId());
    }

    @Test
    public void deleteById_removesOnlyMatchingRecordByStableId() {
        long idA = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/delete_a.pdf", "delete_a.pdf", "10 KB", "2026-12-16", 1, 1_000L
        ));
        long idB = dao.saveOrUpdateAndTrim(new RecentFileEntity(
                "content://test/keep_b.pdf", "keep_b.pdf", "20 KB", "2026-12-16", 2, 2_000L
        ));

        int deleted = dao.deleteById(idA);
        assertEquals(1, deleted);
        assertEquals(1, dao.getRecordCount());
        assertEquals(idB, dao.getAllNewestFirst().get(0).getId());
    }

    @Test
    public void clearAll_removesDatabaseRecordsWithoutDeletingPhysicalPdfFiles() throws IOException {
        File physicalPdf = new File(testDir, "preserved.pdf");
        createSamplePdf(physicalPdf);
        long originalLength = physicalPdf.length();
        assertTrue(physicalPdf.exists() && originalLength > 0);

        dao.saveOrUpdateAndTrim(new RecentFileEntity(
                Uri.fromFile(physicalPdf).toString(),
                physicalPdf.getName(),
                "12 KB",
                "2026-12-16",
                1,
                5_000L
        ));
        assertEquals(1, dao.getRecordCount());

        int cleared = dao.clearAll();
        assertEquals(1, cleared);
        assertEquals(0, dao.getRecordCount());
        assertTrue(physicalPdf.exists());
        assertEquals(originalLength, physicalPdf.length());
    }

    @Test
    public void uniqueConstraintOnPdfUri_rejectsDuplicateInsertAtDatabaseLayer() {
        SupportSQLiteDatabase writable = database.getOpenHelper().getWritableDatabase();
        ContentValues first = new ContentValues();
        first.put("pdfUri", "content://test/unique.pdf");
        first.put("pdfName", "unique.pdf");
        first.put("pdfSize", "10 KB");
        first.put("pdfDate", "2026-12-16");
        first.put("pdfPages", 1);
        first.put("createdAt", 1_000L);

        long rowId = writable.insert("recent_files", SQLiteDatabase.CONFLICT_ABORT, first);
        assertTrue(rowId > 0);

        ContentValues duplicate = new ContentValues(first);
        duplicate.put("pdfName", "duplicate.pdf");
        try {
            writable.insert("recent_files", SQLiteDatabase.CONFLICT_ABORT, duplicate);
            fail("Expected SQLiteConstraintException for duplicate pdfUri");
        } catch (SQLiteConstraintException expected) {
            assertEquals(1, dao.getRecordCount());
        }
    }

    @Test
    public void transactionFailure_rollsBackAllWritesAtomically() {
        try {
            database.runInTransaction(() -> {
                dao.saveOrUpdateAndTrim(new RecentFileEntity(
                        "content://test/tx_ok.pdf", "tx_ok.pdf", "10 KB", "2026-12-16", 1, 1_000L
                ));
                assertEquals(1, dao.getRecordCount());
                throw new IllegalStateException("Simulated transaction failure");
            });
            fail("Expected IllegalStateException to abort transaction");
        } catch (IllegalStateException expected) {
            assertEquals(0, dao.getRecordCount());
            assertFalse(dao.getAllNewestFirst().iterator().hasNext());
        }
    }

    private static void createSamplePdf(File outFile) throws IOException {
        PdfDocument doc = new PdfDocument();
        PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(200, 300, 1).create());
        Canvas canvas = page.getCanvas();
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        canvas.drawText("Room Test PDF", 20, 40, paint);
        doc.finishPage(page);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
