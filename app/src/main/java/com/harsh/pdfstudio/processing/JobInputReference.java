package com.harsh.pdfstudio.processing;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.harsh.pdfstudio.utils.SafUriPermissionHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Serializable input document reference stored in Room for background jobs.
 * Supports persisted SAF URIs as well as app-private staged copies for non-persistable sources.
 */
public class JobInputReference {

    private static final Gson GSON = new Gson();
    private static final Type LIST_TYPE = new TypeToken<List<JobInputReference>>() {}.getType();

    @NonNull
    public String uriString;

    @Nullable
    public String displayName;

    public boolean persistedSafPermission;

    @Nullable
    public String stagedFilePath;

    public JobInputReference() {
        this.uriString = "";
    }

    public JobInputReference(
            @NonNull String uriString,
            @Nullable String displayName,
            boolean persistedSafPermission,
            @Nullable String stagedFilePath
    ) {
        this.uriString = uriString;
        this.displayName = displayName;
        this.persistedSafPermission = persistedSafPermission;
        this.stagedFilePath = stagedFilePath;
    }

    @NonNull
    public static String toJson(@Nullable List<JobInputReference> refs) {
        return GSON.toJson(refs != null ? refs : Collections.emptyList(), LIST_TYPE);
    }

    @NonNull
    public static List<JobInputReference> fromJson(@Nullable String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            List<JobInputReference> parsed = GSON.fromJson(json, LIST_TYPE);
            return parsed != null ? parsed : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * Validates that every input reference is readable either via its staged app-private file
     * or via a readable SAF/content/file URI.
     */
    @Nullable
    public static String validateAllReadable(
            @NonNull Context context,
            @Nullable List<JobInputReference> refs
    ) {
        if (refs == null || refs.isEmpty()) {
            return PdfProcessingContract.ERR_INVALID_INPUT;
        }
        for (JobInputReference ref : refs) {
            if (ref == null) {
                return PdfProcessingContract.ERR_INVALID_INPUT;
            }
            if (ref.stagedFilePath != null && !ref.stagedFilePath.isEmpty()) {
                File staged = new File(ref.stagedFilePath);
                if (staged.exists() && staged.canRead() && staged.length() > 0) {
                    continue;
                }
                return PdfProcessingContract.ERR_INVALID_INPUT;
            }
            if (ref.uriString == null || ref.uriString.trim().isEmpty()) {
                return PdfProcessingContract.ERR_INVALID_INPUT;
            }
            Uri uri = Uri.parse(ref.uriString);
            if (!SafUriPermissionHelper.isUriReadable(context, uri)) {
                return PdfProcessingContract.ERR_REVOKED_URI;
            }
        }
        return null;
    }

    /**
     * Copies a non-persistable content URI into app-private job input storage so background
     * workers can survive Activity death and process restarts. Must be called off the UI thread.
     */
    @NonNull
    public static String stageInputCopy(
            @NonNull Context context,
            @NonNull String jobId,
            @NonNull Uri sourceUri,
            int index
    ) throws IOException {
        File dir = new File(context.getFilesDir(), "job_inputs/" + jobId);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create job input directory");
        }
        File target = new File(dir, "input_" + index + ".bin");
        ContentResolver resolver = context.getContentResolver();
        try (InputStream is = resolver.openInputStream(sourceUri);
             FileOutputStream fos = new FileOutputStream(target)) {
            if (is == null) {
                throw new IOException("Unable to open input URI stream");
            }
            byte[] buf = new byte[64 * 1024];
            int len;
            while ((len = is.read(buf)) > 0) {
                fos.write(buf, 0, len);
            }
            fos.flush();
        }
        return target.getAbsolutePath();
    }

    public static void cleanupJobInputs(@NonNull Context context, @NonNull String jobId) {
        File dir = new File(context.getFilesDir(), "job_inputs/" + jobId);
        deleteRecursive(dir);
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
