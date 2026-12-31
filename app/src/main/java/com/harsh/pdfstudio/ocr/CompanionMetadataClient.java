package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.harsh.pdfstudio.BuildConfig;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Fetches, validates, caches, and resolves PaddleOCR Companion distribution metadata
 * from the trusted GitHub Pages endpoint for the WEBSITE distribution route.
 */
public final class CompanionMetadataClient {

    public static final String TRUSTED_METADATA_URL =
            "https://pdfstudioapp.github.io/pdfstudio.github.io/distribution/paddleocr-companion-v1.json";

    public static final int EXPECTED_SCHEMA_VERSION = 1;
    public static final String EXPECTED_PRODUCT_ID = "pdf-forge-paddleocr-companion";
    public static final long FRESH_CACHE_TTL_MS = 6L * 60L * 60L * 1000L;
    public static final long MAX_STALE_CACHE_TTL_MS = 24L * 60L * 60L * 1000L;
    private static final int MAX_METADATA_BYTES = 256 * 1024;

    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");
    private static final Set<String> VALID_SUPPORTED_ABIS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("arm64-v8a", "armeabi-v7a", "x86_64")));
    private static final Set<String> VALID_ARTIFACT_KEYS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("arm64-v8a", "armeabi-v7a", "x86_64", "universal")));

    /**
     * Recoverable transport/endpoint availability failure (e.g. offline, timeout, HTTP 5xx/429).
     * May permit bounded stale-cache or validated build-time fallback.
     */
    public static final class MetadataUnavailableException extends IOException {
        public MetadataUnavailableException(@NonNull String message) {
            super(message);
        }

        public MetadataUnavailableException(@NonNull String message, @Nullable Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Non-bypassable metadata validation or compatibility rejection (e.g. malformed JSON,
     * wrong schema/product/package, invalid SHA-256, unsupported IPC, minSdk/minAppVersion/downgrade).
     * Must NEVER fall back to stale cache or build-time fallback.
     */
    public static final class MetadataRejectionException extends IOException {
        public MetadataRejectionException(@NonNull String message) {
            super(message);
        }

        public MetadataRejectionException(@NonNull String message, @Nullable Throwable cause) {
            super(message, cause);
        }
    }

    public static final class CompanionMetadata {
        public final int schemaVersion;
        @NonNull public final String productId;
        @NonNull public final String packageName;
        @NonNull public final String channel;
        @NonNull public final String latestVersionName;
        public final int latestVersionCode;
        public final int minPdfForgeVersionCode;
        public final int minAndroidSdk;
        public final int ipcProtocolVersion;
        @NonNull public final String releaseDate;
        @NonNull public final String releaseNotes;
        @NonNull public final List<String> supportedAbis;
        @NonNull public final Map<String, CompanionDistributionConfig.CompanionArtifact> artifacts;

        public CompanionMetadata(
                int schemaVersion,
                @NonNull String productId,
                @NonNull String packageName,
                @NonNull String channel,
                @NonNull String latestVersionName,
                int latestVersionCode,
                int minPdfForgeVersionCode,
                int minAndroidSdk,
                int ipcProtocolVersion,
                @NonNull String releaseDate,
                @NonNull String releaseNotes,
                @NonNull List<String> supportedAbis,
                @NonNull Map<String, CompanionDistributionConfig.CompanionArtifact> artifacts) {
            this.schemaVersion = schemaVersion;
            this.productId = productId;
            this.packageName = packageName;
            this.channel = channel;
            this.latestVersionName = latestVersionName;
            this.latestVersionCode = latestVersionCode;
            this.minPdfForgeVersionCode = minPdfForgeVersionCode;
            this.minAndroidSdk = minAndroidSdk;
            this.ipcProtocolVersion = ipcProtocolVersion;
            this.releaseDate = releaseDate;
            this.releaseNotes = releaseNotes;
            this.supportedAbis = Collections.unmodifiableList(new ArrayList<>(supportedAbis));
            this.artifacts = Collections.unmodifiableMap(new HashMap<>(artifacts));
        }
    }

    private final OkHttpClient httpClient;
    private final String metadataUrl;
    @Nullable
    private final File cacheFile;
    @Nullable
    private final File cacheTimestampFile;

    public CompanionMetadataClient(@NonNull Context context) {
        this(
                new OkHttpClient.Builder()
                        .connectTimeout(15, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS)
                        .followRedirects(true)
                        .build(),
                TRUSTED_METADATA_URL,
                new File(context.getApplicationContext().getCacheDir(), "companion_metadata_cache.json"));
    }

    @VisibleForTesting
    public CompanionMetadataClient(
            @NonNull OkHttpClient httpClient,
            @NonNull String metadataUrl,
            @Nullable File cacheFile) {
        this.httpClient = httpClient;
        this.metadataUrl = metadataUrl;
        this.cacheFile = cacheFile;
        this.cacheTimestampFile = cacheFile != null
                ? new File(cacheFile.getParentFile(), cacheFile.getName() + ".ts")
                : null;
    }

    @NonNull
    public CompanionMetadata fetchMetadata(boolean forceRefresh) throws IOException {
        return fetchMetadata(forceRefresh, System.currentTimeMillis());
    }

    @VisibleForTesting
    @NonNull
    public CompanionMetadata fetchMetadata(boolean forceRefresh, long nowMs) throws IOException {
        if (!metadataUrl.startsWith("https://")) {
            throw new MetadataRejectionException("Metadata endpoint must use HTTPS");
        }
        if (!forceRefresh) {
            CompanionMetadata fresh = readValidCachedMetadata(nowMs, FRESH_CACHE_TTL_MS);
            if (fresh != null) {
                return fresh;
            }
        }

        try {
            Request req = new Request.Builder()
                    .url(metadataUrl)
                    .header("Accept", "application/json")
                    .get()
                    .build();
            try (Response resp = httpClient.newCall(req).execute()) {
                if (!resp.isSuccessful()) {
                    throw new MetadataUnavailableException(
                            "HTTP " + resp.code() + " fetching Companion metadata");
                }
                ResponseBody body = resp.body();
                if (body == null) {
                    throw new MetadataUnavailableException("Empty Companion metadata response");
                }
                String raw = readBoundedString(body);
                CompanionMetadata parsed = parseAndValidate(raw);
                writeCache(raw, nowMs);
                return parsed;
            }
        } catch (MetadataRejectionException rejection) {
            throw rejection;
        } catch (IOException networkError) {
            CompanionMetadata staleGrace = readValidCachedMetadata(nowMs, MAX_STALE_CACHE_TTL_MS);
            if (staleGrace != null) {
                return staleGrace;
            }
            if (networkError instanceof MetadataUnavailableException) {
                throw networkError;
            }
            throw new MetadataUnavailableException(
                    networkError.getMessage() != null
                            ? networkError.getMessage()
                            : "Unable to reach Companion metadata endpoint",
                    networkError);
        }
    }

    @NonNull
    public static CompanionMetadata parseAndValidate(@Nullable String rawJson) throws IOException {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            throw new MetadataRejectionException("Companion metadata is empty");
        }
        try {
            JsonElement root = JsonParser.parseString(rawJson);
            if (root == null || !root.isJsonObject()) {
                throw new MetadataRejectionException("Companion metadata must be a JSON object");
            }
            JsonObject obj = root.getAsJsonObject();
            int schemaVersion = requirePositiveInt(obj, "schemaVersion");
            if (schemaVersion != EXPECTED_SCHEMA_VERSION) {
                throw new MetadataRejectionException("Unsupported Companion metadata schemaVersion: " + schemaVersion);
            }
            String productId = requireNonEmptyString(obj, "productId");
            if (!EXPECTED_PRODUCT_ID.equals(productId)) {
                throw new MetadataRejectionException("Unexpected Companion productId: " + productId);
            }
            String packageName = requireNonEmptyString(obj, "packageName");
            if (!OcrIpcConstants.COMPANION_PACKAGE_NAME.equals(packageName)) {
                throw new MetadataRejectionException("Untrusted Companion packageName: " + packageName);
            }
            String channel = requireNonEmptyString(obj, "channel");
            String latestVersionName = requireNonEmptyString(obj, "latestVersionName");
            int latestVersionCode = requirePositiveInt(obj, "latestVersionCode");
            int minPdfForgeVersionCode = requirePositiveInt(obj, "minPdfForgeVersionCode");
            int minAndroidSdk = requirePositiveInt(obj, "minAndroidSdk");
            if (minAndroidSdk < 26) {
                throw new MetadataRejectionException("Invalid minAndroidSdk in Companion metadata: " + minAndroidSdk);
            }
            int ipcProtocolVersion = requirePositiveInt(obj, "ipcProtocolVersion");
            if (ipcProtocolVersion < OcrIpcConstants.MIN_SUPPORTED_PROTOCOL_VERSION
                    || ipcProtocolVersion > OcrIpcConstants.PROTOCOL_VERSION) {
                throw new MetadataRejectionException("Incompatible IPC protocol version: " + ipcProtocolVersion);
            }
            String releaseDate = requireNonEmptyString(obj, "releaseDate");
            String releaseNotes = "";
            if (obj.has("releaseNotes") && !obj.get("releaseNotes").isJsonNull()) {
                JsonElement rn = obj.get("releaseNotes");
                if (!rn.isJsonPrimitive() || !rn.getAsJsonPrimitive().isString()) {
                    throw new MetadataRejectionException("Invalid releaseNotes field");
                }
                releaseNotes = rn.getAsString();
            }

            if (!obj.has("supportedAbis") || !obj.get("supportedAbis").isJsonArray()) {
                throw new MetadataRejectionException("Missing or invalid supportedAbis in Companion metadata");
            }
            JsonArray abiArr = obj.getAsJsonArray("supportedAbis");
            if (abiArr.size() == 0) {
                throw new MetadataRejectionException("Empty supportedAbis in Companion metadata");
            }
            List<String> supportedAbis = new ArrayList<>();
            for (int i = 0; i < abiArr.size(); i++) {
                JsonElement el = abiArr.get(i);
                if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                    throw new MetadataRejectionException("Invalid ABI entry in Companion metadata");
                }
                String abi = el.getAsString().trim();
                if (!VALID_SUPPORTED_ABIS.contains(abi)) {
                    throw new MetadataRejectionException("Unsupported ABI in Companion metadata: " + abi);
                }
                supportedAbis.add(abi);
            }

            if (!obj.has("artifacts") || !obj.get("artifacts").isJsonObject()) {
                throw new MetadataRejectionException("Missing or invalid artifacts in Companion metadata");
            }
            JsonObject artifactsObj = obj.getAsJsonObject("artifacts");
            Map<String, CompanionDistributionConfig.CompanionArtifact> artifacts = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : artifactsObj.entrySet()) {
                String abiKey = entry.getKey();
                if (!VALID_ARTIFACT_KEYS.contains(abiKey)) {
                    throw new MetadataRejectionException("Unexpected artifact ABI key: " + abiKey);
                }
                if (!entry.getValue().isJsonObject()) {
                    throw new MetadataRejectionException("Invalid artifact object for " + abiKey);
                }
                JsonObject item = entry.getValue().getAsJsonObject();
                String url = requireNonEmptyString(item, "url");
                if (!url.startsWith("https://")) {
                    throw new MetadataRejectionException("Artifact URL must use HTTPS for " + abiKey);
                }
                String sha256 = requireNonEmptyString(item, "sha256").toLowerCase(Locale.ROOT);
                if (!SHA256_HEX_PATTERN.matcher(sha256).matches()) {
                    throw new MetadataRejectionException("Invalid SHA-256 digest for " + abiKey);
                }
                artifacts.put(abiKey, new CompanionDistributionConfig.CompanionArtifact(abiKey, url, sha256));
            }
            if (artifacts.isEmpty()) {
                throw new MetadataRejectionException("No Companion artifacts present in metadata");
            }

            return new CompanionMetadata(
                    schemaVersion,
                    productId,
                    packageName,
                    channel,
                    latestVersionName,
                    latestVersionCode,
                    minPdfForgeVersionCode,
                    minAndroidSdk,
                    ipcProtocolVersion,
                    releaseDate,
                    releaseNotes,
                    supportedAbis,
                    artifacts);
        } catch (JsonParseException | IllegalStateException e) {
            throw new MetadataRejectionException("Malformed Companion metadata JSON", e);
        }
    }

    public static void checkCompatibility(
            @NonNull CompanionMetadata meta,
            int appVersionCode,
            int deviceSdkInt,
            long installedCompanionVersionCode) throws IOException {
        if (appVersionCode < meta.minPdfForgeVersionCode) {
            throw new MetadataRejectionException("Please update PDF Forge before installing PaddleOCR Companion (requires app version "
                    + meta.minPdfForgeVersionCode + ")");
        }
        if (deviceSdkInt < meta.minAndroidSdk) {
            throw new MetadataRejectionException("PaddleOCR Companion requires Android API " + meta.minAndroidSdk + " or higher");
        }
        if (installedCompanionVersionCode > 0 && meta.latestVersionCode < installedCompanionVersionCode) {
            throw new MetadataRejectionException("Installed PaddleOCR Companion is newer than available release; downgrade blocked");
        }
    }

    @Nullable
    public static CompanionDistributionConfig.CompanionArtifact resolveArtifact(
            @NonNull CompanionMetadata meta,
            @Nullable String[] deviceAbis) {
        if (deviceAbis != null) {
            for (String rawAbi : deviceAbis) {
                if (rawAbi == null) continue;
                String abi = rawAbi.trim().toLowerCase(Locale.ROOT);
                if (meta.supportedAbis.contains(abi)) {
                    CompanionDistributionConfig.CompanionArtifact artifact = meta.artifacts.get(abi);
                    if (artifact != null) {
                        return artifact;
                    }
                }
            }
        }
        return meta.artifacts.get("universal");
    }

    @NonNull
    public static CompanionDistributionConfig.CompanionArtifact fetchAndResolveForDevice(
            @NonNull Context context) throws IOException {
        CompanionMetadataClient client = new CompanionMetadataClient(context);
        CompanionMetadata meta = client.fetchMetadata(false);
        long installedVersionCode = getInstalledCompanionVersionCode(context);
        checkCompatibility(meta, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, installedVersionCode);
        CompanionDistributionConfig.CompanionArtifact artifact =
                resolveArtifact(meta, Build.SUPPORTED_ABIS);
        if (artifact == null) {
            throw new MetadataRejectionException("No compatible PaddleOCR Companion APK found for this device");
        }
        return artifact;
    }

    public static long getInstalledCompanionVersionCode(@NonNull Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(OcrIpcConstants.COMPANION_PACKAGE_NAME, 0);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode()
                    : info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0L;
        }
    }

    @Nullable
    private CompanionMetadata readValidCachedMetadata(long nowMs, long maxAgeMs) {
        if (cacheFile == null || cacheTimestampFile == null
                || !cacheFile.exists() || !cacheTimestampFile.exists()) {
            return null;
        }
        try {
            long fetchedAt = Long.parseLong(readFileUtf8(cacheTimestampFile).trim());
            long age = nowMs - fetchedAt;
            if (age < 0 || age > maxAgeMs) {
                return null;
            }
            String raw = readFileUtf8(cacheFile);
            return parseAndValidate(raw);
        } catch (IOException | NumberFormatException e) {
            deleteQuietly(cacheFile);
            deleteQuietly(cacheTimestampFile);
            return null;
        }
    }

    private void writeCache(@NonNull String rawJson, long nowMs) {
        if (cacheFile == null || cacheTimestampFile == null) {
            return;
        }
        try {
            File parent = cacheFile.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            writeFileUtf8(cacheFile, rawJson);
            writeFileUtf8(cacheTimestampFile, Long.toString(nowMs));
        } catch (IOException ignored) {
        }
    }

    private static int requirePositiveInt(@NonNull JsonObject obj, @NonNull String key)
            throws IOException {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            throw new MetadataRejectionException("Missing required field: " + key);
        }
        JsonElement el = obj.get(key);
        if (!el.isJsonPrimitive()) {
            throw new MetadataRejectionException("Invalid integer field: " + key);
        }
        JsonPrimitive prim = el.getAsJsonPrimitive();
        if (!prim.isNumber()) {
            throw new MetadataRejectionException("Invalid integer field: " + key);
        }
        double d = prim.getAsDouble();
        if (d <= 0 || d != Math.floor(d) || d > Integer.MAX_VALUE) {
            throw new MetadataRejectionException("Field must be a positive integer: " + key);
        }
        return (int) d;
    }

    @NonNull
    private static String requireNonEmptyString(@NonNull JsonObject obj, @NonNull String key)
            throws IOException {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            throw new MetadataRejectionException("Missing required field: " + key);
        }
        JsonElement el = obj.get(key);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw new MetadataRejectionException("Invalid string field: " + key);
        }
        String str = el.getAsString().trim();
        if (str.isEmpty()) {
            throw new MetadataRejectionException("Field must not be empty: " + key);
        }
        return str;
    }

    @NonNull
    private static String readBoundedString(@NonNull ResponseBody body) throws IOException {
        try (InputStream is = body.byteStream();
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = is.read(buf)) != -1) {
                total += n;
                if (total > MAX_METADATA_BYTES) {
                    throw new IOException("Companion metadata exceeds size limit");
                }
                baos.write(buf, 0, n);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @NonNull
    private static String readFileUtf8(@NonNull File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void writeFileUtf8(@NonNull File file, @NonNull String content) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
    }

    private static void deleteQuietly(@Nullable File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
