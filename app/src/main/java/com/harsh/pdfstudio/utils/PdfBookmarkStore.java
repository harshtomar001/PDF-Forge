package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Persists per-document page bookmarks in SharedPreferences using Gson.
 */
public final class PdfBookmarkStore {

    private static final String PREFS_NAME = "pdf_viewer_bookmarks";
    private static final String KEY_MAP = "bookmarks_by_uri";

    public static class BookmarkItem {
        public final int pageIndex;
        public final long savedAtMillis;

        public BookmarkItem(int pageIndex, long savedAtMillis) {
            this.pageIndex = pageIndex;
            this.savedAtMillis = savedAtMillis;
        }
    }

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final Type mapType = new TypeToken<Map<String, List<BookmarkItem>>>() {}.getType();

    public PdfBookmarkStore(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<BookmarkItem> getBookmarks(Uri documentUri) {
        if (documentUri == null) return Collections.emptyList();
        Map<String, List<BookmarkItem>> map = loadMap();
        List<BookmarkItem> items = map.get(documentUri.toString());
        if (items == null) return new ArrayList<>();
        List<BookmarkItem> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingInt(b -> b.pageIndex));
        return sorted;
    }

    public boolean isBookmarked(Uri documentUri, int pageIndex) {
        if (documentUri == null) return false;
        for (BookmarkItem item : getBookmarks(documentUri)) {
            if (item.pageIndex == pageIndex) {
                return true;
            }
        }
        return false;
    }

    public boolean addBookmark(Uri documentUri, int pageIndex) {
        if (documentUri == null || pageIndex < 0) return false;
        Map<String, List<BookmarkItem>> map = loadMap();
        String key = documentUri.toString();
        List<BookmarkItem> items = map.get(key);
        if (items == null) {
            items = new ArrayList<>();
            map.put(key, items);
        }
        for (BookmarkItem existing : items) {
            if (existing.pageIndex == pageIndex) {
                return false;
            }
        }
        items.add(new BookmarkItem(pageIndex, System.currentTimeMillis()));
        saveMap(map);
        return true;
    }

    public boolean removeBookmark(Uri documentUri, int pageIndex) {
        if (documentUri == null) return false;
        Map<String, List<BookmarkItem>> map = loadMap();
        String key = documentUri.toString();
        List<BookmarkItem> items = map.get(key);
        if (items == null) return false;
        boolean removed = items.removeIf(item -> item.pageIndex == pageIndex);
        if (removed) {
            if (items.isEmpty()) {
                map.remove(key);
            }
            saveMap(map);
        }
        return removed;
    }

    public void migrateUri(Uri oldUri, Uri newUri) {
        if (oldUri == null || newUri == null || oldUri.equals(newUri)) return;
        Map<String, List<BookmarkItem>> map = loadMap();
        List<BookmarkItem> items = map.remove(oldUri.toString());
        if (items != null && !items.isEmpty()) {
            map.put(newUri.toString(), items);
            saveMap(map);
        }
    }

    private Map<String, List<BookmarkItem>> loadMap() {
        String json = prefs.getString(KEY_MAP, null);
        if (json == null || json.isEmpty()) {
            return new HashMap<>();
        }
        try {
            Map<String, List<BookmarkItem>> parsed = gson.fromJson(json, mapType);
            return parsed != null ? parsed : new HashMap<>();
        } catch (Exception ignored) {
            return new HashMap<>();
        }
    }

    private void saveMap(Map<String, List<BookmarkItem>> map) {
        prefs.edit().putString(KEY_MAP, gson.toJson(map)).apply();
    }
}
