package com.harsh.pdfstudio.utils;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;

import java.util.List;

public class ShareFiles {

    public static Intent sharePDF() {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    public static Intent shareMultiplesPDFs() {
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    public static Intent shareImage() {
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setType("image/*");
        return intent;
    }

    public static Intent attachClipData(Intent intent, Uri uri) {
        if (intent != null && uri != null) {
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri(null, uri));
        }
        return intent;
    }

    public static Intent attachClipData(Intent intent, List<Uri> uris) {
        if (intent != null && uris != null && !uris.isEmpty()) {
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clipData = null;
            for (Uri uri : uris) {
                if (uri == null) continue;
                if (clipData == null) {
                    clipData = ClipData.newRawUri(null, uri);
                } else {
                    clipData.addItem(new ClipData.Item(uri));
                }
            }
            if (clipData != null) {
                intent.setClipData(clipData);
            }
        }
        return intent;
    }
}
