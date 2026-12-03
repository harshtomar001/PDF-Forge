package com.harsh.pdfstudio.notifications;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Single source of truth for notification data and locally persisted read/cleared state.
 */
public class NotificationRepository {

    private static final String PREFS_NAME = "notifications_prefs";
    private static final String KEY_READ_IDS = "read_ids";
    private static final String KEY_CLEARED = "cleared";

    public static List<NotificationItem> getNotifications() {
        List<NotificationItem> list = new ArrayList<>();

        list.add(new NotificationItem(
                1,
                "PDF Merged Successfully",
                "Your files have been merged into mrg_20250828_094512.pdf",
                System.currentTimeMillis(),
                "10:45 AM",
                NotificationType.SUCCESS,
                false
        ));

        list.add(new NotificationItem(
                2,
                "App Update Available",
                "A new version of PDF Studio is available (v2.1.0). Tap to update now.",
                System.currentTimeMillis() - 86_400_000L,
                "Yesterday",
                NotificationType.INFO,
                false
        ));

        list.add(new NotificationItem(
                3,
                "PDF Split Completed",
                "The document has been successfully split into 5 pages.",
                System.currentTimeMillis() - 90_000_000L,
                "Yesterday",
                NotificationType.SUCCESS,
                true
        ));

        list.add(new NotificationItem(
                4,
                "PDF Compressed Successfully",
                "Your file has been compressed and saved as compressed_file.pdf",
                System.currentTimeMillis() - 172_800_000L,
                "Apr 26, 2025",
                NotificationType.SUCCESS,
                true
        ));

        list.add(new NotificationItem(
                5,
                "Storage Space Low",
                "Your app storage is almost full. Consider clearing some files.",
                System.currentTimeMillis() - 259_200_000L,
                "Apr 25, 2025",
                NotificationType.WARNING,
                true
        ));

        list.add(new NotificationItem(
                6,
                "PDF Converted Successfully",
                "Your file has been converted to PDF and saved.",
                System.currentTimeMillis() - 345_600_000L,
                "Apr 24, 2025",
                NotificationType.SUCCESS,
                true
        ));

        return list;
    }

    public static List<NotificationItem> getNotifications(Context context) {
        if (context == null) return getNotifications();
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_CLEARED, false)) {
            return new ArrayList<>();
        }
        Set<String> readIds = prefs.getStringSet(KEY_READ_IDS, null);
        List<NotificationItem> items = getNotifications();
        if (readIds != null) {
            for (NotificationItem item : items) {
                if (readIds.contains(String.valueOf(item.getId()))) {
                    item.setRead(true);
                }
            }
        }
        return items;
    }

    public static void markRead(Context context, long id) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> updated = new HashSet<>();
        Set<String> existing = prefs.getStringSet(KEY_READ_IDS, null);
        if (existing != null) updated.addAll(existing);
        updated.add(String.valueOf(id));
        prefs.edit().putStringSet(KEY_READ_IDS, updated).apply();
    }

    public static void markAllRead(Context context, List<NotificationItem> items) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> updated = new HashSet<>();
        Set<String> existing = prefs.getStringSet(KEY_READ_IDS, null);
        if (existing != null) updated.addAll(existing);
        if (items != null) {
            for (NotificationItem item : items) {
                updated.add(String.valueOf(item.getId()));
            }
        }
        prefs.edit().putStringSet(KEY_READ_IDS, updated).apply();
    }

    public static void clearAll(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CLEARED, true)
                .apply();
    }

    public static int getUnreadCount(Context context) {
        int count = 0;
        for (NotificationItem item : getNotifications(context)) {
            if (!item.isRead()) count++;
        }
        return count;
    }
}
