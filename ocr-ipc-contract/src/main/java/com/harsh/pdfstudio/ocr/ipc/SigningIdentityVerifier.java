package com.harsh.pdfstudio.ocr.ipc;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Set;

/**
 * Defense-in-depth signing certificate identity verifier across API 26-36.
 * Compares target package SHA-256 signing digests against the local application's
 * own signing digest (automatically handling debug vs release signing without
 * hardcoding any certificate secrets).
 */
public final class SigningIdentityVerifier {

    private SigningIdentityVerifier() {
    }

    public static boolean verifyPackageMatchesSelf(
            @NonNull Context context,
            @NonNull String targetPackageName) {
        PackageManager pm = context.getPackageManager();
        Set<String> selfDigests = getSigningCertSha256Digests(pm, context.getPackageName());
        if (selfDigests.isEmpty()) {
            return false;
        }
        Set<String> targetDigests = getSigningCertSha256Digests(pm, targetPackageName);
        if (targetDigests.isEmpty()) {
            return false;
        }
        for (String digest : targetDigests) {
            if (selfDigests.contains(digest)) {
                return true;
            }
        }
        return false;
    }

    public static boolean verifyCallingUid(
            @NonNull Context context,
            int callingUid,
            @NonNull String expectedPackageName) {
        if (callingUid <= 0) {
            return false;
        }
        PackageManager pm = context.getPackageManager();
        String[] packages = pm.getPackagesForUid(callingUid);
        if (packages == null || packages.length == 0) {
            return false;
        }
        boolean packageMatched = false;
        for (String pkg : packages) {
            if (expectedPackageName.equals(pkg)) {
                packageMatched = true;
                break;
            }
        }
        if (!packageMatched) {
            return false;
        }
        return verifyPackageMatchesSelf(context, expectedPackageName);
    }

    @NonNull
    public static Set<String> getSigningCertSha256Digests(
            @NonNull PackageManager pm,
            @NonNull String packageName) {
        Set<String> digests = new HashSet<>();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = pm.getPackageInfo(
                        packageName, PackageManager.GET_SIGNING_CERTIFICATES);
                if (info.signingInfo == null) {
                    return digests;
                }
                Signature[] signatures = info.signingInfo.hasMultipleSigners()
                        ? info.signingInfo.getApkContentsSigners()
                        : info.signingInfo.getSigningCertificateHistory();
                collectDigests(signatures, digests);
            } else {
                @SuppressWarnings("deprecation")
                PackageInfo info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES);
                @SuppressWarnings("deprecation")
                Signature[] signatures = info.signatures;
                collectDigests(signatures, digests);
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return digests;
    }

    private static void collectDigests(@Nullable Signature[] signatures, @NonNull Set<String> out) {
        if (signatures == null) {
            return;
        }
        for (Signature sig : signatures) {
            if (sig == null) {
                continue;
            }
            String hex = sha256Hex(sig.toByteArray());
            if (hex != null) {
                out.add(hex);
            }
        }
    }

    @Nullable
    private static String sha256Hex(@NonNull byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }
}
