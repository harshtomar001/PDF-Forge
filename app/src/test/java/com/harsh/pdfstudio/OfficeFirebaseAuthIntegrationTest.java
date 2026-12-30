package com.harsh.pdfstudio;

import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.utils.FirebaseAuthTokenProvider;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionClient;

import org.junit.After;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OfficeFirebaseAuthIntegrationTest {

    @After
    public void tearDown() {
        FirebaseAuthTokenProvider.setTokenSourceForTesting(null);
    }

    @Test
    public void legacyMigrationWindow_enforcesExactCutoffBoundary() {
        long cutoff = FirebaseAuthTokenProvider.LEGACY_MIGRATION_CUTOFF_UTC_MS;
        assertEquals(1799864341000L, cutoff);
        assertTrue(FirebaseAuthTokenProvider.isWithinLegacyMigrationWindow(cutoff - 1));
        assertFalse(FirebaseAuthTokenProvider.isWithinLegacyMigrationWindow(cutoff));
        assertFalse(FirebaseAuthTokenProvider.isWithinLegacyMigrationWindow(cutoff + 1000L));
    }

    @Test
    public void tokenProvider_reusesSessionAndSupportsForceRefresh() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        FirebaseAuthTokenProvider.setTokenSourceForTesting(forceRefresh -> {
            int n = calls.incrementAndGet();
            return forceRefresh ? "refreshed-token-" + n : "cached-token-" + n;
        });

        assertEquals("cached-token-1", FirebaseAuthTokenProvider.getIdToken(false));
        assertEquals("refreshed-token-2", FirebaseAuthTokenProvider.getIdToken(true));
        assertEquals(2, calls.get());
    }

    @Test
    public void tokenProvider_propagatesAuthExceptionAndFallbackFlag() throws Exception {
        FirebaseAuthTokenProvider.setTokenSourceForTesting(forceRefresh -> {
            throw new FirebaseAuthTokenProvider.AuthException("Anonymous auth disabled", true);
        });

        try {
            FirebaseAuthTokenProvider.getIdToken(false);
        } catch (FirebaseAuthTokenProvider.AuthException expected) {
            assertTrue(expected.allowLegacyFallback);
            assertEquals("Anonymous auth disabled", expected.getMessage());
            return;
        }
        throw new AssertionError("Expected AuthException");
    }

    @Test
    public void officeApiConfig_pointsToAzureHttpsEndpoints() {
        assertEquals(
                "https://pdfforge-api.bravecliff-57fc8ba7.indonesiacentral.azurecontainerapps.io",
                OfficeApiConfig.getBaseUrl()
        );
        assertEquals(
                "https://pdfforge-api.bravecliff-57fc8ba7.indonesiacentral.azurecontainerapps.io/PDFStudio/docx-to-pdf",
                OfficeApiConfig.buildEndpointUrl(OfficeApiConfig.DocumentType.DOCX)
        );
        assertEquals(
                "https://pdfforge-api.bravecliff-57fc8ba7.indonesiacentral.azurecontainerapps.io/PDFStudio/pptx-to-pdf",
                OfficeApiConfig.buildEndpointUrl(OfficeApiConfig.DocumentType.PPTX)
        );
        assertTrue(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.REMOTE, OfficeApiConfig.getBaseUrl()));
        assertFalse(OfficeApiConfig.isConversionEnabled(false, OfficeApiConfig.Mode.REMOTE, "http://insecure.example"));
    }

    @Test
    public void blockingConversionException_distinguishesAuthNetworkAndConversionErrors() {
        OfficeConversionClient.BlockingConversionException authEx =
                new OfficeConversionClient.BlockingConversionException(false, true, "Auth failed");
        assertTrue(authEx.authError);
        assertFalse(authEx.networkError);

        OfficeConversionClient.BlockingConversionException netEx =
                new OfficeConversionClient.BlockingConversionException(true, "Timeout");
        assertFalse(netEx.authError);
        assertTrue(netEx.networkError);

        assertEquals("ERR_AUTH", PdfProcessingContract.ERR_AUTH);
    }
}
