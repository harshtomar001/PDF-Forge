package com.harsh.pdfstudio.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Persistent Room record for background PDF processing jobs, kept strictly separate
 * from {@link RecentFileEntity} document history.
 */
@Entity(
        tableName = "processing_jobs",
        indices = {
                @Index(value = {"status"}),
                @Index(value = {"createdAt"}),
                @Index(value = {"operationType"}),
                @Index(value = {"notificationBaseId"}, unique = true)
        }
)
public class ProcessingJobEntity {

    public static final String STATUS_QUEUED = "QUEUED";
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @PrimaryKey
    @NonNull
    private String jobId;

    @NonNull
    private String operationType;

    @NonNull
    private String inputReferencesJson;

    @Nullable
    private String optionsJson;

    @Nullable
    private String outputReference;

    @Nullable
    private String tempOutputPath;

    @NonNull
    private String status;

    private int progress;

    private int pagesDone;

    private int totalPages;

    private long createdAt;

    private long startedAt;

    private long completedAt;

    @Nullable
    private String errorCode;

    @Nullable
    private String errorMessage;

    @Nullable
    private String workRequestId;

    private int attemptCount;

    private int notificationBaseId;

    public ProcessingJobEntity(
            @NonNull String jobId,
            @NonNull String operationType,
            @NonNull String inputReferencesJson,
            @Nullable String optionsJson,
            @NonNull String status,
            long createdAt
    ) {
        this.jobId = jobId;
        this.operationType = operationType;
        this.inputReferencesJson = inputReferencesJson;
        this.optionsJson = optionsJson;
        this.status = status;
        this.createdAt = createdAt;
        this.progress = 0;
        this.pagesDone = 0;
        this.totalPages = 0;
        this.startedAt = 0L;
        this.completedAt = 0L;
        this.attemptCount = 0;
    }

    public static boolean isTerminalStatus(@Nullable String status) {
        return STATUS_COMPLETED.equals(status)
                || STATUS_FAILED.equals(status)
                || STATUS_CANCELLED.equals(status);
    }

    public boolean isTerminal() {
        return isTerminalStatus(status);
    }

    @NonNull
    public String getJobId() {
        return jobId;
    }

    public void setJobId(@NonNull String jobId) {
        this.jobId = jobId;
    }

    @NonNull
    public String getOperationType() {
        return operationType;
    }

    public void setOperationType(@NonNull String operationType) {
        this.operationType = operationType;
    }

    @NonNull
    public String getInputReferencesJson() {
        return inputReferencesJson;
    }

    public void setInputReferencesJson(@NonNull String inputReferencesJson) {
        this.inputReferencesJson = inputReferencesJson;
    }

    @Nullable
    public String getOptionsJson() {
        return optionsJson;
    }

    public void setOptionsJson(@Nullable String optionsJson) {
        this.optionsJson = optionsJson;
    }

    @Nullable
    public String getOutputReference() {
        return outputReference;
    }

    public void setOutputReference(@Nullable String outputReference) {
        this.outputReference = outputReference;
    }

    @Nullable
    public String getTempOutputPath() {
        return tempOutputPath;
    }

    public void setTempOutputPath(@Nullable String tempOutputPath) {
        this.tempOutputPath = tempOutputPath;
    }

    @NonNull
    public String getStatus() {
        return status;
    }

    public void setStatus(@NonNull String status) {
        this.status = status;
    }

    public int getProgress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = progress;
    }

    public int getPagesDone() {
        return pagesDone;
    }

    public void setPagesDone(int pagesDone) {
        this.pagesDone = pagesDone;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public void setTotalPages(int totalPages) {
        this.totalPages = totalPages;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(long startedAt) {
        this.startedAt = startedAt;
    }

    public long getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(long completedAt) {
        this.completedAt = completedAt;
    }

    @Nullable
    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(@Nullable String errorCode) {
        this.errorCode = errorCode;
    }

    @Nullable
    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(@Nullable String errorMessage) {
        this.errorMessage = errorMessage;
    }

    @Nullable
    public String getWorkRequestId() {
        return workRequestId;
    }

    public void setWorkRequestId(@Nullable String workRequestId) {
        this.workRequestId = workRequestId;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public int getNotificationBaseId() {
        return notificationBaseId;
    }

    public void setNotificationBaseId(int notificationBaseId) {
        this.notificationBaseId = notificationBaseId;
    }
}
