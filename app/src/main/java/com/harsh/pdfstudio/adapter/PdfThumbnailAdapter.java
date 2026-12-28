package com.harsh.pdfstudio.adapter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.harsh.pdfstudio.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Lazily renders downsampled PDF page thumbnails on a background thread with bounded LruCache.
 */
public class PdfThumbnailAdapter extends RecyclerView.Adapter<PdfThumbnailAdapter.ThumbViewHolder> {

    public interface OnPageSelectedListener {
        void onPageSelected(int pageIndex);
    }

    private static final int THUMB_WIDTH_PX = 220;

    private final int pageCount;
    private final int currentPage;
    private final OnPageSelectedListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService renderExecutor = Executors.newFixedThreadPool(2);
    private final Object rendererLock = new Object();
    private final LruCache<Integer, Bitmap> bitmapCache;

    private ParcelFileDescriptor fileDescriptor;
    private PdfRenderer pdfRenderer;
    private volatile boolean released = false;

    public PdfThumbnailAdapter(
            Context context,
            Uri pdfUri,
            int pageCount,
            int currentPage,
            OnPageSelectedListener listener) {
        this.pageCount = Math.max(0, pageCount);
        this.currentPage = currentPage;
        this.listener = listener;

        int maxMemoryKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        int cacheSizeKb = Math.max(4 * 1024, maxMemoryKb / 10);
        this.bitmapCache = new LruCache<Integer, Bitmap>(cacheSizeKb) {
            @Override
            protected int sizeOf(Integer key, Bitmap bitmap) {
                return bitmap.getByteCount() / 1024;
            }
        };

        final Context appCtx = context != null ? context.getApplicationContext() : null;
        if (appCtx != null && pdfUri != null) {
            initRendererAsync(appCtx, pdfUri);
        }
    }

    private void initRendererAsync(@NonNull Context appCtx, @NonNull Uri pdfUri) {
        renderExecutor.execute(() -> {
            if (released) return;
            ParcelFileDescriptor pfd = null;
            PdfRenderer renderer = null;
            try {
                pfd = appCtx.getContentResolver().openFileDescriptor(pdfUri, "r");
                if (pfd == null) return;
                renderer = new PdfRenderer(pfd);
                synchronized (rendererLock) {
                    if (released) {
                        try { renderer.close(); } catch (Exception ignored) {}
                        try { pfd.close(); } catch (Exception ignored) {}
                        return;
                    }
                    this.fileDescriptor = pfd;
                    this.pdfRenderer = renderer;
                    pfd = null;
                    renderer = null;
                }
                mainHandler.post(() -> {
                    if (!released) {
                        notifyDataSetChanged();
                    }
                });
            } catch (Exception ignored) {
                if (renderer != null) {
                    try { renderer.close(); } catch (Exception ignored2) {}
                }
                if (pfd != null) {
                    try { pfd.close(); } catch (Exception ignored2) {}
                }
            }
        });
    }

    @NonNull
    @Override
    public ThumbViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_pdf_thumbnail, parent, false);
        return new ThumbViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ThumbViewHolder holder, int position) {
        bindThumbnail(holder, position);
    }

    private void bindThumbnail(@NonNull ThumbViewHolder holder, int pageIndex) {
        Context ctx = holder.itemView.getContext();
        holder.tvPageNumber.setText(String.valueOf(pageIndex + 1));

        boolean isSelected = pageIndex == currentPage;
        int strokeColor = ContextCompat.getColor(ctx,
                isSelected ? R.color.color_primary : R.color.color_border);
        int strokeWidthPx = (int) (ctx.getResources().getDisplayMetrics().density * (isSelected ? 2.5f : 1f));
        holder.card.setStrokeColor(strokeColor);
        holder.card.setStrokeWidth(strokeWidthPx);
        holder.tvPageNumber.setTextColor(ContextCompat.getColor(ctx,
                isSelected ? R.color.color_primary : R.color.color_text_secondary));

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                int adapterPos = holder.getBindingAdapterPosition();
                if (adapterPos != RecyclerView.NO_POSITION) {
                    listener.onPageSelected(adapterPos);
                }
            }
        });

        cancelPendingTask(holder);
        holder.boundPage = pageIndex;

        Bitmap cached = bitmapCache.get(pageIndex);
        if (cached != null && !cached.isRecycled()) {
            holder.ivThumb.setImageBitmap(cached);
            return;
        }

        holder.ivThumb.setImageBitmap(null);
        scheduleThumbnailRender(holder, pageIndex);
    }

    private void scheduleThumbnailRender(@NonNull ThumbViewHolder holder, int targetPage) {
        holder.pendingTask = renderExecutor.submit(() -> {
            Bitmap rendered = renderThumbnail(targetPage);
            if (rendered == null || released) return;
            bitmapCache.put(targetPage, rendered);
            mainHandler.post(() -> {
                if (!released && holder.boundPage == targetPage) {
                    holder.ivThumb.setImageBitmap(rendered);
                }
            });
        });
    }

    @Override
    public void onViewRecycled(@NonNull ThumbViewHolder holder) {
        cancelPendingTask(holder);
        holder.boundPage = RecyclerView.NO_POSITION;
        holder.ivThumb.setImageBitmap(null);
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return pageCount;
    }

    public void release() {
        released = true;
        renderExecutor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        bitmapCache.evictAll();
        closeRenderer();
    }

    private void cancelPendingTask(ThumbViewHolder holder) {
        if (holder.pendingTask != null) {
            holder.pendingTask.cancel(true);
            holder.pendingTask = null;
        }
    }

    private Bitmap renderThumbnail(int pageIndex) {
        if (released) return null;
        synchronized (rendererLock) {
            if (released || pdfRenderer == null || pageIndex < 0 || pageIndex >= pdfRenderer.getPageCount()) {
                return null;
            }
            try (PdfRenderer.Page page = pdfRenderer.openPage(pageIndex)) {
                int pageW = Math.max(1, page.getWidth());
                int pageH = Math.max(1, page.getHeight());
                float scale = (float) THUMB_WIDTH_PX / pageW;
                int targetW = THUMB_WIDTH_PX;
                int targetH = Math.max(1, Math.round(pageH * scale));
                Bitmap bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bitmap;
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    private void closeRenderer() {
        synchronized (rendererLock) {
            try {
                if (pdfRenderer != null) {
                    pdfRenderer.close();
                    pdfRenderer = null;
                }
            } catch (Exception ignored) {
            }
            try {
                if (fileDescriptor != null) {
                    fileDescriptor.close();
                    fileDescriptor = null;
                }
            } catch (Exception ignored) {
            }
        }
    }

    static class ThumbViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final ImageView ivThumb;
        final TextView tvPageNumber;
        int boundPage = RecyclerView.NO_POSITION;
        Future<?> pendingTask;

        ThumbViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.thumbCard);
            ivThumb = itemView.findViewById(R.id.ivThumbnail);
            tvPageNumber = itemView.findViewById(R.id.tvThumbPageNumber);
        }
    }
}
