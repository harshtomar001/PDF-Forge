package com.harsh.pdfstudio.ui;

import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class PDF_View extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent incomingIntent = getIntent();
        if (!isValidPdfViewIntent(this, incomingIntent)) {
            Toast.makeText(this, "Unsupported or invalid PDF request.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        Uri pdfUri = incomingIntent.getData();
        if (!canReadUri(pdfUri)) {
            Toast.makeText(this, "Unable to access the selected PDF.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        Intent intent = new Intent(PDF_View.this, PdfViewerActivity.class);
        intent.putExtra("pdf_uri", pdfUri);
        intent.putExtra("mode", "");
        intent.setData(pdfUri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        startActivity(intent);
        finish();
    }

    public static boolean isValidPdfViewIntent(Intent intent) {
        return isValidPdfViewIntent(null, intent);
    }

    public static boolean isValidPdfViewIntent(android.content.Context context, Intent intent) {
        if (intent == null) return false;
        String action = intent.getAction();
        if (action != null && !Intent.ACTION_VIEW.equals(action)) {
            return false;
        }
        String type = intent.getType();
        if (type != null && !"application/pdf".equalsIgnoreCase(type.trim())) {
            return false;
        }
        Uri data = intent.getData();
        if (data == null) return false;
        String scheme = data.getScheme();
        if ("content".equalsIgnoreCase(scheme)) {
            return true;
        }
        if ("file".equalsIgnoreCase(scheme)) {
            String path = data.getPath();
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

    private boolean canReadUri(Uri uri) {
        if (uri == null) return false;
        try (AssetFileDescriptor afd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
            return afd != null;
        } catch (Exception e) {
            return false;
        }
    }
}
