package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebSettings;
import android.webkit.WebView;

import androidx.core.content.FileProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.ui.DocxViewerActivity;
import com.harsh.pdfstudio.ui.PDF_View;
import com.harsh.pdfstudio.utils.SafeLog;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

@RunWith(AndroidJUnit4.class)
public class Prod2ComponentSecurityInstrumentedTest {

    @Test
    public void pdfView_validatesIntentsAndHandlesInvalidInputsSafely() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();

        // Missing data
        Intent empty = new Intent(ctx, PDF_View.class);
        assertFalse(PDF_View.isValidPdfViewIntent(empty));
        try (ActivityScenario<PDF_View> ignored = ActivityScenario.launch(empty)) {
            // Finishes without crash
        }

        // Unsupported https scheme
        Intent httpIntent = new Intent(Intent.ACTION_VIEW);
        httpIntent.setClass(ctx, PDF_View.class);
        httpIntent.setDataAndType(Uri.parse("https://example.com/doc.pdf"), "application/pdf");
        assertFalse(PDF_View.isValidPdfViewIntent(httpIntent));
        try (ActivityScenario<PDF_View> ignored = ActivityScenario.launch(httpIntent)) {
            // Finishes without crash
        }

        // Unsupported MIME type
        Intent wrongMime = new Intent(Intent.ACTION_VIEW);
        wrongMime.setClass(ctx, PDF_View.class);
        wrongMime.setDataAndType(Uri.parse("content://example.provider/doc.pdf"), "text/html");
        assertFalse(PDF_View.isValidPdfViewIntent(wrongMime));

        // Non-existent file URI (passes syntax check, fails canReadUri safely)
        File missingFile = new File(ctx.getCacheDir(), "prod2_missing_12345.pdf");
        Intent missingIntent = new Intent(Intent.ACTION_VIEW);
        missingIntent.setClass(ctx, PDF_View.class);
        missingIntent.setDataAndType(Uri.fromFile(missingFile), "application/pdf");
        assertTrue(PDF_View.isValidPdfViewIntent(missingIntent));
        try (ActivityScenario<PDF_View> ignored = ActivityScenario.launch(missingIntent)) {
            // Finishes cleanly without forwarding
        }

        // Valid FileProvider PDF URI (in shared_cache/)
        File validPdf = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(ctx), "prod2_valid_sample.pdf");
        try (FileOutputStream fos = new FileOutputStream(validPdf)) {
            fos.write("%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII));
        }
        Uri providerUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", validPdf);
        Intent validIntent = new Intent(Intent.ACTION_VIEW);
        validIntent.setClass(ctx, PDF_View.class);
        validIntent.setDataAndType(providerUri, "application/pdf");
        validIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        assertTrue(PDF_View.isValidPdfViewIntent(validIntent));
        try (ActivityScenario<PDF_View> ignored = ActivityScenario.launch(validIntent)) {
            // Forwards cleanly
        } finally {
            //noinspection ResultOfMethodCallIgnored
            validPdf.delete();
        }
    }

    @Test
    public void docxViewer_hardensWebViewAndRestrictsSchemesAndNavigation() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();

        assertFalse(DocxViewerActivity.isSupportedDocumentUri(null));
        assertFalse(DocxViewerActivity.isSupportedDocumentUri(Uri.parse("https://evil.example/a.docx")));
        assertFalse(DocxViewerActivity.isSupportedDocumentUri(Uri.parse("javascript:alert(1)")));
        assertTrue(DocxViewerActivity.isSupportedDocumentUri(Uri.parse("content://com.example.provider/doc.docx")));
        assertTrue(DocxViewerActivity.isSupportedDocumentUri(Uri.parse("file:///cache/doc.docx")));

        assertTrue(DocxViewerActivity.isTrustedViewerAssetUri(Uri.parse("file:///android_asset/docxviewer.html")));
        assertFalse(DocxViewerActivity.isTrustedViewerAssetUri(Uri.parse("https://evil.example/")));
        assertFalse(DocxViewerActivity.isTrustedViewerAssetUri(Uri.parse("file:///data/data/com.harsh.pdfstudio/shared_prefs/a.xml")));

        assertTrue(DocxViewerActivity.isAllowedSubresourceUri(Uri.parse("file:///android_asset/mammoth.browser.min.js")));
        assertTrue(DocxViewerActivity.isAllowedSubresourceUri(Uri.parse("data:image/png;base64,AA==")));
        assertFalse(DocxViewerActivity.isAllowedSubresourceUri(Uri.parse("https://evil.example/track.png")));
        assertFalse(DocxViewerActivity.isAllowedSubresourceUri(Uri.parse("content://com.harsh.pdfstudio.provider/cache/a.pdf")));
        assertFalse(DocxViewerActivity.isAllowedSubresourceUri(Uri.parse("file:///data/local/tmp/secret")));

        File dummyDocx = new File(ctx.getCacheDir(), "prod2_dummy.docx");
        try (FileOutputStream fos = new FileOutputStream(dummyDocx)) {
            fos.write(new byte[]{0x50, 0x4B, 0x03, 0x04});
        }
        Intent intent = new Intent(ctx, DocxViewerActivity.class);
        intent.putExtra("file_uri", Uri.fromFile(dummyDocx));

        try (ActivityScenario<DocxViewerActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> {
                WebView webView = activity.findViewById(R.id.webView);
                assertNotNull(webView);
                WebSettings settings = webView.getSettings();
                assertTrue(settings.getJavaScriptEnabled());
                assertFalse(settings.getDomStorageEnabled());
                assertFalse(settings.getAllowFileAccess());
                assertFalse(settings.getAllowContentAccess());
                assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, settings.getMixedContentMode());
            });
        } finally {
            //noinspection ResultOfMethodCallIgnored
            dummyDocx.delete();
        }
    }

    @Test
    public void fileProvider_allowsGeneratedPdfsAndCache_andBlocksPrivateFilesDirRoot() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        String authority = ctx.getPackageName() + ".provider";

        // Allowed: filesDir/generated_pdfs/
        File genDir = new File(ctx.getFilesDir(), "generated_pdfs");
        //noinspection ResultOfMethodCallIgnored
        genDir.mkdirs();
        File genPdf = new File(genDir, "prod2_test.pdf");
        try (FileOutputStream fos = new FileOutputStream(genPdf)) {
            fos.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
        }
        Uri genUri = FileProvider.getUriForFile(ctx, authority, genPdf);
        assertNotNull(genUri);
        //noinspection ResultOfMethodCallIgnored
        genPdf.delete();

        // Allowed: cacheDir/shared_cache/
        File cachePdf = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(ctx), "prod2_cache.pdf");
        try (FileOutputStream fos = new FileOutputStream(cachePdf)) {
            fos.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
        }
        Uri cacheUri = FileProvider.getUriForFile(ctx, authority, cachePdf);
        assertNotNull(cacheUri);
        //noinspection ResultOfMethodCallIgnored
        cachePdf.delete();

        // Blocked: raw cacheDir/ root (Phase 7B restriction)
        File rawCacheFile = new File(ctx.getCacheDir(), "prod2_raw_cache.pdf");
        try {
            FileProvider.getUriForFile(ctx, authority, rawCacheFile);
            fail("Expected IllegalArgumentException for raw cacheDir root");
        } catch (IllegalArgumentException expected) {
            // Expected
        }

        // Blocked: filesDir root & filesDir/fonts_repo & databases/
        File privateRootFile = new File(ctx.getFilesDir(), "prod2_private.txt");
        try {
            FileProvider.getUriForFile(ctx, authority, privateRootFile);
            fail("Expected IllegalArgumentException for filesDir root");
        } catch (IllegalArgumentException expected) {
            // Expected
        }

        File fontsRepoFile = new File(new File(ctx.getFilesDir(), "fonts_repo"), "test.ttf");
        try {
            FileProvider.getUriForFile(ctx, authority, fontsRepoFile);
            fail("Expected IllegalArgumentException for filesDir/fonts_repo");
        } catch (IllegalArgumentException expected) {
            // Expected
        }

        File dbFile = ctx.getDatabasePath("pdf_forge_db");
        try {
            FileProvider.getUriForFile(ctx, authority, dbFile);
            fail("Expected IllegalArgumentException for Room database path");
        } catch (IllegalArgumentException expected) {
            // Expected
        }
    }

    @Test
    public void safeLog_redactsRawUris() {
        assertEquals("null", SafeLog.redactUri(null));
        assertEquals("content://<redacted>", SafeLog.redactUri(Uri.parse("content://com.android.providers.downloads/document/42")));
        assertEquals("file://<redacted>", SafeLog.redactUri(Uri.parse("file:///storage/emulated/0/Download/SecretTaxReturn.pdf")));
    }
}
