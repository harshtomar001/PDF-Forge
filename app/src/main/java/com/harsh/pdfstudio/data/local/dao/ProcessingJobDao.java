package com.harsh.pdfstudio.data.local.dao;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;

import java.util.List;

/**
 * DAO for persistent background processing jobs with conditional state transitions
 * that enforce terminal-state immutability.
 */
@Dao
public interface ProcessingJobDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insert(@NonNull ProcessingJobEntity job);

    @Nullable
    @Query("SELECT * FROM processing_jobs WHERE jobId = :jobId LIMIT 1")
    ProcessingJobEntity getByIdSync(@NonNull String jobId);

    @NonNull
    @Query("SELECT * FROM processing_jobs WHERE jobId = :jobId LIMIT 1")
    LiveData<ProcessingJobEntity> observeById(@NonNull String jobId);

    @NonNull
    @Query("SELECT * FROM processing_jobs ORDER BY createdAt DESC")
    List<ProcessingJobEntity> getAllSync();

    @NonNull
    @Query("SELECT * FROM processing_jobs WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt ASC")
    List<ProcessingJobEntity> getActiveJobsSync();

    @NonNull
    @Query("SELECT * FROM processing_jobs WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt DESC")
    LiveData<List<ProcessingJobEntity>> observeActiveJobs();

    @NonNull
    @Query("SELECT * FROM processing_jobs WHERE operationType = :operationType AND status IN ('QUEUED', 'RUNNING') ORDER BY createdAt DESC")
    List<ProcessingJobEntity> getActiveJobsByOperationSync(@NonNull String operationType);

    @NonNull
    @Query("SELECT * FROM processing_jobs WHERE operationType = :operationType AND status IN ('QUEUED', 'RUNNING') ORDER BY createdAt DESC")
    LiveData<List<ProcessingJobEntity>> observeActiveJobsByOperation(@NonNull String operationType);

    @Query("UPDATE processing_jobs SET workRequestId = :workRequestId " +
            "WHERE jobId = :jobId AND status NOT IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    int updateWorkRequestId(@NonNull String jobId, @Nullable String workRequestId);

    @Query("UPDATE processing_jobs SET tempOutputPath = :tempOutputPath " +
            "WHERE jobId = :jobId AND status NOT IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    int updateTempOutputPath(@NonNull String jobId, @Nullable String tempOutputPath);

    @Query("UPDATE processing_jobs SET status = 'RUNNING', " +
            "startedAt = CASE WHEN startedAt = 0 THEN :startedAt ELSE startedAt END, " +
            "attemptCount = :attemptCount, errorCode = NULL, errorMessage = NULL " +
            "WHERE jobId = :jobId AND status IN ('QUEUED', 'RUNNING')")
    int markRunningIfEligible(@NonNull String jobId, long startedAt, int attemptCount);

    @Query("UPDATE processing_jobs SET " +
            "progress = CASE WHEN :progress > progress THEN :progress ELSE progress END, " +
            "pagesDone = CASE WHEN :pagesDone > pagesDone THEN :pagesDone ELSE pagesDone END, " +
            "totalPages = CASE WHEN :totalPages > totalPages THEN :totalPages ELSE totalPages END " +
            "WHERE jobId = :jobId AND status = 'RUNNING'")
    int updateProgress(@NonNull String jobId, int progress, int pagesDone, int totalPages);

    @Query("UPDATE processing_jobs SET status = 'QUEUED', tempOutputPath = :tempOutputPath " +
            "WHERE jobId = :jobId AND status = 'RUNNING'")
    int markQueuedForRetry(@NonNull String jobId, @Nullable String tempOutputPath);

    @Query("UPDATE processing_jobs SET status = 'COMPLETED', progress = 100, " +
            "pagesDone = :totalPages, totalPages = :totalPages, outputReference = :outputReference, " +
            "tempOutputPath = NULL, completedAt = :completedAt, errorCode = NULL, errorMessage = NULL " +
            "WHERE jobId = :jobId AND status IN ('QUEUED', 'RUNNING')")
    int markCompleted(
            @NonNull String jobId,
            @NonNull String outputReference,
            long completedAt,
            int totalPages
    );

    @Query("UPDATE processing_jobs SET status = 'FAILED', completedAt = :completedAt, " +
            "errorCode = :errorCode, errorMessage = :errorMessage, tempOutputPath = NULL " +
            "WHERE jobId = :jobId AND status IN ('QUEUED', 'RUNNING')")
    int markFailed(
            @NonNull String jobId,
            @NonNull String errorCode,
            @NonNull String errorMessage,
            long completedAt
    );

    @Query("UPDATE processing_jobs SET status = 'CANCELLED', completedAt = :completedAt, " +
            "errorCode = 'ERR_CANCELLED', errorMessage = 'Cancelled by user', tempOutputPath = NULL " +
            "WHERE jobId = :jobId AND status IN ('QUEUED', 'RUNNING')")
    int markCancelled(@NonNull String jobId, long completedAt);

    @Query("SELECT COALESCE(MAX(notificationBaseId), 9998) FROM processing_jobs")
    int getMaxNotificationBaseIdSync();

    @Query("DELETE FROM processing_jobs WHERE jobId = :jobId")
    int deleteById(@NonNull String jobId);
}
