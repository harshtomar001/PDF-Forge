package com.harsh.pdfstudio.storage;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persists user-selected SAF folder (document tree) URIs and validates their
 * ongoing read/write permission status across app restarts.
 */
public final class SafFolderStore {

    private static final String PREFS_NAME = "pdf_forge_saf_folders";
    private static final String KEY_TREE_URIS = "saved_tree_uris";

    public static final class FolderStatus {
        @NonNull
        public final Uri treeUri;
        @NonNull
        public final String displayName;
        public final boolean accessible;

        public FolderStatus(@NonNull Uri treeUri, @NonNull String displayName, boolean accessible) {
            this.treeUri = treeUri;
            this.displayName = displayName;
            this.accessible = accessible;
        }
    }

    private SafFolderStore() {
    }

    public static boolean addFolder(@NonNull Context context, @NonNull Uri treeUri, int intentFlags) {
        Context appCtx = context.getApplicationContext();
        ContentResolver resolver = appCtx.getContentResolver();
        int takeFlags = intentFlags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if ((takeFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
            takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        }
        try {
            resolver.takePersistableUriPermission(treeUri, takeFlags);
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException e) {
            // Try read-only persistable grant if write wasn't grantable
            try {
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException ignored) {
                return false;
            }
        }

        Set<String> saved = getSavedUriStrings(appCtx);
        saved.add(treeUri.toString());
        saveUriStrings(appCtx, saved);
        LibraryHiddenStore.unhideForTree(appCtx, treeUri);
        return true;
    }

    public static void removeFolder(@NonNull Context context, @NonNull Uri treeUri) {
        Context appCtx = context.getApplicationContext();
        Set<String> saved = getSavedUriStrings(appCtx);
        saved.remove(treeUri.toString());
        saveUriStrings(appCtx, saved);
        LibraryHiddenStore.unhideForTree(appCtx, treeUri);

        try {
            appCtx.getContentResolver().releasePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            );
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException ignored) {
        }
    }

    @NonNull
    public static List<Uri> getSavedFolders(@NonNull Context context) {
        Set<String> saved = getSavedUriStrings(context.getApplicationContext());
        List<Uri> uris = new ArrayList<>(saved.size());
        for (String s : saved) {
            if (s != null && !s.trim().isEmpty()) {
                uris.add(Uri.parse(s));
            }
        }
        return uris;
    }

    @NonNull
    public static List<FolderStatus> getFolderStatuses(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        List<Uri> saved = getSavedFolders(appCtx);
        List<UriPermission> persisted = appCtx.getContentResolver().getPersistedUriPermissions();
        List<FolderStatus> statuses = new ArrayList<>(saved.size());

        for (Uri treeUri : saved) {
            boolean hasPermission = hasTreeReadPermission(persisted, treeUri);
            boolean accessible = hasPermission && isTreeQueryReadable(appCtx, treeUri);
            String label = resolveFolderDisplayName(appCtx, treeUri, accessible);
            statuses.add(new FolderStatus(treeUri, label, accessible));
        }
        return statuses;
    }

    private static boolean hasTreeReadPermission(@Nullable List<UriPermission> persisted, @NonNull Uri treeUri) {
        if (persisted == null) return false;
        for (UriPermission perm : persisted) {
            if (perm != null && perm.isReadPermission() && treeUri.equals(perm.getUri())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTreeQueryReadable(@NonNull Context context, @NonNull Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
            try (Cursor cursor = context.getContentResolver().query(
                    docUri,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID},
                    null,
                    null,
                    null
            )) {
                return cursor != null;
            }
        } catch (Exception e) {
            return false;
        }
    }

    @NonNull
    private static String resolveFolderDisplayName(
            @NonNull Context context,
            @NonNull Uri treeUri,
            boolean accessible
    ) {
        if (accessible) {
            try {
                String docId = DocumentsContract.getTreeDocumentId(treeUri);
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                try (Cursor cursor = context.getContentResolver().query(
                        docUri,
                        new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                        null,
                        null,
                        null
                )) {
                    if (cursor != null && cursor.moveToFirst()) {
                        String name = cursor.getString(0);
                        if (name != null && !name.trim().isEmpty()) {
                            return name.trim();
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        String lastSeg = treeUri.getLastPathSegment();
        if (lastSeg != null && lastSeg.contains(":")) {
            String afterColon = lastSeg.substring(lastSeg.lastIndexOf(':') + 1).trim();
            if (!afterColon.isEmpty()) {
                return afterColon;
            }
        }
        return "Selected Folder";
    }

    private static Set<String> getSavedUriStrings(Context appCtx) {
        SharedPreferences prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> stored = prefs.getStringSet(KEY_TREE_URIS, null);
        return stored != null ? new LinkedHashSet<>(stored) : new LinkedHashSet<>();
    }

    private static void saveUriStrings(Context appCtx, Set<String> values) {
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_TREE_URIS, values)
                .apply();
    }
}
