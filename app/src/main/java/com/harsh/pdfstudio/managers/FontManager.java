package com.harsh.pdfstudio.managers;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.harsh.pdfstudio.model.FontResult;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Hybrid FontManager:
 * 1. Checks in-memory Typeface cache.
 * 2. Checks persistent local font repository (filesDir/fonts/).
 * 3. Checks bundled APK assets (assets/fonts/, e.g., Poppins & Roboto).
 * 4. If unavailable locally, downloads the .ttf from Google Fonts CSS2 API
 *    and caches it in filesDir/fonts/ for offline reuse.
 */
public class FontManager {

    private static final String TAG = "FontManager";
    private static final String REPO_DIR_NAME = "fonts";
    private static final String ASSETS_FONT_PREFIX = "fonts/";
    private static final String LEGACY_USER_AGENT = "Dalvik/2.1.0 (Linux; U; Android 13)";
    private static final Pattern FONT_URL_PATTERN = Pattern.compile("url\\((https://[^)\\s'\"]+)\\)");

    public interface FontDownloadListener {
        void onFontLoaded(String family, int weight, Typeface typeface);
        void onFontFailed(String family, int weight, String error);
    }

    public interface FontUpdatedCallback {
        void onFontUpdated(String family, int weight);
    }

    // Shared in-memory Typeface cache across views/fragments
    private static final Map<String, Typeface> FONT_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> IN_FLIGHT_DOWNLOADS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Map<String, CopyOnWriteArraySet<FontDownloadListener>> PENDING_LISTENERS = new ConcurrentHashMap<>();
    private static final Set<FontUpdatedCallback> GLOBAL_CALLBACKS = new CopyOnWriteArraySet<>();

    private static final ExecutorService DOWNLOAD_EXECUTOR = com.harsh.pdfstudio.utils.AppExecutors.networkIo();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();

    private static final Map<String, String> WEIGHT_SUFFIX = new HashMap<>();
    static {
        WEIGHT_SUFFIX.put("300", "light");
        WEIGHT_SUFFIX.put("400", "regular");
        WEIGHT_SUFFIX.put("500", "medium");
        WEIGHT_SUFFIX.put("600", "semibold");
        WEIGHT_SUFFIX.put("700", "bold");
    }

    private final Context context;
    private final File repoRootDir;

    private boolean fontFallback = false;
    private boolean weightFallback = false;

    public FontManager(Context context) {
        this.context = context.getApplicationContext();
        this.repoRootDir = new File(this.context.getFilesDir(), REPO_DIR_NAME);
        if (!this.repoRootDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            this.repoRootDir.mkdirs();
        }
    }

    public static void registerFontUpdatedCallback(FontUpdatedCallback callback) {
        if (callback != null) {
            GLOBAL_CALLBACKS.add(callback);
        }
    }

    public static void unregisterFontUpdatedCallback(FontUpdatedCallback callback) {
        if (callback != null) {
            GLOBAL_CALLBACKS.remove(callback);
        }
    }

    public static void clearMemoryCache() {
        FONT_CACHE.clear();
    }

    public FontResult getFont(String family, int weight, boolean italic) {
        if (family == null || family.trim().isEmpty()) {
            family = "Poppins";
        }
        weight = normalizeWeight(weight);

        this.fontFallback = false;
        this.weightFallback = false;

        String cacheKey = buildCacheKey(family, weight, italic);
        Typeface cached = FONT_CACHE.get(cacheKey);
        if (cached != null) {
            return new FontResult(cached, false, false);
        }

        // 1. Check exact weight in local repo or bundled assets
        Typeface baseTypeface = loadLocalFontOnly(family, weight);

        // 2. If exact weight is missing locally, check Regular (400) locally
        if (baseTypeface == null && weight != 400) {
            Typeface regularLocal = loadLocalFontOnly(family, 400);
            if (regularLocal != null) {
                this.weightFallback = true;
                baseTypeface = regularLocal;
                // Trigger background download of the requested weight for next render
                downloadFontAsync(family, weight, null);
            }
        }

        // 3. If still missing locally, trigger background download from Google Fonts
        if (baseTypeface == null) {
            this.fontFallback = true;
            this.weightFallback = false;
            downloadFontAsync(family, weight, null);
            Typeface fallback = italic
                    ? Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                    : Typeface.DEFAULT;
            return new FontResult(fallback, false, true);
        }

        Typeface finalTypeface = italic
                ? Typeface.create(baseTypeface, Typeface.ITALIC)
                : baseTypeface;

        // Only cache non-fallback resolved fonts so downloaded weights replace fallbacks seamlessly
        if (!this.weightFallback && !this.fontFallback) {
            FONT_CACHE.put(cacheKey, finalTypeface);
        }

        return new FontResult(finalTypeface, this.weightFallback, this.fontFallback);
    }

    /**
     * Checks whether the requested font family (at Regular 400 or exact weight)
     * exists in memory, local repo (filesDir/fonts/), or bundled APK assets.
     */
    public boolean isFontAvailableLocally(String family, int weight) {
        if (family == null || family.trim().isEmpty()) return true;
        int normalized = normalizeWeight(weight);
        if (FONT_CACHE.containsKey(buildCacheKey(family, normalized, false))) {
            return true;
        }
        String relPath = getRelativeFontPath(family, normalized);
        if (relPath == null) {
            relPath = getRelativeFontPath(family, 400);
        }
        if (relPath == null) return false;

        File repoFile = new File(repoRootDir, relPath);
        if (repoFile.exists() && repoFile.length() > 0) {
            return true;
        }
        return assetExists(ASSETS_FONT_PREFIX + relPath);
    }

    /**
     * Ensures the font is available locally; if not, downloads it from Google Fonts
     * and caches it in filesDir/fonts/ before invoking the listener on the main thread.
     */
    public void ensureFontDownloaded(String family, int weight, FontDownloadListener listener) {
        if (family == null || family.trim().isEmpty()) {
            family = "Poppins";
        }
        final int normalizedWeight = normalizeWeight(weight);
        Typeface local = loadLocalFontOnly(family, normalizedWeight);
        if (local != null) {
            FONT_CACHE.put(buildCacheKey(family, normalizedWeight, false), local);
            if (listener != null) {
                String finalFamily = family;
                MAIN_HANDLER.post(() -> listener.onFontLoaded(finalFamily, normalizedWeight, local));
            }
            return;
        }
        downloadFontAsync(family, normalizedWeight, listener);
    }

    private Typeface loadLocalFontOnly(String family, int weight) {
        String baseCacheKey = buildCacheKey(family, weight, false);
        Typeface cached = FONT_CACHE.get(baseCacheKey);
        if (cached != null) {
            return cached;
        }

        String relPath = getRelativeFontPath(family, weight);
        if (relPath == null) {
            return null;
        }

        // Priority 1: Local downloaded font repository (filesDir/fonts/)
        File repoFile = new File(repoRootDir, relPath);
        if (repoFile.exists() && repoFile.length() > 0) {
            if (!isValidFontFile(repoFile)) {
                // Delete legacy EOT/corrupt cached files so a real TTF can be fetched
                //noinspection ResultOfMethodCallIgnored
                repoFile.delete();
            } else {
                try {
                    Typeface tf = Typeface.createFromFile(repoFile);
                    if (tf != null) {
                        FONT_CACHE.put(baseCacheKey, tf);
                        return tf;
                    }
                } catch (Exception e) {
                    com.harsh.pdfstudio.utils.SafeLog.w(TAG, "Failed to load cached font file: " + repoFile.getName(), e);
                    //noinspection ResultOfMethodCallIgnored
                    repoFile.delete();
                }
            }
        }

        // Priority 2: Bundled APK assets (assets/fonts/)
        String assetPath = ASSETS_FONT_PREFIX + relPath;
        if (assetExists(assetPath)) {
            try {
                Typeface tf = Typeface.createFromAsset(context.getAssets(), assetPath);
                if (tf != null) {
                    FONT_CACHE.put(baseCacheKey, tf);
                    return tf;
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to load bundled font asset: " + assetPath, e);
            }
        }

        return null;
    }

    private boolean isValidFontFile(File file) {
        if (file == null || !file.exists() || file.length() < 128) {
            return false;
        }
        byte[] header = new byte[4];
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file)) {
            if (fis.read(header) != 4) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        // TrueType (0x00010000), OpenType CFF ('OTTO'), TrueType Collection ('ttcf'), or 'true'
        boolean isTtf = header[0] == 0x00 && header[1] == 0x01 && header[2] == 0x00 && header[3] == 0x00;
        boolean isOtf = header[0] == 'O' && header[1] == 'T' && header[2] == 'T' && header[3] == 'O';
        boolean isTtc = header[0] == 't' && header[1] == 't' && header[2] == 'c' && header[3] == 'f';
        boolean isTrue = header[0] == 't' && header[1] == 'r' && header[2] == 'u' && header[3] == 'e';
        return isTtf || isOtf || isTtc || isTrue;
    }

    private boolean assetExists(String assetPath) {
        AssetManager assets = context.getAssets();
        try (InputStream is = assets.open(assetPath)) {
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private void downloadFontAsync(String family, int weight, FontDownloadListener listener) {
        String relPath = getRelativeFontPath(family, weight);
        int targetWeight = weight;
        if (relPath == null) {
            relPath = getRelativeFontPath(family, 400);
            targetWeight = 400;
        }
        if (relPath == null) {
            if (listener != null) {
                MAIN_HANDLER.post(() -> listener.onFontFailed(family, weight, "Unsupported font"));
            }
            return;
        }

        final int resolvedWeight = targetWeight;
        final String resolvedRelPath = relPath;
        final String downloadKey = family + "_" + resolvedWeight;

        if (listener != null) {
            PENDING_LISTENERS
                    .computeIfAbsent(downloadKey, k -> new CopyOnWriteArraySet<>())
                    .add(listener);
        }

        if (!IN_FLIGHT_DOWNLOADS.add(downloadKey)) {
            return;
        }

        DOWNLOAD_EXECUTOR.execute(() -> {
            try {
                Typeface downloaded = fetchAndSaveFromGoogleFonts(family, resolvedWeight, resolvedRelPath);
                if (downloaded != null) {
                    FONT_CACHE.put(buildCacheKey(family, resolvedWeight, false), downloaded);
                    notifySuccess(downloadKey, family, resolvedWeight, downloaded);
                } else {
                    notifyFailure(downloadKey, family, resolvedWeight, "Font download returned empty");
                }
            } catch (Exception e) {
                Log.w(TAG, "Google Font download failed for " + family + " (" + resolvedWeight + ")", e);
                notifyFailure(downloadKey, family, resolvedWeight, e.getMessage());
            } finally {
                IN_FLIGHT_DOWNLOADS.remove(downloadKey);
            }
        });
    }

    private Typeface fetchAndSaveFromGoogleFonts(String family, int weight, String relPath) throws IOException {

        String encodedFamily = URLEncoder.encode(family, StandardCharsets.UTF_8.name());
        String cssUrl = "https://fonts.googleapis.com/css2?family=" + encodedFamily + ":wght@" + weight;
        String fontFileUrl = queryCssForFontUrl(cssUrl);

        // Some display fonts (e.g. Pacifico, Sekuya) only expose default weight without :wght@
        if (fontFileUrl == null) {
            String fallbackCssUrl = "https://fonts.googleapis.com/css2?family=" + encodedFamily;
            fontFileUrl = queryCssForFontUrl(fallbackCssUrl);
        }
        if (fontFileUrl == null) {
            return null;
        }

        File targetFile = new File(repoRootDir, relPath);
        File parentDir = targetFile.getParentFile();
        if (parentDir != null && !parentDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parentDir.mkdirs();
        }
        File tempFile = new File(parentDir, targetFile.getName() + ".tmp");

        Request fileReq = new Request.Builder()
                .url(fontFileUrl)
                .get()
                .build();

        try (Response resp = HTTP_CLIENT.newCall(fileReq).execute()) {
            if (!resp.isSuccessful()) {
                return null;
            }
            ResponseBody body = resp.body();
            if (body == null) {
                return null;
            }
            try (InputStream is = body.byteStream();
                 FileOutputStream fos = new FileOutputStream(tempFile)) {
                byte[] buffer = new byte[8192];
                int read;
                long total = 0;
                while ((read = is.read(buffer)) != -1) {
                    fos.write(buffer, 0, read);
                    total += read;
                }
                fos.flush();
                if (total < 1024) {
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                    return null;
                }
            }
        }

        if (targetFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
        }
        if (!tempFile.renameTo(targetFile)) {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
            return null;
        }

        try {
            return Typeface.createFromFile(targetFile);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
            return null;
        }
    }

    private String queryCssForFontUrl(String cssUrl) throws IOException {
        Request cssRequest = new Request.Builder()
                .url(cssUrl)
                .header("User-Agent", LEGACY_USER_AGENT)
                .get()
                .build();

        try (Response response = HTTP_CLIENT.newCall(cssRequest).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                return null;
            }
            String css = response.body().string();
            Matcher matcher = FONT_URL_PATTERN.matcher(css);
            if (matcher.find()) {
                return matcher.group(1);
            }
            return null;
        }
    }

    private void notifySuccess(String downloadKey, String family, int weight, Typeface typeface) {
        CopyOnWriteArraySet<FontDownloadListener> listeners = PENDING_LISTENERS.remove(downloadKey);
        MAIN_HANDLER.post(() -> {
            if (listeners != null) {
                for (FontDownloadListener l : listeners) {
                    l.onFontLoaded(family, weight, typeface);
                }
            }
            for (FontUpdatedCallback cb : GLOBAL_CALLBACKS) {
                cb.onFontUpdated(family, weight);
            }
        });
    }

    private void notifyFailure(String downloadKey, String family, int weight, String error) {
        CopyOnWriteArraySet<FontDownloadListener> listeners = PENDING_LISTENERS.remove(downloadKey);
        MAIN_HANDLER.post(() -> {
            if (listeners != null) {
                for (FontDownloadListener l : listeners) {
                    l.onFontFailed(family, weight, error != null ? error : "Download failed");
                }
            }
        });
    }

    private String getRelativeFontPath(String family, int weight) {
        String weightName = WEIGHT_SUFFIX.getOrDefault(String.valueOf(weight), "regular");

        switch (family) {
            case "Poppins":
                return "Poppins/poppins_" + weightName + ".ttf";
            case "Inter":
                return "Inter/inter_" + weightName + ".ttf";
            case "Roboto":
                return "Roboto/roboto_" + weightName + ".ttf";
            case "Montserrat":
                return "Montserrat/montserrat_" + weightName + ".ttf";
            case "Lato":
                return "Lato/lato_" + weightName + ".ttf";
            case "Nunito":
                return "Nunito/nunito_" + weightName + ".ttf";
            case "Merriweather":
                return "Merriweather/merriweather_" + weightName + ".ttf";
            case "Playfair Display":
                return "PlayfairDisplay/playfairdisplay_" + weightName + ".ttf";
            case "JetBrains Mono":
                return "JetBrainsMono/jetbrainsmono_" + weightName + ".ttf";
            case "Roboto Mono":
                return "RobotoMono/robotomono_" + weightName + ".ttf";
            case "Inconsolata":
                return "Inconsolata/inconsolata_" + weightName + ".ttf";
            case "Source Code Pro":
                return "SourceCodePro/sourcecodepro_" + weightName + ".ttf";
            case "Pacifico":
                return weight == 400 ? "Pacifico/pacifico_regular.ttf" : null;
            case "Asul":
                if (weight == 400) return "Asul/asul_regular.ttf";
                if (weight == 700) return "Asul/asul_bold.ttf";
                return null;
            case "Bitcount Prop Double":
                return "BitcountPropDouble/bitcountpropdouble_" + weightName + ".ttf";
            case "Sekuya":
                return weight == 400 ? "Sekuya/sekuya_regular.ttf" : null;
            default:
                String folder = family.replaceAll("[^A-Za-z0-9]", "");
                String prefix = folder.toLowerCase();
                if (folder.isEmpty()) {
                    return "Poppins/poppins_regular.ttf";
                }
                return folder + "/" + prefix + "_" + weightName + ".ttf";
        }
    }

    private String buildCacheKey(String family, int weight, boolean italic) {
        return family + "_" + weight + "_" + italic;
    }

    private int normalizeWeight(int weight) {
        if (weight <= 300) return 300;
        if (weight <= 400) return 400;
        if (weight <= 500) return 500;
        if (weight <= 600) return 600;
        return 700;
    }

    public void clearCache() {
        FONT_CACHE.clear();
    }
}
