package com.harsh.pdfstudio.storage;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Persists individually selected PDF document URIs (from ACTION_OPEN_DOCUMENT /
 * OpenMultipleDocuments) and validates their ongoing read permissions across restarts.
 */
public final class PickedPdfStore {

    private static final String PREFS_NAME = "pdf_forge_picked_pdfs";
    private static final String KEY_PICKED_URIS = "saved_pdf_uris";

    public static final class PickedPdfStatus {
        @NonNull
        public final Uri uri;
        @NonNull
        public final String displayName;
        public final long sizeBytes;
        public final long lastModifiedMs;
        public final boolean accessible;
        public final boolean canRename;
        public final boolean canDelete;

        public PickedPdfStatus(
                @NonNull Uri uri,
                @NonNull String displayName,
                long sizeBytes,
                long lastModifiedMs,
                boolean accessible,
                boolean canRename,
                boolean canDelete
        ) {
            this.uri = uri;
            this.displayName = displayName;
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.lastModifiedMs = Math.max(0L, lastModifiedMs);
            this.accessible = accessible;
            this.canRename = canRename;
            this.canDelete = canDelete;
        }
    }

    private PickedPdfStore() {
    }

    public static int addPdfs(@NonNull Context context, @NonNull List<Uri> uris) {
        if (uris.isEmpty()) return 0;
        Context appCtx = context.getApplicationContext();
        ContentResolver resolver = appCtx.getContentResolver();
        Set<String> saved = getSavedUriStrings(appCtx);
        int addedCount = 0;

        for (Uri uri : uris) {
            if (uri == null) continue;
            if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
                try {
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException ignored) {
                    // Some providers grant temporary read access without persistable flags; still verify readability.
                }
            }
            if (saved.add(uri.toString())) {
                addedCount++;
            } else {
                addedCount++;
            }
        }
        saveUriStrings(appCtx, saved);
        return addedCount;
    }

    public static void removePdf(@NonNull Context context, @NonNull Uri uri) {
        Context appCtx = context.getApplicationContext();
        Set<String> saved = getSavedUriStrings(appCtx);
        if (saved.remove(uri.toString())) {
            saveUriStrings(appCtx, saved);
        }
        if (ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            try {
                appCtx.getContentResolver().releasePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                );
            } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException ignored) {
            }
        }
    }

    @NonNull
    public static List<Uri> getSavedPdfs(@NonNull Context context) {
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
    public static List<PickedPdfStatus> getPdfStatuses(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        List<Uri> saved = getSavedPdfs(appCtx);
        List<UriPermission> persisted = appCtx.getContentResolver().getPersistedUriPermissions();
        List<PickedPdfStatus> statuses = new ArrayList<>(saved.size());
        for (Uri uri : saved) {
            statuses.add(queryStatus(appCtx, uri, persisted));
        }
        return statuses;
    }

    @NonNull
    private static PickedPdfStatus queryStatus(
            @NonNull Context appCtx,
            @NonNull Uri uri,
            @Nullable List<UriPermission> persisted
    ) {
        String name = null;
        long size = 0L;
        long lastMod = 0L;
        boolean accessible = false;
        boolean canRename = false;
        boolean canDelete = false;

        try {
            String[] projection = new String[]{
                    OpenableColumns.DISPLAY_NAME,
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_FLAGS,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
            };
            try (Cursor cursor = appCtx.getContentResolver().query(uri, projection, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE);
                    int modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                    int flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS);
                    int mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);

                    if (nameIdx >= 0) name = cursor.getString(nameIdx);
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx);
                    if (modIdx >= 0 && !cursor.isNull(modIdx)) lastMod = cursor.getLong(modIdx);
                    if (flagsIdx >= 0 && !cursor.isNull(flagsIdx)) {
                        int flags = cursor.getInt(flagsIdx);
                        canRename = (flags & DocumentsContract.Document.FLAG_SUPPORTS_RENAME) != 0;
                        canDelete = (flags & DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0;
                    }
                    String mime = mimeIdx >= 0 ? cursor.getString(mimeIdx) : null;
                    boolean isPdf = mime == null
                            || "application/pdf".equalsIgnoreCase(mime)
                            || (name != null && name.toLowerCase(Locale.US).endsWith(".pdf"));
                    accessible = isPdf;
                }
            }
        } catch (Exception ignored) {
            accessible = false;
        }

        if (!accessible && hasPersistedReadPermission(persisted, uri)) {
            // Fallback check for providers that omit Document columns
            try (Cursor c = appCtx.getContentResolver().query(
                    uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    if (name == null) name = c.getString(0);
                    if (c.getColumnCount() > 1 && !c.isNull(1)) size = c.getLong(1);
                    accessible = true;
                }
            } catch (Exception ignored) {
                accessible = false;
            }
        }

        if (name == null || name.trim().isEmpty()) {
            String seg = uri.getLastPathSegment();
            name = (seg != null && !seg.trim().isEmpty()) ? seg : "document.pdf";
        }

        return new PickedPdfStatus(uri, name, size, lastMod, accessible, canRename, canDelete);
    }

    private static boolean hasPersistedReadPermission(@Nullable List<UriPermission> persisted, @NonNull Uri uri) {
        if (persisted == null) return false;
        for (UriPermission perm : persisted) {
            if (perm != null && perm.isReadPermission() && uri.equals(perm.getUri())) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> getSavedUriStrings(@NonNull Context appCtx) {
        SharedPreferences prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> stored = prefs.getStringSet(KEY_PICKED_URIS, null);
        return stored != null ? new LinkedHashSet<>(stored) : new LinkedHashSet<>();
    }

    private static void saveUriStrings(@NonNull Context appCtx, @NonNull Set<String> values) {
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_PICKED_URIS, values)
                .apply();
    }
}
