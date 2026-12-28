package com.harsh.pdfstudio.adapter;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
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
import androidx.recyclerview.widget.RecyclerView;

import com.harsh.pdfstudio.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Renders and caches all pages of a selected PDF document for 3-column vertical RecyclerView preview.
 */
public class ExtractPdfPagesAdapter extends RecyclerView.Adapter<ExtractPdfPagesAdapter.PageViewHolder> {

    private static final int PREVIEW_TARGET_WIDTH_PX = 360;

    private final int pageCount;
    private final ParcelFileDescriptor pfd;
    private final PdfRenderer pdfRenderer;
    private final OnPageClickListener onPageClickListener;
    private final Object rendererLock = new Object();
    private final ExecutorService renderExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LruCache<Integer, Bitmap> pageCache;

    private volatile boolean released = false;

    public interface OnPageClickListener {
        void onPageClick(int pageIndex);
    }

    public ExtractPdfPagesAdapter(
            @NonNull ParcelFileDescriptor pfd,
            @NonNull PdfRenderer pdfRenderer,
            OnPageClickListener onPageClickListener
    ) {
        this.pfd = pfd;
        this.pdfRenderer = pdfRenderer;
        this.pageCount = Math.max(0, pdfRenderer.getPageCount());
        this.onPageClickListener = onPageClickListener;

        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        int cacheSizeKb = Math.max(4096, maxKb / 10);
        this.pageCache = new LruCache<Integer, Bitmap>(cacheSizeKb) {
            @Override
            protected int sizeOf(Integer key, Bitmap bitmap) {
                return Math.max(1, bitmap.getByteCount() / 1024);
            }
        };
    }

    @NonNull
    @Override
    public PageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.extract_pdf_page_preview_item, parent, false);
        return new PageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PageViewHolder holder, int position) {
        bindPage(holder, position);
    }

    private void bindPage(@NonNull PageViewHolder holder, int pageIndex) {
        long generation = ++holder.renderGeneration;
        cancelPendingTask(holder);
        holder.boundPageIndex = pageIndex;
        holder.pageNumberText.setText(String.valueOf(pageIndex + 1));

        holder.itemView.setOnClickListener(v -> {
            if (onPageClickListener != null) {
                int adapterPos = holder.getBindingAdapterPosition();
                if (adapterPos != RecyclerView.NO_POSITION) {
                    onPageClickListener.onPageClick(adapterPos);
                }
            }
        });

        Bitmap cached = pageCache.get(pageIndex);
        if (cached != null && !cached.isRecycled()) {
            holder.loadingOverlay.setVisibility(View.GONE);
            holder.pageImage.setImageBitmap(cached);
            return;
        }

        holder.pageImage.setImageDrawable(null);
        holder.loadingOverlay.setVisibility(View.VISIBLE);

        if (!released && !renderExecutor.isShutdown()) {
            try {
                holder.pendingTask = renderExecutor.submit(() -> {
                    if (released || holder.renderGeneration != generation) return;
                    Bitmap rendered = renderPageBitmap(pageIndex);
                    if (released || holder.renderGeneration != generation) return;
                    if (rendered != null && !rendered.isRecycled()) {
                        pageCache.put(pageIndex, rendered);
                    }
                    mainHandler.post(() -> {
                        if (released || holder.renderGeneration != generation
                                || holder.boundPageIndex != pageIndex) {
                            return;
                        }
                        holder.loadingOverlay.setVisibility(View.GONE);
                        if (rendered != null && !rendered.isRecycled()) {
                            holder.pageImage.setImageBitmap(rendered);
                        } else {
                            holder.pageImage.setImageDrawable(null);
                        }
                    });
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                holder.loadingOverlay.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onViewRecycled(@NonNull PageViewHolder holder) {
        holder.renderGeneration++;
        cancelPendingTask(holder);
        holder.boundPageIndex = RecyclerView.NO_POSITION;
        holder.pageImage.setImageDrawable(null);
        super.onViewRecycled(holder);
    }

    private void cancelPendingTask(PageViewHolder holder) {
        if (holder.pendingTask != null) {
            holder.pendingTask.cancel(true);
            holder.pendingTask = null;
        }
    }

    @Override
    public int getItemCount() {
        return pageCount;
    }

    /**
     * Shuts down background rendering and closes native PDF resources safely.
     */
    public void release() {
        if (released) return;
        released = true;
        mainHandler.removeCallbacksAndMessages(null);
        renderExecutor.shutdownNow();
        synchronized (rendererLock) {
            pageCache.evictAll();
            try { pdfRenderer.close(); } catch (Exception ignored) {}
            try { pfd.close(); } catch (Exception ignored) {}
        }
    }

    private Bitmap renderPageBitmap(int pageIndex) {
        synchronized (rendererLock) {
            if (released || pageIndex < 0 || pageIndex >= pageCount) {
                return null;
            }
            PdfRenderer.Page page = null;
            try {
                page = pdfRenderer.openPage(pageIndex);
                int srcW = Math.max(1, page.getWidth());
                int srcH = Math.max(1, page.getHeight());
                int targetW = PREVIEW_TARGET_WIDTH_PX;
                int targetH = Math.max(1, Math.round(targetW * ((float) srcH / srcW)));

                Bitmap bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                new Canvas(bitmap).drawColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bitmap;
            } catch (Exception | OutOfMemoryError e) {
                return null;
            } finally {
                if (page != null) {
                    try { page.close(); } catch (Exception ignored) {}
                }
            }
        }
    }

    static class PageViewHolder extends RecyclerView.ViewHolder {
        final ImageView pageImage;
        final View loadingOverlay;
        final TextView pageNumberText;
        int boundPageIndex = RecyclerView.NO_POSITION;
        long renderGeneration = 0L;
        Future<?> pendingTask;

        PageViewHolder(@NonNull View itemView) {
            super(itemView);
            pageImage = itemView.findViewById(R.id.extract_pdf_page_image);
            loadingOverlay = itemView.findViewById(R.id.extract_pdf_page_loading);
            pageNumberText = itemView.findViewById(R.id.extract_pdf_page_number);
        }
    }
}
