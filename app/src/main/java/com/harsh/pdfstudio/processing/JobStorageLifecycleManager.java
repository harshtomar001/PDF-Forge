package com.harsh.pdfstudio.processing;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.utils.SafeLog;
import com.harsh.pdfstudio.utils.SafUriPermissionHelper;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages safe lifecycle cleanup for background PDF job inputs, staging files,
 * incomplete publication artifacts, and shared SAF URI permissions.
 */
public final class JobStorageLifecycleManager {

    private static final String TAG = "JobStorageLifecycle";
    public static final long DEFAULT_ORPHAN_AGE_MS = 15L * 60L * 1000L;

    private static final Object PERMISSION_LOCK = new Object();
    private static final Map<String, Set<String>> IN_FLIGHT_URI_RESERVATIONS = new HashMap<>();

    public interface PermissionReleaseDelegate {
        boolean release(@NonNull Context context, @NonNull Uri uri);
    }

    private static volatile PermissionReleaseDelegate testReleaseDelegate;

    private JobStorageLifecycleManager() {
    }

    @androidx.annotation.VisibleForTesting
    public static void setPermissionReleaseDelegateForTest(@Nullable PermissionReleaseDelegate delegate) {
        testReleaseDelegate = delegate;
    }

    /**
     * Reserves in-flight SAF URI ownership for {@code jobId} before asynchronous staging begins
     * so concurrent terminal-job cleanups cannot release a URI before the Room row exists.
     */
    public static void reserveUriPermissions(@NonNull String jobId, @Nullable List<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            return;
        }
        synchronized (PERMISSION_LOCK) {
            for (Uri uri : uris) {
                if (uri == null) continue;
                String key = uri.toString();
                if (key.isEmpty()) continue;
                Set<String> owners = IN_FLIGHT_URI_RESERVATIONS.get(key);
                if (owners == null) {
                    owners = new HashSet<>();
                    IN_FLIGHT_URI_RESERVATIONS.put(key, owners);
                }
                owners.add(jobId);
            }
        }
    }

    /**
     * Releases all in-flight URI reservations held by {@code jobId}. Must be called in a
     * {@code finally} block after Room insertion succeeds or fails.
     */
    public static void releaseUriReservation(@NonNull String jobId) {
        synchronized (PERMISSION_LOCK) {
            java.util.Iterator<Map.Entry<String, Set<String>>> it = IN_FLIGHT_URI_RESERVATIONS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Set<String>> entry = it.next();
                entry.getValue().remove(jobId);
                if (entry.getValue().isEmpty()) {
                    it.remove();
                }
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    public static boolean isUriReserved(@NonNull String uriString) {
        synchronized (PERMISSION_LOCK) {
            Set<String> owners = IN_FLIGHT_URI_RESERVATIONS.get(uriString);
            return owners != null && !owners.isEmpty();
        }
    }

    /**
     * Releases per-job temporary staging/input copies and releases persisted SAF read permissions
     * only if no other active (QUEUED/RUNNING) job still references the same URI.
     */
    public static void cleanupOnTerminalJob(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull String jobId,
            @Nullable List<JobInputReference> jobInputs
    ) {
        try {
            JobOutputContract.cleanupJobStaging(context, jobId);
            JobInputReference.cleanupJobInputs(context, jobId);
            JobOutputContract.cleanupTempPublishingFiles(JobOutputContract.getJobFinalDir(context, jobId));
            releaseUnusedSafPermissions(context, repository, jobId, jobInputs);
        } catch (Exception e) {
            SafeLog.w(TAG, "Non-fatal error during terminal job cleanup");
        }
    }

    public static void releaseUnusedSafPermissions(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull String finishedJobId,
            @Nullable List<JobInputReference> finishedJobInputs
    ) {
        if (finishedJobInputs == null || finishedJobInputs.isEmpty()) {
            return;
        }
        synchronized (PERMISSION_LOCK) {
            Set<String> activeUriStrings = new HashSet<>();
            List<ProcessingJobEntity> activeJobs = repository.getActiveJobsSync();
            for (ProcessingJobEntity active : activeJobs) {
                if (active == null || finishedJobId.equals(active.getJobId())) {
                    continue;
                }
                List<JobInputReference> activeInputs = JobInputReference.fromJson(active.getInputReferencesJson());
                for (JobInputReference ref : activeInputs) {
                    if (ref != null && ref.uriString != null && !ref.uriString.isEmpty()) {
                        activeUriStrings.add(ref.uriString);
                    }
                }
            }

            for (JobInputReference ref : finishedJobInputs) {
                if (ref == null || !ref.persistedSafPermission || ref.uriString == null || ref.uriString.isEmpty()) {
                    continue;
                }
                Set<String> reservedOwners = IN_FLIGHT_URI_RESERVATIONS.get(ref.uriString);
                boolean hasInFlightReservation = reservedOwners != null && !reservedOwners.isEmpty();
                if (!hasInFlightReservation && !activeUriStrings.contains(ref.uriString)) {
                    try {
                        Uri uri = Uri.parse(ref.uriString);
                        PermissionReleaseDelegate delegate = testReleaseDelegate;
                        if (delegate != null) {
                            delegate.release(context, uri);
                        } else {
                            SafUriPermissionHelper.releasePersistableReadPermission(context, uri);
                        }
                    } catch (Exception e) {
                        SafeLog.w(TAG, "Unable to release SAF permission for finished job");
                    }
                }
            }
        }
    }

    /**
     * Idempotent, race-safe sweep of job_staging, job_inputs, and job_outputs temp artifacts.
     * - Never deletes files belonging to QUEUED or RUNNING jobs.
     * - Never deletes valid published final outputs for COMPLETED jobs.
     * - Deletes orphaned directories only when older than {@code orphanMinAgeMs}.
     */
    public static void cleanupAbandonedFiles(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            long orphanMinAgeMs
    ) {
        long now = System.currentTimeMillis();
        cleanupDirectorySet(new File(context.getCacheDir(), "job_staging"), repository, orphanMinAgeMs, now, false);
        cleanupDirectorySet(new File(context.getFilesDir(), "job_inputs"), repository, orphanMinAgeMs, now, false);
        cleanupDirectorySet(new File(context.getFilesDir(), "job_outputs"), repository, orphanMinAgeMs, now, true);
        cleanupDirectorySet(new File(context.getFilesDir(), "generated_pdfs/jobs"), repository, orphanMinAgeMs, now, true);
    }

    private static void cleanupDirectorySet(
            @NonNull File rootDir,
            @NonNull ProcessingJobRepository repository,
            long orphanMinAgeMs,
            long nowMs,
            boolean isFinalOutputRoot
    ) {
        if (!rootDir.exists() || !rootDir.isDirectory()) {
            return;
        }
        File[] children = rootDir.listFiles();
        if (children == null) {
            return;
        }
        for (File jobDir : children) {
            if (!jobDir.isDirectory()) {
                continue;
            }
            String jobId = jobDir.getName();
            ProcessingJobEntity job = repository.getByIdSync(jobId);

            if (job != null && !job.isTerminal()) {
                // Never touch files belonging to QUEUED or RUNNING jobs
                continue;
            }

            if (job == null) {
                // Orphaned directory with no Room record: respect age threshold to avoid staging races
                long age = nowMs - jobDir.lastModified();
                if (age < orphanMinAgeMs) {
                    continue;
                }
                deleteRecursive(jobDir);
                continue;
            }

            if (isFinalOutputRoot) {
                // Preserve valid published outputs for COMPLETED jobs; clean only temp publishing artifacts
                JobOutputContract.cleanupTempPublishingFiles(jobDir);
                if (!ProcessingJobEntity.STATUS_COMPLETED.equals(job.getStatus())) {
                    deleteRecursive(jobDir);
                }
            } else {
                // Terminal job: staging and input copies are no longer needed
                deleteRecursive(jobDir);
            }
        }
    }

    private static void deleteRecursive(@Nullable File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
