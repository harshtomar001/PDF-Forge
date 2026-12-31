package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.harsh.pdfstudio.ocr.CompanionDistributionConfig;
import com.harsh.pdfstudio.ocr.CompanionMetadataClient;
import com.harsh.pdfstudio.ocr.ipc.OcrIpcConstants;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class CompanionMetadataClientUnitTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private static final String ARM64_SHA = "f83ae5670a08134dcd82232420cce3133b2d42257654a7b48406b19aeefecac6";
    private static final String V7A_SHA = "6b30bbe985ad2fa830f8f6a0e5737b369d61f29de97a244baa2707d055bd7573";
    private static final String X64_SHA = "8c8a4059bc7dd316b31f0df301c922495c410ddbe4f35c45ba6ad02612b9671e";
    private static final String UNIV_SHA = "3f9002a74ed98ef965f36460599b35592e663cd2f35a9180959e778239d58db3";

    private static String validJson(int versionCode, String versionName) {
        return "{\n"
                + "  \"schemaVersion\": 1,\n"
                + "  \"productId\": \"pdf-forge-paddleocr-companion\",\n"
                + "  \"packageName\": \"com.harsh.pdfstudio.paddleocr\",\n"
                + "  \"channel\": \"stable\",\n"
                + "  \"latestVersionName\": \"" + versionName + "\",\n"
                + "  \"latestVersionCode\": " + versionCode + ",\n"
                + "  \"minPdfForgeVersionCode\": 1,\n"
                + "  \"minAndroidSdk\": 26,\n"
                + "  \"ipcProtocolVersion\": 1,\n"
                + "  \"releaseDate\": \"2026-12-31\",\n"
                + "  \"releaseNotes\": \"Optional PaddleOCR Companion APK\",\n"
                + "  \"supportedAbis\": [\"arm64-v8a\", \"armeabi-v7a\", \"x86_64\"],\n"
                + "  \"artifacts\": {\n"
                + "    \"arm64-v8a\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-arm64-v8a-release.apk\", \"sha256\": \"" + ARM64_SHA + "\" },\n"
                + "    \"armeabi-v7a\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-armeabi-v7a-release.apk\", \"sha256\": \"" + V7A_SHA + "\" },\n"
                + "    \"x86_64\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-x86_64-release.apk\", \"sha256\": \"" + X64_SHA + "\" },\n"
                + "    \"universal\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-universal-release.apk\", \"sha256\": \"" + UNIV_SHA + "\" }\n"
                + "  }\n"
                + "}";
    }

    private static OkHttpClient mockClient(Interceptor interceptor) {
        return new OkHttpClient.Builder().addInterceptor(interceptor).build();
    }

    private static Response jsonResponse(Request req, int code, String body) {
        return new Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(code == 200 ? "OK" : "ERR")
                .body(ResponseBody.create(body, MediaType.get("application/json")))
                .build();
    }

    @Test
    public void parseAndValidate_validMetadata_succeeds() throws Exception {
        CompanionMetadataClient.CompanionMetadata meta =
                CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0"));
        assertEquals(1, meta.schemaVersion);
        assertEquals("pdf-forge-paddleocr-companion", meta.productId);
        assertEquals(OcrIpcConstants.COMPANION_PACKAGE_NAME, meta.packageName);
        assertEquals(1, meta.latestVersionCode);
        assertEquals("1.0.0", meta.latestVersionName);
        assertEquals(26, meta.minAndroidSdk);
        assertEquals(4, meta.artifacts.size());
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_missingRequiredFields_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate("{\"schemaVersion\":1}");
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_wrongSchemaVersion_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace("\"schemaVersion\": 1", "\"schemaVersion\": 99"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_wrongProductId_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace("pdf-forge-paddleocr-companion", "other-app"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_wrongPackageName_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace("com.harsh.pdfstudio.paddleocr", "com.evil.fake"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_invalidVersionValues_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(0, "1.0.0"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_invalidAndroidSdk_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace("\"minAndroidSdk\": 26", "\"minAndroidSdk\": 19"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_invalidAbiDeclaration_throws() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace("\"arm64-v8a\",", "\"mips64\","));
    }

    @Test
    public void resolveArtifact_missingAbiAndUniversalFallback() throws Exception {
        String withoutArm64 = validJson(1, "1.0.0").replace(
                "\"arm64-v8a\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-arm64-v8a-release.apk\", \"sha256\": \"" + ARM64_SHA + "\" },",
                "");
        CompanionMetadataClient.CompanionMetadata meta = CompanionMetadataClient.parseAndValidate(withoutArm64);

        // Missing arm64-v8a artifact falls back to universal
        CompanionDistributionConfig.CompanionArtifact fallback =
                CompanionMetadataClient.resolveArtifact(meta, new String[]{"arm64-v8a"});
        assertNotNull(fallback);
        assertEquals("universal", fallback.abi);
        assertEquals(UNIV_SHA, fallback.sha256);

        // Exact ABI match when present
        CompanionDistributionConfig.CompanionArtifact v7a =
                CompanionMetadataClient.resolveArtifact(meta, new String[]{"armeabi-v7a"});
        assertNotNull(v7a);
        assertEquals("armeabi-v7a", v7a.abi);
        assertEquals(V7A_SHA, v7a.sha256);

        // Missing both ABI and universal -> null
        String withoutUniversal = withoutArm64.replace(
                ",\n    \"universal\": { \"url\": \"https://github.com/harshtomar001/PDF-Forge/releases/download/paddleocr-companion-v1.0.0/paddleocr-companion-universal-release.apk\", \"sha256\": \"" + UNIV_SHA + "\" }",
                "");
        CompanionMetadataClient.CompanionMetadata noUnivMeta = CompanionMetadataClient.parseAndValidate(withoutUniversal);
        assertNull(CompanionMetadataClient.resolveArtifact(noUnivMeta, new String[]{"arm64-v8a"}));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_httpUrlRejected() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace("https://github.com", "http://github.com"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_invalidSha256Rejected() throws Exception {
        CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0").replace(ARM64_SHA, "deadbeef"));
    }

    @Test(expected = IOException.class)
    public void parseAndValidate_malformedJsonRejected() throws Exception {
        CompanionMetadataClient.parseAndValidate("{not valid json");
    }

    @Test
    public void fetchMetadata_cacheFreshStaleGraceAndExpiryBehaviour() throws Exception {
        File cacheFile = new File(tempFolder.newFolder("meta_cache"), "meta.json");
        AtomicInteger calls = new AtomicInteger(0);
        AtomicInteger statusCode = new AtomicInteger(200);
        AtomicInteger versionCode = new AtomicInteger(1);

        OkHttpClient client = mockClient(chain -> {
            calls.incrementAndGet();
            if (statusCode.get() != 200) {
                return jsonResponse(chain.request(), statusCode.get(), "error");
            }
            return jsonResponse(chain.request(), 200, validJson(versionCode.get(), "1.0.0"));
        });

        CompanionMetadataClient metaClient = new CompanionMetadataClient(
                client,
                CompanionMetadataClient.TRUSTED_METADATA_URL,
                cacheFile);

        long t0 = 1_000_000_000L;
        CompanionMetadataClient.CompanionMetadata first = metaClient.fetchMetadata(false, t0);
        assertEquals(1, first.latestVersionCode);
        assertEquals(1, calls.get());

        // Within fresh TTL -> uses validated cache without hitting network
        CompanionMetadataClient.CompanionMetadata cached = metaClient.fetchMetadata(false, t0 + 60_000L);
        assertEquals(1, cached.latestVersionCode);
        assertEquals(1, calls.get());

        // After fresh TTL (7h), network fails (HTTP 503) -> uses bounded stale-grace cache (< 24h)
        statusCode.set(503);
        CompanionMetadataClient.CompanionMetadata grace = metaClient.fetchMetadata(
                false, t0 + CompanionMetadataClient.FRESH_CACHE_TTL_MS + 60_000L);
        assertEquals(1, grace.latestVersionCode);
        assertEquals(2, calls.get());

        // Beyond max stale TTL (25h), network still failing -> must fail, no indefinite stale cache
        try {
            metaClient.fetchMetadata(false, t0 + CompanionMetadataClient.MAX_STALE_CACHE_TTL_MS + 60_000L);
            fail("Expected IOException when cache is expired and network fails");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("503"));
        }

        // Network recovers with newer Companion version (v2) -> updates cache
        statusCode.set(200);
        versionCode.set(2);
        CompanionMetadataClient.CompanionMetadata updated = metaClient.fetchMetadata(
                false, t0 + CompanionMetadataClient.MAX_STALE_CACHE_TTL_MS + 120_000L);
        assertEquals(2, updated.latestVersionCode);
    }

    @Test
    public void fetchMetadata_networkFailureWithoutCache_throws() {
        OkHttpClient failingClient = mockClient(chain -> {
            throw new IOException("Simulated offline network");
        });
        CompanionMetadataClient client = new CompanionMetadataClient(
                failingClient,
                CompanionMetadataClient.TRUSTED_METADATA_URL,
                new File(tempFolder.getRoot(), "missing_cache.json"));
        try {
            client.fetchMetadata(false, 1_000_000L);
            fail("Expected IOException");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Simulated offline network"));
        }
    }

    @Test
    public void checkCompatibility_blocksDowngradeMinAppVersionAndMinSdk() throws Exception {
        CompanionMetadataClient.CompanionMetadata meta =
                CompanionMetadataClient.parseAndValidate(validJson(1, "1.0.0")
                        .replace("\"minPdfForgeVersionCode\": 1", "\"minPdfForgeVersionCode\": 5"));

        // Installed Companion newer than metadata (v2 installed, metadata v1) -> downgrade blocked
        try {
            CompanionMetadataClient.checkCompatibility(meta, 5, 26, 2L);
            fail("Expected downgrade rejection");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("downgrade blocked"));
        }

        // Minimum PDF Forge version incompatibility
        try {
            CompanionMetadataClient.checkCompatibility(meta, 4, 26, 0L);
            fail("Expected minPdfForgeVersionCode rejection");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("update PDF Forge"));
        }

        // Minimum Android SDK incompatibility
        try {
            CompanionMetadataClient.checkCompatibility(meta, 5, 25, 0L);
            fail("Expected minAndroidSdk rejection");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Android API 26"));
        }

        // Compatible device & app & fresh install -> passes
        CompanionMetadataClient.checkCompatibility(meta, 5, 26, 0L);
    }
}
