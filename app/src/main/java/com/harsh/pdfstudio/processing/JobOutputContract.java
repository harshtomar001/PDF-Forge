package com.harsh.pdfstudio.processing;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.utils.Page_Count;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;

/**
 * Defines unique per-job and per-attempt staging paths, PDF integrity validation,
 * atomic same-directory publication, SAF stream publication, crash-recovery reconciliation,
 * and temp-file cleanup.
 */
public final class JobOutputContract {

    public static final String TEMP_PUBLISHING_PREFIX = ".publishing_";
    public static final String TEMP_PUBLISHING_SUFFIX = ".tmp";

    public enum ReconciliationState {
        ALREADY_COMPLETED,
        VALID_PUBLISHED_OUTPUT,
        RECOVERABLE_STAGED_OUTPUT,
        INCOMPLETE_TEMP_OUTPUT,
        MISSING_OR_INVALID_OUTPUT
    }

    private JobOutputContract() {
    }

    @NonNull
    public static File getJobStagingDir(@NonNull Context context, @NonNull String jobId) {
        return new File(context.getCacheDir(), "job_staging/" + jobId);
    }

    @NonNull
    public static File getJobFinalDir(@NonNull Context context, @NonNull String jobId) {
        return new File(context.getFilesDir(), "generated_pdfs/jobs/" + jobId);
    }

    @NonNull
    public static File createAttemptStagingFile(
            @NonNull Context context,
            @NonNull String jobId,
            int attemptNumber,
            @NonNull String extension
    ) throws IOException {
        File dir = getJobStagingDir(context, jobId);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create job staging directory");
        }
        String safeExt = extension.startsWith(".") ? extension : ("." + extension);
        return new File(dir, "attempt_" + attemptNumber + "_" + System.currentTimeMillis() + safeExt);
    }

    public static boolean isValidOutputFile(@Nullable File file) {
        return file != null && file.exists() && file.isFile() && file.length() > 0L;
    }

    /**
     * Validates that {@code file} is non-empty and a readable PDF with at least 1 page.
     */
    public static boolean isValidPublishedPdf(@NonNull Context context, @Nullable File file) {
        if (!isValidOutputFile(file)) {
            return false;
        }
        try {
            return Page_Count.getPdfPageCount(context, Uri.fromFile(file)) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Atomically promotes a non-empty staging file into the job's final output directory
     * using a hidden {@code .publishing_*.tmp} file with fsync + exact byte-length verification
     * before same-directory rename.
     */
    @NonNull
    public static File promoteStagingToFinal(
            @NonNull Context context,
            @NonNull String jobId,
            @NonNull File stagedFile,
            @NonNull String finalFileName
    ) throws IOException {
        return promoteInternal(context, jobId, stagedFile, finalFileName, false);
    }

    /**
     * Atomically promotes a validated PDF staging file into the job's final output directory,
     * rejecting partial or corrupt PDFs before rename.
     */
    @NonNull
    public static File promoteValidatedPdfToFinal(
            @NonNull Context context,
            @NonNull String jobId,
            @NonNull File stagedFile,
            @NonNull String finalFileName
    ) throws IOException {
        return promoteInternal(context, jobId, stagedFile, finalFileName, true);
    }

    @NonNull
    private static File promoteInternal(
            @NonNull Context context,
            @NonNull String jobId,
            @NonNull File stagedFile,
            @NonNull String finalFileName,
            boolean requireValidPdf
    ) throws IOException {
        File finalDir = getJobFinalDir(context, jobId);
        if (!finalDir.exists() && !finalDir.mkdirs()) {
            throw new IOException("Unable to create final output directory");
        }
        File finalFile = new File(finalDir, finalFileName);
        if (requireValidPdf ? isValidPublishedPdf(context, finalFile) : isValidOutputFile(finalFile)) {
            if (!stagedFile.equals(finalFile)) {
                //noinspection ResultOfMethodCallIgnored
                stagedFile.delete();
            }
            return finalFile;
        }

        if (!isValidOutputFile(stagedFile)) {
            throw new IOException("Staged output file is missing or empty");
        }
        if (requireValidPdf && !isValidPublishedPdf(context, stagedFile)) {
            throw new IOException("Staged output failed PDF integrity validation");
        }

        if (finalFile.exists() && !finalFile.delete()) {
            throw new IOException("Unable to remove stale partial output");
        }

        File tempFinal = new File(finalDir, TEMP_PUBLISHING_PREFIX + finalFileName + TEMP_PUBLISHING_SUFFIX);
        if (tempFinal.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tempFinal.delete();
        }

        try {
            long expectedSize = stagedFile.length();
            copyFileWithSync(stagedFile, tempFinal);
            if (!isValidOutputFile(tempFinal) || tempFinal.length() != expectedSize) {
                throw new IOException("Copied output size mismatch");
            }
            if (requireValidPdf && !isValidPublishedPdf(context, tempFinal)) {
                throw new IOException("Copied output failed PDF integrity validation");
            }
            if (!tempFinal.renameTo(finalFile)) {
                throw new IOException("Atomic rename to final output failed");
            }
            //noinspection ResultOfMethodCallIgnored
            stagedFile.delete();
            return finalFile;
        } catch (IOException e) {
            if (tempFinal.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFinal.delete();
            }
            throw e;
        }
    }

    public static final class SafOverwriteRejectedException extends IOException {
        public SafOverwriteRejectedException(@NonNull String message) {
            super(message);
        }
    }

    public static final class SafRenameUnsupportedException extends IOException {
        @NonNull
        public final Uri retainedPendingUri;

        public SafRenameUnsupportedException(@NonNull Uri retainedPendingUri, @NonNull String message) {
            super(message);
            this.retainedPendingUri = retainedPendingUri;
        }
    }

    public interface SafPublishGateway {
        @Nullable
        Uri createDocument(@NonNull Context context, @NonNull Uri parentTreeUri,
                           @NonNull String mimeType, @NonNull String displayName) throws IOException;

        @Nullable
        Uri renameDocument(@NonNull Context context, @NonNull Uri documentUri,
                           @NonNull String displayName) throws IOException;

        boolean deleteOwnTempDocument(@NonNull Context context, @NonNull Uri tempDocumentUri);

        @Nullable
        OutputStream openOutputStream(@NonNull Context context, @NonNull Uri destinationUri) throws IOException;

        /**
         * Returns {@code Boolean.TRUE} if the document exists, {@code Boolean.FALSE} if it
         * definitely does not exist, or {@code null} if existence metadata is unavailable.
         */
        @Nullable
        Boolean documentExists(@NonNull Context context, @NonNull Uri uri);

        /**
         * Returns {@code Boolean.TRUE} if a child named {@code displayName} exists under {@code parentTreeUri},
         * {@code Boolean.FALSE} if it definitely does not exist, or {@code null} if unknown.
         */
        @Nullable
        default Boolean childExists(@NonNull Context context, @NonNull Uri parentTreeUri, @NonNull String displayName) {
            return Boolean.FALSE;
        }

        /**
         * Returns byte size >= 0, or -1L if size is unknown or metadata is unavailable.
         */
        long getDocumentSize(@NonNull Context context, @NonNull Uri uri);

        boolean validatePdfReadBack(@NonNull Context context, @NonNull Uri uri);
    }

    public static final SafPublishGateway DEFAULT_SAF_GATEWAY = new SafPublishGateway() {
        @Nullable
        @Override
        public Uri createDocument(@NonNull Context context, @NonNull Uri parentTreeUri,
                                  @NonNull String mimeType, @NonNull String displayName) throws IOException {
            try {
                return DocumentsContract.createDocument(
                        context.getContentResolver(), parentTreeUri, mimeType, displayName
                );
            } catch (Exception e) {
                throw new IOException("Unable to create SAF document", e);
            }
        }

        @Nullable
        @Override
        public Uri renameDocument(@NonNull Context context, @NonNull Uri documentUri,
                                  @NonNull String displayName) {
            try {
                return DocumentsContract.renameDocument(
                        context.getContentResolver(), documentUri, displayName
                );
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public boolean deleteOwnTempDocument(@NonNull Context context, @NonNull Uri tempDocumentUri) {
            try {
                return DocumentsContract.deleteDocument(context.getContentResolver(), tempDocumentUri);
            } catch (Exception e) {
                return false;
            }
        }

        @Nullable
        @Override
        public OutputStream openOutputStream(@NonNull Context context, @NonNull Uri destinationUri) throws IOException {
            try {
                return context.getContentResolver().openOutputStream(destinationUri, "w");
            } catch (SecurityException | IllegalArgumentException e) {
                throw new IOException("SAF destination unavailable", e);
            }
        }

        @Nullable
        @Override
        public Boolean documentExists(@NonNull Context context, @NonNull Uri uri) {
            if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
                return new File(uri.getPath()).exists();
            }
            try (android.database.Cursor cursor = context.getContentResolver().query(
                    uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor == null) {
                    return null;
                }
                return cursor.moveToFirst();
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public long getDocumentSize(@NonNull Context context, @NonNull Uri uri) {
            if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
                File f = new File(uri.getPath());
                return f.exists() ? f.length() : 0L;
            }
            try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
                return pfd != null ? pfd.getStatSize() : -1L;
            } catch (Exception e) {
                return -1L;
            }
        }

        @Override
        public boolean validatePdfReadBack(@NonNull Context context, @NonNull Uri uri) {
            try {
                return Page_Count.getPdfPageCount(context, uri) > 0;
            } catch (Exception e) {
                return false;
            }
        }
    };

    /**
     * Safely writes a validated local PDF file only to a non-existent destination URI.
     * Fails closed for existing zero-byte documents, existing non-empty documents,
     * unknown sizes (-1L), and unavailable metadata (null) so user documents are never truncated.
     */
    public static void publishToSafUri(
            @NonNull Context context,
            @NonNull File validatedSourcePdf,
            @NonNull Uri destinationUri
    ) throws IOException {
        publishToSafUri(context, validatedSourcePdf, destinationUri, DEFAULT_SAF_GATEWAY);
    }

    public static void publishToSafUri(
            @NonNull Context context,
            @NonNull File validatedSourcePdf,
            @NonNull Uri destinationUri,
            @NonNull SafPublishGateway gateway
    ) throws IOException {
        if (!isValidPublishedPdf(context, validatedSourcePdf)) {
            throw new IOException("Source PDF failed validation before SAF publication");
        }
        Boolean exists = gateway.documentExists(context, destinationUri);
        if (exists == null) {
            throw new SafOverwriteRejectedException("Destination metadata unavailable; failing closed");
        }
        if (exists) {
            throw new SafOverwriteRejectedException("Refusing to overwrite existing destination document");
        }
        long existingSize = gateway.getDocumentSize(context, destinationUri);
        if (existingSize != 0L) {
            throw new SafOverwriteRejectedException("Destination size unknown or non-zero; failing closed");
        }
        streamCopyToSaf(validatedSourcePdf, context, destinationUri, gateway);
        if (!gateway.validatePdfReadBack(context, destinationUri)) {
            throw new IOException("SAF destination failed PDF read-back validation");
        }
    }

    /**
     * Publishes a validated PDF into a SAF tree URI via pending-then-rename.
     * Never writes an unverified PDF directly to its final user-visible name.
     * If the provider does not support rename, retains the validated pending document as a
     * recoverable artifact and throws {@link SafRenameUnsupportedException} instead of falling back
     * to unsafe direct final-name creation.
     */
    @NonNull
    public static Uri publishToNewSafDocument(
            @NonNull Context context,
            @NonNull File validatedSourcePdf,
            @NonNull Uri parentTreeUri,
            @NonNull String mimeType,
            @NonNull String displayName,
            @NonNull SafPublishGateway gateway
    ) throws IOException {
        return publishToNewSafDocument(context, null, null, validatedSourcePdf, parentTreeUri, mimeType, displayName, gateway);
    }

    @NonNull
    public static Uri publishToNewSafDocument(
            @NonNull Context context,
            @Nullable ProcessingJobRepository repository,
            @Nullable String jobId,
            @NonNull File validatedSourcePdf,
            @NonNull Uri parentTreeUri,
            @NonNull String mimeType,
            @NonNull String displayName,
            @NonNull SafPublishGateway gateway
    ) throws IOException {
        if (!isValidPublishedPdf(context, validatedSourcePdf)) {
            throw new IOException("Source PDF failed validation before SAF publication");
        }
        Boolean targetExists = gateway.childExists(context, parentTreeUri, displayName);
        if (targetExists == null || targetExists) {
            throw new SafOverwriteRejectedException("Target document already exists or cannot be verified");
        }

        String pendingName = TEMP_PUBLISHING_PREFIX + displayName;
        Uri pendingUri = gateway.createDocument(context, parentTreeUri, mimeType, pendingName);
        if (pendingUri == null) {
            throw new IOException("Unable to create pending SAF document");
        }
        streamCopyToSaf(validatedSourcePdf, context, pendingUri, gateway);
        if (!gateway.validatePdfReadBack(context, pendingUri)) {
            gateway.deleteOwnTempDocument(context, pendingUri);
            throw new IOException("Pending SAF document failed PDF read-back validation");
        }

        Uri renamed = gateway.renameDocument(context, pendingUri, displayName);
        if (renamed != null) {
            return renamed;
        }

        if (repository != null && jobId != null) {
            repository.updateTempOutputPathSync(jobId, pendingUri.toString());
        }
        throw new SafRenameUnsupportedException(
                pendingUri,
                "SAF provider does not support rename; retained validated pending document"
        );
    }

    /**
     * Reconciles an interrupted SAF destination publication without duplicating or damaging user documents.
     * Distinguishes a retained pending artifact ({@link ReconciliationState#RECOVERABLE_STAGED_OUTPUT})
     * from a published final document ({@link ReconciliationState#VALID_PUBLISHED_OUTPUT}).
     */
    @NonNull
    public static ReconciliationState reconcileSafDestinationPublication(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull ProcessingJobEntity job,
            @NonNull Uri destinationUri,
            @NonNull SafPublishGateway gateway
    ) {
        if (job.isTerminal()) {
            return ReconciliationState.ALREADY_COMPLETED;
        }
        String uriStr = destinationUri.toString();
        boolean isPendingArtifact = uriStr.contains(TEMP_PUBLISHING_PREFIX);
        if (gateway.validatePdfReadBack(context, destinationUri)) {
            if (isPendingArtifact) {
                repository.updateTempOutputPathSync(job.getJobId(), uriStr);
                return ReconciliationState.RECOVERABLE_STAGED_OUTPUT;
            }
            repository.markCompletedSync(
                    job.getJobId(),
                    uriStr,
                    System.currentTimeMillis(),
                    Math.max(1, job.getTotalPages())
            );
            cleanupJobStaging(context, job.getJobId());
            JobInputReference.cleanupJobInputs(context, job.getJobId());
            return ReconciliationState.VALID_PUBLISHED_OUTPUT;
        }
        long size = gateway.getDocumentSize(context, destinationUri);
        if (size > 0L || size < 0L) {
            return ReconciliationState.INCOMPLETE_TEMP_OUTPUT;
        }
        return ReconciliationState.MISSING_OR_INVALID_OUTPUT;
    }

    private static void streamCopyToSaf(
            @NonNull File sourcePdf,
            @NonNull Context context,
            @NonNull Uri destinationUri,
            @NonNull SafPublishGateway gateway
    ) throws IOException {
        try (FileInputStream fis = new FileInputStream(sourcePdf);
             OutputStream os = gateway.openOutputStream(context, destinationUri)) {
            if (os == null) {
                throw new IOException("Unable to open destination SAF output stream");
            }
            byte[] buf = new byte[64 * 1024];
            int len;
            while ((len = fis.read(buf)) > 0) {
                os.write(buf, 0, len);
            }
            os.flush();
        }
    }

    @NonNull
    public static String toFileProviderUriString(@NonNull Context context, @NonNull File file) {
        Uri uri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".provider",
                file
        );
        return uri.toString();
    }

    /**
     * Reconciles a job before worker execution after an unexpected process death or retry.
     * Distinguishes already-completed jobs, valid published outputs, recoverable staged outputs,
     * incomplete temp outputs, and missing/invalid outputs.
     */
    @NonNull
    public static ReconciliationState reconcileInterruptedPublication(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull ProcessingJobEntity job
    ) {
        if (job.isTerminal()) {
            cleanupJobStaging(context, job.getJobId());
            JobInputReference.cleanupJobInputs(context, job.getJobId());
            cleanupTempPublishingFiles(getJobFinalDir(context, job.getJobId()));
            return ReconciliationState.ALREADY_COMPLETED;
        }

        File finalDir = getJobFinalDir(context, job.getJobId());
        cleanupTempPublishingFiles(finalDir);

        File existingPublished = findValidPublishedPdf(context, finalDir);
        if (existingPublished != null) {
            String uriStr = toFileProviderUriString(context, existingPublished);
            int pages = Page_Count.getPdfPageCount(context, Uri.fromFile(existingPublished));
            repository.markCompletedSync(
                    job.getJobId(),
                    uriStr,
                    System.currentTimeMillis(),
                    Math.max(pages, job.getTotalPages())
            );
            cleanupJobStaging(context, job.getJobId());
            JobInputReference.cleanupJobInputs(context, job.getJobId());
            return ReconciliationState.VALID_PUBLISHED_OUTPUT;
        }

        // Check if engine completed writing a valid staged PDF before publication began
        String tempPath = job.getTempOutputPath();
        if (tempPath != null && !tempPath.trim().isEmpty()) {
            File stagedCandidate = new File(tempPath);
            if (isValidPublishedPdf(context, stagedCandidate)) {
                try {
                    File promoted = promoteValidatedPdfToFinal(
                            context,
                            job.getJobId(),
                            stagedCandidate,
                            "output_" + job.getJobId() + ".pdf"
                    );
                    String uriStr = toFileProviderUriString(context, promoted);
                    int pages = Page_Count.getPdfPageCount(context, Uri.fromFile(promoted));
                    repository.markCompletedSync(
                            job.getJobId(),
                            uriStr,
                            System.currentTimeMillis(),
                            Math.max(pages, job.getTotalPages())
                    );
                    cleanupJobStaging(context, job.getJobId());
                    JobInputReference.cleanupJobInputs(context, job.getJobId());
                    return ReconciliationState.RECOVERABLE_STAGED_OUTPUT;
                } catch (IOException ignored) {
                    // Fall through to cleanup and re-execution
                }
            } else if (stagedCandidate.exists()) {
                //noinspection ResultOfMethodCallIgnored
                stagedCandidate.delete();
                cleanupJobStaging(context, job.getJobId());
                return ReconciliationState.INCOMPLETE_TEMP_OUTPUT;
            }
        }

        // Clean up any partial files in finalDir or stagingDir before retry
        deleteCorruptFilesInDir(context, finalDir);
        cleanupJobStaging(context, job.getJobId());
        return ReconciliationState.MISSING_OR_INVALID_OUTPUT;
    }

    /**
     * Legacy overload retained for compatibility with Phase 4B tests.
     */
    public static boolean reconcileInterruptedPublication(
            @NonNull Context context,
            @NonNull ProcessingJobRepository repository,
            @NonNull ProcessingJobEntity job,
            @NonNull String expectedFinalFileName
    ) {
        if (job.isTerminal()) {
            return true;
        }
        File expectedFinal = new File(getJobFinalDir(context, job.getJobId()), expectedFinalFileName);
        if (isValidOutputFile(expectedFinal)) {
            String uriStr = toFileProviderUriString(context, expectedFinal);
            repository.markCompletedSync(
                    job.getJobId(),
                    uriStr,
                    System.currentTimeMillis(),
                    job.getTotalPages()
            );
            cleanupJobStaging(context, job.getJobId());
            JobInputReference.cleanupJobInputs(context, job.getJobId());
            return true;
        }
        cleanupJobStaging(context, job.getJobId());
        return false;
    }

    @Nullable
    private static File findValidPublishedPdf(@NonNull Context context, @NonNull File finalDir) {
        if (!finalDir.exists() || !finalDir.isDirectory()) {
            return null;
        }
        File[] files = finalDir.listFiles();
        if (files == null) {
            return null;
        }
        for (File f : files) {
            if (f.isFile()
                    && !f.getName().startsWith(TEMP_PUBLISHING_PREFIX)
                    && isValidPublishedPdf(context, f)) {
                return f;
            }
        }
        return null;
    }

    private static void deleteCorruptFilesInDir(@NonNull Context context, @NonNull File dir) {
        if (!dir.exists() || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && !isValidPublishedPdf(context, f)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    public static void cleanupTempPublishingFiles(@Nullable File finalDir) {
        if (finalDir == null || !finalDir.exists() || !finalDir.isDirectory()) {
            return;
        }
        File[] files = finalDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()
                    && f.getName().startsWith(TEMP_PUBLISHING_PREFIX)
                    && f.getName().endsWith(TEMP_PUBLISHING_SUFFIX)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    public static void cleanupJobStaging(@NonNull Context context, @NonNull String jobId) {
        deleteRecursive(getJobStagingDir(context, jobId));
    }

    private static void copyFileWithSync(@NonNull File src, @NonNull File dst) throws IOException {
        try (FileInputStream fis = new FileInputStream(src);
             FileOutputStream fos = new FileOutputStream(dst);
             FileChannel in = fis.getChannel();
             FileChannel out = fos.getChannel()) {
            long transferred = 0;
            long size = in.size();
            while (transferred < size) {
                transferred += in.transferTo(transferred, size - transferred, out);
            }
            fos.flush();
            fos.getFD().sync();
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
