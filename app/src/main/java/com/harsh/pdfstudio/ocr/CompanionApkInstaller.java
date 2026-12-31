package com.harsh.pdfstudio.ocr;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.FileProvider;

import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;
import com.harsh.pdfstudio.ocr.ipc.SigningIdentityVerifier;
import com.harsh.pdfstudio.utils.AppExecutors;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Handles user-initiated PaddleOCR companion acquisition across two explicit routes:
 * - Website: HTTPS download -> SHA-256 verification -> PackageArchiveInfo check -> FileProvider installer.
 * - Play Store: Opens the configured Play Store listing without sideloading or REQUEST_INSTALL_PACKAGES.
 */
public final class CompanionApkInstaller {

    public interface InstallListener {
        void onProgress(int percent);

        void onReadyToInstall(@NonNull Intent installerIntent);

        void onUnknownSourcesPermissionRequired(@NonNull Intent settingsIntent);

        void onFailed(@NonNull String error);
    }

    private static final long MIN_REQUIRED_FREE_BYTES = 40L * 1024L * 1024L;
    private static final String APK_DIR = "companion_apk";
    private static final String APK_FILE_NAME = "paddleocr-companion.apk";

    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    @Nullable
    private volatile Call activeCall;
    @Nullable
    private volatile Handler mainHandler;
    @Nullable
    private volatile File pendingVerifiedApk;

    public boolean isInFlight() {
        return inFlight.get();
    }

    public void cancel() {
        cancelled.set(true);
        Call call = activeCall;
        if (call != null) {
            call.cancel();
        }
    }

    @Nullable
    public Intent buildPendingInstallerIntentIfReady(@NonNull Context context) {
        File apk = pendingVerifiedApk;
        if (apk == null || !apk.exists() || !canRequestPackageInstalls(context)) {
            return null;
        }
        return buildApkInstallerIntent(context, apk);
    }

    public void clearPendingApk(@NonNull Context context) {
        pendingVerifiedApk = null;
        File dir = new File(context.getCacheDir(), APK_DIR);
        deleteQuietly(new File(dir, APK_FILE_NAME));
        deleteQuietly(new File(dir, APK_FILE_NAME + ".tmp"));
    }

    @Nullable
    public static Intent buildPlayStoreListingIntent(@NonNull Context context) {
        if (!CompanionDistributionConfig.isPlayStoreListingConfigured()) {
            return null;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(CompanionDistributionConfig.getPlayStoreUrl()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (intent.resolveActivity(context.getPackageManager()) != null) {
            return intent;
        }
        return null;
    }

    @VisibleForTesting
    public interface MetadataArtifactSupplier {
        @NonNull
        CompanionDistributionConfig.CompanionArtifact get() throws IOException;
    }

    @VisibleForTesting
    public interface FallbackArtifactSupplier {
        @Nullable
        CompanionDistributionConfig.CompanionArtifact get();
    }

    @NonNull
    @VisibleForTesting
    public static CompanionDistributionConfig.CompanionArtifact resolveWebsiteArtifact(
            @NonNull MetadataArtifactSupplier metadataSupplier,
            @NonNull FallbackArtifactSupplier fallbackSupplier,
            long installedCompanionVersionCode) throws IOException {
        try {
            return metadataSupplier.get();
        } catch (CompanionMetadataClient.MetadataRejectionException rejection) {
            // Non-bypassable validation or compatibility rejection: never fall back.
            throw rejection;
        } catch (IOException unavailableError) {
            if (installedCompanionVersionCode > 0) {
                throw new IOException(
                        "Cannot verify Companion update compatibility offline; please connect to the internet",
                        unavailableError);
            }
            CompanionDistributionConfig.CompanionArtifact fallback = fallbackSupplier.get();
            if (fallback == null) {
                throw unavailableError;
            }
            return fallback;
        }
    }

    public void startWebsiteDownloadAndInstall(
            @NonNull Context context,
            @NonNull InstallListener listener) {
        if (!inFlight.compareAndSet(false, true)) {
            return;
        }
        cancelled.set(false);
        pendingVerifiedApk = null;

        final Context appCtx = context.getApplicationContext();

        AppExecutors.networkIo().execute(() -> {
            File dir = new File(appCtx.getCacheDir(), APK_DIR);
            File tmp = new File(dir, APK_FILE_NAME + ".tmp");
            File target = new File(dir, APK_FILE_NAME);
            try {
                long installedVersionCode =
                        CompanionMetadataClient.getInstalledCompanionVersionCode(appCtx);
                CompanionDistributionConfig.CompanionArtifact artifact = resolveWebsiteArtifact(
                        () -> CompanionMetadataClient.fetchAndResolveForDevice(appCtx),
                        CompanionDistributionConfig::resolveCompanionArtifact,
                        installedVersionCode);

                final String apkUrl = artifact.url;
                final String expectedSha256 = artifact.sha256;

                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IOException("Unable to create companion download directory");
                }
                if (!hasSufficientStorage(dir)) {
                    throw new IOException("Insufficient storage space to download companion APK");
                }
                deleteQuietly(tmp);
                deleteQuietly(target);

                Request req = new Request.Builder().url(apkUrl).get().build();
                Call call = HTTP_CLIENT.newCall(req);
                activeCall = call;
                try (Response resp = call.execute()) {
                    if (!resp.isSuccessful()) {
                        throw new IOException("HTTP " + resp.code() + " downloading companion APK");
                    }
                    ResponseBody body = resp.body();
                    if (body == null) {
                        throw new IOException("Empty response body");
                    }
                    long total = body.contentLength();
                    long readSoFar = 0L;
                    byte[] buf = new byte[16384];
                    try (InputStream is = body.byteStream();
                         FileOutputStream fos = new FileOutputStream(tmp)) {
                        int n;
                        while ((n = is.read(buf)) != -1) {
                            if (cancelled.get()) {
                                throw new IOException("Download cancelled");
                            }
                            fos.write(buf, 0, n);
                            readSoFar += n;
                            if (total > 0) {
                                int pct = (int) Math.min(99L, (100L * readSoFar) / total);
                                postToMain(() -> listener.onProgress(pct));
                            }
                        }
                        fos.flush();
                    }
                }

                String actualSha = computeSha256Hex(tmp);
                if (!expectedSha256.equalsIgnoreCase(actualSha)) {
                    throw new IOException("Downloaded companion APK failed SHA-256 integrity verification");
                }

                if (!tmp.renameTo(target)) {
                    throw new IOException("Failed to finalize downloaded companion APK");
                }

                if (!isExpectedCompanionArchive(appCtx, target)) {
                    deleteQuietly(target);
                    throw new IOException("Downloaded APK failed package or signing certificate verification");
                }

                pendingVerifiedApk = target;
                postToMain(() -> listener.onProgress(100));

                if (!canRequestPackageInstalls(appCtx)) {
                    Intent settingsIntent = new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + appCtx.getPackageName()));
                    postToMain(() -> listener.onUnknownSourcesPermissionRequired(settingsIntent));
                } else {
                    Intent installIntent = buildApkInstallerIntent(appCtx, target);
                    postToMain(() -> listener.onReadyToInstall(installIntent));
                }
            } catch (IOException | RuntimeException e) {
                deleteQuietly(tmp);
                deleteQuietly(target);
                pendingVerifiedApk = null;
                String msg = e.getMessage() != null ? e.getMessage() : "Companion download failed";
                postToMain(() -> listener.onFailed(msg));
            } finally {
                activeCall = null;
                inFlight.set(false);
            }
        });
    }

    public static boolean canRequestPackageInstalls(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return context.getPackageManager().canRequestPackageInstalls();
        }
        return true;
    }

    @NonNull
    public static Intent buildApkInstallerIntent(@NonNull Context context, @NonNull File apkFile) {
        Uri contentUri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".provider",
                apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(contentUri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    @VisibleForTesting
    public static boolean isArchiveCompatible(
            @Nullable String archivePackageName,
            long archiveVersionCode,
            int archiveMinSdkVersion,
            boolean hasMatchingSigningCert,
            long installedCompanionVersionCode,
            int deviceSdkInt) {
        if (!OcrIpcConstants.COMPANION_PACKAGE_NAME.equals(archivePackageName)) {
            return false;
        }
        if (!hasMatchingSigningCert) {
            return false;
        }
        if (archiveVersionCode <= 0L) {
            return false;
        }
        if (archiveMinSdkVersion <= 0 || deviceSdkInt < archiveMinSdkVersion) {
            return false;
        }
        if (installedCompanionVersionCode > 0L && archiveVersionCode < installedCompanionVersionCode) {
            return false;
        }
        return true;
    }

    public static boolean isExpectedCompanionArchive(@NonNull Context context, @NonNull File apkFile) {
        if (!apkFile.exists() || !apkFile.isFile()) {
            return false;
        }
        PackageManager pm = context.getPackageManager();
        Set<String> selfDigests = SigningIdentityVerifier.getSigningCertSha256Digests(
                pm, context.getPackageName());
        if (selfDigests.isEmpty()) {
            return false;
        }

        PackageInfo info;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info = pm.getPackageArchiveInfo(
                    apkFile.getAbsolutePath(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
        } else {
            @SuppressWarnings("deprecation")
            PackageInfo legacyInfo = pm.getPackageArchiveInfo(
                    apkFile.getAbsolutePath(),
                    PackageManager.GET_SIGNATURES);
            info = legacyInfo;
        }
        if (info == null || info.applicationInfo == null) {
            return false;
        }

        Set<String> archiveDigests = extractArchiveCertSha256Digests(info);
        if (archiveDigests.isEmpty()) {
            return false;
        }
        boolean hasMatchingCert = false;
        for (String digest : archiveDigests) {
            if (selfDigests.contains(digest)) {
                hasMatchingCert = true;
                break;
            }
        }
        long archiveVersionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? info.getLongVersionCode()
                : info.versionCode;
        int archiveMinSdkVersion = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                ? info.applicationInfo.minSdkVersion
                : 26;
        long installedVersionCode = CompanionMetadataClient.getInstalledCompanionVersionCode(context);

        return isArchiveCompatible(
                info.packageName,
                archiveVersionCode,
                archiveMinSdkVersion,
                hasMatchingCert,
                installedVersionCode,
                Build.VERSION.SDK_INT);
    }

    @NonNull
    private static Set<String> extractArchiveCertSha256Digests(@NonNull PackageInfo info) {
        Set<String> digests = new HashSet<>();
        Signature[] signatures = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (info.signingInfo != null) {
                signatures = info.signingInfo.hasMultipleSigners()
                        ? info.signingInfo.getApkContentsSigners()
                        : info.signingInfo.getSigningCertificateHistory();
            }
        } else {
            @SuppressWarnings("deprecation")
            Signature[] legacy = info.signatures;
            signatures = legacy;
        }
        if (signatures == null) {
            return digests;
        }
        for (Signature sig : signatures) {
            if (sig == null) continue;
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray());
                StringBuilder sb = new StringBuilder(hash.length * 2);
                for (byte b : hash) {
                    sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                    sb.append(Character.forDigit(b & 0xF, 16));
                }
                digests.add(sb.toString());
            } catch (NoSuchAlgorithmException ignored) {
            }
        }
        return digests;
    }

    @NonNull
    public static String computeSha256Hex(@NonNull File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            try (FileInputStream fis = new FileInputStream(file)) {
                int n;
                while ((n = fis.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
    }

    private static boolean hasSufficientStorage(@NonNull File dir) {
        try {
            StatFs stat = new StatFs(dir.getAbsolutePath());
            return stat.getAvailableBytes() >= MIN_REQUIRED_FREE_BYTES;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static void deleteQuietly(@Nullable File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private void postToMain(@NonNull Runnable r) {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        h.post(r);
    }
}
