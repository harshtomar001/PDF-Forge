package com.harsh.pdfstudio;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.ui.DocxViewerActivity;
import com.harsh.pdfstudio.ui.PDF_View;
import com.harsh.pdfstudio.utils.FileCacheUtils;
import com.harsh.pdfstudio.utils.SafeLog;
import com.harsh.pdfstudio.utils.ShareFiles;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(AndroidJUnit4.class)
public class Phase7BStorageSecurityInstrumentedTest {

    private Context appContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test
    public void fileProvider_allowsNarrowedDirsAndDeniesRawRoots() throws Exception {
        Context ctx = appContext();
        String authority = ctx.getPackageName() + ".provider";

        File sharedCacheFile = new File(FileCacheUtils.getSharedCacheDir(ctx), "p7b_ok.pdf");
        try (FileOutputStream fos = new FileOutputStream(sharedCacheFile)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        Uri cacheUri = FileProvider.getUriForFile(ctx, authority, sharedCacheFile);
        assertNotNull(cacheUri);
        assertEquals("content", cacheUri.getScheme());

        File sharedExportFile = new File(FileCacheUtils.getSharedExportsDir(ctx), "p7b_export.pdf");
        try (FileOutputStream fos = new FileOutputStream(sharedExportFile)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        Uri exportUri = FileProvider.getUriForFile(ctx, authority, sharedExportFile);
        assertNotNull(exportUri);

        File editorPreviewDir = new File(ctx.getCacheDir(), "editor_preview");
        editorPreviewDir.mkdirs();
        File editorPreviewFile = new File(editorPreviewDir, "p7b_ed_preview.pdf");
        try (FileOutputStream fos = new FileOutputStream(editorPreviewFile)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        Uri editorPreviewUri = FileProvider.getUriForFile(ctx, authority, editorPreviewFile);
        assertNotNull(editorPreviewUri);
        assertEquals("content", editorPreviewUri.getScheme());

        File editorExportsDir = new File(ctx.getCacheDir(), "editor_exports");
        editorExportsDir.mkdirs();
        File editorExportsFile = new File(editorExportsDir, "p7b_ed_export.pdf");
        try (FileOutputStream fos = new FileOutputStream(editorExportsFile)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        Uri editorExportsUri = FileProvider.getUriForFile(ctx, authority, editorExportsFile);
        assertNotNull(editorExportsUri);
        assertEquals("content", editorExportsUri.getScheme());

        // Raw cacheDir root (e.g. cmp_in_*.pdf temp input) must be rejected by FileProvider
        File rawCacheTemp = new File(ctx.getCacheDir(), "cmp_in_secret.pdf");
        try (FileOutputStream fos = new FileOutputStream(rawCacheTemp)) {
            fos.write("%PDF-1.4\n".getBytes());
        }
        try {
            FileProvider.getUriForFile(ctx, authority, rawCacheTemp);
            fail("Expected IllegalArgumentException for raw cacheDir root file");
        } catch (IllegalArgumentException expected) {
            // Expected
        } finally {
            //noinspection ResultOfMethodCallIgnored
            sharedCacheFile.delete();
            //noinspection ResultOfMethodCallIgnored
            sharedExportFile.delete();
            //noinspection ResultOfMethodCallIgnored
            editorPreviewFile.delete();
            //noinspection ResultOfMethodCallIgnored
            editorExportsFile.delete();
            //noinspection ResultOfMethodCallIgnored
            rawCacheTemp.delete();
        }
    }

    @Test
    public void externalViewers_validateSchemesMimeTypesAndPrivatePaths() {
        Context ctx = appContext();

        Intent validContent = new Intent(Intent.ACTION_VIEW);
        validContent.setDataAndType(Uri.parse("content://com.example.provider/doc.pdf"), "application/pdf");
        assertTrue(PDF_View.isValidPdfViewIntent(ctx, validContent));

        Intent badMime = new Intent(Intent.ACTION_VIEW);
        badMime.setDataAndType(Uri.parse("content://com.example.provider/doc.html"), "text/html");
        assertFalse(PDF_View.isValidPdfViewIntent(ctx, badMime));

        Intent badScheme = new Intent(Intent.ACTION_VIEW);
        badScheme.setDataAndType(Uri.parse("javascript:alert(1)"), "application/pdf");
        assertFalse(PDF_View.isValidPdfViewIntent(ctx, badScheme));

        Intent privateDataFile = new Intent(Intent.ACTION_VIEW);
        String privatePath = ctx.getApplicationInfo().dataDir + "/databases/pdf_forge.db";
        privateDataFile.setDataAndType(Uri.fromFile(new File(privatePath)), "application/pdf");
        assertFalse(PDF_View.isValidPdfViewIntent(ctx, privateDataFile));
        assertFalse(DocxViewerActivity.isSupportedDocumentUri(ctx, Uri.fromFile(new File(privatePath))));

        assertFalse(DocxViewerActivity.isSupportedDocumentUri(ctx, Uri.parse("https://evil.example/doc.docx")));
        assertTrue(DocxViewerActivity.isSupportedDocumentUri(ctx, Uri.parse("content://com.example.provider/doc.docx")));
    }

    @Test
    public void shareFiles_attachesClipDataAndReadOnlyFlag() {
        Uri u1 = Uri.parse("content://com.harsh.pdfstudio.provider/shared_cache/a.pdf");
        Uri u2 = Uri.parse("content://com.harsh.pdfstudio.provider/shared_cache/b.pdf");

        Intent single = ShareFiles.sharePDF();
        single.putExtra(Intent.EXTRA_STREAM, u1);
        ShareFiles.attachClipData(single, u1);
        assertTrue((single.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertEquals(0, single.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        ClipData singleClip = single.getClipData();
        assertNotNull(singleClip);
        assertEquals(1, singleClip.getItemCount());

        Intent multi = ShareFiles.shareMultiplesPDFs();
        ShareFiles.attachClipData(multi, Arrays.asList(u1, u2));
        assertNotNull(multi.getClipData());
        assertEquals(2, multi.getClipData().getItemCount());
    }

    @Test
    public void safeLog_redactsSensitiveUriDetails() {
        Uri sensitive = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ASecret_Tax_Return.pdf");
        String redacted = SafeLog.redactUri(sensitive);
        assertFalse(redacted.contains("Secret_Tax_Return"));
    }
}
