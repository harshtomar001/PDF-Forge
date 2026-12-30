package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.ocr.CompanionApkInstaller;
import com.harsh.pdfstudio.ocr.CompanionDistributionConfig;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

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
}
