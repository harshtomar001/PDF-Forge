package com.harsh.pdfstudio.data.repository;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.FileProvider;

import com.harsh.pdfstudio.model.DevicePdfItem;
import com.harsh.pdfstudio.storage.AppStorageManager;
import com.harsh.pdfstudio.storage.PickedPdfStore;
import com.harsh.pdfstudio.storage.SafFolderStore;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.SafUriPermissionHelper;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unified Hybrid Device PDF Library repository combining:
 * 1. Device-wide PDFs indexed by MediaStore (within scoped-storage bounds)
 * 2. PDFs inside user-selected SAF folders (with nested traversal)
 * 3. Individually selected PDFs (OpenMultipleDocuments + persisted URIs)
 * 4. App-generated PDFs in app-private storage
 *
 * Performs all scanning asynchronously off the main thread without opening PDF contents.
 */
public final class DevicePdfLibraryRepository {

    public static final class LibrarySnapshot {
        @NonNull
        public final List<DevicePdfItem> items;
        @NonNull
        public final List<SafFolderStore.FolderStatus> folders;
        @NonNull
        public final List<PickedPdfStore.PickedPdfStatus> pickedPdfs;
        public final boolean hasRevokedFolder;
        public final boolean hasRevokedPickedPdf;
        public final boolean mediaStoreUnavailable;
        @Nullable
        public final String errorMessage;

        public LibrarySnapshot(
                @NonNull List<DevicePdfItem> items,
                @NonNull List<SafFolderStore.FolderStatus> folders,
                @NonNull List<PickedPdfStore.PickedPdfStatus> pickedPdfs,
                boolean hasRevokedFolder,
                boolean hasRevokedPickedPdf,
                boolean mediaStoreUnavailable,
                @Nullable String errorMessage
        ) {
            this.items = items;
            this.folders = folders;
            this.pickedPdfs = pickedPdfs;
            this.hasRevokedFolder = hasRevokedFolder;
            this.hasRevokedPickedPdf = hasRevokedPickedPdf;
            this.mediaStoreUnavailable = mediaStoreUnavailable;
            this.errorMessage = errorMessage;
        }
    }

    public interface LoadCallback {
        void onLoaded(@NonNull LibrarySnapshot snapshot);
    }

    public interface ActionCallback {
        void onComplete(boolean success, @Nullable String message);
    }

    private static final int MAX_MEDIASTORE_ITEMS = 500;
    private static final int MAX_SAF_ITEMS_PER_FOLDER = 500;
    private static final int MAX_SAF_DEPTH = 4;
    private static final long CACHE_TTL_MS = 15_000L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final AtomicInteger SCAN_GENERATION = new AtomicInteger(0);

    @Nullable
    private static volatile LibrarySnapshot cachedSnapshot;
    private static volatile long cachedAtMs = 0L;

    private DevicePdfLibraryRepository() {
    }

    public static void invalidateCache() {
        cachedSnapshot = null;
        cachedAtMs = 0L;
    }

    public static void loadLibrary(@NonNull Context context, @NonNull LoadCallback callback) {
        loadLibrary(context, false, callback);
    }

    public static void loadLibrary(
            @NonNull Context context,
            boolean forceRefresh,
            @NonNull LoadCallback callback
    ) {
        final Context appCtx = context.getApplicationContext();
        LibrarySnapshot currentCache = cachedSnapshot;
        if (!forceRefresh
                && currentCache != null
                && (System.currentTimeMillis() - cachedAtMs) < CACHE_TTL_MS) {
            MAIN_HANDLER.post(() -> callback.onLoaded(currentCache));
            return;
        }

        final int myGeneration = SCAN_GENERATION.incrementAndGet();
        AppExecutors.diskIo().execute(() -> {
            if (SCAN_GENERATION.get() != myGeneration) {
                return;
            }

            List<DevicePdfItem> collected = new ArrayList<>();
            List<SafFolderStore.FolderStatus> folders = new ArrayList<>();
            List<PickedPdfStore.PickedPdfStatus> pickedStatuses = new ArrayList<>();
            boolean hasRevokedFolder = false;
            boolean hasRevokedPicked = false;
            boolean mediaStoreUnavailable = false;
            String errorMsg = null;

            try {
                // 1. MediaStore device-wide indexed PDFs
                mediaStoreUnavailable = !enumerateMediaStorePdfs(appCtx, collected, myGeneration);
                if (SCAN_GENERATION.get() != myGeneration) return;

                // 2. User-selected SAF folders (nested traversal)
                folders = SafFolderStore.getFolderStatuses(appCtx);
                for (SafFolderStore.FolderStatus folder : folders) {
                    if (SCAN_GENERATION.get() != myGeneration) return;
                    if (!folder.accessible) {
                        hasRevokedFolder = true;
                        continue;
                    }
                    enumerateSafFolder(appCtx, folder, collected, myGeneration);
                }

                // 3. Individually picked PDFs
                pickedStatuses = PickedPdfStore.getPdfStatuses(appCtx);
                for (PickedPdfStore.PickedPdfStatus picked : pickedStatuses) {
                    if (!picked.accessible) {
                        hasRevokedPicked = true;
                        continue;
                    }
                    collected.add(new DevicePdfItem(
                            picked.uri,
                            picked.displayName,
                            picked.sizeBytes,
                            picked.lastModifiedMs,
                            -1,
                            "Added",
                            DevicePdfItem.SourceType.PICKED_PDF,
                            java.util.EnumSet.of(DevicePdfItem.SourceType.PICKED_PDF),
                            extractExternalStorageRelativePath(picked.uri),
                            picked.canRename,
                            picked.canDelete,
                            null
                    ));
                }

                // 4. App-generated PDFs
                if (SCAN_GENERATION.get() != myGeneration) return;
                enumerateAppGeneratedPdfs(appCtx, collected);
            } catch (Exception e) {
                errorMsg = "Unable to scan PDF library";
            }

            if (SCAN_GENERATION.get() != myGeneration) {
                return;
            }

            collected.removeIf(item ->
                    com.harsh.pdfstudio.storage.LibraryHiddenStore.isHidden(appCtx, item.getUri()));

            List<DevicePdfItem> unified = deduplicateItems(collected);
            LibrarySnapshot snapshot = new LibrarySnapshot(
                    unified,
                    folders,
                    pickedStatuses,
                    hasRevokedFolder,
                    hasRevokedPicked,
                    mediaStoreUnavailable,
                    errorMsg
            );
            cachedSnapshot = snapshot;
            cachedAtMs = System.currentTimeMillis();
            MAIN_HANDLER.post(() -> callback.onLoaded(snapshot));
        });
    }

    /**
     * Queries MediaStore.Files for accessible PDF documents without requiring broad storage permissions.
     *
     * @return true if the query succeeded, false if MediaStore access was unavailable or failed.
     */
    private static boolean enumerateMediaStorePdfs(
            @NonNull Context appCtx,
            @NonNull List<DevicePdfItem> out,
            int myGeneration
    ) {
        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Files.getContentUri("external");

        List<String> projList = new ArrayList<>();
        projList.add(MediaStore.Files.FileColumns._ID);
        projList.add(MediaStore.Files.FileColumns.DISPLAY_NAME);
        projList.add(MediaStore.Files.FileColumns.SIZE);
        projList.add(MediaStore.Files.FileColumns.DATE_MODIFIED);
        projList.add(MediaStore.Files.FileColumns.MIME_TYPE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projList.add(MediaStore.MediaColumns.RELATIVE_PATH);
        }
        String[] projection = projList.toArray(new String[0]);

        String selection = MediaStore.Files.FileColumns.MIME_TYPE + " = ?";
        String[] selectionArgs = new String[]{"application/pdf"};
        String sortOrder = MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC";

        try (Cursor cursor = appCtx.getContentResolver().query(
                collection, projection, selection, selectionArgs, sortOrder)) {
            if (cursor == null) {
                return false;
            }
            int idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID);
            int nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
            int sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
            int modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
            int mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);
            int relCol = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    : -1;

            int count = 0;
            while (cursor.moveToNext() && count < MAX_MEDIASTORE_ITEMS) {
                if (SCAN_GENERATION.get() != myGeneration) {
                    return true;
                }
                if (idCol < 0) continue;
                long id = cursor.getLong(idCol);
                String name = nameCol >= 0 ? cursor.getString(nameCol) : null;
                String mime = mimeCol >= 0 ? cursor.getString(mimeCol) : null;
                long size = sizeCol >= 0 ? cursor.getLong(sizeCol) : 0L;
                long modSec = modCol >= 0 ? cursor.getLong(modCol) : 0L;
                String relPath = relCol >= 0 ? cursor.getString(relCol) : null;

                if (name == null || name.trim().isEmpty()) continue;
                boolean isPdf = "application/pdf".equalsIgnoreCase(mime)
                        || name.toLowerCase(Locale.US).endsWith(".pdf");
                if (!isPdf || size <= 0L) continue;

                Uri contentUri = ContentUris.withAppendedId(collection, id);
                String normalizedRel = normalizeRelativePath(relPath);
                String sourceLabel = normalizedRel != null && !normalizedRel.isEmpty()
                        ? trimTrailingFolderName(normalizedRel)
                        : "Device";

                out.add(new DevicePdfItem(
                        contentUri,
                        name,
                        size,
                        modSec > 0L ? modSec * 1000L : 0L,
                        -1,
                        sourceLabel,
                        DevicePdfItem.SourceType.MEDIA_STORE,
                        java.util.EnumSet.of(DevicePdfItem.SourceType.MEDIA_STORE),
                        normalizedRel,
                        false,
                        false,
                        null
                ));
                count++;
            }
            return true;
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            return false;
        }
    }

    private static void enumerateSafFolder(
            @NonNull Context appCtx,
            @NonNull SafFolderStore.FolderStatus folder,
            @NonNull List<DevicePdfItem> out,
            int myGeneration
    ) {
        ContentResolver resolver = appCtx.getContentResolver();
        String rootDocId;
        try {
            rootDocId = DocumentsContract.getTreeDocumentId(folder.treeUri);
        } catch (Exception e) {
            return;
        }

        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_FLAGS
        };

        final class DirNode {
            final String docId;
            final String relPrefix;
            final int depth;

            DirNode(String docId, String relPrefix, int depth) {
                this.docId = docId;
                this.relPrefix = relPrefix;
                this.depth = depth;
            }
        }

        ArrayDeque<DirNode> queue = new ArrayDeque<>();
        Set<String> visitedDirs = new HashSet<>();
        queue.add(new DirNode(rootDocId, extractExternalStorageDocPath(rootDocId), 0));
        visitedDirs.add(rootDocId);

        int count = 0;
        while (!queue.isEmpty() && count < MAX_SAF_ITEMS_PER_FOLDER) {
            if (SCAN_GENERATION.get() != myGeneration) return;
            DirNode node = queue.poll();
            if (node == null) continue;

            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folder.treeUri, node.docId);
            try (Cursor cursor = resolver.query(childrenUri, projection, null, null, null)) {
                if (cursor == null) continue;
                int idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                int nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                int mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);
                int sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
                int modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                int flagsCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS);

                while (cursor.moveToNext() && count < MAX_SAF_ITEMS_PER_FOLDER) {
                    if (SCAN_GENERATION.get() != myGeneration) return;
                    String docId = idCol >= 0 ? cursor.getString(idCol) : null;
                    String name = nameCol >= 0 ? cursor.getString(nameCol) : null;
                    String mime = mimeCol >= 0 ? cursor.getString(mimeCol) : null;
                    if (docId == null || name == null) continue;

                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                        if (node.depth < MAX_SAF_DEPTH && visitedDirs.add(docId)) {
                            String nextPrefix = node.relPrefix.isEmpty()
                                    ? name
                                    : node.relPrefix + "/" + name;
                            queue.add(new DirNode(docId, nextPrefix, node.depth + 1));
                        }
                        continue;
                    }

                    boolean isPdf = "application/pdf".equalsIgnoreCase(mime)
                            || name.toLowerCase(Locale.US).endsWith(".pdf");
                    if (!isPdf) continue;

                    long size = sizeCol >= 0 ? cursor.getLong(sizeCol) : 0L;
                    long lastMod = modCol >= 0 ? cursor.getLong(modCol) : 0L;
                    int flags = flagsCol >= 0 ? cursor.getInt(flagsCol) : 0;

                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(folder.treeUri, docId);
                    boolean canRename = (flags & DocumentsContract.Document.FLAG_SUPPORTS_RENAME) != 0;
                    boolean canDelete = (flags & DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0;
                    String relPath = normalizeRelativePath(
                            node.relPrefix.isEmpty() ? folder.displayName : node.relPrefix
                    );

                    out.add(new DevicePdfItem(
                            docUri,
                            name,
                            size,
                            lastMod,
                            -1,
                            folder.displayName,
                            DevicePdfItem.SourceType.SAF_TREE,
                            java.util.EnumSet.of(DevicePdfItem.SourceType.SAF_TREE),
                            relPath,
                            canRename,
                            canDelete,
                            folder.treeUri
                    ));
                    count++;
                }
            } catch (SecurityException | IllegalArgumentException | IllegalStateException ignored) {
            }
        }
    }

    private static void enumerateAppGeneratedPdfs(
            @NonNull Context appCtx,
            @NonNull List<DevicePdfItem> out
    ) {
        File genDir = new File(appCtx.getFilesDir(), "generated_pdfs");
        scanLocalPdfDirectory(appCtx, genDir, "PDF Forge", out);
    }

    private static void scanLocalPdfDirectory(
            @NonNull Context appCtx,
            @Nullable File dir,
            @NonNull String sourceLabel,
            @NonNull List<DevicePdfItem> out
    ) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                if ("jobs".equals(child.getName())) continue;
                String subLabel = child.getName().trim().isEmpty() ? sourceLabel : child.getName();
                scanLocalPdfDirectory(appCtx, child, subLabel, out);
            } else if (child.isFile() && child.getName().toLowerCase(Locale.US).endsWith(".pdf") && child.length() > 0) {
                try {
                    Uri contentUri = FileProvider.getUriForFile(
                            appCtx,
                            appCtx.getPackageName() + ".provider",
                            child
                    );
                    out.add(new DevicePdfItem(
                            contentUri,
                            child.getName(),
                            child.length(),
                            child.lastModified(),
                            -1,
                            sourceLabel,
                            DevicePdfItem.SourceType.APP_GENERATED,
                            java.util.EnumSet.of(DevicePdfItem.SourceType.APP_GENERATED),
                            "generated_pdfs/" + sourceLabel,
                            true,
                            true,
                            null
                    ));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    /**
     * Deduplicates PDFs discovered across multiple sources using:
     * 1. Exact URI identity
     * 2. Conservative (normalized relativePath + lowercase filename + sizeBytes) identity
     *    so the same file seen via MediaStore and SAF is merged without collapsing
     *    unrelated files in different directories that share a filename.
     */
    @VisibleForTesting
    @NonNull
    public static List<DevicePdfItem> deduplicateItems(@NonNull List<DevicePdfItem> rawItems) {
        List<DevicePdfItem> unified = new ArrayList<>();
        Map<String, Integer> uriToIndex = new HashMap<>();
        Map<String, Integer> pathSigToIndex = new HashMap<>();

        for (DevicePdfItem item : rawItems) {
            String uriKey = item.getUri().toString();
            String pathSig = buildPathSignature(item);

            Integer existingIdx = uriToIndex.get(uriKey);
            if (existingIdx == null && pathSig != null) {
                existingIdx = pathSigToIndex.get(pathSig);
            }

            if (existingIdx != null) {
                DevicePdfItem existing = unified.get(existingIdx);
                boolean preferNew = shouldPreferUri(existing, item);
                DevicePdfItem merged = existing.withMergedSource(item, preferNew);
                unified.set(existingIdx, merged);
                uriToIndex.put(uriKey, existingIdx);
                if (pathSig != null) {
                    pathSigToIndex.put(pathSig, existingIdx);
                }
            } else {
                int idx = unified.size();
                unified.add(item);
                uriToIndex.put(uriKey, idx);
                if (pathSig != null) {
                    pathSigToIndex.put(pathSig, idx);
                }
            }
        }
        return unified;
    }

    private static boolean shouldPreferUri(@NonNull DevicePdfItem existing, @NonNull DevicePdfItem candidate) {
        // Prefer SAF_TREE or APP_GENERATED URIs when available because they carry rename/delete capabilities
        return sourcePriority(candidate.getSourceType()) > sourcePriority(existing.getSourceType());
    }

    private static int sourcePriority(@NonNull DevicePdfItem.SourceType type) {
        switch (type) {
            case APP_GENERATED:
                return 4;
            case SAF_TREE:
                return 3;
            case PICKED_PDF:
                return 2;
            case MEDIA_STORE:
            default:
                return 1;
        }
    }

    @Nullable
    private static String buildPathSignature(@NonNull DevicePdfItem item) {
        String rel = normalizeRelativePath(item.getRelativePath());
        if (rel == null || rel.isEmpty() || item.getSizeBytes() <= 0L) {
            return null;
        }
        return rel.toLowerCase(Locale.US)
                + "/"
                + item.getName().trim().toLowerCase(Locale.US)
                + "::"
                + item.getSizeBytes();
    }

    @Nullable
    private static String extractExternalStorageRelativePath(@NonNull Uri uri) {
        try {
            if ("com.android.externalstorage.documents".equals(uri.getAuthority())) {
                String docId = DocumentsContract.getDocumentId(uri);
                String path = extractExternalStorageDocPath(docId);
                int lastSlash = path.lastIndexOf('/');
                if (lastSlash > 0) {
                    return normalizeRelativePath(path.substring(0, lastSlash));
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @NonNull
    private static String extractExternalStorageDocPath(@Nullable String docId) {
        if (docId == null) return "";
        int colon = docId.indexOf(':');
        if (colon >= 0 && colon + 1 < docId.length()) {
            return docId.substring(colon + 1);
        }
        return "";
    }

    @Nullable
    private static String normalizeRelativePath(@Nullable String raw) {
        if (raw == null) return null;
        String cleaned = raw.trim().replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned;
    }

    @NonNull
    private static String trimTrailingFolderName(@NonNull String normalizedRel) {
        int idx = normalizedRel.lastIndexOf('/');
        return idx >= 0 && idx + 1 < normalizedRel.length()
                ? normalizedRel.substring(idx + 1)
                : normalizedRel;
    }

    public static void renameDocument(
            @NonNull Context context,
            @NonNull DevicePdfItem item,
            @NonNull String newName,
            @NonNull ActionCallback callback
    ) {
        final Context appCtx = context.getApplicationContext();
        String trimmed = newName.trim();
        if (trimmed.isEmpty()) {
            callback.onComplete(false, "File name cannot be empty");
            return;
        }
        final String finalName = trimmed.toLowerCase(Locale.US).endsWith(".pdf") ? trimmed : trimmed + ".pdf";

        AppExecutors.diskIo().execute(() -> {
            boolean ok = false;
            String msg = null;
            try {
                if (item.getSourceType() == DevicePdfItem.SourceType.SAF_TREE
                        || item.getSourceType() == DevicePdfItem.SourceType.PICKED_PDF) {
                    Uri renamed = DocumentsContract.renameDocument(
                            appCtx.getContentResolver(),
                            item.getUri(),
                            finalName
                    );
                    ok = renamed != null;
                } else if (item.getSourceType() == DevicePdfItem.SourceType.APP_GENERATED) {
                    File file = AppStorageManager.resolveAppPrivateFile(appCtx, item.getUri());
                    if (file != null && file.exists()) {
                        File dest = new File(file.getParentFile(), finalName);
                        if (dest.exists()) {
                            msg = "A file with that name already exists";
                        } else {
                            ok = file.renameTo(dest);
                        }
                    }
                }
            } catch (Exception e) {
                msg = "Unable to rename file";
            }
            if (ok) {
                invalidateCache();
            }
            final boolean result = ok;
            final String finalMsg = msg != null ? msg : (result ? "Renamed to " + finalName : "Rename not permitted");
            MAIN_HANDLER.post(() -> callback.onComplete(result, finalMsg));
        });
    }

    public static void removeFromLibrary(
            @NonNull Context context,
            @NonNull List<DevicePdfItem> items
    ) {
        Context appCtx = context.getApplicationContext();
        for (DevicePdfItem item : items) {
            if (item == null) continue;
            if (item.getAllSources().contains(DevicePdfItem.SourceType.PICKED_PDF)) {
                PickedPdfStore.removePdf(appCtx, item.getUri());
            }
            com.harsh.pdfstudio.storage.LibraryHiddenStore.hideUri(appCtx, item.getUri());
        }
        invalidateCache();
    }

    public static boolean isMediaStoreDeleteConsentRequired(@NonNull DevicePdfItem item) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && "media".equals(item.getUri().getAuthority())
                && (item.getSourceType() == DevicePdfItem.SourceType.MEDIA_STORE
                || item.getAllSources().contains(DevicePdfItem.SourceType.MEDIA_STORE));
    }

    public static boolean deleteDocumentSync(@NonNull Context context, @NonNull DevicePdfItem item) {
        Context appCtx = context.getApplicationContext();
        boolean ok = false;
        try {
            if (item.getSourceType() == DevicePdfItem.SourceType.SAF_TREE
                    || item.getSourceType() == DevicePdfItem.SourceType.PICKED_PDF) {
                ok = DocumentsContract.deleteDocument(appCtx.getContentResolver(), item.getUri());
                if (ok && item.getAllSources().contains(DevicePdfItem.SourceType.PICKED_PDF)) {
                    PickedPdfStore.removePdf(appCtx, item.getUri());
                }
            } else if (item.getSourceType() == DevicePdfItem.SourceType.APP_GENERATED
                    || item.getSourceType() == DevicePdfItem.SourceType.HISTORY_SAVED) {
                File file = AppStorageManager.resolveAppPrivateFile(appCtx, item.getUri());
                if (file != null && file.exists()) {
                    ok = file.delete();
                }
                if (ok) {
                    AppStorageManager.deleteDownloadedByHistoryUri(appCtx, item.getUri().toString());
                }
            } else if (item.getSourceType() == DevicePdfItem.SourceType.MEDIA_STORE
                    && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                int rows = appCtx.getContentResolver().delete(item.getUri(), null, null);
                ok = rows > 0;
            }
        } catch (Exception ignored) {
            ok = false;
        }
        if (ok) {
            com.harsh.pdfstudio.storage.LibraryHiddenStore.unhideUri(appCtx, item.getUri());
            invalidateCache();
        }
        return ok;
    }

    public static void deleteDocument(
            @NonNull Context context,
            @NonNull DevicePdfItem item,
            @NonNull ActionCallback callback
    ) {
        final Context appCtx = context.getApplicationContext();
        AppExecutors.diskIo().execute(() -> {
            boolean result = deleteDocumentSync(appCtx, item);
            MAIN_HANDLER.post(() -> callback.onComplete(
                    result,
                    result ? "Deleted " + item.getName() : "Unable to delete file"
            ));
        });
    }

    public static boolean isItemReadable(@NonNull Context context, @NonNull DevicePdfItem item) {
        return SafUriPermissionHelper.isUriReadable(context, item.getUri());
    }
}
