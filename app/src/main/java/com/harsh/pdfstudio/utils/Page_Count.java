package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class Page_Count {
    public static int getPdfPageCount(Context context, Uri uri) {
        ParcelFileDescriptor pfd = null;
        PdfRenderer renderer = null;

        try {
            pfd = context.getContentResolver()
                    .openFileDescriptor(uri, "r");

            if (pfd == null) return 0;

            renderer = new PdfRenderer(pfd);
            return renderer.getPageCount();

        } catch (Exception e) {
            SafeLog.w("Page_Count", "Failed to read PDF page count", e);
            return 0;

        } finally {
            // Best-effort cleanup so close failures do not mask the computed page count or fallback
            try {
                if (renderer != null) renderer.close();
                if (pfd != null) pfd.close();
            } catch (Exception ignored) {}
        }
    }

    private static final int MAX_ZIP_ENTRIES = 2048;
    private static final int MAX_APP_XML_BYTES = 256 * 1024;

    public static int getDocxPageCount(Context context, Uri uri) {
        if (context == null || uri == null) {
            return 0;
        }
        int pages = 0;
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                return 0;
            }
            try (ZipInputStream zipInputStream = new ZipInputStream(inputStream)) {
                ZipEntry entry;
                int entryCount = 0;

                while ((entry = zipInputStream.getNextEntry()) != null && entryCount < MAX_ZIP_ENTRIES) {
                    entryCount++;
                    if ("docProps/app.xml".equals(entry.getName())) {
                        java.io.ByteArrayOutputStream xmlOut = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[4096];
                        int read;
                        int total = 0;
                        while ((read = zipInputStream.read(buf)) != -1) {
                            total += read;
                            if (total > MAX_APP_XML_BYTES) {
                                return 0;
                            }
                            xmlOut.write(buf, 0, read);
                        }
                        String xml = xmlOut.toString(java.nio.charset.StandardCharsets.UTF_8.name());
                        java.util.regex.Matcher m = java.util.regex.Pattern
                                .compile("<Pages>(\\d+)</Pages>")
                                .matcher(xml);
                        if (m.find()) {
                            pages = Integer.parseInt(m.group(1));
                        }
                        break;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return pages;
    }


    public static int getPptxSlideCount(Context context, Uri uri) {
        if (context == null || uri == null) {
            return 0;
        }
        int slides = 0;

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                return 0;
            }
            try (ZipInputStream zipInputStream = new ZipInputStream(inputStream)) {
                ZipEntry entry;
                int entryCount = 0;

                while ((entry = zipInputStream.getNextEntry()) != null && entryCount < MAX_ZIP_ENTRIES) {
                    entryCount++;
                    if (entry.getName().startsWith("ppt/slides/slide")) {
                        slides++;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return slides;
    }


}
