package com.harsh.pdfstudio.processing;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.lifecycle.LiveData;
import androidx.work.BackoffPolicy;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.SafUriPermissionHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Coordinates persistent Room job creation and WorkManager scheduling.
 * Heavy PDF jobs are serialized globally via {@link ExistingWorkPolicy#APPEND_OR_REPLACE}
 * on {@link PdfProcessingContract#HEAVY_QUEUE_WORK_NAME}.
 */
public class PdfProcessingManager {

    private static volatile PdfProcessingManager INSTANCE;
    private static volatile PdfProcessingManager TEST_INSTANCE;

    public interface EnqueueCallback {
        void onEnqueued(@NonNull String jobId);
        void onError(@NonNull Throwable error);
    }

    private final Context appContext;
    private final ProcessingJobRepository repository;
    private final WorkManager workManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public PdfProcessingManager(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull WorkManager workManager
    ) {
        this.appContext = context.getApplicationContext();
        this.repository = repository;
        this.workManager = workManager;
    }

    @NonNull
    public static PdfProcessingManager getInstance(@NonNull Context context) {
        if (TEST_INSTANCE != null) {
            return TEST_INSTANCE;
        }
        if (INSTANCE == null) {
            synchronized (PdfProcessingManager.class) {
                if (INSTANCE == null) {
                    Context appCtx = context.getApplicationContext();
                    INSTANCE = new PdfProcessingManager(
                            appCtx,
                            ProcessingJobRepository.getInstance(appCtx),
                            WorkManager.getInstance(appCtx)
                    );
                }
            }
        }
        return INSTANCE;
    }

    @VisibleForTesting
    public static void setInstanceForTest(@Nullable PdfProcessingManager testManager) {
        TEST_INSTANCE = testManager;
    }

    @NonNull
    public String enqueueHeavyJob(
            @NonNull String operationType,
            @NonNull List<JobInputReference> inputs,
            @Nullable String optionsJson
    ) {
        return enqueueHeavyJobWithId(UUID.randomUUID().toString(), operationType, inputs, optionsJson);
    }

    /**
     * Persists a heavy PDF job in Room and appends it to the global serialized heavy-job queue.
     * Duplicate scheduling with the same {@code jobId} is safely ignored.
     */
    @NonNull
    public String enqueueHeavyJobWithId(
            @NonNull String jobId,
            @NonNull String operationType,
            @NonNull List<JobInputReference> inputs,
            @Nullable String optionsJson
    ) {
        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId,
                operationType,
                JobInputReference.toJson(inputs),
                optionsJson,
                ProcessingJobEntity.STATUS_QUEUED,
                System.currentTimeMillis()
        );
        if (!JobStorageLifecycleManager.insertJobIfAbsentUnderLock(repository, entity)) {
            return jobId;
        }

        OneTimeWorkRequest request = buildWorkRequest(jobId, PdfProcessingContract.TAG_HEAVY_PDF);
        try {
            repository.updateWorkRequestIdSync(jobId, request.getId().toString());
            workManager.beginUniqueWork(
                    PdfProcessingContract.HEAVY_QUEUE_WORK_NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request
            ).enqueue();
        } catch (Throwable enqueueFailure) {
            repository.markFailedSync(
                    jobId,
                    PdfProcessingContract.ERR_TRANSIENT_IO,
                    "Unable to schedule background work.",
                    System.currentTimeMillis()
            );
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            throw enqueueFailure;
        }

        return jobId;
    }

    /**
     * Enqueues a lightweight job that does not contend with the serialized heavy PDF queue.
     */
    @NonNull
    public String enqueueLightweightJobWithId(
            @NonNull String jobId,
            @NonNull String operationType,
            @NonNull List<JobInputReference> inputs,
            @Nullable String optionsJson
    ) {
        ProcessingJobEntity entity = new ProcessingJobEntity(
                jobId,
                operationType,
                JobInputReference.toJson(inputs),
                optionsJson,
                ProcessingJobEntity.STATUS_QUEUED,
                System.currentTimeMillis()
        );
        if (!JobStorageLifecycleManager.insertJobIfAbsentUnderLock(repository, entity)) {
            return jobId;
        }

        OneTimeWorkRequest request = buildWorkRequest(jobId, PdfProcessingContract.TAG_LIGHT_PDF);
        try {
            repository.updateWorkRequestIdSync(jobId, request.getId().toString());
            workManager.enqueueUniqueWork(
                    "pdf_light_" + jobId,
                    ExistingWorkPolicy.KEEP,
                    request
            );
        } catch (Throwable enqueueFailure) {
            repository.markFailedSync(
                    jobId,
                    PdfProcessingContract.ERR_TRANSIENT_IO,
                    "Unable to schedule background work.",
                    System.currentTimeMillis()
            );
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            throw enqueueFailure;
        }
        return jobId;
    }

    /**
     * Stages non-persistable content URIs into app-private job input storage off the UI thread,
     * persists the job in Room, and enqueues it onto the serialized heavy queue.
     */
    @NonNull
    public String enqueueHeavyJobWithStagingAsync(
            @NonNull String operationType,
            @NonNull List<Uri> uris,
            @Nullable List<String> displayNames,
            @Nullable String optionsJson,
            @NonNull EnqueueCallback callback
    ) {
        String jobId = UUID.randomUUID().toString();
        JobStorageLifecycleManager.beginInFlightJobRegistration(jobId);
        JobStorageLifecycleManager.reserveUriPermissions(jobId, uris);
        AppExecutors.diskIo().execute(() -> {
            try {
                List<JobInputReference> refs = new ArrayList<>(uris.size());
                for (int i = 0; i < uris.size(); i++) {
                    Uri uri = uris.get(i);
                    String name = (displayNames != null && i < displayNames.size())
                            ? displayNames.get(i)
                            : ("document_" + (i + 1));
                    boolean isFile = "file".equalsIgnoreCase(uri.getScheme());
                    boolean persisted = !isFile && SafUriPermissionHelper.hasPersistedReadPermission(appContext, uri);
                    String stagedPath = null;
                    if (!isFile && !persisted) {
                        stagedPath = JobInputReference.stageInputCopy(appContext, jobId, uri, i);
                    }
                    refs.add(new JobInputReference(uri.toString(), name, persisted, stagedPath));
                }
                enqueueHeavyJobWithId(jobId, operationType, refs, optionsJson);
                JobStorageLifecycleManager.endInFlightJobRegistration(jobId);
                JobStorageLifecycleManager.releaseUriReservation(jobId);
                mainHandler.post(() -> callback.onEnqueued(jobId));
                JobStorageLifecycleManager.cleanupAbandonedFiles(
                        appContext, repository, JobStorageLifecycleManager.DEFAULT_ORPHAN_AGE_MS
                );
            } catch (Throwable t) {
                JobInputReference.cleanupJobInputs(appContext, jobId);
                JobStorageLifecycleManager.endInFlightJobRegistration(jobId);
                JobStorageLifecycleManager.releaseUriReservation(jobId);
                mainHandler.post(() -> callback.onError(t));
            } finally {
                JobStorageLifecycleManager.endInFlightJobRegistration(jobId);
                JobStorageLifecycleManager.releaseUriReservation(jobId);
            }
        });
        return jobId;
    }

    /**
     * Observes all currently active (QUEUED or RUNNING) jobs for an operation type directly from Room.
     */
    @NonNull
    public LiveData<List<ProcessingJobEntity>> observeActiveJobsForOperation(@NonNull String operationType) {
        return repository.observeActiveJobsByOperation(operationType);
    }

    /**
     * Queries all currently active (QUEUED or RUNNING) jobs for an operation type from Room.
     */
    public void getActiveJobsForOperationAsync(
            @NonNull String operationType,
            @NonNull ProcessingJobRepository.Callback<List<ProcessingJobEntity>> callback
    ) {
        repository.getActiveJobsByOperationAsync(operationType, callback);
    }

    /**
     * Resolves a recoverable job from Room without relying on stale SharedPreferences.
     * If {@code preferredJobId} is non-null (e.g., from savedInstanceState), that exact job is returned
     * when present in Room; otherwise, only active (QUEUED/RUNNING) jobs for {@code operationType}
     * are considered so terminal jobs never falsely reactivate.
     */
    public void resolveRecoverableJobAsync(
            @NonNull String operationType,
            @Nullable String preferredJobId,
            @NonNull ProcessingJobRepository.Callback<ProcessingJobEntity> callback
    ) {
        AppExecutors.diskIo().execute(() -> {
            try {
                ProcessingJobEntity resolved = null;
                if (preferredJobId != null && !preferredJobId.trim().isEmpty()) {
                    ProcessingJobEntity preferred = repository.getByIdSync(preferredJobId);
                    if (preferred != null && operationType.equals(preferred.getOperationType())) {
                        resolved = preferred;
                    }
                }
                if (resolved == null) {
                    List<ProcessingJobEntity> active = repository.getActiveJobsByOperationSync(operationType);
                    if (!active.isEmpty()) {
                        resolved = active.get(0);
                    }
                }
                ProcessingJobEntity finalResolved = resolved;
                mainHandler.post(() -> callback.onSuccess(finalResolved));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    public void cancelJob(@NonNull String jobId) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            workManager.cancelAllWorkByTag(PdfProcessingContract.TAG_PREFIX_JOB + jobId);
            AppExecutors.diskIo().execute(() -> cancelJobInternal(jobId));
            return;
        }
        cancelJobInternal(jobId);
    }

    private void cancelJobInternal(@NonNull String jobId) {
        ProcessingJobEntity existing = repository.getByIdSync(jobId);
        repository.markCancelledSync(jobId, System.currentTimeMillis());
        workManager.cancelAllWorkByTag(PdfProcessingContract.TAG_PREFIX_JOB + jobId);
        List<JobInputReference> inputs = existing != null
                ? JobInputReference.fromJson(existing.getInputReferencesJson())
                : null;
        JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
        if (existing != null && !existing.isTerminal()) {
            PdfNotificationHelper.cancelProgressNotification(appContext, existing.getNotificationBaseId());
        }
    }

    @NonNull
    private OneTimeWorkRequest buildWorkRequest(@NonNull String jobId, @NonNull String queueTag) {
        Data inputData = new Data.Builder()
                .putString(PdfProcessingContract.KEY_JOB_ID, jobId)
                .build();

        return new OneTimeWorkRequest.Builder(PdfProcessingWorker.class)
                .setInputData(inputData)
                .addTag(PdfProcessingContract.TAG_PREFIX_JOB + jobId)
                .addTag(queueTag)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build();
    }
}
