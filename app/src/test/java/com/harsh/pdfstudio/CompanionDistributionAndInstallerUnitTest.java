package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.ocr.CompanionApkInstaller;
import com.harsh.pdfstudio.ocr.CompanionDistributionConfig;
import com.harsh.pdfstudio.ocr.CompanionMetadataClient;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class CompanionDistributionAndInstallerUnitTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @After
    public void tearDown() {
        CompanionDistributionConfig.reset();
    }

    @Test
    public void websiteRoute_requiresHttpsUrlAnd64HexSha256() {
        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.WEBSITE,
                "",
                "",
                "");
        assertEquals(CompanionDistributionConfig.DistributionRoute.WEBSITE, CompanionDistributionConfig.getRoute());
        assertFalse(CompanionDistributionConfig.isWebsiteDownloadConfigured());

        // HTTP rejected
        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.WEBSITE,
                "http://example.com/companion.apk",
                "a".repeat(64),
                "");
        assertFalse(CompanionDistributionConfig.isWebsiteDownloadConfigured());

        // Invalid SHA-256 rejected
        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.WEBSITE,
                "https://example.com/companion.apk",
                "not-a-sha256",
                "");
        assertFalse(CompanionDistributionConfig.isWebsiteDownloadConfigured());

        // Valid HTTPS + 64-hex SHA-256 accepted
        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.WEBSITE,
                "https://example.com/companion.apk",
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                "");
        assertTrue(CompanionDistributionConfig.isWebsiteDownloadConfigured());
    }

    @Test
    public void playStoreRoute_requiresValidPlayOrMarketUrl() {
        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.PLAY_STORE,
                "",
                "",
                "");
        assertEquals(CompanionDistributionConfig.DistributionRoute.PLAY_STORE, CompanionDistributionConfig.getRoute());
        assertFalse(CompanionDistributionConfig.isPlayStoreListingConfigured());

        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.PLAY_STORE,
                "",
                "",
                "https://play.google.com/store/apps/details?id=com.harsh.pdfstudio.paddleocr");
        assertTrue(CompanionDistributionConfig.isPlayStoreListingConfigured());
    }

    @Test
    public void computeSha256Hex_computesExpectedDigest() throws Exception {
        File f = tempFolder.newFile("companion.apk");
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write("abc".getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                CompanionApkInstaller.computeSha256Hex(f));
    }

    @Test
    public void abiSelection_selectsBestSupportedAbi_orFallsBackToUniversal() {
        String arm64Sha = "1".repeat(64);
        String v7aSha = "2".repeat(64);
        String x8664Sha = "3".repeat(64);
        String univSha = "4".repeat(64);

        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.WEBSITE,
                "https://cdn.example.com/universal.apk",
                univSha,
                "");
        CompanionDistributionConfig.setAbiOverridesForTesting(
                "https://cdn.example.com/arm64.apk", arm64Sha,
                "https://cdn.example.com/armeabi-v7a.apk", v7aSha,
                "https://cdn.example.com/x86_64.apk", x8664Sha);

        // 1. arm64 device selects arm64
        CompanionDistributionConfig.CompanionArtifact arm64 =
                CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"arm64-v8a", "armeabi-v7a"});
        assertNotNull(arm64);
        assertEquals("arm64-v8a", arm64.abi);
        assertEquals("https://cdn.example.com/arm64.apk", arm64.url);
        assertEquals(arm64Sha, arm64.sha256);

        // 2. armeabi-v7a device selects armeabi-v7a
        CompanionDistributionConfig.CompanionArtifact v7a =
                CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"armeabi-v7a"});
        assertNotNull(v7a);
        assertEquals("armeabi-v7a", v7a.abi);
        assertEquals("https://cdn.example.com/armeabi-v7a.apk", v7a.url);
        assertEquals(v7aSha, v7a.sha256);

        // 3. x86_64 device selects x86_64
        CompanionDistributionConfig.CompanionArtifact x64 =
                CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"x86_64", "x86"});
        assertNotNull(x64);
        assertEquals("x86_64", x64.abi);
        assertEquals("https://cdn.example.com/x86_64.apk", x64.url);
        assertEquals(x8664Sha, x64.sha256);

        // 4. Unsupported ABI (e.g. x86 only) falls back to universal
        CompanionDistributionConfig.CompanionArtifact fallback =
                CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"x86"});
        assertNotNull(fallback);
        assertEquals("universal", fallback.abi);
        assertEquals("https://cdn.example.com/universal.apk", fallback.url);
        assertEquals(univSha, fallback.sha256);

        // 5. Incomplete ABI pair (URL without valid SHA) is skipped, never paired with another ABI's SHA
        CompanionDistributionConfig.setAbiOverridesForTesting(
                "https://cdn.example.com/arm64.apk", "bad-sha",
                "https://cdn.example.com/armeabi-v7a.apk", v7aSha,
                "", "");
        CompanionDistributionConfig.CompanionArtifact skippedArm64 =
                CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"arm64-v8a", "armeabi-v7a"});
        assertNotNull(skippedArm64);
        assertEquals("armeabi-v7a", skippedArm64.abi);
        assertEquals(v7aSha, skippedArm64.sha256);

        // 6. Missing universal fallback + no matching ABI -> null
        CompanionDistributionConfig.setOverridesForTesting(
                CompanionDistributionConfig.DistributionRoute.WEBSITE,
                "", "", "");
        assertNull(CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"x86"}));
        assertNull(CompanionDistributionConfig.resolveCompanionArtifact(new String[]{"arm64-v8a"}));
    }

    @Test
    public void resolveWebsiteArtifact_networkAnd5xxPermitValidFallbackOnlyWhenNoCompanionInstalled() throws Exception {
        CompanionDistributionConfig.CompanionArtifact fallbackArtifact =
                new CompanionDistributionConfig.CompanionArtifact(
                        "arm64-v8a",
                        "https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-arm64-v8a-release.apk",
                        "f".repeat(64));

        // 1. Network failure permits valid fallback when no Companion is installed
        CompanionDistributionConfig.CompanionArtifact resolvedOffline =
                CompanionApkInstaller.resolveWebsiteArtifact(
                        () -> {
                            throw new CompanionMetadataClient.MetadataUnavailableException("Simulated network timeout");
                        },
                        () -> fallbackArtifact,
                        0L);
        assertEquals(fallbackArtifact.url, resolvedOffline.url);

        // 2. HTTP 5xx permits fallback when fallback is independently valid and no Companion is installed
        OkHttpClient serverErrClient = new OkHttpClient.Builder()
                .addInterceptor(chain -> new Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body(ResponseBody.create("unavailable", MediaType.get("text/plain")))
                        .build())
                .build();
        CompanionMetadataClient metaClient503 = new CompanionMetadataClient(
                serverErrClient,
                CompanionMetadataClient.TRUSTED_METADATA_URL,
                new File(tempFolder.getRoot(), "absent_cache.json"));

        CompanionDistributionConfig.CompanionArtifact resolved503 =
                CompanionApkInstaller.resolveWebsiteArtifact(
                        () -> {
                            CompanionMetadataClient.CompanionMetadata meta = metaClient503.fetchMetadata(true, 1_000_000L);
                            return CompanionMetadataClient.resolveArtifact(meta, new String[]{"arm64-v8a"});
                        },
                        () -> fallbackArtifact,
                        0L);
        assertEquals(fallbackArtifact.url, resolved503.url);

        // 3. HTTP 5xx with Companion already installed (v1) blocks blind fallback to prevent downgrade
        try {
            CompanionApkInstaller.resolveWebsiteArtifact(
                    () -> {
                        metaClient503.fetchMetadata(true, 1_000_000L);
                        return fallbackArtifact;
                    },
                    () -> fallbackArtifact,
                    1L);
            org.junit.Assert.fail("Expected IOException when Companion is already installed and metadata is unavailable");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("connect to the internet"));
        }
    }

    @Test
    public void resolveWebsiteArtifact_metadataRejectionNeverPermitsFallback() {
        CompanionDistributionConfig.CompanionArtifact fallbackArtifact =
                new CompanionDistributionConfig.CompanionArtifact(
                        "arm64-v8a",
                        "https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-arm64-v8a-release.apk",
                        "f".repeat(64));

        String validJson = "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"productId\": \"pdf-forge-paddleocr-companion\",\n"
                + "  \"packageName\": \"com.harsh.pdfstudio.paddleocr\",\n"
                + "  \"channel\": \"stable\",\n"
                + "  \"latestVersionName\": \"1.0.0\",\n"
                + "  \"latestVersionCode\": 1,\n"
                + "  \"minPdfForgeVersionCode\": 1,\n"
                + "  \"minAndroidSdk\": 26,\n"
                + "  \"ipcProtocolVersion\": 1,\n"
                + "  \"releaseDate\": \"2026-12-31\",\n"
                + "  \"releaseNotes\": \"Notes\",\n"
                + "  \"supportedAbis\": [\"arm64-v8a\"],\n"
                + "  \"artifacts\": {\n"
                + "    \"arm64-v8a\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-arm64-v8a-release.apk\", \"sha256\": \"" + "a".repeat(64) + "\" }\n"
                + "  }\n"
                + "}";

        String[] rejectedPayloads = {
                "{invalid json",
                validJson.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"),
                validJson.replace("a".repeat(64), "bad-checksum"),
                validJson.replace("\"ipcProtocolVersion\": 1", "\"ipcProtocolVersion\": 99")
        };

        for (String payload : rejectedPayloads) {
            try {
                CompanionApkInstaller.resolveWebsiteArtifact(
                        () -> {
                            CompanionMetadataClient.CompanionMetadata meta =
                                    CompanionMetadataClient.parseAndValidate(payload);
                            return CompanionMetadataClient.resolveArtifact(meta, new String[]{"arm64-v8a"});
                        },
                        () -> fallbackArtifact,
                        0L);
                org.junit.Assert.fail("Expected MetadataRejectionException for payload: " + payload);
            } catch (CompanionMetadataClient.MetadataRejectionException expected) {
                // Expected: never falls back
            } catch (IOException unexpected) {
                org.junit.Assert.fail("Expected MetadataRejectionException, got " + unexpected);
            }
        }

        // Compatibility rejections (minPdfForgeVersionCode, minAndroidSdk, downgrade) never fall back
        try {
            CompanionMetadataClient.CompanionMetadata meta = CompanionMetadataClient.parseAndValidate(validJson);
            CompanionApkInstaller.resolveWebsiteArtifact(
                    () -> {
                        CompanionMetadataClient.checkCompatibility(meta, 0, 26, 0L);
                        return fallbackArtifact;
                    },
                    () -> fallbackArtifact,
                    0L);
            org.junit.Assert.fail("Expected minPdfForgeVersionCode rejection");
        } catch (CompanionMetadataClient.MetadataRejectionException expected) {
            assertTrue(expected.getMessage().contains("update PDF Forge"));
        } catch (IOException unexpected) {
            org.junit.Assert.fail("Expected MetadataRejectionException");
        }

        try {
            CompanionMetadataClient.CompanionMetadata meta = CompanionMetadataClient.parseAndValidate(validJson);
            CompanionApkInstaller.resolveWebsiteArtifact(
                    () -> {
                        CompanionMetadataClient.checkCompatibility(meta, 1, 24, 0L);
                        return fallbackArtifact;
                    },
                    () -> fallbackArtifact,
                    0L);
            org.junit.Assert.fail("Expected minAndroidSdk rejection");
        } catch (CompanionMetadataClient.MetadataRejectionException expected) {
            assertTrue(expected.getMessage().contains("Android API 26"));
        } catch (IOException unexpected) {
            org.junit.Assert.fail("Expected MetadataRejectionException");
        }

        try {
            CompanionMetadataClient.CompanionMetadata meta = CompanionMetadataClient.parseAndValidate(validJson);
            CompanionApkInstaller.resolveWebsiteArtifact(
                    () -> {
                        CompanionMetadataClient.checkCompatibility(meta, 1, 26, 2L);
                        return fallbackArtifact;
                    },
                    () -> fallbackArtifact,
                    2L);
            org.junit.Assert.fail("Expected downgrade rejection");
        } catch (CompanionMetadataClient.MetadataRejectionException expected) {
            assertTrue(expected.getMessage().contains("downgrade blocked"));
        } catch (IOException unexpected) {
            org.junit.Assert.fail("Expected MetadataRejectionException");
        }
    }

    @Test
    public void isArchiveCompatible_enforcesDowngradeMinSdkCertPackageAndValidMetadata() {
        // No Companion installed -> v1.0.0 (code 1) allowed
        assertTrue(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 1L, 26, true, 0L, 26));

        // Same version installed (code 1 -> 1) -> allowed
        assertTrue(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 1L, 26, true, 1L, 34));

        // Newer archive available (code 1 -> 2, v1.1.0) -> allowed
        assertTrue(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 2L, 26, true, 1L, 34));

        // Older archive than installed (code 2 installed, archive code 1) -> rejected
        assertFalse(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 1L, 26, true, 2L, 34));

        // Archive minSdk higher than device SDK -> rejected
        assertFalse(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 2L, 30, true, 0L, 26));

        // Invalid/missing archive metadata (version <= 0, minSdk <= 0, wrong package, bad cert) -> rejected
        assertFalse(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 0L, 26, true, 0L, 34));
        assertFalse(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 1L, 0, true, 0L, 34));
        assertFalse(CompanionApkInstaller.isArchiveCompatible(
                "com.evil.companion", 1L, 26, true, 0L, 34));
        assertFalse(CompanionApkInstaller.isArchiveCompatible(
                OcrIpcConstants.COMPANION_PACKAGE_NAME, 1L, 26, false, 0L, 34));
    }
}
