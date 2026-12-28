package com.harsh.pdfstudio.processing;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ForegroundInfo;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reusable WorkManager {@link Worker} for persistent background PDF jobs with
 * foreground execution, throttled progress notifications, and cooperative cancellation.
 */
public class PdfProcessingWorker extends Worker {

    private volatile Thread executionThread;

    public PdfProcessingWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @Override
    public void onStopped() {
        super.onStopped();
        Thread t = executionThread;
        if (t != null) {
            t.interrupt();
        }
    }

    @NonNull
    @Override
    public Result doWork() {
        executionThread = Thread.currentThread();
        Context appContext = getApplicationContext();
        ProcessingJobRepository repository = ProcessingJobRepository.getInstance(appContext);

        String jobId = resolveJobId();
        if (jobId == null || jobId.trim().isEmpty()) {
            return Result.failure(errorData(PdfProcessingContract.ERR_MISSING_JOB_ID));
        }

        ProcessingJobEntity job = repository.getByIdSync(jobId);
        if (job == null) {
            return Result.failure(errorData(PdfProcessingContract.ERR_MISSING_JOB_RECORD));
        }

        final int notifBaseId = job.getNotificationBaseId();

        List<JobInputReference> inputs = JobInputReference.fromJson(job.getInputReferencesJson());

        // Terminal states are immutable — never re-execute or post ongoing notifications for finished jobs.
        if (job.isTerminal()) {
            PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            if (ProcessingJobEntity.STATUS_COMPLETED.equals(job.getStatus())) {
                return Result.success();
            }
            return Result.failure(errorData(job.getErrorCode() != null
                    ? job.getErrorCode()
                    : PdfProcessingContract.ERR_CANCELLED));
        }

        if (isStopped()) {
            return handleStop(appContext, repository, jobId, notifBaseId, null, inputs);
        }

        // Reconcile any interrupted publication from a prior attempt before re-running the engine.
        JobOutputContract.ReconciliationState recState =
                JobOutputContract.reconcileInterruptedPublication(appContext, repository, job);
        if (recState == JobOutputContract.ReconciliationState.VALID_PUBLISHED_OUTPUT
                || recState == JobOutputContract.ReconciliationState.RECOVERABLE_STAGED_OUTPUT) {
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            PdfNotificationHelper.showCompletedNotification(appContext, jobId, notifBaseId, job.getOperationType());
            return Result.success();
        }

        String validationError = JobInputReference.validateAllReadable(appContext, inputs);
        if (validationError != null) {
            String msg = PdfProcessingContract.ERR_REVOKED_URI.equals(validationError)
                    ? "Input document permission was revoked or file is unavailable."
                    : "Invalid input document references.";
            repository.markFailedSync(jobId, validationError, msg, System.currentTimeMillis());
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            PdfNotificationHelper.showFailedNotification(appContext, jobId, notifBaseId, job.getOperationType(), msg);
            return Result.failure(errorData(validationError));
        }

        int attempt = getRunAttemptCount() + 1;
        if (!repository.markRunningIfEligibleSync(jobId, System.currentTimeMillis(), attempt)) {
            ProcessingJobEntity refreshed = repository.getByIdSync(jobId);
            PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
            if (refreshed != null && ProcessingJobEntity.STATUS_COMPLETED.equals(refreshed.getStatus())) {
                return Result.success();
            }
            return Result.failure(errorData(PdfProcessingContract.ERR_CANCELLED));
        }

        PdfProcessingEngine engine = PdfProcessingEngine.Registry.resolve(job.getOperationType());
        if (engine == null) {
            String errMsg = "Operation engine not registered for " + job.getOperationType();
            repository.markFailedSync(
                    jobId,
                    PdfProcessingContract.ERR_UNSUPPORTED_OP,
                    errMsg,
                    System.currentTimeMillis()
            );
            PdfNotificationHelper.showFailedNotification(appContext, jobId, notifBaseId, job.getOperationType(), errMsg);
            return Result.failure(errorData(PdfProcessingContract.ERR_UNSUPPORTED_OP));
        }

        // Promote to foreground safely before starting expensive PDF work.
        promoteToForegroundSafely(appContext, job);
        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(appContext);

        File attemptFile = null;
        try {
            attemptFile = JobOutputContract.createAttemptStagingFile(appContext, jobId, attempt, ".pdf");
            repository.updateTempOutputPathSync(jobId, attemptFile.getAbsolutePath());

            final AtomicInteger lastPercent = new AtomicInteger(0);
            final AtomicLong lastNotifMs = new AtomicLong(0L);
            final String opType = job.getOperationType();

            PdfProcessingContract.ProgressReporter reporter = new PdfProcessingContract.ProgressReporter() {
                @Override
                public void onProgress(int percent, int pagesDone, int totalPages) {
                    int clamped = Math.max(0, Math.min(100, percent));
                    int monotonic = lastPercent.accumulateAndGet(clamped, Math::max);
                    if (isCancelled()) {
                        return;
                    }
                    boolean updatedRoom = repository.updateProgressSync(jobId, monotonic, pagesDone, totalPages);
                    if (!updatedRoom) {
                        return;
                    }
                    setProgressAsync(new Data.Builder()
                            .putString(PdfProcessingContract.KEY_JOB_ID, jobId)
                            .putInt(PdfProcessingContract.KEY_PROGRESS, monotonic)
                            .putInt(PdfProcessingContract.KEY_PAGES_DONE, pagesDone)
                            .putInt(PdfProcessingContract.KEY_TOTAL_PAGES, totalPages)
                            .build());

                    long now = System.currentTimeMillis();
                    long prevMs = lastNotifMs.get();
                    if (monotonic > 0 && PdfNotificationHelper.shouldDispatchProgressUpdate(
                            monotonic - 1, monotonic, prevMs, now)) {
                        if (lastNotifMs.compareAndSet(prevMs, now)) {
                            PdfNotificationHelper.updateProgressNotification(
                                    appContext, jobId, notifBaseId, opType, monotonic, pagesDone, totalPages
                            );
                        }
                    }
                }

                @Override
                public boolean isCancelled() {
                    if (isStopped()) {
                        return true;
                    }
                    ProcessingJobEntity latest = repository.getByIdSync(jobId);
                    return latest != null && ProcessingJobEntity.STATUS_CANCELLED.equals(latest.getStatus());
                }
            };

            PdfProcessingEngine.ExecutionResult result = engine.execute(
                    appContext, job, inputs, attemptFile, reporter
            );

            if (reporter.isCancelled()) {
                return handleStop(appContext, repository, jobId, notifBaseId, attemptFile, inputs);
            }

            boolean marked = repository.markCompletedSync(
                    jobId,
                    result.outputReference,
                    System.currentTimeMillis(),
                    result.totalPages
            );
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            if (marked) {
                PdfNotificationHelper.showCompletedNotification(appContext, jobId, notifBaseId, job.getOperationType());
            } else {
                PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
            }
            return Result.success();

        } catch (PdfProcessingEngine.PermanentProcessingException perm) {
            repository.updateTempOutputPathSync(jobId, null);
            deleteQuietly(attemptFile);
            String msg = perm.getMessage() != null ? perm.getMessage() : "PDF processing failed.";
            if (repository.markFailedSync(jobId, perm.errorCode, msg, System.currentTimeMillis())) {
                PdfNotificationHelper.showFailedNotification(appContext, jobId, notifBaseId, job.getOperationType(), msg);
            } else {
                PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
            }
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            return Result.failure(errorData(perm.errorCode));

        } catch (InterruptedException interrupted) {
            return handleStop(appContext, repository, jobId, notifBaseId, attemptFile, inputs);

        } catch (OutOfMemoryError oom) {
            try {
                repository.updateTempOutputPathSync(jobId, null);
            } catch (Throwable ignored) {
            }
            deleteQuietly(attemptFile);
            System.gc();
            String msg = "Not enough memory to process this document. Try smaller batches.";
            try {
                if (repository.markFailedSync(jobId, PdfProcessingContract.ERR_OOM, msg, System.currentTimeMillis())) {
                    PdfNotificationHelper.showFailedNotification(appContext, jobId, notifBaseId, job.getOperationType(), msg);
                } else {
                    PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
                }
                JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            } catch (OutOfMemoryError ignored) {
            }
            return Result.failure(errorData(PdfProcessingContract.ERR_OOM));

        } catch (IOException ioEx) {
            if (isStopped()) {
                return handleStop(appContext, repository, jobId, notifBaseId, attemptFile, inputs);
            }
            if (getRunAttemptCount() < PdfProcessingContract.MAX_TRANSIENT_RETRIES) {
                repository.markQueuedForRetrySync(jobId, null);
                deleteQuietly(attemptFile);
                PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
                return Result.retry();
            }
            repository.updateTempOutputPathSync(jobId, null);
            deleteQuietly(attemptFile);
            String msg = ioEx.getMessage() != null ? ioEx.getMessage() : "I/O error while processing PDF.";
            if (repository.markFailedSync(jobId, PdfProcessingContract.ERR_TRANSIENT_IO, msg, System.currentTimeMillis())) {
                PdfNotificationHelper.showFailedNotification(appContext, jobId, notifBaseId, job.getOperationType(), msg);
            } else {
                PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
            }
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            return Result.failure(errorData(PdfProcessingContract.ERR_TRANSIENT_IO));

        } catch (RuntimeException runtimeEx) {
            repository.updateTempOutputPathSync(jobId, null);
            deleteQuietly(attemptFile);
            String msg = runtimeEx.getMessage() != null ? runtimeEx.getMessage() : "Unexpected error while processing PDF.";
            if (repository.markFailedSync(jobId, PdfProcessingContract.ERR_INVALID_INPUT, msg, System.currentTimeMillis())) {
                PdfNotificationHelper.showFailedNotification(appContext, jobId, notifBaseId, job.getOperationType(), msg);
            } else {
                PdfNotificationHelper.cancelProgressNotification(appContext, notifBaseId);
            }
            JobStorageLifecycleManager.cleanupOnTerminalJob(appContext, repository, jobId, inputs);
            return Result.failure(errorData(PdfProcessingContract.ERR_INVALID_INPUT));

        } finally {
            executionThread = null;
        }
    }

    private void promoteToForegroundSafely(@NonNull Context context, @NonNull ProcessingJobEntity job) {
        try {
            ForegroundInfo fgInfo = PdfNotificationHelper.createForegroundInfo(
                    context,
                    job.getJobId(),
                    job.getNotificationBaseId(),
                    job.getOperationType(),
                    job.getProgress(),
                    job.getPagesDone(),
                    job.getTotalPages(),
                    job.getProgress() <= 0
            );
            setForegroundAsync(fgInfo).get(3, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // Foreground promotion may be disallowed under background restrictions or test harnesses;
            // continue execution safely without failing or corrupting job state.
        }
    }

    private Result handleStop(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull String jobId,
            int notifBaseId,
            File attemptFile,
            List<JobInputReference> inputs
    ) {
        repository.updateTempOutputPathSync(jobId, null);
        deleteQuietly(attemptFile);
        PdfNotificationHelper.cancelProgressNotification(context, notifBaseId);
        ProcessingJobEntity latest = repository.getByIdSync(jobId);
        if (latest != null && ProcessingJobEntity.STATUS_CANCELLED.equals(latest.getStatus())) {
            JobStorageLifecycleManager.cleanupOnTerminalJob(context, repository, jobId, inputs);
            return Result.failure(errorData(PdfProcessingContract.ERR_CANCELLED));
        }
        // Transient OS stop / preemption: preserve job as recoverable QUEUED and ask WorkManager to retry.
        repository.markQueuedForRetrySync(jobId, null);
        return Result.retry();
    }

    private String resolveJobId() {
        for (String tag : getTags()) {
            if (tag != null && tag.startsWith(PdfProcessingContract.TAG_PREFIX_JOB)) {
                String taggedId = tag.substring(PdfProcessingContract.TAG_PREFIX_JOB.length());
                if (!taggedId.trim().isEmpty()) {
                    return taggedId;
                }
            }
        }
        return getInputData().getString(PdfProcessingContract.KEY_JOB_ID);
    }

    private static Data errorData(@NonNull String errorCode) {
        return new Data.Builder().putString("error_code", errorCode).build();
    }

    private static void deleteQuietly(File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
