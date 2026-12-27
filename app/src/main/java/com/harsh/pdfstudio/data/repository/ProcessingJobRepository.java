package com.harsh.pdfstudio.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.lifecycle.LiveData;

import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.local.dao.ProcessingJobDao;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.utils.AppExecutors;

import java.util.List;

/**
 * Thread-safe repository for persistent {@link ProcessingJobEntity} records.
 * Supports synchronous worker access and asynchronous UI callbacks/LiveData.
 */
public class ProcessingJobRepository {

    public interface Callback<T> {
        void onSuccess(T result);
        default void onError(Exception e) {}
    }

    private static volatile ProcessingJobRepository INSTANCE;
    private static volatile ProcessingJobRepository TEST_INSTANCE;

    private final Object notificationIdAllocLock = new Object();
    private final ProcessingJobDao jobDao;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public ProcessingJobRepository(@NonNull PdfForgeDatabase database) {
        this.jobDao = database.processingJobDao();
    }

    @NonNull
    public static ProcessingJobRepository getInstance(@NonNull Context context) {
        if (TEST_INSTANCE != null) {
            return TEST_INSTANCE;
        }
        if (INSTANCE == null) {
            synchronized (ProcessingJobRepository.class) {
                if (INSTANCE == null) {
                    INSTANCE = new ProcessingJobRepository(PdfForgeDatabase.getInstance(context));
                }
            }
        }
        return INSTANCE;
    }

    @VisibleForTesting
    public static void setInstanceForTest(@Nullable ProcessingJobRepository testRepository) {
        TEST_INSTANCE = testRepository;
    }

    public boolean insertSync(@NonNull ProcessingJobEntity job) {
        if (job.getNotificationBaseId() <= 0) {
            return allocateNotificationBaseIdAndInsertSync(job);
        }
        return jobDao.insert(job) != -1L;
    }

    /**
     * Atomically allocates a unique, even notification base ID (>= 10000) and inserts
     * the job into Room so concurrent creations cannot collide and IDs persist across process death.
     */
    public boolean allocateNotificationBaseIdAndInsertSync(@NonNull ProcessingJobEntity job) {
        synchronized (notificationIdAllocLock) {
            if (jobDao.getByIdSync(job.getJobId()) != null) {
                return false;
            }
            int nextBase = Math.max(10000, jobDao.getMaxNotificationBaseIdSync() + 2);
            if ((nextBase & 1) != 0) {
                nextBase++;
            }
            job.setNotificationBaseId(nextBase);
            return jobDao.insert(job) != -1L;
        }
    }

    public void insertAsync(@NonNull ProcessingJobEntity job, @Nullable Callback<Boolean> callback) {
        AppExecutors.diskIo().execute(() -> {
            try {
                boolean inserted = insertSync(job);
                postSuccess(callback, inserted);
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    @Nullable
    public ProcessingJobEntity getByIdSync(@NonNull String jobId) {
        return jobDao.getByIdSync(jobId);
    }

    @NonNull
    public LiveData<ProcessingJobEntity> observeById(@NonNull String jobId) {
        return jobDao.observeById(jobId);
    }

    @NonNull
    public LiveData<List<ProcessingJobEntity>> observeActiveJobs() {
        return jobDao.observeActiveJobs();
    }

    @NonNull
    public List<ProcessingJobEntity> getActiveJobsSync() {
        return jobDao.getActiveJobsSync();
    }

    @NonNull
    public List<ProcessingJobEntity> getActiveJobsByOperationSync(@NonNull String operationType) {
        return jobDao.getActiveJobsByOperationSync(operationType);
    }

    @NonNull
    public LiveData<List<ProcessingJobEntity>> observeActiveJobsByOperation(@NonNull String operationType) {
        return jobDao.observeActiveJobsByOperation(operationType);
    }

    public void getActiveJobsByOperationAsync(
            @NonNull String operationType,
            @NonNull Callback<List<ProcessingJobEntity>> callback
    ) {
        AppExecutors.diskIo().execute(() -> {
            try {
                List<ProcessingJobEntity> jobs = jobDao.getActiveJobsByOperationSync(operationType);
                postSuccess(callback, jobs);
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    public boolean updateWorkRequestIdSync(@NonNull String jobId, @Nullable String workRequestId) {
        return jobDao.updateWorkRequestId(jobId, workRequestId) > 0;
    }

    public boolean updateTempOutputPathSync(@NonNull String jobId, @Nullable String tempOutputPath) {
        return jobDao.updateTempOutputPath(jobId, tempOutputPath) > 0;
    }

    public boolean markRunningIfEligibleSync(@NonNull String jobId, long startedAt, int attemptCount) {
        return jobDao.markRunningIfEligible(jobId, startedAt, attemptCount) > 0;
    }

    public boolean updateProgressSync(@NonNull String jobId, int progress, int pagesDone, int totalPages) {
        int clamped = Math.max(0, Math.min(100, progress));
        return jobDao.updateProgress(jobId, clamped, Math.max(0, pagesDone), Math.max(0, totalPages)) > 0;
    }

    public boolean markQueuedForRetrySync(@NonNull String jobId, @Nullable String tempOutputPath) {
        return jobDao.markQueuedForRetry(jobId, tempOutputPath) > 0;
    }

    public boolean markCompletedSync(
            @NonNull String jobId,
            @NonNull String outputReference,
            long completedAt,
            int totalPages
    ) {
        return jobDao.markCompleted(jobId, outputReference, completedAt, Math.max(0, totalPages)) > 0;
    }

    public boolean markFailedSync(
            @NonNull String jobId,
            @NonNull String errorCode,
            @NonNull String errorMessage,
            long completedAt
    ) {
        return jobDao.markFailed(jobId, errorCode, errorMessage, completedAt) > 0;
    }

    public boolean markCancelledSync(@NonNull String jobId, long completedAt) {
        return jobDao.markCancelled(jobId, completedAt) > 0;
    }

    private <T> void postSuccess(@Nullable Callback<T> callback, T value) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onSuccess(value));
    }

    private <T> void postError(@Nullable Callback<T> callback, Exception e) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onError(e));
    }
}
