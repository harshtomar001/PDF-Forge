package com.harsh.pdfstudio.storage;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;


public class AppStorageManager {

    private static final String GENERATED_PDFS_DIR = "generated_pdfs";
    private static final String DOWNLOADED_PREFS = "app_storage_downloaded_pdfs";
    private static final String KEY_DOWNLOADED_PATHS = "downloaded_paths";
    private static final String KEY_URI_PATH_PREFIX = "uri_path:";
    private static final String LEGACY_MERGE_TEMP_DIR = "merge_pdf";
    private static final String JOB_OUTPUTS_DIR = "job_outputs";
    private static final String JOB_INPUTS_DIR = "job_inputs";
    private static final String JOB_STAGING_DIR = "job_staging";

    public static final long AUTO_CLEANUP_MAX_AGE_MILLIS = TimeUnit.HOURS.toMillis(2);

    private final Context appContext;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public AppStorageManager(Context context) {
        this.appContext = context.getApplicationContext();
    }


    public static class StorageBreakdown {
        public final long pdfBytes;
        public final long cacheBytes;
        public final long otherBytes;

        public StorageBreakdown(long pdfBytes, long cacheBytes, long otherBytes) {
            this.pdfBytes = pdfBytes;
            this.cacheBytes = cacheBytes;
            this.otherBytes = otherBytes;
        }

        public long getTotalBytes() {
            return pdfBytes + cacheBytes + otherBytes;
        }

        public float percentageOf(long part) {
            long total = getTotalBytes();
            if (total <= 0L) return 0f;
            return (float) (part * 100.0 / total);
        }

    }

    public interface BreakdownCallback {
        void onResult(StorageBreakdown breakdown);
    }

    public interface ClearCallback {
        void onResult(boolean success);
    }

    public interface CleanupCallback {
        void onResult(int deletedCount);
    }

    private static File generatedPdfsDir(Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), GENERATED_PDFS_DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private File generatedPdfsDir() {
        return generatedPdfsDir(appContext);
    }

    public static File getDownloadedToolDir(Context context, String toolSource) {
        String folderName = sanitizeToolFolderName(toolSource);
        File base = new File(context.getApplicationContext().getFilesDir(), GENERATED_PDFS_DIR);
        File toolDir = new File(base, folderName);
        if (!toolDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            toolDir.mkdirs();
        }
        return toolDir;
    }

    public static File createDownloadedPdfFile(Context context, String toolSource, String fileName) {
        File toolDir = getDownloadedToolDir(context, toolSource);
        String safeName = (fileName == null || fileName.trim().isEmpty())
                ? com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("document_")
                : fileName.trim().replace('/', '_').replace('\\', '_');
        if (!safeName.toLowerCase(Locale.US).endsWith(".pdf")) {
            safeName = safeName + ".pdf";
        }
        return new File(toolDir, safeName);
    }

    public static void markDownloadedPdf(Context context, File file) {
        if (context == null || file == null) return;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(DOWNLOADED_PREFS, Context.MODE_PRIVATE);
        Set<String> existing = prefs.getStringSet(KEY_DOWNLOADED_PATHS, null);
        Set<String> updated = existing != null ? new HashSet<>(existing) : new HashSet<>();
        updated.add(file.getAbsolutePath());
        prefs.edit().putStringSet(KEY_DOWNLOADED_PATHS, updated).apply();
    }

    public static Set<String> getDownloadedPathSet(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(DOWNLOADED_PREFS, Context.MODE_PRIVATE);
        Set<String> stored = prefs.getStringSet(KEY_DOWNLOADED_PATHS, null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    private static void saveDownloadedPathSet(Context context, Set<String> paths) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(DOWNLOADED_PREFS, Context.MODE_PRIVATE);
        prefs.edit().putStringSet(KEY_DOWNLOADED_PATHS, paths).apply();
    }

    private static String sanitizeToolFolderName(String toolSource) {
        if (toolSource == null || toolSource.trim().isEmpty()) {
            return "PDF Document";
        }
        return toolSource.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private long sumDownloadedBytes(File dir, Set<String> downloadedPaths, boolean countMarked) {
        if (dir == null || !dir.exists()) return 0L;
        if (dir.isFile()) {
            boolean isMarked = downloadedPaths.contains(dir.getAbsolutePath());
            return (isMarked == countMarked) ? dir.length() : 0L;
        }
        long total = 0L;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                total += sumDownloadedBytes(child, downloadedPaths, countMarked);
            }
        }
        return total;
    }

    private static boolean deleteGeneratedDirByMark(
            File dir,
            Set<String> downloadedPaths,
            boolean deleteMarked
    ) {
        if (dir == null || !dir.exists()) return true;
        boolean success = true;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    success = deleteGeneratedDirByMark(child, downloadedPaths, deleteMarked) && success;
                    File[] remaining = child.listFiles();
                    if (remaining == null || remaining.length == 0) {
                        //noinspection ResultOfMethodCallIgnored
                        child.delete();
                    }
                } else {
                    String path = child.getAbsolutePath();
                    boolean isMarked = downloadedPaths.contains(path);
                    if (isMarked == deleteMarked) {
                        if (child.delete()) {
                            downloadedPaths.remove(path);
                        } else {
                            success = false;
                        }
                    }
                }
            }
        }
        return success;
    }

    private File legacyMergeTempDir() {
        return new File(generatedPdfsDir(), LEGACY_MERGE_TEMP_DIR);
    }

    private File jobOutputsDir() {
        return new File(appContext.getFilesDir(), JOB_OUTPUTS_DIR);
    }

    private File jobInputsDir() {
        return new File(appContext.getFilesDir(), JOB_INPUTS_DIR);
    }

    @androidx.annotation.Nullable
    private Set<String> tryGetActiveJobIds() {
        Set<String> activeIds = new HashSet<>();
        try {
            List<ProcessingJobEntity> active =
                    ProcessingJobRepository.getInstance(appContext).getActiveJobsSync();
            if (active == null) {
                return null;
            }
            for (ProcessingJobEntity job : active) {
                if (job != null && job.getJobId() != null) {
                    activeIds.add(job.getJobId());
                }
            }
            return activeIds;
        } catch (Throwable t) {
            return null;
        }
    }

    public static void markDownloadedByUri(Context context, android.net.Uri uri) {
        markDownloadedByUri(context, uri, null);
    }

    public static void markDownloadedByUri(
            Context context,
            android.net.Uri sourceUri,
            android.net.Uri historyDownloadUri
    ) {
        if (context == null || sourceUri == null) return;
        File resolved = resolveAppPrivateFile(context, sourceUri);
        if (resolved != null && resolved.exists() && resolved.isFile()) {
            markDownloadedPdf(context, resolved);
            if (historyDownloadUri != null) {
                SharedPreferences prefs = context.getApplicationContext()
                        .getSharedPreferences(DOWNLOADED_PREFS, Context.MODE_PRIVATE);
                prefs.edit()
                        .putString(KEY_URI_PATH_PREFIX + historyDownloadUri.toString(), resolved.getAbsolutePath())
                        .apply();
            }
        }
    }

    public static void deleteDownloadedByHistoryUri(Context context, String historyUriString) {
        if (context == null || historyUriString == null || historyUriString.trim().isEmpty()) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        SharedPreferences prefs = appCtx.getSharedPreferences(DOWNLOADED_PREFS, Context.MODE_PRIVATE);
        String mappedPath = prefs.getString(KEY_URI_PATH_PREFIX + historyUriString, null);
        File target = null;
        if (mappedPath != null && !mappedPath.isEmpty()) {
            target = new File(mappedPath);
        } else {
            try {
                target = resolveAppPrivateFile(appCtx, android.net.Uri.parse(historyUriString));
            } catch (Exception ignored) {
            }
        }

        Set<String> downloadedPaths = getDownloadedPathSet(appCtx);
        if (target != null && target.exists() && target.isFile()) {
            String absPath = target.getAbsolutePath();
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            downloadedPaths.remove(absPath);
        } else if (mappedPath != null) {
            downloadedPaths.remove(mappedPath);
        }
        saveDownloadedPathSet(appCtx, downloadedPaths);
        prefs.edit().remove(KEY_URI_PATH_PREFIX + historyUriString).apply();
    }

    public static void deleteAllDownloadedPdfs(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        Set<String> downloadedPaths = getDownloadedPathSet(appCtx);
        deleteGeneratedDirByMark(generatedPdfsDir(appCtx), downloadedPaths, true);
        deleteGeneratedDirByMark(appCtx.getCacheDir(), downloadedPaths, true);
        downloadedPaths.clear();
        saveDownloadedPathSet(appCtx, downloadedPaths);
        SharedPreferences prefs = appCtx.getSharedPreferences(DOWNLOADED_PREFS, Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
    }

    @androidx.annotation.VisibleForTesting
    public static File resolveAppPrivateFile(Context context, android.net.Uri uri) {
        if (context == null || uri == null) {
            return null;
        }
        Context appCtx = context.getApplicationContext();
        String scheme = uri.getScheme();
        if ("file".equalsIgnoreCase(scheme) && uri.getPath() != null) {
            return new File(uri.getPath());
        }
        if ("content".equalsIgnoreCase(scheme)
                && (appCtx.getPackageName() + ".provider").equals(uri.getAuthority())) {
            java.util.List<String> segments = uri.getPathSegments();
            if (segments != null && segments.size() >= 2) {
                String root = segments.get(0);
                StringBuilder rel = new StringBuilder();
                for (int i = 1; i < segments.size(); i++) {
                    String seg = segments.get(i);
                    if (seg == null || seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) {
                        return null;
                    }
                    if (i > 1) rel.append(File.separatorChar);
                    rel.append(seg);
                }
                String relPath = rel.toString();
                if (relPath.isEmpty()) {
                    return null;
                }
                File rootDir = resolveConfiguredRootDir(appCtx, root);
                if (rootDir == null) {
                    return null;
                }
                File target = new File(rootDir, relPath);
                try {
                    String rootCanon = rootDir.getCanonicalPath();
                    String targetCanon = target.getCanonicalPath();
                    if (!targetCanon.startsWith(rootCanon + File.separator)) {
                        return null;
                    }
                    return target;
                } catch (java.io.IOException e) {
                    return null;
                }
            }
        }
        return null;
    }

    private static File resolveConfiguredRootDir(Context appCtx, String root) {
        if (root == null) return null;
        File ext = appCtx.getExternalFilesDir(null);
        switch (root) {
            case "generated_pdfs":
                return new File(appCtx.getFilesDir(), GENERATED_PDFS_DIR);
            case "job_outputs":
                return new File(appCtx.getFilesDir(), JOB_OUTPUTS_DIR);
            case "pdfstudio_exports":
                return ext != null ? new File(ext, "PDFStudio") : null;
            case "converted_images":
                return ext != null ? new File(ext, "ConvertedImages") : null;
            case "shared_cache":
                return new File(appCtx.getCacheDir(), "shared_cache");
            case "ocr_camera":
                return new File(appCtx.getCacheDir(), "ocr_camera");
            case "ocr_exports":
                return new File(appCtx.getCacheDir(), "ocr_exports");
            case "extract_cache":
                return new File(appCtx.getCacheDir(), appCtx.getPackageName());
            case "editor_preview":
                return new File(appCtx.getCacheDir(), "editor_preview");
            case "editor_exports":
                return new File(appCtx.getCacheDir(), "editor_exports");
            case "cache":
                return appCtx.getCacheDir();
            case "external_files":
                return ext;
            default:
                return null;
        }
    }

    private boolean deleteCacheDirExceptMarked(
            File dir,
            Set<String> activeJobIds,
            Set<String> downloadedPaths
    ) {
        if (dir == null || !dir.exists()) return true;
        boolean success = true;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (JOB_STAGING_DIR.equals(child.getName())) {
                    success = deleteDirContentsExceptActiveJobs(child, activeJobIds) && success;
                } else if (child.isDirectory()) {
                    success = deleteCacheDirExceptMarked(child, activeJobIds, downloadedPaths) && success;
                    File[] rem = child.listFiles();
                    if (rem == null || rem.length == 0) {
                        //noinspection ResultOfMethodCallIgnored
                        child.delete();
                    }
                } else if (!downloadedPaths.contains(child.getAbsolutePath())) {
                    success = child.delete() && success;
                }
            }
        }
        return success;
    }

    private boolean deleteNonCompletedJobOutputs(
            File dir,
            Set<String> activeJobIds,
            Set<String> downloadedPaths
    ) {
        if (dir == null || !dir.exists()) return true;
        boolean success = true;
        File[] children = dir.listFiles();
        if (children == null) return true;
        com.harsh.pdfstudio.data.repository.ProcessingJobRepository repo =
                com.harsh.pdfstudio.data.repository.ProcessingJobRepository.getInstance(appContext);
        for (File child : children) {
            if (!child.isDirectory()) {
                continue;
            }
            String jobId = child.getName();
            if (activeJobIds.contains(jobId)) {
                continue;
            }
            com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity job;
            try {
                job = repo.getByIdSync(jobId);
            } catch (Throwable t) {
                // Fail safely: never delete a job output directory when Room state is unavailable
                success = false;
                continue;
            }
            if (job != null && (com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity.STATUS_COMPLETED.equals(job.getStatus())
                    || !job.isTerminal())) {
                // Preserve COMPLETED, QUEUED, and RUNNING job outputs during Clear Cache
                continue;
            }
            if (containsMarkedFile(child, downloadedPaths)) {
                continue;
            }
            success = deleteRecursively(child) && success;
        }
        return success;
    }

    private boolean deleteGeneratedPdfsCachePreservingJobs(
            File genDir,
            Set<String> activeJobIds,
            Set<String> downloadedPaths
    ) {
        if (genDir == null || !genDir.exists()) return true;
        boolean success = true;
        File[] children = genDir.listFiles();
        if (children == null) return true;
        for (File child : children) {
            if (child.isDirectory() && "jobs".equals(child.getName())) {
                success = deleteNonCompletedJobOutputs(child, activeJobIds, downloadedPaths) && success;
            } else if (child.isDirectory()) {
                success = deleteGeneratedDirByMark(child, downloadedPaths, false) && success;
                File[] remaining = child.listFiles();
                if (remaining == null || remaining.length == 0) {
                    //noinspection ResultOfMethodCallIgnored
                    child.delete();
                }
            } else {
                String path = child.getAbsolutePath();
                if (!downloadedPaths.contains(path)) {
                    if (!child.delete()) {
                        success = false;
                    }
                }
            }
        }
        return success;
    }

    private boolean containsMarkedFile(File file, Set<String> downloadedPaths) {
        if (file == null || !file.exists() || downloadedPaths.isEmpty()) return false;
        if (file.isFile()) return downloadedPaths.contains(file.getAbsolutePath());
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                if (containsMarkedFile(child, downloadedPaths)) return true;
            }
        }
        return false;
    }

    private boolean deleteDirContentsExceptActiveJobs(File dir, Set<String> activeJobIds) {
        if (dir == null || !dir.exists()) return true;
        boolean success = true;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (activeJobIds.contains(child.getName())) {
                    continue;
                }
                success = deleteRecursively(child) && success;
            }
        }
        return success;
    }


    private long directorySize(File file) {

        if (file == null || !file.exists()) return 0L;

        if (file.isFile()) return file.length();

        long size = 0L;

        File[] children = file.listFiles();

        if (children != null) {

            for (File child : children) {

                size += directorySize(child);

            }

        }

        return size;

    }

    private long sumPreservedCompletedJobOutputBytes(File dir) {
        if (dir == null || !dir.exists()) return 0L;
        File[] children = dir.listFiles();
        if (children == null) return 0L;
        com.harsh.pdfstudio.data.repository.ProcessingJobRepository repo =
                com.harsh.pdfstudio.data.repository.ProcessingJobRepository.getInstance(appContext);
        long total = 0L;
        for (File child : children) {
            if (!child.isDirectory()) continue;
            try {
                com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity job =
                        repo.getByIdSync(child.getName());
                if (job != null && com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity.STATUS_COMPLETED.equals(job.getStatus())) {
                    total += directorySize(child);
                }
            } catch (Throwable ignored) {
            }
        }
        return total;
    }


    public void calculateBreakdown(final BreakdownCallback callback) {

        ioExecutor.execute(() -> {

            Set<String> downloadedPaths = getDownloadedPathSet(appContext);
            File genDir = generatedPdfsDir();
            long genPdfsTotal = directorySize(genDir);
            long genMarkedBytes = sumDownloadedBytes(genDir, downloadedPaths, true);
            long unmarkedGenBytes = Math.max(genPdfsTotal - genMarkedBytes, 0L);

            File cacheDir = appContext.getCacheDir();
            long cacheTotal = directorySize(cacheDir);
            long cacheMarkedBytes = sumDownloadedBytes(cacheDir, downloadedPaths, true);
            long unmarkedCacheBytes = Math.max(cacheTotal - cacheMarkedBytes, 0L);

            File extDir = appContext.getExternalFilesDir(null);
            long externalFilesBytes = directorySize(extDir);
            long extMarkedBytes = sumDownloadedBytes(extDir, downloadedPaths, true);
            long unmarkedExternalBytes = Math.max(externalFilesBytes - extMarkedBytes, 0L);

            long jobOutputsBytes = directorySize(jobOutputsDir());
            long preservedCompletedJobBytes = sumPreservedCompletedJobOutputBytes(jobOutputsDir());
            long clearableJobOutputsBytes = Math.max(jobOutputsBytes - preservedCompletedJobBytes, 0L);

            long pdfBytes = genMarkedBytes + cacheMarkedBytes + extMarkedBytes + preservedCompletedJobBytes;

            long jobInputsBytes = directorySize(jobInputsDir());

            // Clearable cache = unmarked temp/cache files + non-completed job artifacts.
            long cacheBytes = unmarkedCacheBytes
                    + clearableJobOutputsBytes
                    + jobInputsBytes
                    + unmarkedGenBytes
                    + unmarkedExternalBytes;

            // "Other app data" = app-private data excluding generated_pdfs, job_outputs, job_inputs
            // (e.g. databases, preferences, downloaded fonts/models, noBackupFilesDir).
            long filesDirTotal = directorySize(appContext.getFilesDir());
            long filesDirOther = Math.max(
                    filesDirTotal - genPdfsTotal - jobOutputsBytes - jobInputsBytes,
                    0L
            );
            long noBackupDir = directorySize(appContext.getNoBackupFilesDir());
            long otherBytes = filesDirOther + noBackupDir;

            final StorageBreakdown breakdown = new StorageBreakdown(pdfBytes, cacheBytes, otherBytes);

            mainHandler.post(() -> callback.onResult(breakdown));

        });
    }


    public void clearSelectedStorage(
            boolean clearGeneratedPdfs,
            boolean clearCache,
            boolean clearOther,
            final ClearCallback callback
    ) {

        ioExecutor.execute(() -> {

            boolean success = true;
            Set<String> activeJobIds = clearCache ? tryGetActiveJobIds() : new HashSet<>();
            Set<String> downloadedPaths = getDownloadedPathSet(appContext);

            if (clearGeneratedPdfs) {
                success = deleteGeneratedDirByMark(generatedPdfsDir(), downloadedPaths, true) && success;
                success = deleteGeneratedDirByMark(appContext.getCacheDir(), downloadedPaths, true) && success;
                success = deleteGeneratedDirByMark(appContext.getExternalFilesDir(null), downloadedPaths, true) && success;
                saveDownloadedPathSet(appContext, downloadedPaths);
                try {
                    com.harsh.pdfstudio.data.local.PdfForgeDatabase
                            .getInstance(appContext)
                            .recentFileDao()
                            .clearAll();
                } catch (Exception ignored) {
                }
            }

            if (clearCache) {
                if (activeJobIds != null) {
                    success = deleteCacheDirExceptMarked(appContext.getCacheDir(), activeJobIds, downloadedPaths) && success;
                    success = deleteNonCompletedJobOutputs(jobOutputsDir(), activeJobIds, downloadedPaths) && success;
                    success = deleteDirContentsExceptActiveJobs(jobInputsDir(), activeJobIds) && success;
                    success = deleteGeneratedPdfsCachePreservingJobs(generatedPdfsDir(), activeJobIds, downloadedPaths) && success;
                    success = deleteCacheDirExceptMarked(appContext.getExternalFilesDir(null), activeJobIds, downloadedPaths) && success;
                } else {
                    // Fail safely if Room active-job state cannot be read: clean only un-marked raw cacheDir
                    // and un-marked non-job generated files, without deleting job output/input directories.
                    success = false;
                }
            }

            if (clearOther) {

                // Clear everything in filesDir except generated_pdfs, job_outputs, and job_inputs
                File filesDir = appContext.getFilesDir();

                File[] children = filesDir.listFiles();

                if (children != null) {

                    for (File child : children) {
                        String name = child.getName();
                        if (GENERATED_PDFS_DIR.equals(name)
                                || JOB_OUTPUTS_DIR.equals(name)
                                || JOB_INPUTS_DIR.equals(name)) {
                            continue;
                        }

                        success = deleteRecursively(child) && success;
                    }
                }

                // Clear no-backup files
                success = deleteContentsOf(
                        appContext.getNoBackupFilesDir()
                ) && success;
            }

            final boolean result = success;

            if (callback != null) {
                mainHandler.post(() -> callback.onResult(result));
            }
        });
    }


    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> ACTIVE_FILE_LOCKS =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void acquireFileLock(Context context, android.net.Uri uri) {
        File f = resolveAppPrivateFile(context, uri);
        if (f != null) {
            acquireFileLock(f.getAbsolutePath());
        }
    }

    public static void releaseFileLock(Context context, android.net.Uri uri) {
        File f = resolveAppPrivateFile(context, uri);
        if (f != null) {
            releaseFileLock(f.getAbsolutePath());
        }
    }

    public static void acquireFileLock(String absPath) {
        if (absPath == null) return;
        ACTIVE_FILE_LOCKS.merge(absPath, 1, Integer::sum);
    }

    public static void releaseFileLock(String absPath) {
        if (absPath == null) return;
        ACTIVE_FILE_LOCKS.computeIfPresent(absPath, (k, v) -> v <= 1 ? null : v - 1);
    }

    public static boolean isFileLockedForCleanup(String absPath) {
        return absPath != null && ACTIVE_FILE_LOCKS.containsKey(absPath);
    }

    public void runAutomaticCleanup(long maxAgeMillis, final CleanupCallback callback) {

        ioExecutor.execute(() -> {
            com.harsh.pdfstudio.managers.SettingsManager settings =
                    new com.harsh.pdfstudio.managers.SettingsManager(appContext);
            if (!settings.isAutomaticCleanupEnabled()) {
                if (callback != null) {
                    mainHandler.post(() -> callback.onResult(0));
                }
                return;
            }

            long now = System.currentTimeMillis();
            Set<String> downloadedPaths = getDownloadedPathSet(appContext);
            Set<String> activeJobIds = tryGetActiveJobIds();

            int deletedCount = 0;
            deletedCount += cleanupExpiredUnsavedFiles(
                    generatedPdfsDir(), now, maxAgeMillis, downloadedPaths, activeJobIds);
            deletedCount += cleanupExpiredUnsavedFiles(
                    appContext.getCacheDir(), now, maxAgeMillis, downloadedPaths, activeJobIds);

            final int result = deletedCount;

            if (callback != null) {

                mainHandler.post(() -> callback.onResult(result));

            }

        });
    }

    private int cleanupExpiredUnsavedFiles(
            File dir,
            long now,
            long maxAgeMillis,
            Set<String> downloadedPaths,
            @androidx.annotation.Nullable Set<String> activeJobIds
    ) {
        if (dir == null || !dir.exists()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int deleted = 0;
        for (File child : files) {
            String name = child.getName();
            if (child.isDirectory()) {
                if ("jobs".equals(name) || JOB_STAGING_DIR.equals(name)) {
                    if (activeJobIds == null) {
                        continue;
                    }
                    File[] jobDirs = child.listFiles();
                    if (jobDirs != null) {
                        for (File jobDir : jobDirs) {
                            if (activeJobIds.contains(jobDir.getName())) {
                                continue;
                            }
                            deleted += cleanupExpiredUnsavedFiles(
                                    jobDir, now, maxAgeMillis, downloadedPaths, activeJobIds);
                        }
                    }
                } else {
                    deleted += cleanupExpiredUnsavedFiles(
                            child, now, maxAgeMillis, downloadedPaths, activeJobIds);
                }
            } else if (child.isFile()) {
                String path = child.getAbsolutePath();
                long age = now - child.lastModified();
                if (age >= maxAgeMillis
                        && !downloadedPaths.contains(path)
                        && !isFileLockedForCleanup(path)) {
                    if (child.delete()) {
                        deleted++;
                    }
                }
            }
        }
        return deleted;
    }

    public void runAutomaticCleanup(CleanupCallback callback) {

        runAutomaticCleanup(AUTO_CLEANUP_MAX_AGE_MILLIS, callback);

    }

    private boolean deleteContentsOf(File dir) {

        if (dir == null || !dir.exists()) return true;

        boolean success = true;

        File[] children = dir.listFiles();

        if (children != null) {

            for (File child : children) {

                success = deleteRecursively(child) && success;

            }

        }

        return success;

    }

    private boolean deleteRecursively(File file) {

        if (file.isDirectory()) {

            File[] children = file.listFiles();

            if (children != null) {

                for (File child : children) {

                    deleteRecursively(child);

                }
            }
        }
        return file.delete();
    }

    public String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log(bytes) / Math.log(1024));
        digitGroups = Math.max(0, Math.min(digitGroups, units.length - 1));
        double value = bytes / Math.pow(1024, digitGroups);
        String pattern = digitGroups == 0 ? "%.0f %s" : "%.2f %s";
        return String.format(Locale.US, pattern, value, units[digitGroups]);
    }

    public String formatPercentage(float percentage) {
        return String.format(Locale.US, "%.1f%%", percentage);
    }

    public void shutdown() {
        ioExecutor.shutdown();
    }
}