package com.harsh.pdfstudio.creation;

import android.content.Context;
import com.harsh.pdfstudio.model.FileItem;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.io.IOUtils;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDResources;
import com.tom_roush.pdfbox.pdmodel.graphics.PDXObject;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;
import android.graphics.Bitmap;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import android.net.Uri;
import android.util.Log;


public class PDF_Compression {

     public enum CompressMode { NORMAL, LARGE, EXTREME }

     public static File compressPdf(Context context, ArrayList<FileItem> pdfList, String outputFileName, CompressMode mode) throws IOException {
        if (context == null || pdfList == null || pdfList.isEmpty() || pdfList.get(0) == null || pdfList.get(0).getUri() == null) {
            throw new IOException("No valid PDF selected for compression");
        }

        com.harsh.pdfstudio.utils.PdfBoxInitializer.ensureInitialized(context);
        Uri pdfUri = pdfList.get(0).getUri();
        File inputFile = copyUriToTempFile(context, pdfUri);
        String safeOutName = (outputFileName == null || outputFileName.trim().isEmpty())
                ? com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("compressed_")
                : outputFileName.trim();
        if (!safeOutName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            safeOutName = safeOutName + ".pdf";
        }
        File outputFile = new File(com.harsh.pdfstudio.utils.FileCacheUtils.getSharedCacheDir(context), "cmp_" + safeOutName);
        boolean success = false;

        try {
            try (PDDocument document = PDDocument.load(inputFile, MemoryUsageSetting.setupMixed(4L * 1024L * 1024L))) {
                checkInterrupted();
                document.setAllSecurityToBeRemoved(true);

                if (mode == CompressMode.LARGE) {
                    compressImages(document, 0.65f, false);
                } else if (mode == CompressMode.EXTREME) {
                    compressImages(document, 0.45f, true);
                }

                checkInterrupted();
                document.save(outputFile);
                success = true;
            } finally {
                if (!success) {
                    deleteQuietly(inputFile);
                    deleteQuietly(outputFile);
                }
            }

            if (outputFile.length() > inputFile.length()) {
                deleteQuietly(outputFile);
                if (!inputFile.renameTo(outputFile)) {
                    copyFile(inputFile, outputFile);
                    deleteQuietly(inputFile);
                }
                return outputFile;
            }
            deleteQuietly(inputFile);
            return outputFile;
        } finally {
            deleteQuietly(inputFile);
            com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(inputFile);
        }
    }

     private static void checkInterrupted() throws InterruptedIOException {
         if (Thread.currentThread().isInterrupted()) {
             throw new InterruptedIOException("PDF compression cancelled");
         }
     }

     private static void deleteQuietly(File file) {
         if (file != null && file.exists()) {
             //noinspection ResultOfMethodCallIgnored
             file.delete();
         }
     }

     private static File copyUriToTempFile(Context context, Uri uri) throws IOException {

        File tempFile = com.harsh.pdfstudio.processing.JobStorageLifecycleManager.createProtectedTempFile(
                "cmp_in_", ".pdf", context.getCacheDir()
        );
        boolean copied = false;

        try (
                InputStream inputStream = context.getContentResolver().openInputStream(uri);
                FileOutputStream outputStream = new FileOutputStream(tempFile)
        )
        {
            if (inputStream == null) {
                throw new IOException("Cannot open input PDF");
            }

            byte[] buffer = new byte[8192];
            int read;

            while ((read = inputStream.read(buffer)) != -1) {
                checkInterrupted();
                outputStream.write(buffer, 0, read);
            }
            outputStream.flush();
            copied = true;
        } finally {
            if (!copied) {
                deleteQuietly(tempFile);
                com.harsh.pdfstudio.processing.JobStorageLifecycleManager.unregisterProtectedSharedTempFile(tempFile);
            }
        }

        return tempFile;
    }

     private static void copyFile(File src, File dst) throws IOException {
         try (InputStream in = new java.io.FileInputStream(src);
              FileOutputStream out = new FileOutputStream(dst)) {
             byte[] buffer = new byte[8192];
             int read;
             while ((read = in.read(buffer)) != -1) {
                 out.write(buffer, 0, read);
             }
             out.flush();
         }
     }

     private static void compressImages(PDDocument document, float quality, boolean resize) throws InterruptedIOException {
        for (PDPage page : document.getPages()) {
            checkInterrupted();
            PDResources resources = page.getResources();
            if (resources == null) continue;

            for (COSName name : resources.getXObjectNames()) {
                checkInterrupted();
                try {
                    PDXObject xObject = resources.getXObject(name);
                    if (!(xObject instanceof PDImageXObject)) {
                        continue;
                    }

                    PDImageXObject image = (PDImageXObject) xObject;
                    if (canCompress(image)) {
                        PDImageXObject compressedImage = compressSingleImage(image, document, quality, resize);
                        if (compressedImage != image) {
                            long originalSize = getEncodedStreamLength(image);
                            long compressedSize = getEncodedStreamLength(compressedImage);
                            if (compressedSize > 0 && (originalSize <= 0 || compressedSize < originalSize)) {
                                resources.put(name, compressedImage);
                            }
                        }
                    }
                } catch (InterruptedIOException e) {
                    throw e;
                } catch (Exception e) {
                    com.harsh.pdfstudio.utils.SafeLog.e("PDF_COMPRESS", "Image skipped, original kept", e);
                }
            }
        }
    }

     private static Bitmap resizeImage(Bitmap originalBitmap, float scale) {

        int newWidth = (int) (originalBitmap.getWidth() * scale);
        int newHeight = (int) (originalBitmap.getHeight() * scale);


        if (!(newWidth >0) || !(newHeight >0)) {

            return originalBitmap;
        }


        return Bitmap.createScaledBitmap(
                originalBitmap,
                newWidth,
                newHeight,
                true
        );
    }

     private static  boolean canCompress(PDImageXObject image) {

        try {

            if (image.getBitsPerComponent() != 8) return false;


            if (image.getMask() != null) return false;


            if (image.getSoftMask() != null) return false;


            int width = image.getWidth();

            int height = image.getHeight();

            long pixels = (long) width * height;

            if (pixels > 8_000_000) return false;



//            Object cs = image.getCOSObject().getDictionaryObject(COSName.COLORSPACE);
//            if (cs == null) return false;
//
//            String colorSpace = cs.toString();

//            if (!colorSpace.contains("DeviceRGB") && !colorSpace.contains("DeviceGray")) return false;



            return true;

        } catch (Exception e) {
            return false;
        }
    }

     private static PDImageXObject compressSingleImage(PDImageXObject image, PDDocument document,float quality,boolean resize) throws IOException {

//        Log.d("before","image.getimage");

         Bitmap bitmap = image.getImage();

//         Log.d("after","image.getimage");

         Bitmap finalBitmap = bitmap;

         if (bitmap==null) return image;

         if (resize) finalBitmap = resizeImage(bitmap, 0.6f);

         try {

             PDImageXObject compressedImage = JPEGFactory.createFromImage(document, finalBitmap, quality);

             return compressedImage;
         }
         catch (Exception e){

             return image;
         }
         finally {
             cleanBitmap(bitmap,finalBitmap);
         }




    }

     private static long getEncodedStreamLength(PDImageXObject image) throws IOException {
         long cosLen = image.getCOSObject().getLength();
         if (cosLen > 0) {
             return cosLen;
         }
         byte[] scratch = new byte[8192];
         long total = 0;
         try (InputStream is = image.createInputStream()) {
             int read;
             while ((read = is.read(scratch)) != -1) {
                 total += read;
             }
         }
         return total;
     }

     private static void cleanBitmap(Bitmap bitmap, Bitmap finalBitmap) {
        if (finalBitmap != null && finalBitmap != bitmap && !finalBitmap.isRecycled()) {
            finalBitmap.recycle();
        }
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

}