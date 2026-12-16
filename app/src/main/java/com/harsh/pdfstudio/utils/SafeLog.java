package com.harsh.pdfstudio.utils;

import android.net.Uri;
import android.util.Log;

import com.harsh.pdfstudio.BuildConfig;

/**
 * Production-safe logging helper.
 * Debug logs are emitted only in DEBUG builds; release error/warning logs
 * avoid leaking raw URIs, filesystem paths, job IDs, or exception messages.
 */
public final class SafeLog {

    private SafeLog() {
    }

    public static void d(String tag, String message) {
        if (BuildConfig.DEBUG) {
            Log.d(tag, message);
        }
    }

    public static void w(String tag, String message) {
        if (BuildConfig.DEBUG) {
            Log.w(tag, message);
        } else {
            Log.w(tag, message);
        }
    }

    public static void w(String tag, String message, Throwable t) {
        if (BuildConfig.DEBUG) {
            Log.w(tag, message, t);
        } else if (t != null) {
            Log.w(tag, message + " (" + t.getClass().getSimpleName() + ")");
        } else {
            Log.w(tag, message);
        }
    }

    public static void e(String tag, String message) {
        Log.e(tag, message);
    }

    public static void e(String tag, String message, Throwable t) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, message, t);
        } else if (t != null) {
            Log.e(tag, message + " (" + t.getClass().getSimpleName() + ")");
        } else {
            Log.e(tag, message);
        }
    }

    public static String redactUri(Uri uri) {
        if (uri == null) return "null";
        String scheme = uri.getScheme();
        return (scheme != null && !scheme.isEmpty()) ? (scheme + "://<redacted>") : "<redacted>";
    }
}
