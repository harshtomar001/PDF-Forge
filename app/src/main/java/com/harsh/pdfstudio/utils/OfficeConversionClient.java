package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.FileProvider;

import com.harsh.pdfstudio.BuildConfig;
import com.harsh.pdfstudio.managers.DeviceIdManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;

/**
 * Shared Office-to-PDF conversion client supporting both Mock API (Batch 2B)
 * and Remote ASP.NET Core backend execution.
 */
public final class OfficeConversionClient {

    public enum MockOutcome {
        SUCCESS,
        SERVER_DOWN,
        CONVERSION_FAILED,
        INVALID_NON_PDF_RESPONSE
    }

    public static final class ConversionResult {
        public final Uri pdfUri;
        public final String pdfName;
        public final String pdfSize;
        public final String pdfPagesLabel;

        public ConversionResult(Uri pdfUri, String pdfName, String pdfSize, String pdfPagesLabel) {
            this.pdfUri = pdfUri;
            this.pdfName = pdfName;
            this.pdfSize = pdfSize;
            this.pdfPagesLabel = pdfPagesLabel;
        }
    }

    public interface ConversionCallback {
        void onSuccess(ConversionResult result);
        void onNetworkError(String message);
        void onConversionError(String message);
    }

    public interface ConversionHandle {
        void cancel();
    }

    private static final ExecutorService WORKER = AppExecutors.networkIo();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static volatile MockOutcome mockOutcome = MockOutcome.SUCCESS;

    private OfficeConversionClient() {
    }

    public static void setMockOutcome(MockOutcome outcome) {
        if (outcome != null) {
            mockOutcome = outcome;
        }
    }

    public static ConversionHandle convert(
            Context context,
            Uri sourceUri,
            String fileName,
            OfficeApiConfig.DocumentType docType,
            ConversionCallback callback) {
        Context appCtx = context.getApplicationContext();
        String safeName = (fileName == null || fileName.trim().isEmpty())
                ? docType.defaultFileName
                : fileName.trim();

        if (!OfficeConversionValidator.hasSupportedExtension(safeName, docType.extension)) {
            MAIN_HANDLER.post(() -> callback.onConversionError(
                    "Unsupported file type. Expected " + docType.extension));
            return () -> {};
        }

        if (!OfficeApiConfig.isConversionEnabled()) {
            MAIN_HANDLER.post(() -> callback.onConversionError(
                    docType.name() + " to PDF conversion is currently unavailable in this release."));
            return () -> {};
        }

        if (BuildConfig.DEBUG && OfficeApiConfig.getActiveMode() == OfficeApiConfig.Mode.MOCK) {
            return executeMockConversion(appCtx, sourceUri, safeName, docType, callback);
        }
        return executeRemoteConversion(appCtx, sourceUri, safeName, docType, callback);
    }

    private static ConversionHandle executeMockConversion(
            Context appCtx,
            Uri sourceUri,
            String safeName,
            OfficeApiConfig.DocumentType docType,
            ConversionCallback callback) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Future<?> future = WORKER.submit(() -> {
            try {
                if (sourceUri == null) {
                    postConversionError(cancelled, callback, "No input file selected");
                    return;
                }

                long inputBytes = verifyReadableNonEmptyStream(appCtx, sourceUri);
                if (inputBytes <= 0) {
                    postConversionError(cancelled, callback, "Selected file is empty or unreadable");
                    return;
                }

                if (cancelled.get()) return;

                MockOutcome outcome = mockOutcome;
                if (outcome == MockOutcome.SERVER_DOWN) {
                    postNetworkError(cancelled, callback, "Mock backend unavailable");
                    return;
                }
                if (outcome == MockOutcome.CONVERSION_FAILED) {
                    postConversionError(cancelled, callback, "Mock server returned conversion error");
                    return;
                }
                if (outcome == MockOutcome.INVALID_NON_PDF_RESPONSE) {
                    byte[] fakeText = "OK: queued".getBytes();
                    if (!OfficeConversionValidator.isPdfSignature(fakeText, fakeText.length)) {
                        postConversionError(cancelled, callback, "Invalid server response: expected PDF");
                    }
                    return;
                }

                String outName = OfficeConversionValidator.buildOutputPdfName(safeName, docType.defaultFileName);
                File outFile = new File(appCtx.getExternalFilesDir(null), outName);
                generateSamplePdf(outFile, safeName, docType);

                if (!verifySavedPdfFile(outFile)) {
                    postConversionError(cancelled, callback, "Generated file is not a valid PDF");
                    return;
                }

                ConversionResult result = buildResult(appCtx, outFile);
                if (!cancelled.get()) {
                    MAIN_HANDLER.post(() -> {
                        if (!cancelled.get()) {
                            callback.onSuccess(result);
                        }
                    });
                }
            } catch (Exception e) {
                postConversionError(
                        cancelled,
                        callback,
                        e.getMessage() != null ? e.getMessage() : "Mock conversion failed"
                );
            }
        });

        return () -> {
            cancelled.set(true);
            future.cancel(true);
        };
    }

    private static ConversionHandle executeRemoteConversion(
            Context appCtx,
            Uri sourceUri,
            String safeName,
            OfficeApiConfig.DocumentType docType,
            ConversionCallback callback) {
        AtomicBoolean cancelled = new AtomicBoolean(false);

        RequestBody fileBody = new RequestBody() {
            @Override
            public MediaType contentType() {
                return MediaType.parse(docType.mimeType);
            }

            @Override
            public void writeTo(BufferedSink sink) throws IOException {
                try (InputStream inputStream = appCtx.getContentResolver().openInputStream(sourceUri)) {
                    if (inputStream == null) {
                        throw new IOException("Unable to open selected document");
                    }
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = inputStream.read(buffer)) != -1) {
                        sink.write(buffer, 0, read);
                    }
                }
            }
        };

        MultipartBody requestBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", safeName, fileBody)
                .build();

        String deviceId = DeviceIdManager.getInstance(appCtx).getDeviceId();

        Request request = new Request.Builder()
                .url(OfficeApiConfig.buildEndpointUrl(docType))
                .header("X-Device-ID", deviceId)
                .post(requestBody)
                .build();

        Call call = ApiClient.client.newCall(request);
        call.enqueue(new Callback() {
            @Override
            public void onFailure(Call c, IOException e) {
                if (c.isCanceled() || cancelled.get()) return;
                postNetworkError(
                        cancelled,
                        callback,
                        e.getMessage() != null ? e.getMessage() : "Connection failed"
                );
            }

            @Override
            public void onResponse(Call c, Response response) {
                try (Response resp = response) {
                    if (resp.code() == 429) {
                        String retryAfter = resp.header("Retry-After");

                        String message = retryAfter != null
                                ? "Too many conversion requests. Please try again in "
                                + retryAfter + " seconds."
                                : "Too many conversion requests. Please try again later.";

                        postConversionError(cancelled, callback, message);
                        return;
                    }

                    if (!resp.isSuccessful() || resp.body() == null) {
                        postConversionError(cancelled, callback, "Server error: " + resp.code());
                        return;
                    }

                    String contentType = resp.header("Content-Type");
                    if (!OfficeConversionValidator.isAcceptablePdfContentType(contentType)) {
                        postConversionError(
                                cancelled,
                                callback,
                                "Unexpected response type: " + contentType
                        );
                        return;
                    }

                    String outName = OfficeConversionValidator.buildOutputPdfName(safeName, docType.defaultFileName);
                    File pdfFile = new File(appCtx.getExternalFilesDir(null), outName);

                    try (InputStream inputStream = resp.body().byteStream();
                         FileOutputStream outputStream = new FileOutputStream(pdfFile)) {
                        byte[] header = new byte[5];
                        int headerRead = inputStream.read(header);
                        if (!OfficeConversionValidator.isPdfSignature(header, headerRead)) {
                            //noinspection ResultOfMethodCallIgnored
                            pdfFile.delete();
                            postConversionError(cancelled, callback, "Invalid server response: not a PDF");
                            return;
                        }
                        outputStream.write(header, 0, headerRead);

                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = inputStream.read(buffer)) != -1) {
                            outputStream.write(buffer, 0, read);
                        }
                        outputStream.flush();
                    }

                    ConversionResult result = buildResult(appCtx, pdfFile);
                    if (!cancelled.get()) {
                        MAIN_HANDLER.post(() -> {
                            if (!cancelled.get()) {
                                callback.onSuccess(result);
                            }
                        });
                    }
                } catch (Exception e) {
                    postNetworkError(
                            cancelled,
                            callback,
                            e.getMessage() != null ? e.getMessage() : "Failed reading server response"
                    );
                }
            }
        });

        return () -> {
            cancelled.set(true);
            call.cancel();
        };
    }

    private static long verifyReadableNonEmptyStream(Context context, Uri uri) throws IOException {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return 0L;
            byte[] buf = new byte[4096];
            long total = 0L;
            int read;
            while ((read = is.read(buf)) != -1) {
                total += read;
                if (total > 0) {
                    return total;
                }
            }
            return total;
        }
    }

    private static void generateSamplePdf(
            File outFile,
            String sourceName,
            OfficeApiConfig.DocumentType docType) throws IOException {
        PdfDocument doc = new PdfDocument();
        Paint titlePaint = new Paint();
        titlePaint.setColor(Color.BLACK);
        titlePaint.setTextSize(22f);

        Paint bodyPaint = new Paint();
        bodyPaint.setColor(Color.DKGRAY);
        bodyPaint.setTextSize(14f);

        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(595, 842, 1).create();
        PdfDocument.Page page = doc.startPage(info);
        Canvas canvas = page.getCanvas();
        canvas.drawColor(Color.WHITE);
        canvas.drawText("PDF Forge — Mock Conversion Preview", 56f, 100f, titlePaint);
        canvas.drawText("Source: " + sourceName, 56f, 145f, bodyPaint);
        canvas.drawText("Format: " + docType.name() + " -> PDF", 56f, 175f, bodyPaint);
        doc.finishPage(page);

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            doc.writeTo(fos);
        } finally {
            doc.close();
        }
    }

    private static boolean verifySavedPdfFile(File file) {
        if (file == null || !file.exists() || file.length() < 5) return false;
        byte[] header = new byte[5];
        try (InputStream is = new java.io.FileInputStream(file)) {
            int read = is.read(header);
            return OfficeConversionValidator.isPdfSignature(header, read);
        } catch (IOException e) {
            return false;
        }
    }

    private static ConversionResult buildResult(Context appCtx, File pdfFile) {
        Uri pdfUri = FileProvider.getUriForFile(
                appCtx,
                appCtx.getPackageName() + ".provider",
                pdfFile
        );
        String name = GetFileName.getFileName(appCtx, pdfUri);
        String size = Byte_MB.convertByte(File_Size.getFileSize(appCtx, pdfUri));
        String pages = Page_Count.getPdfPageCount(appCtx, pdfUri) + " Pages";
        return new ConversionResult(pdfUri, name, size, pages);
    }

    private static void postNetworkError(
            AtomicBoolean cancelled,
            ConversionCallback callback,
            String message) {
        if (cancelled.get()) return;
        MAIN_HANDLER.post(() -> {
            if (!cancelled.get()) {
                callback.onNetworkError(message);
            }
        });
    }

    private static void postConversionError(
            AtomicBoolean cancelled,
            ConversionCallback callback,
            String message) {
        if (cancelled.get()) return;
        MAIN_HANDLER.post(() -> {
            if (!cancelled.get()) {
                callback.onConversionError(message);
            }
        });
    }
}
