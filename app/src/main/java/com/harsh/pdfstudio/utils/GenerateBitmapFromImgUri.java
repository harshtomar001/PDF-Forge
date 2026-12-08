package com.harsh.pdfstudio.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.IOException;

public class GenerateBitmapFromImgUri {

    public static Bitmap generateBitmapFromUri(Context context, Uri imageUri, float scale)
            throws IOException {

        if (context == null)
            throw new IllegalArgumentException("Context cannot be null");

        if (imageUri == null)
            throw new IllegalArgumentException("Image Uri cannot be null");

        if (scale <= 0)
            throw new IllegalArgumentException("Scale must be greater than 0");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {

            ImageDecoder.Source source =
                    ImageDecoder.createSource(context.getContentResolver(), imageUri);

            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {

                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setMutableRequired(true);

                int originalWidth = info.getSize().getWidth();
                int originalHeight = info.getSize().getHeight();

                int targetWidth = Math.max(1, Math.round(originalWidth * scale));
                int targetHeight = Math.max(1, Math.round(originalHeight * scale));

                decoder.setTargetSize(targetWidth, targetHeight);

            });

        } else {

            Bitmap raw = MediaStore.Images.Media.getBitmap(
                    context.getContentResolver(),
                    imageUri
            );
            if (raw == null) {
                throw new IOException("Failed to decode image");
            }
            Bitmap mutable = null;
            Bitmap scaled = null;
            try {
                mutable = raw.copy(Bitmap.Config.ARGB_8888, true);
                if (mutable == null) {
                    throw new IOException("Failed to copy decoded image");
                }
                int targetWidth = Math.max(1, Math.round(mutable.getWidth() * scale));
                int targetHeight = Math.max(1, Math.round(mutable.getHeight() * scale));
                scaled = Bitmap.createScaledBitmap(
                        mutable,
                        targetWidth,
                        targetHeight,
                        true
                );
                return scaled;
            } finally {
                if (raw != mutable && raw != scaled && !raw.isRecycled()) {
                    raw.recycle();
                }
                if (mutable != null && mutable != scaled && !mutable.isRecycled()) {
                    mutable.recycle();
                }
            }
        }
    }

    /**
     * Decodes {@code imageUri} sampled/scaled toward {@code targetWidth} (preserving aspect ratio)
     * without retaining full-resolution intermediate bitmaps.
     */
    public static Bitmap generateBitmapForTargetWidth(Context context, Uri imageUri, int targetWidth)
            throws IOException {
        if (context == null) {
            throw new IllegalArgumentException("Context cannot be null");
        }
        if (imageUri == null) {
            throw new IllegalArgumentException("Image Uri cannot be null");
        }
        if (targetWidth <= 0) {
            return generateBitmapFromUri(context, imageUri, 1f);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.Source source =
                    ImageDecoder.createSource(context.getContentResolver(), imageUri);
            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setMutableRequired(true);
                int origW = info.getSize().getWidth();
                int origH = info.getSize().getHeight();
                if (origW > 0 && origH > 0) {
                    int outW = Math.min(origW, targetWidth);
                    int outH = Math.max(1, Math.round(outW * ((float) origH / origW)));
                    decoder.setTargetSize(outW, outH);
                }
            });
        }

        Bitmap raw = MediaStore.Images.Media.getBitmap(context.getContentResolver(), imageUri);
        if (raw == null) {
            throw new IOException("Failed to decode image");
        }
        Bitmap scaled = null;
        try {
            if (raw.getWidth() <= targetWidth) {
                scaled = raw.copy(Bitmap.Config.ARGB_8888, true);
                return scaled;
            }
            int outH = Math.max(1, Math.round(targetWidth * ((float) raw.getHeight() / raw.getWidth())));
            scaled = Bitmap.createScaledBitmap(raw, targetWidth, outH, true);
            return scaled;
        } finally {
            if (scaled != raw && !raw.isRecycled()) {
                raw.recycle();
            }
        }
    }
}