package com.harsh.pdfstudio.data.local;

import android.content.Context;
import android.database.Cursor;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import com.harsh.pdfstudio.data.local.dao.ProcessingJobDao;
import com.harsh.pdfstudio.data.local.dao.RecentFileDao;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;

@Database(
        entities = {RecentFileEntity.class, ProcessingJobEntity.class},
        version = 3,
        exportSchema = false
)
public abstract class PdfForgeDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "pdf_forge_database";

    private static volatile PdfForgeDatabase INSTANCE;

    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `processing_jobs` ("
                            + "`jobId` TEXT NOT NULL, "
                            + "`operationType` TEXT NOT NULL, "
                            + "`inputReferencesJson` TEXT NOT NULL, "
                            + "`optionsJson` TEXT, "
                            + "`outputReference` TEXT, "
                            + "`tempOutputPath` TEXT, "
                            + "`status` TEXT NOT NULL, "
                            + "`progress` INTEGER NOT NULL, "
                            + "`pagesDone` INTEGER NOT NULL, "
                            + "`totalPages` INTEGER NOT NULL, "
                            + "`createdAt` INTEGER NOT NULL, "
                            + "`startedAt` INTEGER NOT NULL, "
                            + "`completedAt` INTEGER NOT NULL, "
                            + "`errorCode` TEXT, "
                            + "`errorMessage` TEXT, "
                            + "`workRequestId` TEXT, "
                            + "`attemptCount` INTEGER NOT NULL, "
                            + "PRIMARY KEY(`jobId`))"
            );
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_processing_jobs_status` ON `processing_jobs` (`status`)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_processing_jobs_createdAt` ON `processing_jobs` (`createdAt`)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_processing_jobs_operationType` ON `processing_jobs` (`operationType`)");
        }
    };

    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL(
                    "ALTER TABLE `processing_jobs` ADD COLUMN `notificationBaseId` INTEGER NOT NULL DEFAULT 0"
            );
            Cursor cursor = db.query(
                    "SELECT `jobId` FROM `processing_jobs` ORDER BY `createdAt` ASC, `jobId` ASC"
            );
            try {
                int nextBaseId = 10000;
                while (cursor.moveToNext()) {
                    String jobId = cursor.getString(0);
                    db.execSQL(
                            "UPDATE `processing_jobs` SET `notificationBaseId` = ? WHERE `jobId` = ?",
                            new Object[]{nextBaseId, jobId}
                    );
                    nextBaseId += 2;
                }
            } finally {
                cursor.close();
            }
            db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_processing_jobs_notificationBaseId` "
                            + "ON `processing_jobs` (`notificationBaseId`)"
            );
        }
    };

    public abstract RecentFileDao recentFileDao();

    public abstract ProcessingJobDao processingJobDao();

    public static PdfForgeDatabase getInstance(Context context) {

        if (INSTANCE == null) {
            synchronized (PdfForgeDatabase.class) {

                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            PdfForgeDatabase.class,
                            DATABASE_NAME
                    )
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                            .build();
                }
            }
        }

        return INSTANCE;
    }

    /**
     * Creates an isolated in-memory database for instrumented tests.
     * This database is independent of the production database.
     */
    public static PdfForgeDatabase createInMemoryForTest(Context context) {
        return Room.inMemoryDatabaseBuilder(
                context.getApplicationContext(),
                PdfForgeDatabase.class
        )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build();
    }

}