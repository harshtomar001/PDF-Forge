package com.harsh.pdfstudio.data.local;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import com.harsh.pdfstudio.data.local.dao.RecentFileDao;
import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;

@Database(
        entities = {RecentFileEntity.class},
        version = 1,
        exportSchema = false
)
public abstract class PdfForgeDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "pdf_forge_database";

    private static volatile PdfForgeDatabase INSTANCE;

    public abstract RecentFileDao recentFileDao();

    public static PdfForgeDatabase getInstance(Context context) {

        if (INSTANCE == null) {
            synchronized (PdfForgeDatabase.class) {

                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            PdfForgeDatabase.class,
                            DATABASE_NAME
                    ).build();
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
        ).build();
    }

}