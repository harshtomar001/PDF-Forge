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
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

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
        default void onFallbackToBackup() {}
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

    public interface StageCallback {
        void onStage(int progressPercent);
        boolean isCancelled();
        default void onFallbackToBackup() {}
    }

    public static final class BlockingConversionException extends Exception {
        public final boolean networkError;
        public final boolean authError;

        public BlockingConversionException(boolean networkError, String message) {
            this(networkError, false, message);
        }

        public BlockingConversionException(boolean networkError, boolean authError, String message) {
            super(message);
            this.networkError = networkError;
            this.authError = authError;
        }
    }

    /**
     * Synchronous Office-to-PDF conversion for WorkManager workers.
     * Writes the validated PDF output directly to {@code outputPdfFile}.
     */
    public static void convertBlocking(
            Context context,
            Uri sourceUri,
            String fileName,
            OfficeApiConfig.DocumentType docType,
            File outputPdfFile,
            StageCallback stageCallback
    ) throws BlockingConversionException, InterruptedException {
        Context appCtx = context.getApplicationContext();
        String safeName = (fileName == null || fileName.trim().isEmpty())
                ? docType.defaultFileName
                : fileName.trim();

        if (!OfficeConversionValidator.hasSupportedExtension(safeName, docType.extension)) {
            throw new BlockingConversionException(false, "Unsupported file type. Expected " + docType.extension);
        }

        if (!OfficeApiConfig.isConversionEnabled()) {
            throw new BlockingConversionException(
                    false,
                    docType.name() + " to PDF conversion is currently unavailable in this release."
            );
        }

        if (sourceUri == null) {
            throw new BlockingConversionException(false, "No input file selected");
        }

        if (stageCallback != null) {
            if (stageCallback.isCancelled()) throw new InterruptedException("Conversion cancelled");
            stageCallback.onStage(15);
        }

        if (BuildConfig.DEBUG && OfficeApiConfig.getActiveMode() == OfficeApiConfig.Mode.MOCK) {
            try {
                long inputBytes = verifyReadableNonEmptyStream(appCtx, sourceUri);
                if (inputBytes <= 0) {
                    throw new BlockingConversionException(false, "Selected file is empty or unreadable");
                }
                if (stageCallback != null) {
                    if (stageCallback.isCancelled()) throw new InterruptedException("Conversion cancelled");
                    stageCallback.onStage(55);
                }
                MockOutcome outcome = mockOutcome;
                if (outcome == MockOutcome.SERVER_DOWN) {
                    throw new BlockingConversionException(true, "Mock backend unavailable");
                }
                if (outcome == MockOutcome.CONVERSION_FAILED) {
                    throw new BlockingConversionException(false, "Mock server returned conversion error");
                }
                if (outcome == MockOutcome.INVALID_NON_PDF_RESPONSE) {
                    throw new BlockingConversionException(false, "Invalid server response: expected PDF");
                }
                generateSamplePdf(outputPdfFile, safeName, docType);
                if (!verifySavedPdfFile(outputPdfFile)) {
                    throw new BlockingConversionException(false, "Generated file is not a valid PDF");
                }
                if (stageCallback != null) {
                    stageCallback.onStage(90);
                }
                return;
            } catch (IOException e) {
                throw new BlockingConversionException(false, e.getMessage() != null ? e.getMessage() : "Mock conversion failed");
            }
        }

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
                        if (stageCallback != null && stageCallback.isCancelled()) {
                            throw new IOException("Upload cancelled");
                        }
                        sink.write(buffer, 0, read);
                    }
                }
                if (stageCallback != null && !stageCallback.isCancelled()) {
                    stageCallback.onStage(55);
                }
            }
        };

        MultipartBody requestBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", safeName, fileBody)
                .build();

        String deviceId = DeviceIdManager.getInstance(appCtx).getDeviceId();
        String bearerToken = null;
        try {
            bearerToken = FirebaseAuthTokenProvider.getIdToken(false);
        } catch (FirebaseAuthTokenProvider.AuthException ae) {
            if (!(ae.allowLegacyFallback
                    && FirebaseAuthTokenProvider.isWithinLegacyMigrationWindow(System.currentTimeMillis()))) {
                throw new BlockingConversionException(false, true, ae.getMessage());
            }
        }

        // Never forward Firebase Bearer tokens to Render fallback.
        List<String> endpoints = (bearerToken != null)
                ? java.util.Collections.singletonList(OfficeApiConfig.buildEndpointUrl(docType))
                : OfficeApiConfig.buildEndpointUrls(docType);

        for (int i = 0; i < endpoints.size(); i++) {
            boolean retriedAuth = false;
            while (true) {
                if (stageCallback != null && stageCallback.isCancelled()) {
                    throw new InterruptedException("Conversion cancelled");
                }
                if (i > 0 && !retriedAuth && stageCallback != null) {
                    stageCallback.onFallbackToBackup();
                    stageCallback.onStage(60);
                }
                boolean hasFallback = (i + 1) < endpoints.size();
                Request.Builder reqBuilder = new Request.Builder()
                        .url(endpoints.get(i))
                        .header("X-Device-ID", deviceId)
                        .post(requestBody);
                if (bearerToken != null) {
                    reqBuilder.header("Authorization", "Bearer " + bearerToken);
                }
                Request request = reqBuilder.build();

                Call call = ApiClient.client.newCall(request);
                try (Response resp = call.execute()) {
                    if (stageCallback != null && stageCallback.isCancelled()) {
                        throw new InterruptedException("Conversion cancelled");
                    }
                    int code = resp.code();
                    if (code == 401) {
                        if (bearerToken != null && !retriedAuth) {
                            retriedAuth = true;
                            try {
                                bearerToken = FirebaseAuthTokenProvider.getIdToken(true);
                                continue;
                            } catch (FirebaseAuthTokenProvider.AuthException refreshEx) {
                                throw new BlockingConversionException(
                                        false,
                                        true,
                                        "Authentication expired or invalid. Please sign in or try again."
                                );
                            }
                        }
                        throw new BlockingConversionException(
                                false,
                                true,
                                "Authentication required. Please sign in or update the app to continue."
                        );
                    }
                    if (code == 403) {
                        throw new BlockingConversionException(
                                false,
                                true,
                                "Access denied for cloud conversion."
                        );
                    }
                    if (code >= 500 && hasFallback) {
                        break;
                    }
                    if (code == 429) {
                        String retryAfter = resp.header("Retry-After");
                        String msg = (retryAfter != null && !retryAfter.trim().isEmpty())
                                ? "Too many conversion requests. Please try again in " + retryAfter.trim() + " seconds."
                                : "Too many conversion requests. Please try again later.";
                        throw new BlockingConversionException(false, msg);
                    }
                    if (code == 400) {
                        throw new BlockingConversionException(false, "Invalid document or request. Please select a valid DOCX or PPTX file.");
                    }
                    if (code == 413) {
                        throw new BlockingConversionException(false, "The selected file is too large to upload (maximum 130 MiB).");
                    }
                    if (code == 504) {
                        throw new BlockingConversionException(false, "The conversion timed out on the server. Please try again with a smaller file.");
                    }
                    if (code >= 500) {
                        throw new BlockingConversionException(false, "The conversion service is temporarily unavailable. Please try again shortly.");
                    }
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new BlockingConversionException(false, "Conversion failed (HTTP " + code + "). Please try again.");
                    }
                    String contentType = resp.header("Content-Type");
                    if (!OfficeConversionValidator.isAcceptablePdfContentType(contentType)) {
                        throw new BlockingConversionException(false, "Unexpected response type: " + contentType);
                    }

                    if (stageCallback != null) {
                        stageCallback.onStage(85);
                    }

                    try (InputStream inputStream = resp.body().byteStream();
                         FileOutputStream outputStream = new FileOutputStream(outputPdfFile)) {
                        byte[] header = new byte[5];
                        int headerRead = inputStream.read(header);
                        if (!OfficeConversionValidator.isPdfSignature(header, headerRead)) {
                            //noinspection ResultOfMethodCallIgnored
                            outputPdfFile.delete();
                            throw new BlockingConversionException(false, "Invalid server response: not a PDF");
                        }
                        outputStream.write(header, 0, headerRead);
                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = inputStream.read(buffer)) != -1) {
                            if (stageCallback != null && stageCallback.isCancelled()) {
                                throw new InterruptedException("Conversion cancelled");
                            }
                            outputStream.write(buffer, 0, read);
                        }
                        outputStream.flush();
                    }
                    return;
                } catch (IOException e) {
                    if (outputPdfFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        outputPdfFile.delete();
                    }
                    if (stageCallback != null && stageCallback.isCancelled()) {
                        throw new InterruptedException("Conversion cancelled");
                    }
                    if (hasFallback) {
                        break;
                    }
                    String message = (e instanceof SocketTimeoutException)
                            ? "The conversion request timed out. Please try again or use a smaller file."
                            : "Network error. Please check your internet connection and try again.";
                    throw new BlockingConversionException(true, message);
                }
            }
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
                File outFile = new File(FileCacheUtils.getSharedExportsDir(appCtx), outName);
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
        AtomicReference<Call> activeCall = new AtomicReference<>();

        WORKER.submit(() -> {
            String bearerToken = null;
            try {
                bearerToken = FirebaseAuthTokenProvider.getIdToken(false);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            } catch (FirebaseAuthTokenProvider.AuthException ae) {
                if (!(ae.allowLegacyFallback
                        && FirebaseAuthTokenProvider.isWithinLegacyMigrationWindow(System.currentTimeMillis()))) {
                    postConversionError(cancelled, callback, ae.getMessage());
                    return;
                }
            }

            if (cancelled.get()) {
                return;
            }

            List<String> endpoints = (bearerToken != null)
                    ? java.util.Collections.singletonList(OfficeApiConfig.buildEndpointUrl(docType))
                    : OfficeApiConfig.buildEndpointUrls(docType);

            executeRemoteAttempt(
                    appCtx,
                    requestBody,
                    deviceId,
                    bearerToken,
                    false,
                    safeName,
                    docType,
                    endpoints,
                    0,
                    cancelled,
                    activeCall,
                    callback
            );
        });

        return () -> {
            cancelled.set(true);
            Call current = activeCall.get();
            if (current != null) {
                current.cancel();
            }
        };
    }

    private static void executeRemoteAttempt(
            Context appCtx,
            MultipartBody requestBody,
            String deviceId,
            String bearerToken,
            boolean retriedAuth,
            String safeName,
            OfficeApiConfig.DocumentType docType,
            List<String> endpoints,
            int index,
            AtomicBoolean cancelled,
            AtomicReference<Call> activeCall,
            ConversionCallback callback) {
        if (cancelled.get() || index >= endpoints.size()) {
            return;
        }
        boolean hasFallback = (index + 1) < endpoints.size();
        if (index > 0) {
            MAIN_HANDLER.post(() -> {
                if (!cancelled.get()) {
                    callback.onFallbackToBackup();
                }
            });
        }

        Request.Builder reqBuilder = new Request.Builder()
                .url(endpoints.get(index))
                .header("X-Device-ID", deviceId)
                .post(requestBody);
        if (bearerToken != null) {
            reqBuilder.header("Authorization", "Bearer " + bearerToken);
        }
        Request request = reqBuilder.build();

        Call call = ApiClient.client.newCall(request);
        activeCall.set(call);
        if (cancelled.get()) {
            call.cancel();
            return;
        }

        call.enqueue(new Callback() {
            @Override
            public void onFailure(Call c, IOException e) {
                if (c.isCanceled() || cancelled.get()) return;
                if (hasFallback) {
                    executeRemoteAttempt(
                            appCtx, requestBody, deviceId, bearerToken, retriedAuth, safeName, docType,
                            endpoints, index + 1, cancelled, activeCall, callback);
                    return;
                }
                String message = (e instanceof SocketTimeoutException)
                        ? "The conversion request timed out. Please try again or use a smaller file."
                        : "Network error. Please check your internet connection and try again.";
                postNetworkError(cancelled, callback, message);
            }

            @Override
            public void onResponse(Call c, Response response) {
                File pdfFile = null;
                try (Response resp = response) {
                    if (cancelled.get()) return;

                    int code = resp.code();
                    if (code == 401) {
                        if (bearerToken != null && !retriedAuth) {
                            WORKER.submit(() -> {
                                if (cancelled.get()) return;
                                try {
                                    String refreshed = FirebaseAuthTokenProvider.getIdToken(true);
                                    executeRemoteAttempt(
                                            appCtx, requestBody, deviceId, refreshed, true, safeName, docType,
                                            endpoints, index, cancelled, activeCall, callback);
                                } catch (InterruptedException ie) {
                                    Thread.currentThread().interrupt();
                                } catch (FirebaseAuthTokenProvider.AuthException ae) {
                                    postConversionError(
                                            cancelled,
                                            callback,
                                            "Authentication expired or invalid. Please sign in or try again."
                                    );
                                }
                            });
                            return;
                        }
                        postConversionError(
                                cancelled,
                                callback,
                                "Authentication required. Please sign in or update the app to continue."
                        );
                        return;
                    }

                    if (code == 403) {
                        postConversionError(cancelled, callback, "Access denied for cloud conversion.");
                        return;
                    }

                    if (code >= 500 && hasFallback) {
                        executeRemoteAttempt(
                                appCtx, requestBody, deviceId, bearerToken, retriedAuth, safeName, docType,
                                endpoints, index + 1, cancelled, activeCall, callback);
                        return;
                    }

                    if (code == 429) {
                        String retryAfter = resp.header("Retry-After");

                        String message = (retryAfter != null && !retryAfter.trim().isEmpty())
                                ? "Too many conversion requests. Please try again in "
                                + retryAfter.trim() + " seconds."
                                : "Too many conversion requests. Please try again later.";

                        postConversionError(cancelled, callback, message);
                        return;
                    }

                    if (code == 400) {
                        postConversionError(
                                cancelled,
                                callback,
                                "Invalid document or request. Please select a valid DOCX or PPTX file.");
                        return;
                    }

                    if (code == 413) {
                        postConversionError(
                                cancelled,
                                callback,
                                "The selected file is too large to upload (maximum 130 MiB).");
                        return;
                    }

                    if (code == 504) {
                        postConversionError(
                                cancelled,
                                callback,
                                "The conversion timed out on the server. Please try again with a smaller file.");
                        return;
                    }

                    if (code >= 500) {
                        postConversionError(
                                cancelled,
                                callback,
                                "The conversion service is temporarily unavailable. Please try again shortly.");
                        return;
                    }

                    if (!resp.isSuccessful() || resp.body() == null) {
                        postConversionError(
                                cancelled,
                                callback,
                                "Conversion failed (HTTP " + code + "). Please try again.");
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
                    pdfFile = new File(FileCacheUtils.getSharedExportsDir(appCtx), outName);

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
                    if (pdfFile != null && pdfFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        pdfFile.delete();
                    }
                    if (cancelled.get()) return;
                    if (e instanceof IOException && hasFallback) {
                        executeRemoteAttempt(
                                appCtx, requestBody, deviceId, bearerToken, retriedAuth, safeName, docType,
                                endpoints, index + 1, cancelled, activeCall, callback);
                        return;
                    }
                    postNetworkError(
                            cancelled,
                            callback,
                            "Failed reading server response. Please try again."
                    );
                }
            }
        });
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
