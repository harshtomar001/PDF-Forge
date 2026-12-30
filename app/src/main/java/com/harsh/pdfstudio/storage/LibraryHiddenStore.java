package com.harsh.pdfstudio.storage;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * Tracks document URIs that the user explicitly removed from PDF Forge's library
 * without deleting the underlying original files on device storage.
 */
public final class LibraryHiddenStore {

    private static final String PREFS_NAME = "pdf_forge_library_hidden";
    private static final String KEY_HIDDEN_URIS = "hidden_pdf_uris";

    private LibraryHiddenStore() {
    }

    public static void hideUri(@NonNull Context context, @NonNull Uri uri) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> current = new HashSet<>(prefs.getStringSet(KEY_HIDDEN_URIS, new HashSet<>()));
        if (current.add(uri.toString())) {
            prefs.edit().putStringSet(KEY_HIDDEN_URIS, current).apply();
        }
    }

    public static void unhideUri(@NonNull Context context, @NonNull Uri uri) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> current = new HashSet<>(prefs.getStringSet(KEY_HIDDEN_URIS, new HashSet<>()));
        if (current.remove(uri.toString())) {
            prefs.edit().putStringSet(KEY_HIDDEN_URIS, current).apply();
        }
    }

    public static boolean isHidden(@NonNull Context context, @NonNull Uri uri) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> current = prefs.getStringSet(KEY_HIDDEN_URIS, null);
        return current != null && current.contains(uri.toString());
    }

    /**
     * Unhides any previously removed document URIs belonging to {@code treeUri}
     * so removing and reselecting a SAF folder restores its PDFs in the library.
     */
    public static void unhideForTree(@NonNull Context context, @NonNull Uri treeUri) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> stored = prefs.getStringSet(KEY_HIDDEN_URIS, null);
        if (stored == null || stored.isEmpty()) {
            return;
        }
        String treePrefix = treeUri.toString() + "/";
        String treeAuthority = treeUri.getAuthority();
        String targetTreeDocId = null;
        try {
            targetTreeDocId = DocumentsContract.getTreeDocumentId(treeUri);
        } catch (Exception ignored) {
        }

        Set<String> updated = new HashSet<>(stored);
        boolean changed = false;
        Iterator<String> it = updated.iterator();
        while (it.hasNext()) {
            String raw = it.next();
            if (raw == null) continue;
            if (raw.startsWith(treePrefix)) {
                it.remove();
                changed = true;
                continue;
            }
            if (targetTreeDocId != null && treeAuthority != null) {
                try {
                    Uri hiddenUri = Uri.parse(raw);
                    if (treeAuthority.equals(hiddenUri.getAuthority())
                            && DocumentsContract.isTreeUri(hiddenUri)
                            && targetTreeDocId.equals(DocumentsContract.getTreeDocumentId(hiddenUri))) {
                        it.remove();
                        changed = true;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        if (changed) {
            prefs.edit().putStringSet(KEY_HIDDEN_URIS, updated).apply();
        }
    }

    public static void clearAll(@NonNull Context context) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_HIDDEN_URIS)
                .apply();
    }
}
