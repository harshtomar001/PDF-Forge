package com.harsh.pdfstudio.ui;

import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.managers.SettingsManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class DocxViewerActivity extends FontBaseActivity {

    private static final int MAX_DOCX_BYTES = 25 * 1024 * 1024;
    private WebView webView;
    private boolean isPageFinished = false;
    private String pendingBase64 = null;
    private String errorMessage = null;
    private boolean isDocumentRendered = false;
    private boolean isDarkMode = false;
    private final java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.docx_viewer);

        SettingsManager settingsManager = new SettingsManager(this);
        SettingsManager.Theme theme = settingsManager.getTheme();
        if (theme == SettingsManager.Theme.DARK) {
            isDarkMode = true;
        } else if (theme == SettingsManager.Theme.LIGHT) {
            isDarkMode = false;
        } else {
            isDarkMode = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        }

        webView = findViewById(R.id.webView);
        webView.setBackgroundColor(Color.TRANSPARENT);
        WebSettings settings = webView.getSettings();
        // Required for bundled asset docxviewer.html + mammoth.browser.min.js;
        // external/file/content access and navigation are strictly blocked below.
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setSupportZoom(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri target = request != null ? request.getUrl() : null;
                return !isTrustedViewerAssetUri(target);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri target = request != null ? request.getUrl() : null;
                if (isAllowedSubresourceUri(target)) {
                    return super.shouldInterceptRequest(view, request);
                }
                return new WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        403,
                        "Forbidden",
                        null,
                        new ByteArrayInputStream(new byte[0])
                );
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                isPageFinished = true;
                view.evaluateJavascript("applyTheme(" + isDarkMode + ")", null);
                checkAndRender();
            }
        });

        Uri tempUri = getIntent().getParcelableExtra("file_uri");
        if (tempUri == null) {
            tempUri = getIntent().getData();
        }

        if (!isSupportedDocumentUri(this, tempUri)) {
            errorMessage = "No valid document selected or unsupported file URI.";
        } else {
            final Uri uri = tempUri;
            executor.execute(() -> loadDocumentBytes(uri));
        }

        webView.loadUrl("file:///android_asset/docxviewer.html");
    }

    public static boolean isSupportedDocumentUri(Uri uri) {
        return isSupportedDocumentUri(null, uri);
    }

    public static boolean isSupportedDocumentUri(android.content.Context context, Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if ("content".equalsIgnoreCase(scheme)) {
            return true;
        }
        if ("file".equalsIgnoreCase(scheme)) {
            String path = uri.getPath();
            if (path == null || path.contains("..")) {
                return false;
            }
            if (context != null && context.getApplicationInfo() != null
                    && context.getApplicationInfo().dataDir != null) {
                try {
                    String canonicalTarget = new java.io.File(path).getCanonicalPath();
                    String canonicalDataDir = new java.io.File(context.getApplicationInfo().dataDir).getCanonicalPath();
                    if (canonicalTarget.equals(canonicalDataDir)
                            || canonicalTarget.startsWith(canonicalDataDir + java.io.File.separator)) {
                        return false;
                    }
                } catch (java.io.IOException e) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    public static boolean isTrustedViewerAssetUri(Uri uri) {
        if (uri == null) return false;
        String s = uri.toString();
        return "file:///android_asset/docxviewer.html".equals(s);
    }

    public static boolean isAllowedSubresourceUri(Uri uri) {
        if (uri == null) return false;
        String s = uri.toString();
        return s.startsWith("file:///android_asset/")
                || s.startsWith("data:")
                || s.startsWith("blob:")
                || "about:blank".equals(s);
    }

    private void loadDocumentBytes(Uri uri) {
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {

            if (inputStream == null) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    errorMessage = "Unable to open document: file stream unavailable.";
                    checkAndRender();
                });
                return;
            }

            byte[] data = new byte[8192];
            int nRead;
            int totalRead = 0;
            while ((nRead = inputStream.read(data)) != -1) {
                totalRead += nRead;
                if (totalRead > MAX_DOCX_BYTES) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        errorMessage = "Document is too large to preview safely (max 25 MB).";
                        checkAndRender();
                    });
                    return;
                }
                buffer.write(data, 0, nRead);
            }

            byte[] bytes = buffer.toByteArray();
            String encoded = Base64.encodeToString(bytes, Base64.NO_WRAP);

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                pendingBase64 = encoded;
                checkAndRender();
            });

        } catch (Exception e) {
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                errorMessage = "Error reading document file: " + e.getLocalizedMessage();
                checkAndRender();
            });
        }
    }

    private synchronized void checkAndRender() {
        if (isFinishing() || isDestroyed() || !isPageFinished || isDocumentRendered) {
            return;
        }

        if (errorMessage != null) {
            isDocumentRendered = true;
            webView.evaluateJavascript("showStatus(" + org.json.JSONObject.quote(errorMessage) + ", true);", null);
            return;
        }

        if (pendingBase64 != null) {
            isDocumentRendered = true;
            webView.evaluateJavascript("openDocx(" + org.json.JSONObject.quote(pendingBase64) + ", " + isDarkMode + ");", null);
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
        }
        super.onDestroy();
    }
}
