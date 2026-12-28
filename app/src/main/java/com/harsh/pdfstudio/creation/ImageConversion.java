package com.harsh.pdfstudio.creation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;




import android.content.ContentResolver;

import com.harsh.pdfstudio.utils.NativePngEncoder;

import java.io.BufferedOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class ImageConversion {

    private static final int MAX_DECODE_DIMENSION = 4096;
    private static volatile java.lang.ref.WeakReference<onImageConverted> listenerRef;

    public void setOnImageConverted(onImageConverted listener) {
        listenerRef = listener != null ? new java.lang.ref.WeakReference<>(listener) : null;
    }

    public static void clearListener() {
        listenerRef = null;
    }

    public static ArrayList<Uri> imageConversion(
            Context context,
            ArrayList<Uri> list,
            String conversionType,
            int quality
    ) {

        try {

            return imageConversion(
                    context,
                    list,
                    conversionType,
                    quality,
                    2
            );


        }

        catch (IOException e) {

            return new ArrayList<>();
        }
    }


    private static final long DEFAULT_TERMINATION_TIMEOUT_MS = 10_000L;

    public static ArrayList<Uri> imageConversion(
            Context context,
            List<Uri> list,
            String conversionType,
            int quality,
            int threadCount
    ) throws IOException {
        return imageConversion(
                context, list, conversionType, quality, threadCount,
                DEFAULT_TERMINATION_TIMEOUT_MS);
    }

    public static ArrayList<Uri> imageConversion(
            Context context,
            List<Uri> list,
            String conversionType,
            int quality,
            int threadCount,
            long terminationTimeoutMs
    ) throws IOException {
        return imageConversion(
                context, list, conversionType, quality, threadCount,
                terminationTimeoutMs, null);
    }

    @androidx.annotation.VisibleForTesting
    public static ArrayList<Uri> imageConversion(
            Context context,
            List<Uri> list,
            String conversionType,
            int quality,
            int threadCount,
            long terminationTimeoutMs,
            ExecutorService customPool
    ) throws IOException {

        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }

        threadCount = Math.max(1, Math.min(threadCount, 2));

        final Context appContext = context.getApplicationContext();

        final int total = list.size();

        String type = conversionType == null
                ? "jpeg"
                : conversionType.toLowerCase(Locale.ROOT);


        final Bitmap.CompressFormat format;
        final String extension;

        switch (type) {

            case "png":

                format = Bitmap.CompressFormat.PNG;
                extension = "png";

                break;

            case "webp":

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

                    format = Bitmap.CompressFormat.WEBP_LOSSY;

                }

                else {

                    format = Bitmap.CompressFormat.WEBP;

                }

                extension = "webp";

                break;

            case "jpg":
            case "jpeg":
            default:

                format = Bitmap.CompressFormat.JPEG;
                extension = "jpg";

                break;
        }


        File externalDir = appContext.getExternalFilesDir(null);

        if (externalDir == null) {

            throw new IOException("External files directory unavailable");
        }


        File outputDir = new File(
                externalDir,
                "ConvertedImages"
        );


        if (!outputDir.exists()) {

            if (!outputDir.mkdirs() && !outputDir.exists()) {

                throw new IOException(
                        "Could not create output directory: " + outputDir
                );
            }
        }


        final Uri[] sources = list.toArray(new Uri[0]);

        final Uri[] results = new Uri[total];

        final File[] outputFiles = new File[total];


        final AtomicInteger nextIndex =
                new AtomicInteger(0);

        final AtomicBoolean cancelled =
                new AtomicBoolean(false);

        final AtomicReference<Throwable> firstError =
                new AtomicReference<>();
        final AtomicInteger activeWorkers =
                new AtomicInteger(0);
        final AtomicBoolean cleanupClaimed =
                new AtomicBoolean(false);
        final java.util.IdentityHashMap<Runnable, AtomicBoolean> taskAccountedMap =
                new java.util.IdentityHashMap<>(threadCount);


        ExecutorService pool = customPool != null
                ? customPool
                : Executors.newFixedThreadPool(threadCount);


        List<Future<?>> futures =
                new ArrayList<>(threadCount);


        for (int i = 0; i < threadCount; i++) {
            final AtomicBoolean accounted = new AtomicBoolean(false);
            activeWorkers.incrementAndGet();
            try {
                Future<?> future = pool.submit(() -> {
                    try {
                        if (!cancelled.get()
                                && firstError.get() == null
                                && !Thread.currentThread().isInterrupted()) {
                            runWorker(
                                    appContext,
                                    sources,
                                    outputDir,
                                    format,
                                    extension,
                                    quality,
                                    nextIndex,
                                    cancelled,
                                    firstError,
                                    results,
                                    outputFiles
                            );
                        }
                    } finally {
                        if (accounted.compareAndSet(false, true)
                                && activeWorkers.decrementAndGet() == 0
                                && (cancelled.get() || firstError.get() != null)
                                && cleanupClaimed.compareAndSet(false, true)) {
                            cleanupFiles(outputFiles);
                        }
                    }
                });
                if (future instanceof Runnable) {
                    taskAccountedMap.put((Runnable) future, accounted);
                }
                futures.add(future);
            } catch (RuntimeException | Error submitErr) {
                if (accounted.compareAndSet(false, true)) {
                    activeWorkers.decrementAndGet();
                }
                cancelled.set(true);
                firstError.compareAndSet(null, submitErr);
                break;
            }
        }


        pool.shutdown();


        boolean interrupted = false;
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (InterruptedException e) {
                interrupted = true;
                firstError.compareAndSet(null, e);
                cancelled.set(true);
                reconcileDrainedTasks(
                        pool.shutdownNow(), taskAccountedMap, activeWorkers,
                        cancelled, firstError, cleanupClaimed, outputFiles);
                break;
            } catch (java.util.concurrent.CancellationException e) {
                cancelled.set(true);
                firstError.compareAndSet(null, e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                firstError.compareAndSet(null, cause != null ? cause : e);
                cancelled.set(true);
            }
        }

        if (Thread.currentThread().isInterrupted() && !cancelled.get()) {
            interrupted = true;
            cancelled.set(true);
            firstError.compareAndSet(null, new java.io.InterruptedIOException("Image conversion cancelled"));
        }

        if (cancelled.get() || firstError.get() != null) {
            reconcileDrainedTasks(
                    pool.shutdownNow(), taskAccountedMap, activeWorkers,
                    cancelled, firstError, cleanupClaimed, outputFiles);
            if (interrupted || Thread.currentThread().isInterrupted()) {
                interrupted = true;
                Thread.interrupted();
            }
            boolean allTerminated = false;
            try {
                long waitMs = Math.max(1L, terminationTimeoutMs);
                long deadlineNanos = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(waitMs);
                while (true) {
                    long remainingNanos = deadlineNanos - System.nanoTime();
                    if (remainingNanos <= 0L) {
                        allTerminated = pool.isTerminated();
                        break;
                    }
                    try {
                        if (pool.awaitTermination(remainingNanos, java.util.concurrent.TimeUnit.NANOSECONDS)) {
                            allTerminated = true;
                            break;
                        }
                    } catch (InterruptedException ie) {
                        interrupted = true;
                    }
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }

            if (allTerminated && cleanupClaimed.compareAndSet(false, true)) {
                cleanupFiles(outputFiles);
            }
            clearListener();

            Throwable error = firstError.get();
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException("Image conversion failed", error);
        }


        ArrayList<Uri> outputList = new ArrayList<>(total);


        for (Uri uri : results) {

            if (uri != null) {
                outputList.add(uri);
            }
        }

        clearListener();
        return outputList;
    }


    private static void runWorker(
            Context appContext,
            Uri[] sources,
            File outputDir,
            Bitmap.CompressFormat format,
            String extension,
            int quality,
            AtomicInteger nextIndex,
            AtomicBoolean cancelled,
            AtomicReference<Throwable> firstError,
            Uri[] results,
            File[] outputFiles
    ) {

        ContentResolver resolver =
                appContext.getContentResolver();

        while (!cancelled.get()) {

            int index = nextIndex.getAndIncrement();

            if (index >= sources.length) {
                break;
            }

            Uri imageUri = sources[index];

            Bitmap bitmap = null;
            File outputFile = null;

            try {

                int rotation = getRotation(
                        resolver,
                        imageUri
                );

                BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
                boundsOptions.inJustDecodeBounds = true;
                try (InputStream boundsIn = resolver.openInputStream(imageUri)) {
                    if (boundsIn == null) {
                        throw new IOException("Could not open URI: " + imageUri);
                    }
                    BitmapFactory.decodeStream(boundsIn, null, boundsOptions);
                }

                int inSampleSize = 1;
                int w = boundsOptions.outWidth;
                int h = boundsOptions.outHeight;
                while ((w / inSampleSize) > MAX_DECODE_DIMENSION || (h / inSampleSize) > MAX_DECODE_DIMENSION) {
                    inSampleSize *= 2;
                }

                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = inSampleSize;
                options.inScaled = false;
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;

                try (InputStream input = resolver.openInputStream(imageUri)) {
                    if (input == null) {
                        throw new IOException("Could not open URI: " + imageUri);
                    }
                    bitmap = BitmapFactory.decodeStream(input, null, options);
                }


                if (bitmap == null) {

                    throw new IOException(
                            "Could not decode image: " +
                                    imageUri
                    );
                }


                if (rotation != 0) {

                    Matrix matrix = new Matrix();

                    matrix.postRotate(rotation);

                    Bitmap rotatedBitmap =
                            Bitmap.createBitmap(
                                    bitmap,
                                    0,
                                    0,
                                    bitmap.getWidth(),
                                    bitmap.getHeight(),
                                    matrix,
                                    true
                            );

                    /*
                     * createBitmap() can sometimes return
                     * the original bitmap.
                     *
                     * Only recycle when a new bitmap was created.
                     */

                    if (rotatedBitmap != bitmap) {

                        bitmap.recycle();

                        bitmap = rotatedBitmap;
                    }
                }


                outputFile = new File(
                                outputDir,
                                "converted_" +
                                        index +
                                        "_" +
                                        System.nanoTime() +
                                        "." +
                                        extension
                        );

                boolean success;

                try (OutputStream outputStream =
                             new BufferedOutputStream(
                                     new FileOutputStream(outputFile),
                                     64 * 1024
                             )) {

                    success = bitmap.compress(
                            format,
                            quality,
                            outputStream
                    );

                    outputStream.flush();
                }
                if (!success) {

                    throw new IOException(
                            "Compression failed: " +
                                    imageUri
                    );
                }



                if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                    cancelled.set(true);
                    if (outputFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        outputFile.delete();
                    }
                    break;
                }

                Uri outputUri =
                        FileProvider.getUriForFile(
                                appContext,
                                appContext.getPackageName()
                                        + ".provider",
                                outputFile
                        );

                if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                    cancelled.set(true);
                    if (outputFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        outputFile.delete();
                    }
                    break;
                }

                outputFiles[index] = outputFile;
                results[index] = outputUri;

                java.lang.ref.WeakReference<onImageConverted> ref = listenerRef;
                onImageConverted cb = ref != null ? ref.get() : null;
                if (cb != null && !cancelled.get()) {
                    cb.onImageConvertedSuccess();
                }



                if (bitmap != null &&
                        !bitmap.isRecycled()) {

                    bitmap.recycle();

                    bitmap = null;
                }


            }

            catch (IOException | RuntimeException e) {

                firstError.compareAndSet(
                        null,
                        e
                );

                cancelled.set(true);


                // Delete incomplete output file

                if (outputFile != null &&
                        outputFile.exists()) {

                    //noinspection ResultOfMethodCallIgnored
                    outputFile.delete();
                }

            }

            catch (OutOfMemoryError oom) {

                com.harsh.pdfstudio.utils.SafeLog.e(
                        "CONVERT",
                        "Out of memory while processing: " +
                                com.harsh.pdfstudio.utils.SafeLog.redactUri(imageUri),
                        oom
                );


                firstError.compareAndSet(
                        null,
                        oom
                );

                cancelled.set(true);
                if (outputFile != null && outputFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    outputFile.delete();
                }
            }

            finally {

                /*
                 * Safety cleanup.
                 *
                 * This guarantees that the bitmap is released
                 * even when an exception occurs.
                 */

                if (bitmap != null &&
                        !bitmap.isRecycled()) {

                    bitmap.recycle();

                    bitmap = null;
                }
            }
        }
    }


    private static int getRotation(
            ContentResolver resolver,
            Uri uri
    ) {

        try (InputStream input = resolver.openInputStream(uri)) {

            if (input == null) {
                return 0;
            }


            ExifInterface exif = new ExifInterface(input);


            int orientation = exif.getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL
            );


            switch (orientation) {

                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;

                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;

                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;

                default:
                    return 0;
            }


        }
        catch (Exception e) {

            com.harsh.pdfstudio.utils.SafeLog.e(
                    "CONVERT",
                    "Could not read EXIF: " + com.harsh.pdfstudio.utils.SafeLog.redactUri(uri),
                    e
            );

            return 0;

        }
    }


    private static void reconcileDrainedTasks(
            List<Runnable> drained,
            java.util.IdentityHashMap<Runnable, AtomicBoolean> taskAccountedMap,
            AtomicInteger activeWorkers,
            AtomicBoolean cancelled,
            AtomicReference<Throwable> firstError,
            AtomicBoolean cleanupClaimed,
            File[] outputFiles) {
        if (drained == null || drained.isEmpty()) {
            return;
        }
        for (Runnable r : drained) {
            AtomicBoolean accounted = taskAccountedMap.get(r);
            if (accounted != null
                    && accounted.compareAndSet(false, true)
                    && activeWorkers.decrementAndGet() == 0
                    && (cancelled.get() || firstError.get() != null)
                    && cleanupClaimed.compareAndSet(false, true)) {
                cleanupFiles(outputFiles);
            }
        }
    }

    private static void cleanupFiles(
            File[] files
    ) {

        for (File file : files) {

            if (file != null && file.exists()) {

                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    public interface onImageConverted{

        void onImageConvertedSuccess();

    }

}