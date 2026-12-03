package com.harsh.pdfstudio.ui;

import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.managers.SettingsManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class DocxViewerActivity extends FontBaseActivity {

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
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(true);
        webView.getSettings().setBuiltInZoomControls(true);
        webView.getSettings().setDisplayZoomControls(false);
        webView.getSettings().setSupportZoom(true);
        webView.getSettings().setUseWideViewPort(true);
        webView.getSettings().setLoadWithOverviewMode(true);

        webView.setWebViewClient(new WebViewClient() {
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

        if (tempUri == null) {
            errorMessage = "No document selected or invalid file URI.";
        } else {
            final Uri uri = tempUri;
            executor.execute(() -> loadDocumentBytes(uri));
        }

        webView.loadUrl("file:///android_asset/docxviewer.html");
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
            while ((nRead = inputStream.read(data)) != -1) {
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
        super.onDestroy();
    }
}
