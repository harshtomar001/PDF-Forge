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
    private static final Object SHARED_TEMP_CLEANUP_LOCK = new Object();
    private static final Map<String, Set<String>> IN_FLIGHT_URI_RESERVATIONS = new HashMap<>();
    private static final Set<String> IN_FLIGHT_JOB_REGISTRATIONS = new HashSet<>();
    private static final Map<String, Integer> PROTECTED_SHARED_TEMP_REF_COUNTS = new HashMap<>();

    public interface PermissionReleaseDelegate {
        boolean release(@NonNull Context context, @NonNull Uri uri);
    }

    public interface ActiveJobStore {
        @NonNull
        List<ProcessingJobEntity> getActiveJobsSync();

        @Nullable
        ProcessingJobEntity getByIdSync(@NonNull String jobId);

        boolean insertJobSync(@NonNull ProcessingJobEntity entity);
    }

    @androidx.annotation.VisibleForTesting
    public interface CleanupTestHook {
        void beforeSharedTempDeletion();
    }

    private static volatile PermissionReleaseDelegate testReleaseDelegate;
    private static volatile CleanupTestHook testCleanupHook;

    private JobStorageLifecycleManager() {
    }

    @androidx.annotation.VisibleForTesting
    public static void setPermissionReleaseDelegateForTest(@Nullable PermissionReleaseDelegate delegate) {
        testReleaseDelegate = delegate;
    }

    @androidx.annotation.VisibleForTesting
    public static void setCleanupTestHookForTest(@Nullable CleanupTestHook hook) {
        testCleanupHook = hook;
    }

    /**
     * Marks a job ID as in-flight before Room insertion (e.g. during async SAF input staging)
     * so shared temporary-file cleanup cannot race with job startup.
     */
    public static void beginInFlightJobRegistration(@NonNull String jobId) {
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            IN_FLIGHT_JOB_REGISTRATIONS.add(jobId);
        }
    }

    /**
     * Clears an in-flight job registration after Room insertion (QUEUED) or failure cleanup.
     */
    public static void endInFlightJobRegistration(@NonNull String jobId) {
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            IN_FLIGHT_JOB_REGISTRATIONS.remove(jobId);
        }
    }

    /**
     * Atomically creates a temporary file and registers a protection reference count under
     * {@code SHARED_TEMP_CLEANUP_LOCK}, eliminating any creation-to-registration window.
     */
    @NonNull
    public static File createProtectedTempFile(
            @NonNull String prefix,
            @NonNull String suffix,
            @NonNull File directory
    ) throws java.io.IOException {
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            File file = File.createTempFile(prefix, suffix, directory);
            String path = file.getAbsolutePath();
            Integer count = PROTECTED_SHARED_TEMP_REF_COUNTS.get(path);
            PROTECTED_SHARED_TEMP_REF_COUNTS.put(path, (count != null ? count : 0) + 1);
            return file;
        }
    }

    /**
     * Registers a shared temporary file as actively owned under {@code SHARED_TEMP_CLEANUP_LOCK}
     * using reference counting so overlapping consumers cannot prematurely release protection.
     */
    public static void registerProtectedSharedTempFile(@Nullable File file) {
        if (file == null) return;
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            String path = file.getAbsolutePath();
            Integer count = PROTECTED_SHARED_TEMP_REF_COUNTS.get(path);
            PROTECTED_SHARED_TEMP_REF_COUNTS.put(path, (count != null ? count : 0) + 1);
        }
    }

    /**
     * Releases one ownership reference for a shared temporary file after its consumer has
     * finished and deleted it. Removes the path completely once the count reaches zero.
     */
    public static void unregisterProtectedSharedTempFile(@Nullable File file) {
        if (file == null) return;
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            String path = file.getAbsolutePath();
            Integer count = PROTECTED_SHARED_TEMP_REF_COUNTS.get(path);
            if (count == null) {
                return;
            }
            if (count <= 1) {
                PROTECTED_SHARED_TEMP_REF_COUNTS.remove(path);
            } else {
                PROTECTED_SHARED_TEMP_REF_COUNTS.put(path, count - 1);
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    public static int getProtectedSharedTempPathCountForTest() {
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            return PROTECTED_SHARED_TEMP_REF_COUNTS.size();
        }
    }

    /**
     * Atomically checks for an existing job and inserts a new QUEUED job into Room under
     * {@code SHARED_TEMP_CLEANUP_LOCK}, preventing TOCTOU races with shared-temp cleanup.
     */
    public static boolean insertJobIfAbsentUnderLock(
            @NonNull ProcessingJobRepository repository,
            @NonNull ProcessingJobEntity entity
    ) {
        return insertJobIfAbsentUnderLock(new ActiveJobStore() {
            @NonNull
            @Override
            public List<ProcessingJobEntity> getActiveJobsSync() {
                return repository.getActiveJobsSync();
            }

            @Nullable
            @Override
            public ProcessingJobEntity getByIdSync(@NonNull String jobId) {
                return repository.getByIdSync(jobId);
            }

            @Override
            public boolean insertJobSync(@NonNull ProcessingJobEntity job) {
                return repository.insertSync(job);
            }
        }, entity);
    }

    @androidx.annotation.VisibleForTesting
    public static boolean insertJobIfAbsentUnderLock(
            @NonNull ActiveJobStore store,
            @NonNull ProcessingJobEntity entity
    ) {
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            if (store.getByIdSync(entity.getJobId()) != null) {
                return false;
            }
            return store.insertJobSync(entity);
        }
    }

    /**
     * Executes an action under {@code SHARED_TEMP_CLEANUP_LOCK} (for coordinated lifecycle ops/tests).
     */
    public static void runWithSharedTempCleanupLock(@NonNull Runnable action) {
        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            action.run();
        }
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
        Set<String> downloadedPaths = new HashSet<>(
                com.harsh.pdfstudio.storage.AppStorageManager.getDownloadedPathSet(context)
        );
        ActiveJobStore store = new ActiveJobStore() {
            @NonNull
            @Override
            public List<ProcessingJobEntity> getActiveJobsSync() {
                return repository.getActiveJobsSync();
            }

            @Nullable
            @Override
            public ProcessingJobEntity getByIdSync(@NonNull String jobId) {
                return repository.getByIdSync(jobId);
            }

            @Override
            public boolean insertJobSync(@NonNull ProcessingJobEntity entity) {
                return repository.insertSync(entity);
            }
        };
        cleanupAbandonedFilesInternal(
                context.getCacheDir(),
                context.getFilesDir(),
                context.getPackageName(),
                downloadedPaths,
                store,
                orphanMinAgeMs
        );
    }

    @androidx.annotation.VisibleForTesting
    public static void cleanupAbandonedFilesInternal(
            @NonNull File cacheDir,
            @NonNull File filesDir,
            @NonNull String packageName,
            @NonNull Set<String> downloadedPaths,
            @NonNull ActiveJobStore store,
            long orphanMinAgeMs
    ) {
        long now = System.currentTimeMillis();
        cleanupDirectorySet(new File(cacheDir, "job_staging"), store, orphanMinAgeMs, now, false);
        cleanupDirectorySet(new File(filesDir, "job_inputs"), store, orphanMinAgeMs, now, false);
        cleanupDirectorySet(new File(filesDir, "job_outputs"), store, orphanMinAgeMs, now, true);
        cleanupDirectorySet(new File(filesDir, "generated_pdfs/jobs"), store, orphanMinAgeMs, now, true);

        synchronized (SHARED_TEMP_CLEANUP_LOCK) {
            if (!IN_FLIGHT_JOB_REGISTRATIONS.isEmpty()) {
                return;
            }
            List<ProcessingJobEntity> activeJobs = store.getActiveJobsSync();
            if (activeJobs != null && !activeJobs.isEmpty()) {
                // Shared temp directories (raw cacheDir prefixes, shared_cache/, etc.) do not
                // encode per-job ownership in filenames. Skip sweeping them while any QUEUED or
                // RUNNING job exists so long-running jobs cannot lose active intermediates.
                return;
            }

            CleanupTestHook hook = testCleanupHook;
            if (hook != null) {
                hook.beforeSharedTempDeletion();
            }

            Set<String> protectedPaths = new HashSet<>(downloadedPaths);
            protectedPaths.addAll(PROTECTED_SHARED_TEMP_REF_COUNTS.keySet());
            cleanupAgedRawCacheTempFiles(cacheDir, orphanMinAgeMs, now, protectedPaths);
            String[] tempSubdirs = new String[]{
                    "shared_cache",
                    "editor_preview",
                    "editor_exports",
                    "ocr_camera",
                    "ocr_exports",
                    packageName
            };
            for (String sub : tempSubdirs) {
                cleanupAgedTempSubdir(new File(cacheDir, sub), orphanMinAgeMs, now, protectedPaths);
            }
        }
    }

    private static void cleanupAgedRawCacheTempFiles(
            @NonNull File cacheDir,
            long orphanMinAgeMs,
            long nowMs,
            @NonNull Set<String> downloadedPaths
    ) {
        if (!cacheDir.exists() || !cacheDir.isDirectory()) return;
        File[] files = cacheDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            boolean isKnownTemp = name.startsWith("cmp_in_")
                    || name.startsWith("input_")
                    || name.startsWith("sec_chk_")
                    || name.startsWith("lock_src_")
                    || name.startsWith("unlock_src_")
                    || name.startsWith("rotated_view_")
                    || name.startsWith("temp_input_");
            if (!isKnownTemp) continue;
            if (downloadedPaths.contains(f.getAbsolutePath())) continue;
            if (nowMs - f.lastModified() >= orphanMinAgeMs) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private static void cleanupAgedTempSubdir(
            @NonNull File dir,
            long orphanMinAgeMs,
            long nowMs,
            @NonNull Set<String> downloadedPaths
    ) {
        if (!dir.exists() || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!f.isFile()) continue;
            if (downloadedPaths.contains(f.getAbsolutePath())) continue;
            if (nowMs - f.lastModified() >= orphanMinAgeMs) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private static void cleanupDirectorySet(
            @NonNull File rootDir,
            @NonNull ActiveJobStore store,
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
            ProcessingJobEntity job = store.getByIdSync(jobId);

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
