package com.harsh.pdfstudio.ocr;

import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.harsh.pdfstudio.BuildConfig;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Distribution route and companion acquisition configuration.
 * Supports ABI-specific companion APKs (arm64-v8a, armeabi-v7a, x86_64) with universal fallback.
 * Production URLs and SHA-256 digests must be supplied via Gradle properties/env;
 * empty placeholders are never fabricated into fake production endpoints.
 */
public final class CompanionDistributionConfig {

    public enum DistributionRoute {
        PLAY_STORE,
        WEBSITE
    }

    public static final class CompanionArtifact {
        @NonNull public final String abi;
        @NonNull public final String url;
        @NonNull public final String sha256;

        public CompanionArtifact(@NonNull String abi, @NonNull String url, @NonNull String sha256) {
            this.abi = abi;
            this.url = url;
            this.sha256 = sha256;
        }
    }

    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");

    @Nullable
    private static volatile DistributionRoute overrideRoute;
    @Nullable
    private static volatile String overrideApkUrl;
    @Nullable
    private static volatile String overrideApkSha256;
    @Nullable
    private static volatile String overrideArm64Url;
    @Nullable
    private static volatile String overrideArm64Sha256;
    @Nullable
    private static volatile String overrideArmeabiUrl;
    @Nullable
    private static volatile String overrideArmeabiSha256;
    @Nullable
    private static volatile String overrideX8664Url;
    @Nullable
    private static volatile String overrideX8664Sha256;
    @Nullable
    private static volatile String overridePlayStoreUrl;

    private CompanionDistributionConfig() {
    }

    @NonNull
    public static DistributionRoute getRoute() {
        DistributionRoute ov = overrideRoute;
        if (ov != null) {
            return ov;
        }
        if ("website".equalsIgnoreCase(BuildConfig.PADDLEOCR_DISTRIBUTION_ROUTE)) {
            return DistributionRoute.WEBSITE;
        }
        return DistributionRoute.PLAY_STORE;
    }

    @NonNull
    public static String getCompanionApkUrl() {
        String ov = overrideApkUrl;
        return ov != null ? ov.trim() : BuildConfig.PADDLEOCR_COMPANION_APK_URL.trim();
    }

    @NonNull
    public static String getCompanionApkSha256() {
        String ov = overrideApkSha256;
        return ov != null
                ? ov.trim().toLowerCase(Locale.ROOT)
                : BuildConfig.PADDLEOCR_COMPANION_APK_SHA256.trim().toLowerCase(Locale.ROOT);
    }

    @NonNull
    public static String getPlayStoreUrl() {
        String ov = overridePlayStoreUrl;
        return ov != null ? ov.trim() : BuildConfig.PADDLEOCR_PLAY_STORE_URL.trim();
    }

    public static boolean isWebsiteDownloadConfigured() {
        return resolveCompanionArtifact() != null;
    }

    @Nullable
    public static CompanionArtifact resolveCompanionArtifact() {
        return resolveCompanionArtifact(Build.SUPPORTED_ABIS);
    }

    @Nullable
    public static CompanionArtifact resolveCompanionArtifact(@Nullable String[] supportedAbis) {
        if (supportedAbis != null) {
            for (String rawAbi : supportedAbis) {
                if (rawAbi == null) continue;
                String abi = rawAbi.trim().toLowerCase(Locale.ROOT);
                CompanionArtifact candidate = resolveForExactAbi(abi);
                if (candidate != null) {
                    return candidate;
                }
            }
        }
        String universalUrl = getCompanionApkUrl();
        String universalSha = getCompanionApkSha256();
        if (isValidPair(universalUrl, universalSha)) {
            return new CompanionArtifact("universal", universalUrl, universalSha);
        }
        return null;
    }

    @Nullable
    private static CompanionArtifact resolveForExactAbi(@NonNull String abi) {
        String url;
        String sha;
        switch (abi) {
            case "arm64-v8a":
                url = pick(overrideArm64Url, BuildConfig.PADDLEOCR_COMPANION_ARM64_APK_URL);
                sha = pick(overrideArm64Sha256, BuildConfig.PADDLEOCR_COMPANION_ARM64_APK_SHA256)
                        .toLowerCase(Locale.ROOT);
                break;
            case "armeabi-v7a":
                url = pick(overrideArmeabiUrl, BuildConfig.PADDLEOCR_COMPANION_ARMEABI_V7A_APK_URL);
                sha = pick(overrideArmeabiSha256, BuildConfig.PADDLEOCR_COMPANION_ARMEABI_V7A_APK_SHA256)
                        .toLowerCase(Locale.ROOT);
                break;
            case "x86_64":
                url = pick(overrideX8664Url, BuildConfig.PADDLEOCR_COMPANION_X86_64_APK_URL);
                sha = pick(overrideX8664Sha256, BuildConfig.PADDLEOCR_COMPANION_X86_64_APK_SHA256)
                        .toLowerCase(Locale.ROOT);
                break;
            default:
                return null;
        }
        return isValidPair(url, sha) ? new CompanionArtifact(abi, url, sha) : null;
    }

    @NonNull
    private static String pick(@Nullable String overrideVal, @NonNull String buildConfigVal) {
        return overrideVal != null ? overrideVal.trim() : buildConfigVal.trim();
    }

    private static boolean isValidPair(@NonNull String url, @NonNull String sha) {
        return url.startsWith("https://") && SHA256_HEX_PATTERN.matcher(sha).matches();
    }

    public static boolean isPlayStoreListingConfigured() {
        String url = getPlayStoreUrl();
        return url.startsWith("https://") || url.startsWith("market://");
    }

    @VisibleForTesting
    public static void setOverridesForTesting(
            @Nullable DistributionRoute route,
            @Nullable String apkUrl,
            @Nullable String apkSha256,
            @Nullable String playStoreUrl) {
        overrideRoute = route;
        overrideApkUrl = apkUrl;
        overrideApkSha256 = apkSha256;
        overridePlayStoreUrl = playStoreUrl;
    }

    @VisibleForTesting
    public static void setAbiOverridesForTesting(
            @Nullable String arm64Url,
            @Nullable String arm64Sha256,
            @Nullable String armeabiUrl,
            @Nullable String armeabiSha256,
            @Nullable String x8664Url,
            @Nullable String x8664Sha256) {
        overrideArm64Url = arm64Url;
        overrideArm64Sha256 = arm64Sha256;
        overrideArmeabiUrl = armeabiUrl;
        overrideArmeabiSha256 = armeabiSha256;
        overrideX8664Url = x8664Url;
        overrideX8664Sha256 = x8664Sha256;
    }

    @VisibleForTesting
    public static void reset() {
        overrideRoute = null;
        overrideApkUrl = null;
        overrideApkSha256 = null;
        overrideArm64Url = null;
        overrideArm64Sha256 = null;
        overrideArmeabiUrl = null;
        overrideArmeabiSha256 = null;
        overrideX8664Url = null;
        overrideX8664Sha256 = null;
        overridePlayStoreUrl = null;
    }
}
