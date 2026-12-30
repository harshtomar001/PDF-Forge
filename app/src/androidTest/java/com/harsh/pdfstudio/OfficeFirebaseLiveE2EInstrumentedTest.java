package com.harsh.pdfstudio;

import android.content.Context;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.harsh.pdfstudio.utils.FirebaseAuthTokenProvider;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionClient;
import com.harsh.pdfstudio.utils.OfficeConversionValidator;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class OfficeFirebaseLiveE2EInstrumentedTest {

    private Context context;
    private OfficeApiConfig.Mode originalMode;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        originalMode = OfficeApiConfig.getActiveMode();
        OfficeApiConfig.setActiveMode(OfficeApiConfig.Mode.REMOTE);
        FirebaseAuthTokenProvider.setTokenSourceForTesting(null);
        FirebaseAuth.getInstance().signOut();
    }

    @After
    public void tearDown() {
        FirebaseAuthTokenProvider.setTokenSourceForTesting(null);
        OfficeApiConfig.setActiveMode(originalMode);
    }

    @Test
    public void liveFirebaseAnonymousAuth_reusesSession_andConvertsDocxAndPptxOnAzure() throws Exception {
        // 1. Real Firebase Anonymous Sign-In + Token Retrieval + Session Reuse + Force Refresh
        String token1 = FirebaseAuthTokenProvider.getIdToken(false);
        assertNotNull(token1);
        assertFalse(token1.trim().isEmpty());

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        assertNotNull(user);
        assertTrue(user.isAnonymous());
        String uid1 = user.getUid();

        String token2 = FirebaseAuthTokenProvider.getIdToken(false);
        assertNotNull(token2);
        assertEquals(uid1, FirebaseAuth.getInstance().getCurrentUser().getUid());

        String refreshed = FirebaseAuthTokenProvider.getIdToken(true);
        assertNotNull(refreshed);
        assertFalse(refreshed.trim().isEmpty());
        assertEquals(uid1, FirebaseAuth.getInstance().getCurrentUser().getUid());

        // 2. Real Live DOCX-to-PDF Conversion against Azure + Gotenberg
        File docxIn = new File(context.getCacheDir(), "e2e_test.docx");
        File docxOut = new File(context.getCacheDir(), "e2e_test_docx_out.pdf");
        writeMinimalDocx(docxIn);
        try {
            OfficeConversionClient.convertBlocking(
                    context,
                    Uri.fromFile(docxIn),
                    "e2e_test.docx",
                    OfficeApiConfig.DocumentType.DOCX,
                    docxOut,
                    null
            );
            assertTrue(docxOut.exists() && docxOut.length() > 100);
            assertTrue(hasPdfHeader(docxOut));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            docxIn.delete();
            //noinspection ResultOfMethodCallIgnored
            docxOut.delete();
        }

        // 3. Real Live PPTX-to-PDF Conversion against Azure + Gotenberg
        File pptxIn = new File(context.getCacheDir(), "e2e_test.pptx");
        File pptxOut = new File(context.getCacheDir(), "e2e_test_pptx_out.pdf");
        writeMinimalPptx(pptxIn);
        try {
            OfficeConversionClient.convertBlocking(
                    context,
                    Uri.fromFile(pptxIn),
                    "e2e_test.pptx",
                    OfficeApiConfig.DocumentType.PPTX,
                    pptxOut,
                    null
            );
            assertTrue(pptxOut.exists() && pptxOut.length() > 100);
            assertTrue(hasPdfHeader(pptxOut));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            pptxIn.delete();
            //noinspection ResultOfMethodCallIgnored
            pptxOut.delete();
        }

        // 4. Invalid Bearer Token must fail with authError=true (no legacy downgrade, no Render fallback)
        FirebaseAuthTokenProvider.setTokenSourceForTesting(forceRefresh -> "invalid.jwt.token");
        File pptxInvalidOut = new File(context.getCacheDir(), "e2e_test_invalid_out.pdf");
        writeMinimalPptx(pptxIn);
        try {
            OfficeConversionClient.convertBlocking(
                    context,
                    Uri.fromFile(pptxIn),
                    "e2e_test.pptx",
                    OfficeApiConfig.DocumentType.PPTX,
                    pptxInvalidOut,
                    null
            );
            throw new AssertionError("Expected BlockingConversionException for invalid bearer token");
        } catch (OfficeConversionClient.BlockingConversionException expected) {
            assertTrue(expected.authError);
            assertFalse(pptxInvalidOut.exists());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            pptxIn.delete();
            //noinspection ResultOfMethodCallIgnored
            pptxInvalidOut.delete();
        }
    }

    private static boolean hasPdfHeader(File file) throws Exception {
        byte[] header = new byte[5];
        try (FileInputStream fis = new FileInputStream(file)) {
            int read = fis.read(header);
            return OfficeConversionValidator.isPdfSignature(header, read);
        }
    }

    private static void writeMinimalDocx(File target) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
            addZipEntry(zos, "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                            + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                            + "</Types>");
            addZipEntry(zos, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                            + "</Relationships>");
            addZipEntry(zos, "word/document.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                            + "<w:body><w:p><w:r><w:t>PDF Forge Live E2E</w:t></w:r></w:p></w:body>"
                            + "</w:document>");
        }
    }

    private static void writeMinimalPptx(File target) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
            addZipEntry(zos, "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                            + "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>"
                            + "</Types>");
            addZipEntry(zos, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>"
                            + "</Relationships>");
            addZipEntry(zos, "ppt/presentation.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<p:presentation xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\"/>");
            addZipEntry(zos, "ppt/_rels/presentation.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"/>");
        }
    }

    private static void addZipEntry(ZipOutputStream zos, String name, String content) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
