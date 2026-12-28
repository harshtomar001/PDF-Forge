package com.harsh.pdfstudio.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import com.harsh.pdfstudio.data.local.entity.RecentFileEntity;

import java.util.List;

@Dao
public abstract class RecentFileDao {

    /**
     * Inserts a new history record.
     *
     * Returns the generated row ID.
     * Returns -1 if the URI already exists.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract long insertIgnore(RecentFileEntity entity);

    /**
     * Updates an existing record identified by its URI.
     * Also refreshes its timestamp so it moves to the top.
     */
    @Query(
            "UPDATE recent_files " +
                    "SET pdfName = :pdfName, " +
                    "pdfSize = :pdfSize, " +
                    "pdfDate = :pdfDate, " +
                    "pdfPages = :pdfPages, " +
                    "createdAt = :createdAt " +
                    "WHERE pdfUri = :pdfUri"
    )
    protected abstract int updateByUri(
            String pdfUri,
            String pdfName,
            String pdfSize,
            String pdfDate,
            int pdfPages,
            long createdAt
    );

    @Query("SELECT id FROM recent_files WHERE pdfUri = :pdfUri LIMIT 1")
    protected abstract Long findIdByUri(String pdfUri);

    /**
     * Atomically inserts or updates a record and enforces
     * the maximum history size of 200 records.
     *
     * Existing records retain their original database ID.
     */
    @Transaction
    public long saveOrUpdateAndTrim(RecentFileEntity entity) {

        long insertedId = insertIgnore(entity);

        long recordId;

        if (insertedId != -1L) {
            recordId = insertedId;
        } else {
            updateByUri(
                    entity.getPdfUri(),
                    entity.getPdfName(),
                    entity.getPdfSize(),
                    entity.getPdfDate(),
                    entity.getPdfPages(),
                    entity.getCreatedAt()
            );

            Long existingId = findIdByUri(entity.getPdfUri());

            if (existingId == null) {
                throw new IllegalStateException(
                        "History record could not be found after update."
                );
            }

            recordId = existingId;
        }

        deleteExcessRecords();

        return recordId;
    }

    /**
     * Returns history newest-first.
     */
    @Query(
            "SELECT * FROM recent_files " +
                    "ORDER BY createdAt DESC, id DESC"
    )
    public abstract List<RecentFileEntity> getAllNewestFirst();

    /**
     * Returns at most {@code limit} newest history records.
     */
    @Query(
            "SELECT * FROM recent_files " +
                    "ORDER BY createdAt DESC, id DESC " +
                    "LIMIT :limit"
    )
    public abstract List<RecentFileEntity> getRecentNewestFirst(int limit);

    /**
     * Returns one history record by its stable database ID.
     */
    @Query("SELECT * FROM recent_files WHERE id = :id LIMIT 1")
    public abstract RecentFileEntity getById(long id);

    /**
     * Deletes one history record using its stable database ID.
     */
    @Query("DELETE FROM recent_files WHERE id = :id")
    public abstract int deleteById(long id);

    /**
     * Clears history records only.
     * Does not delete the actual PDF files.
     */
    @Query("DELETE FROM recent_files")
    public abstract int clearAll();

    /**
     * Keeps only the newest 200 records.
     */
    @Query(
            "DELETE FROM recent_files " +
                    "WHERE id NOT IN (" +
                    "SELECT id FROM recent_files " +
                    "ORDER BY createdAt DESC, id DESC LIMIT 200" +
                    ")"
    )
    protected abstract int deleteExcessRecords();

    @Query("SELECT COUNT(*) FROM recent_files")
    public abstract int getRecordCount();



    /**
     * Imports legacy history records in one database transaction.
     *
     * Existing URIs are updated instead of duplicated.
     * The 200-record limit is enforced during import.
     */
    @Transaction
    public void importLegacy(List<RecentFileEntity> entities) {

        for (RecentFileEntity entity : entities) {

            long insertedId = insertIgnore(entity);

            if (insertedId == -1L) {

                updateByUri(
                        entity.getPdfUri(),
                        entity.getPdfName(),
                        entity.getPdfSize(),
                        entity.getPdfDate(),
                        entity.getPdfPages(),
                        entity.getCreatedAt()
                );

                Long existingId = findIdByUri(entity.getPdfUri());

                if (existingId == null) {
                    throw new IllegalStateException(
                            "Legacy history import failed for URI: "
                                    + entity.getPdfUri()
                    );
                }
            }

            deleteExcessRecords();
        }
    }

}