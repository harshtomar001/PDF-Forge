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
        if (!isValidPdfViewIntent(incomingIntent)) {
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
        return "content".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme);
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
