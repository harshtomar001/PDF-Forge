package com.harsh.pdfstudio;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.harsh.pdfstudio.ui.PdfViewerActivity;
import com.harsh.pdfstudio.utils.OfficeApiConfig;
import com.harsh.pdfstudio.utils.OfficeConversionClient;
import com.harsh.pdfstudio.utils.OfficeConversionValidator;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class OfficeConversionInstrumentedTest {

    @Before
    public void setUp() {
        OfficeApiConfig.setActiveMode(OfficeApiConfig.Mode.MOCK);
        OfficeConversionClient.setMockOutcome(OfficeConversionClient.MockOutcome.SUCCESS);
    }

    @After
    public void tearDown() {
        OfficeConversionClient.setMockOutcome(OfficeConversionClient.MockOutcome.SUCCESS);
    }

    private File writeTempInputFile(Context ctx, String name, byte[] content) throws Exception {
        File file = new File(ctx.getCacheDir(), name);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content);
        }
        return file;
    }

    @Test
    public void mockPptxConversionProducesValidPdfAndOpensInViewer() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File input = writeTempInputFile(ctx, "sample_deck.pptx", "PK\u0003\u0004mock_pptx".getBytes(StandardCharsets.UTF_8));

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<OfficeConversionClient.ConversionResult> successRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        OfficeConversionClient.convert(
                ctx,
                Uri.fromFile(input),
                "sample_deck.pptx",
                OfficeApiConfig.DocumentType.PPTX,
                new OfficeConversionClient.ConversionCallback() {
                    @Override
                    public void onSuccess(OfficeConversionClient.ConversionResult result) {
                        successRef.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onNetworkError(String message) {
                        errorRef.set("network:" + message);
                        latch.countDown();
                    }

                    @Override
                    public void onConversionError(String message) {
                        errorRef.set("conv:" + message);
                        latch.countDown();
                    }
                }
        );

        assertTrue("Mock PPTX conversion timed out", latch.await(10, TimeUnit.SECONDS));
        OfficeConversionClient.ConversionResult result = successRef.get();
        assertNotNull("Expected success but got " + errorRef.get(), result);
        assertEquals("sample_deck.pdf", result.pdfName);
        assertEquals("1 Pages", result.pdfPagesLabel);

        byte[] header = new byte[5];
        try (InputStream is = ctx.getContentResolver().openInputStream(result.pdfUri)) {
            assertNotNull(is);
            assertTrue(OfficeConversionValidator.isPdfSignature(header, is.read(header)));
        }

        Intent viewerIntent = new Intent(ctx, PdfViewerActivity.class);
        viewerIntent.putExtra("pdf_uri", result.pdfUri);
        viewerIntent.putExtra("mode", "preview");
        viewerIntent.setData(result.pdfUri);
        viewerIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try (ActivityScenario<PdfViewerActivity> scenario = ActivityScenario.launch(viewerIntent)) {
            Thread.sleep(400);
            scenario.onActivity(activity -> {
                TextView title = activity.findViewById(R.id.tvPdfTitle);
                assertEquals("sample_deck.pdf", title.getText().toString());
            });
        }
    }

    @Test
    public void mockDocxConversionProducesValidPdf() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File input = writeTempInputFile(ctx, "sample_doc.docx", "PK\u0003\u0004mock_docx".getBytes(StandardCharsets.UTF_8));

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<OfficeConversionClient.ConversionResult> successRef = new AtomicReference<>();

        OfficeConversionClient.convert(
                ctx,
                Uri.fromFile(input),
                "sample_doc.docx",
                OfficeApiConfig.DocumentType.DOCX,
                new OfficeConversionClient.ConversionCallback() {
                    @Override
                    public void onSuccess(OfficeConversionClient.ConversionResult result) {
                        successRef.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onNetworkError(String message) {
                        latch.countDown();
                    }

                    @Override
                    public void onConversionError(String message) {
                        latch.countDown();
                    }
                }
        );

        assertTrue(latch.await(10, TimeUnit.SECONDS));
        assertNotNull(successRef.get());
        assertEquals("sample_doc.pdf", successRef.get().pdfName);
    }

    @Test
    public void mockFailureAndInvalidInputStatesAreHandled() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File validDocx = writeTempInputFile(ctx, "valid.docx", "PK\u0003\u0004doc".getBytes(StandardCharsets.UTF_8));
        File emptyDocx = writeTempInputFile(ctx, "empty.docx", new byte[0]);

        // 1. Server down
        OfficeConversionClient.setMockOutcome(OfficeConversionClient.MockOutcome.SERVER_DOWN);
        CountDownLatch downLatch = new CountDownLatch(1);
        AtomicReference<String> downType = new AtomicReference<>();
        OfficeConversionClient.convert(ctx, Uri.fromFile(validDocx), "valid.docx",
                OfficeApiConfig.DocumentType.DOCX, new OfficeConversionClient.ConversionCallback() {
                    @Override public void onSuccess(OfficeConversionClient.ConversionResult r) { downType.set("ok"); downLatch.countDown(); }
                    @Override public void onNetworkError(String m) { downType.set("network"); downLatch.countDown(); }
                    @Override public void onConversionError(String m) { downType.set("conv"); downLatch.countDown(); }
                });
        assertTrue(downLatch.await(5, TimeUnit.SECONDS));
        assertEquals("network", downType.get());

        // 2. Non-PDF HTTP 200 text response rejected
        OfficeConversionClient.setMockOutcome(OfficeConversionClient.MockOutcome.INVALID_NON_PDF_RESPONSE);
        CountDownLatch nonPdfLatch = new CountDownLatch(1);
        AtomicReference<String> nonPdfType = new AtomicReference<>();
        OfficeConversionClient.convert(ctx, Uri.fromFile(validDocx), "valid.docx",
                OfficeApiConfig.DocumentType.DOCX, new OfficeConversionClient.ConversionCallback() {
                    @Override public void onSuccess(OfficeConversionClient.ConversionResult r) { nonPdfType.set("ok"); nonPdfLatch.countDown(); }
                    @Override public void onNetworkError(String m) { nonPdfType.set("network"); nonPdfLatch.countDown(); }
                    @Override public void onConversionError(String m) { nonPdfType.set("conv"); nonPdfLatch.countDown(); }
                });
        assertTrue(nonPdfLatch.await(5, TimeUnit.SECONDS));
        assertEquals("conv", nonPdfType.get());

        // 3. Empty file rejected
        OfficeConversionClient.setMockOutcome(OfficeConversionClient.MockOutcome.SUCCESS);
        CountDownLatch emptyLatch = new CountDownLatch(1);
        AtomicReference<String> emptyType = new AtomicReference<>();
        OfficeConversionClient.convert(ctx, Uri.fromFile(emptyDocx), "empty.docx",
                OfficeApiConfig.DocumentType.DOCX, new OfficeConversionClient.ConversionCallback() {
                    @Override public void onSuccess(OfficeConversionClient.ConversionResult r) { emptyType.set("ok"); emptyLatch.countDown(); }
                    @Override public void onNetworkError(String m) { emptyType.set("network"); emptyLatch.countDown(); }
                    @Override public void onConversionError(String m) { emptyType.set("conv"); emptyLatch.countDown(); }
                });
        assertTrue(emptyLatch.await(5, TimeUnit.SECONDS));
        assertEquals("conv", emptyType.get());

        // 4. Unsupported extension rejected
        CountDownLatch extLatch = new CountDownLatch(1);
        AtomicReference<String> extType = new AtomicReference<>();
        OfficeConversionClient.convert(ctx, Uri.fromFile(validDocx), "notes.txt",
                OfficeApiConfig.DocumentType.PPTX, new OfficeConversionClient.ConversionCallback() {
                    @Override public void onSuccess(OfficeConversionClient.ConversionResult r) { extType.set("ok"); extLatch.countDown(); }
                    @Override public void onNetworkError(String m) { extType.set("network"); extLatch.countDown(); }
                    @Override public void onConversionError(String m) { extType.set("conv"); extLatch.countDown(); }
                });
        assertTrue(extLatch.await(5, TimeUnit.SECONDS));
        assertEquals("conv", extType.get());
    }
}
