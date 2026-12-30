package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.ui.DocxViewerActivity;
import com.harsh.pdfstudio.ui.PDF_View;
import com.harsh.pdfstudio.utils.Page_Count;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RunWith(AndroidJUnit4.class)
public class SecurityHardeningInstrumentedTest {

    @Test
    public void pdfViewAndDocxViewer_blockPrivateDataDirFileUris() {
        Context context = ApplicationProvider.getApplicationContext();
        File privateFile = new File(context.getFilesDir(), "secret.pdf");
        Uri privateUri = Uri.fromFile(privateFile);

        Intent pdfIntent = new Intent(Intent.ACTION_VIEW, privateUri);
        pdfIntent.setDataAndType(privateUri, "application/pdf");
        assertFalse(PDF_View.isValidPdfViewIntent(context, pdfIntent));
        assertFalse(DocxViewerActivity.isSupportedDocumentUri(context, privateUri));

        Uri contentUri = Uri.parse("content://com.harsh.pdfstudio.provider/generated_pdfs/sample.pdf");
        Intent validPdfIntent = new Intent(Intent.ACTION_VIEW);
        validPdfIntent.setDataAndType(contentUri, "application/pdf");
        assertTrue(PDF_View.isValidPdfViewIntent(context, validPdfIntent));
        assertTrue(DocxViewerActivity.isSupportedDocumentUri(context, contentUri));
    }

    @Test
    public void pageCount_boundsOversizedAppXmlAndParsesValidDocx() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File validZip = new File(context.getCacheDir(), "valid_test.docx");
        File hugeZip = new File(context.getCacheDir(), "huge_app_xml_test.docx");
        try {
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(validZip))) {
                zos.putNextEntry(new ZipEntry("docProps/app.xml"));
                zos.write("<Properties><Pages>7</Pages></Properties>".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
            assertEquals(7, Page_Count.getDocxPageCount(context, Uri.fromFile(validZip)));

            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(hugeZip))) {
                zos.putNextEntry(new ZipEntry("docProps/app.xml"));
                byte[] chunk = new byte[64 * 1024];
                for (int i = 0; i < 6; i++) {
                    zos.write(chunk); // 384 KiB > 256 KiB cap
                }
                zos.closeEntry();
            }
            assertEquals(0, Page_Count.getDocxPageCount(context, Uri.fromFile(hugeZip)));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            validZip.delete();
            //noinspection ResultOfMethodCallIgnored
            hugeZip.delete();
        }
    }
}
