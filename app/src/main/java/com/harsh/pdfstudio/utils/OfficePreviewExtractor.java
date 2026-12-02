package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.net.Uri;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * Bounded, streaming metadata and first-page/first-slide snippet extractor for OOXML (.pptx / .docx) files.
 */
public final class OfficePreviewExtractor {

    public static final int MAX_ENTRIES_SCANNED = 64;
    public static final int MAX_ENTRY_BYTES = 256 * 1024;
    public static final int MAX_ARCHIVE_DECOMPRESSED_BYTES = 2 * 1024 * 1024;
    private static final int MAX_EXTRACTED_CHARS = 180;

    public static final class PreviewInfo {
        public final String headline;
        public final String snippet;

        public PreviewInfo(String headline, String snippet) {
            this.headline = headline;
            this.snippet = snippet;
        }
    }

    private OfficePreviewExtractor() {
    }

    public static PreviewInfo extract(Context context, Uri uri, String fallbackTitle, boolean isDocx) {
        String fallbackHeadline = stripExtension(fallbackTitle);
        if (context == null || uri == null) {
            return new PreviewInfo(fallbackHeadline, "");
        }
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            return extractFromStream(is, fallbackTitle, isDocx);
        } catch (Exception ignored) {
            return new PreviewInfo(fallbackHeadline, "");
        }
    }

    public static PreviewInfo extractFromStream(InputStream is, String fallbackTitle, boolean isDocx) {
        String targetEntry = isDocx ? "word/document.xml" : "ppt/slides/slide1.xml";
        String fallbackHeadline = stripExtension(fallbackTitle);
        if (is == null) {
            return new PreviewInfo(fallbackHeadline, "");
        }

        StringBuilder headlineBuf = new StringBuilder();
        StringBuilder snippetBuf = new StringBuilder();
        try (ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            int scanned = 0;
            int remainingArchiveBudget = MAX_ARCHIVE_DECOMPRESSED_BYTES;
            byte[] scratch = new byte[4096];

            while (scanned < MAX_ENTRIES_SCANNED && remainingArchiveBudget > 0 && (entry = zis.getNextEntry()) != null) {
                scanned++;
                if (targetEntry.equals(entry.getName())) {
                    int entryBudget = Math.min(MAX_ENTRY_BYTES, remainingArchiveBudget);
                    byte[] xmlBytes = readBoundedBytes(zis, entryBudget, scratch);
                    if (xmlBytes != null && !containsDoctypeOrEntityDeclaration(xmlBytes)) {
                        extractXmlText(xmlBytes, headlineBuf, snippetBuf);
                    }
                    break;
                } else {
                    int consumed = drainEntryUpToBudget(zis, Math.min(MAX_ENTRY_BYTES, remainingArchiveBudget), scratch);
                    if (consumed < 0) {
                        // Entry exceeded budget while draining; halt further archive scanning
                        break;
                    }
                    remainingArchiveBudget -= consumed;
                }
            }
        } catch (Exception ignored) {
            // Fall through and return clean captured preview or filename fallback
        }

        String headline = headlineBuf.toString().replaceAll("\\s+", " ").trim();
        String snippet = snippetBuf.toString().replaceAll("\\s+", " ").trim();
        if (headline.isEmpty()) {
            headline = fallbackHeadline;
        }
        return new PreviewInfo(truncate(headline, 48), truncate(snippet, 90));
    }

    private static byte[] readBoundedBytes(InputStream in, int maxBytes, byte[] scratch) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, 16384));
        int total = 0;
        while (total < maxBytes) {
            int n = in.read(scratch, 0, Math.min(scratch.length, maxBytes - total));
            if (n == -1) break;
            out.write(scratch, 0, n);
            total += n;
        }
        return out.toByteArray();
    }

    private static int drainEntryUpToBudget(ZipInputStream zis, int maxBytes, byte[] scratch) throws IOException {
        int total = 0;
        while (total <= maxBytes) {
            int n = zis.read(scratch, 0, Math.min(scratch.length, (maxBytes - total) + 1));
            if (n == -1) {
                return total;
            }
            total += n;
            if (total > maxBytes) {
                return -1;
            }
        }
        return -1;
    }

    /**
     * OOXML parts (ECMA-376) never permit DOCTYPE or ENTITY declarations; reject them explicitly
     * across both UTF-8 and null-padded UTF-16 payloads in case Android's SAX implementation lacks Xerces DOCTYPE features.
     */
    private static boolean containsDoctypeOrEntityDeclaration(byte[] xmlBytes) {
        if (xmlBytes == null || xmlBytes.length == 0) return false;
        String ascii = new String(xmlBytes, StandardCharsets.UTF_8).replace("\u0000", "").toLowerCase(Locale.ROOT);
        return ascii.contains("<!doctype") || ascii.contains("<!entity");
    }

    private static void extractXmlText(
            byte[] xmlBytes,
            StringBuilder headlineOut,
            StringBuilder snippetOut
    ) {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(false);
            configureSecureParserFactory(factory);
            SAXParser parser = factory.newSAXParser();
            BoundedNonClosingInputStream bounded = new BoundedNonClosingInputStream(
                    new ByteArrayInputStream(xmlBytes), xmlBytes.length);
            parser.parse(bounded, new DefaultHandler() {
                private boolean inText = false;
                private final StringBuilder currentNode = new StringBuilder();

                @Override
                public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
                    return new InputSource(new StringReader(""));
                }

                @Override
                public void startElement(String uri, String localName, String qName, Attributes attributes) {
                    if ("a:t".equals(qName) || "w:t".equals(qName) || "t".equals(qName)) {
                        inText = true;
                        currentNode.setLength(0);
                    } else {
                        inText = false;
                    }
                }

                @Override
                public void characters(char[] ch, int start, int length) {
                    if (!inText || currentNode.length() >= MAX_EXTRACTED_CHARS) return;
                    int remain = MAX_EXTRACTED_CHARS - currentNode.length();
                    currentNode.append(ch, start, Math.min(length, remain));
                }

                @Override
                public void endElement(String uri, String localName, String qName) {
                    if (!inText) return;
                    inText = false;
                    String text = currentNode.toString().replaceAll("\\s+", " ").trim();
                    currentNode.setLength(0);
                    if (text.isEmpty()) return;

                    if (headlineOut.length() == 0) {
                        headlineOut.append(text);
                    } else if (snippetOut.length() < MAX_EXTRACTED_CHARS) {
                        if (snippetOut.length() > 0) {
                            snippetOut.append(' ');
                        }
                        int remain = MAX_EXTRACTED_CHARS - snippetOut.length();
                        snippetOut.append(text.length() > remain ? text.substring(0, remain) : text);
                    }
                }
            });
        } catch (Exception ignored) {
            // Disallowed DOCTYPE or malformed XML safely falls back to filename
        }
    }

    private static void configureSecureParserFactory(SAXParserFactory factory) {
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
        }
        try {
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        } catch (Exception ignored) {
        }
        try {
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        } catch (Exception ignored) {
        }
    }

    static final class BoundedNonClosingInputStream extends FilterInputStream {
        private int remaining;

        BoundedNonClosingInputStream(InputStream in, int maxBytes) {
            super(in);
            this.remaining = Math.max(0, maxBytes);
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) return -1;
            int b = super.read();
            if (b != -1) remaining--;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) return -1;
            int toRead = Math.min(len, remaining);
            int count = super.read(b, off, toRead);
            if (count > 0) remaining -= count;
            return count;
        }

        @Override
        public long skip(long n) throws IOException {
            if (n <= 0 || remaining <= 0) return 0;
            long toSkip = Math.min(n, remaining);
            long skipped = super.skip(toSkip);
            if (skipped > 0) {
                remaining -= (int) Math.min(skipped, remaining);
            }
            return skipped;
        }

        @Override
        public void close() {
            // No-op close wrapper
        }
    }

    private static String stripExtension(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "Document";
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) return s == null ? "" : s;
        return s.substring(0, max - 1).trim() + "…";
    }
}
