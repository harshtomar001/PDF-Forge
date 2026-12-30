package com.harsh.pdfstudio.viewer;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Virtualized page adapter that lazily renders visible PDF pages off the main thread
 * using {@link PdfRenderSession} and caches results in {@link PdfPageBitmapCache}.
 */
public final class PdfPageAdapter extends RecyclerView.Adapter<PdfPageAdapter.PageViewHolder> {

    private static final String PAYLOAD_QUALITY = "payload_quality";

    public enum FitMode {
        WIDTH,
        PAGE
    }

    /**
     * Prioritized render task so visible pages always render ahead of prefetch tasks,
     * and newly bound pages jump ahead of scrolled-past pages.
     */
    static final class PrioritizedRenderTask implements Runnable, Comparable<PrioritizedRenderTask> {
        final int priority; // 0 = visible, 1 = prefetch
        final long sequence;
        private final Runnable delegate;

        PrioritizedRenderTask(int priority, long sequence, @NonNull Runnable delegate) {
            this.priority = priority;
            this.sequence = sequence;
            this.delegate = delegate;
        }

        @Override
        public void run() {
            delegate.run();
        }

        @Override
        public int compareTo(@NonNull PrioritizedRenderTask other) {
            int p = Integer.compare(this.priority, other.priority);
            if (p != 0) return p;
            // For visible pages (priority 0), newest scroll target runs first (LIFO).
            return Long.compare(other.sequence, this.sequence);
        }
    }

    private final PdfRenderSession session;
    private final PdfPageBitmapCache cache;
    private final ExecutorService renderExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Set<String> inFlightPrefetchKeys = ConcurrentHashMap.newKeySet();
    private final AtomicLong taskSequence = new AtomicLong(0);

    private int viewportWidthPx;
    private int viewportHeightPx;
    private FitMode fitMode = FitMode.WIDTH;
    private int rotationDegrees = 0;
    private float qualityScale = 1.0f;
    private float displayZoom = 1.0f;
    private float panX = 0f;
    private int scrollDirection = 1;

    public PdfPageAdapter(
            @NonNull PdfRenderSession session,
            @NonNull PdfPageBitmapCache cache,
            @NonNull ExecutorService renderExecutor,
            int viewportWidthPx,
            int viewportHeightPx
    ) {
        this.session = session;
        this.cache = cache;
        this.renderExecutor = renderExecutor;
        this.viewportWidthPx = Math.max(1, viewportWidthPx);
        this.viewportHeightPx = Math.max(1, viewportHeightPx);
        setHasStableIds(true);
    }

    public void updateViewport(int widthPx, int heightPx) {
        int w = Math.max(1, widthPx);
        int h = Math.max(1, heightPx);
        if (w != viewportWidthPx || h != viewportHeightPx) {
            viewportWidthPx = w;
            viewportHeightPx = h;
            notifyDataSetChanged();
        }
    }

    public void setFitMode(@NonNull FitMode mode) {
        if (this.fitMode != mode) {
            this.fitMode = mode;
            notifyDataSetChanged();
        }
    }

    public void setRotationDegrees(int degrees) {
        int normalized = ((degrees % 360) + 360) % 360;
        if (this.rotationDegrees != normalized) {
            this.rotationDegrees = normalized;
            notifyDataSetChanged();
        }
    }

    public void setScrollDirection(int direction) {
        if (direction != 0) {
            this.scrollDirection = direction > 0 ? 1 : -1;
        }
    }

    public void setQualityScale(float scale) {
        float clamped = Math.max(1.0f, Math.min(2.5f, scale));
        int oldBucket = computeWidthBucket(viewportWidthPx, qualityScale);
        int newBucket = computeWidthBucket(viewportWidthPx, clamped);
        this.qualityScale = clamped;
        if (oldBucket != newBucket && getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_QUALITY);
        }
    }

    public void applyZoomAndPan(@NonNull RecyclerView recyclerView, float zoom, float panX) {
        this.displayZoom = zoom;
        this.panX = panX;
        int childCount = recyclerView.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = recyclerView.getChildAt(i);
            RecyclerView.ViewHolder vh = recyclerView.getChildViewHolder(child);
            if (vh instanceof PageViewHolder) {
                PageViewHolder pageHolder = (PageViewHolder) vh;
                int pos = pageHolder.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) {
                    continue;
                }
                int[] size = computeDisplaySize(pos, displayZoom);
                ViewGroup.LayoutParams lp = pageHolder.imageView.getLayoutParams();
                if (lp.width != size[0] || lp.height != size[1]) {
                    lp.width = size[0];
                    lp.height = size[1];
                    pageHolder.imageView.setLayoutParams(lp);
                }
                pageHolder.imageView.setTranslationX(clampPagePanX(size[0], panX));
            }
        }
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public int getItemCount() {
        return session.isClosed() ? 0 : session.getPageCount();
    }

    @NonNull
    @Override
    public PageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        FrameLayout container = new FrameLayout(parent.getContext());
        container.setClipChildren(false);
        container.setClipToPadding(false);
        container.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        ImageView imageView = new ImageView(parent.getContext());
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setBackgroundColor(Color.WHITE);
        FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP
        );
        container.addView(imageView, imgLp);
        return new PageViewHolder(container, imageView);
    }

    @Override
    public void onBindViewHolder(
            @NonNull PageViewHolder holder,
            int position,
            @NonNull List<Object> payloads
    ) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_QUALITY)) {
            bindPage(holder, position, true);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull PageViewHolder holder, int position) {
        bindPage(holder, position, false);
    }

    private void bindPage(@NonNull PageViewHolder holder, int position, boolean keepExistingBitmap) {
        holder.cancelPendingRender();

        int[] baseSize = computeDisplaySize(position, 1.0f);
        int[] displaySize = computeDisplaySize(position, displayZoom);
        int displayW = displaySize[0];
        int displayH = displaySize[1];

        ViewGroup.LayoutParams imgLp = holder.imageView.getLayoutParams();
        if (imgLp.width != displayW || imgLp.height != displayH) {
            imgLp.width = displayW;
            imgLp.height = displayH;
            holder.imageView.setLayoutParams(imgLp);
        }
        holder.imageView.setTranslationX(clampPagePanX(displayW, panX));

        int renderWidthPx = computeWidthBucket(baseSize[0], qualityScale);
        String cacheKey = PdfPageBitmapCache.buildKey(position, renderWidthPx, rotationDegrees);
        holder.boundKey = cacheKey;
        Bitmap cached = cache.get(cacheKey);
        if (cached != null) {
            holder.imageView.setImageBitmap(cached);
            scheduleAdjacentPrefetch(position, renderWidthPx);
            return;
        }

        if (!keepExistingBitmap) {
            holder.imageView.setImageDrawable(null);
        }
        final int targetRot = rotationDegrees;
        final String targetKey = cacheKey;
        final int pageIdx = holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION
                ? holder.getBindingAdapterPosition()
                : position;

        try {
            holder.pendingTask = renderExecutor.submit(new PrioritizedRenderTask(
                    0,
                    taskSequence.incrementAndGet(),
                    () -> {
                        if (session.isClosed() || !targetKey.equals(holder.boundKey)) {
                            return;
                        }
                        Bitmap rendered = session.renderPage(pageIdx, renderWidthPx, targetRot);
                        if (rendered == null) {
                            return;
                        }
                        cache.put(targetKey, rendered);
                        mainHandler.post(() -> {
                            if (targetKey.equals(holder.boundKey) && !rendered.isRecycled()) {
                                int[] refreshedSize = computeDisplaySize(pageIdx, displayZoom);
                                ViewGroup.LayoutParams lp = holder.imageView.getLayoutParams();
                                if (Math.abs(lp.width - refreshedSize[0]) > 2
                                        || Math.abs(lp.height - refreshedSize[1]) > 2) {
                                    lp.width = refreshedSize[0];
                                    lp.height = refreshedSize[1];
                                    holder.imageView.setLayoutParams(lp);
                                }
                                holder.imageView.setImageBitmap(rendered);
                                scheduleAdjacentPrefetch(pageIdx, renderWidthPx);
                            }
                        });
                    }
            ));
        } catch (Exception ignored) {
        }
    }

    private void scheduleAdjacentPrefetch(int currentPos, int renderWidthPx) {
        int nextPos = currentPos + scrollDirection;
        if (nextPos < 0 || nextPos >= getItemCount() || session.isClosed()) {
            return;
        }
        final int targetRot = rotationDegrees;
        final String prefetchKey = PdfPageBitmapCache.buildKey(nextPos, renderWidthPx, targetRot);
        if (cache.get(prefetchKey) != null || !inFlightPrefetchKeys.add(prefetchKey)) {
            return;
        }
        try {
            renderExecutor.submit(new PrioritizedRenderTask(
                    1,
                    taskSequence.incrementAndGet(),
                    () -> {
                        try {
                            if (session.isClosed() || cache.get(prefetchKey) != null) {
                                return;
                            }
                            Bitmap rendered = session.renderPage(nextPos, renderWidthPx, targetRot);
                            if (rendered != null) {
                                cache.put(prefetchKey, rendered);
                            }
                        } finally {
                            inFlightPrefetchKeys.remove(prefetchKey);
                        }
                    }
            ));
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            inFlightPrefetchKeys.remove(prefetchKey);
        }
    }

    @Override
    public void onViewRecycled(@NonNull PageViewHolder holder) {
        holder.cancelPendingRender();
        holder.boundKey = null;
        holder.imageView.setImageDrawable(null);
        super.onViewRecycled(holder);
    }

    private int[] computeDisplaySize(int position, float zoom) {
        PdfRenderSession.PageSize pageSize = session.getCachedPageSizeOrDefault(position, rotationDegrees);
        float aspect = pageSize.heightPt / (float) Math.max(1, pageSize.widthPt);

        int baseW = viewportWidthPx;
        int baseH = Math.max(1, Math.round(baseW * aspect));
        if (fitMode == FitMode.PAGE && baseH > viewportHeightPx && viewportHeightPx > 0) {
            baseH = viewportHeightPx;
            baseW = Math.max(1, Math.round(baseH / aspect));
        }

        int displayW = Math.max(1, Math.round(baseW * zoom));
        int displayH = Math.max(1, Math.round(baseH * zoom));
        return new int[]{displayW, displayH};
    }

    private float clampPagePanX(int displayWidthPx, float desiredPanX) {
        float maxPagePanX = Math.max(0f, (displayWidthPx - viewportWidthPx) * 0.5f);
        return Math.max(-maxPagePanX, Math.min(maxPagePanX, desiredPanX));
    }

    private static int computeWidthBucket(int baseWidthPx, float scale) {
        int raw = Math.round(baseWidthPx * scale);
        // Bucket by 128px to prevent cache thrashing during small pinch adjustments
        return Math.max(256, Math.min(2400, ((raw + 127) / 128) * 128));
    }

    static final class PageViewHolder extends RecyclerView.ViewHolder {
        final ImageView imageView;
        @Nullable
        String boundKey;
        @Nullable
        Future<?> pendingTask;

        PageViewHolder(@NonNull FrameLayout container, @NonNull ImageView imageView) {
            super(container);
            this.imageView = imageView;
        }

        void cancelPendingRender() {
            if (pendingTask != null) {
                pendingTask.cancel(false);
                pendingTask = null;
            }
        }
    }
}
