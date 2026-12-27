package com.harsh.pdfstudio.utils;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Centralized Storage Access Framework (SAF) URI permission and readability helper.
 */
public final class SafUriPermissionHelper {

    private SafUriPermissionHelper() {
    }

    public static Intent addPersistableReadFlags(Intent intent) {
        if (intent != null) {
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        }
        return intent;
    }

    /**
     * Persists read permissions for single or multi-selected URIs returned from a picker
     * when the result Intent includes both read and persistable grant flags.
     *
     * @return number of URIs whose read permission is persisted (already or newly).
     */
    public static int persistReadPermission(Context context, Intent resultData) {
        if (context == null || resultData == null) {
            return 0;
        }
        int flags = resultData.getFlags();
        int persistedCount = 0;

        Uri singleUri = resultData.getData();
        if (singleUri != null && persistReadPermission(context, singleUri, flags)) {
            persistedCount++;
        }

        ClipData clipData = resultData.getClipData();
        if (clipData != null) {
            for (int i = 0; i < clipData.getItemCount(); i++) {
                ClipData.Item item = clipData.getItemAt(i);
                if (item == null) continue;
                Uri itemUri = item.getUri();
                if (itemUri != null && !itemUri.equals(singleUri)) {
                    if (persistReadPermission(context, itemUri, flags)) {
                        persistedCount++;
                    }
                }
            }
        }
        return persistedCount;
    }

    public static boolean persistReadPermission(Context context, Uri uri, int intentFlags) {
        if (context == null || uri == null) {
            return false;
        }
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            return false;
        }
        boolean hasReadGrant = (intentFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0;
        boolean hasPersistableGrant = (intentFlags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0;
        if (!hasReadGrant || !hasPersistableGrant) {
            return false;
        }
        if (hasPersistedReadPermission(context, uri)) {
            return true;
        }
        try {
            context.getContentResolver().takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
            return hasPersistedReadPermission(context, uri);
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException e) {
            return false;
        }
    }

    public static boolean releasePersistableReadPermission(Context context, Uri uri) {
        if (context == null || uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            return false;
        }
        if (!hasPersistedReadPermission(context, uri)) {
            return false;
        }
        try {
            context.getContentResolver().releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
            return true;
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException e) {
            return false;
        }
    }

    public static boolean hasPersistedReadPermission(Context context, Uri uri) {
        if (context == null || uri == null) {
            return false;
        }
        try {
            List<UriPermission> permissions = context.getContentResolver().getPersistedUriPermissions();
            if (permissions == null) {
                return false;
            }
            for (UriPermission perm : permissions) {
                if (perm != null && perm.isReadPermission() && uri.equals(perm.getUri())) {
                    return true;
                }
            }
        } catch (SecurityException | UnsupportedOperationException ignored) {
            return false;
        }
        return false;
    }

    public static boolean isUriReadable(Context context, Uri uri) {
        if (context == null || uri == null) {
            return false;
        }
        ContentResolver resolver = context.getContentResolver();
        try (ParcelFileDescriptor pfd = resolver.openFileDescriptor(uri, "r")) {
            if (pfd != null) {
                return true;
            }
        } catch (SecurityException | FileNotFoundException | IllegalArgumentException e) {
            return false;
        } catch (IOException e) {
            // Fall through to openInputStream check for stream-only providers
        }
        try (InputStream is = resolver.openInputStream(uri)) {
            return is != null;
        } catch (SecurityException | IOException | IllegalArgumentException e) {
            return false;
        }
    }
}
