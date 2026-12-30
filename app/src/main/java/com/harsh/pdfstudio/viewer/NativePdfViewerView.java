package com.harsh.pdfstudio.viewer;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Native Android {@link android.graphics.pdf.PdfRenderer}-backed PDF viewer providing continuous
 * vertical scrolling, pinch/double-tap/button zoom, pan-when-zoomed, viewer-only rotation,
 * and bounded LRU bitmap caching with zero third-party native binaries.
 */
public final class NativePdfViewerView extends FrameLayout {

    public interface ViewerListener {
        void onLoad(int pageCount);
        void onPageChange(int page, int pageCount);
        void onPageScroll(int page, float overallFraction);
        void onError(@NonNull Throwable error);
    }

    private static final float MIN_ZOOM = 0.5f;
    private static final float MID_ZOOM = 1.75f;
    private static final float MAX_ZOOM = 4.0f;

    private final RecyclerView recyclerView;
    private final LinearLayoutManager layoutManager;
    private final PdfPageBitmapCache bitmapCache = new PdfPageBitmapCache();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService ioExecutor = createRenderExecutor();

    private PdfRenderSession session;
    private PdfPageAdapter adapter;
    private ViewerListener listener;
    private PdfPageAdapter.FitMode fitMode = PdfPageAdapter.FitMode.WIDTH;
    private int rotationDegrees = 0;
    private int currentPage = 0;
    private final AtomicInteger loadGeneration = new AtomicInteger(0);
    private volatile boolean isRecycled = false;

    private float zoom = 1.0f;
    private float panX = 0f;
    private float panY = 0f;
    private float lastTouchX = 0f;
    private float lastTouchY = 0f;
    private boolean isPanning = false;
    private ValueAnimator zoomAnimator;

    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private final Runnable qualityRefreshRunnable = () -> {
        if (adapter != null) {
            adapter.setQualityScale(zoom);
        }
    };

    public NativePdfViewerView(@NonNull Context context) {
        this(context, null);
    }

    public NativePdfViewerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NativePdfViewerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClipChildren(true);
        setClipToPadding(true);

        recyclerView = new RecyclerView(context);
        layoutManager = new LinearLayoutManager(context, RecyclerView.VERTICAL, false);
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setItemViewCacheSize(4);
        int spacingPx = Math.round(12f * getResources().getDisplayMetrics().density);
        recyclerView.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(
                    @NonNull Rect outRect,
                    @NonNull View view,
                    @NonNull RecyclerView parent,
                    @NonNull RecyclerView.State state
            ) {
                outRect.bottom = spacingPx;
            }
        });
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (adapter != null && dy != 0) {
                    adapter.setScrollDirection(dy);
                }
                notifyScrollProgress();
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    notifyScrollProgress();
                }
            }
        });

        addView(recyclerView, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(@NonNull ScaleGestureDetector detector) {
                float nextZoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * detector.getScaleFactor()));
                applyZoomAndPan(nextZoom, panX, panY);
                return true;
            }

            @Override
            public void onScaleEnd(@NonNull ScaleGestureDetector detector) {
                scheduleQualityRefresh();
            }
        });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                float target = zoom > 1.25f ? 1.0f : MID_ZOOM;
                zoomWithAnimation(target);
                return true;
            }
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (adapter != null && w > 0 && h > 0) {
            adapter.updateViewport(w, h);
        }
        applyZoomAndPan(zoom, panX, panY);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        scaleDetector.onTouchEvent(ev);
        gestureDetector.onTouchEvent(ev);

        if (!scaleDetector.isInProgress() && zoom > 1.02f) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouchX = ev.getX();
                    lastTouchY = ev.getY();
                    isPanning = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (isPanning) {
                        float dx = ev.getX() - lastTouchX;
                        lastTouchX = ev.getX();
                        lastTouchY = ev.getY();
                        applyZoomAndPan(zoom, panX + dx, 0f);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isPanning = false;
                    break;
            }
        } else if (ev.getActionMasked() == MotionEvent.ACTION_UP
                || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            isPanning = false;
        }
        return super.dispatchTouchEvent(ev);
    }

    public void loadUri(
            @NonNull Uri uri,
            int targetPage,
            @Nullable String password,
            @NonNull PdfPageAdapter.FitMode initialFitMode,
            @Nullable ViewerListener viewerListener
    ) {
        this.listener = viewerListener;
        this.fitMode = initialFitMode;
        this.currentPage = Math.max(0, targetPage);
        this.isRecycled = false;
        final int myGen = loadGeneration.incrementAndGet();
        final Context appCtx = getContext().getApplicationContext();

        if (ioExecutor.isShutdown()) {
            ioExecutor = createRenderExecutor();
        }

        ioExecutor.execute(() -> {
            PdfRenderSession newSession = null;
            try {
                newSession = PdfRenderSession.open(appCtx, uri, password);
                if (isRecycled || myGen != loadGeneration.get() || Thread.currentThread().isInterrupted()) {
                    newSession.close();
                    return;
                }
                if (newSession.getPageCount() <= 0) {
                    newSession.close();
                    throw new IllegalStateException("PDF document contains no pages");
                }
                final PdfRenderSession readySession = newSession;
                mainHandler.post(() -> {
                    if (isRecycled || myGen != loadGeneration.get()) {
                        readySession.close();
                        return;
                    }
                    closeCurrentSession();
                    session = readySession;
                    int vw = Math.max(1, getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels);
                    int vh = Math.max(1, getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels);
                    adapter = new PdfPageAdapter(readySession, bitmapCache, ioExecutor, vw, vh);
                    adapter.setFitMode(fitMode);
                    adapter.setRotationDegrees(rotationDegrees);
                    recyclerView.setAdapter(adapter);
                    applyZoomAndPan(zoom, panX, 0f);

                    int clampedPage = Math.max(0, Math.min(readySession.getPageCount() - 1, currentPage));
                    currentPage = clampedPage;
                    if (clampedPage > 0) {
                        layoutManager.scrollToPositionWithOffset(clampedPage, 0);
                    }
                    if (listener != null) {
                        listener.onLoad(readySession.getPageCount());
                    }
                });
            } catch (Throwable error) {
                if (newSession != null) {
                    newSession.close();
                }
                mainHandler.post(() -> {
                    if (isRecycled || myGen != loadGeneration.get()) return;
                    if (listener != null) {
                        listener.onError(error);
                    }
                });
            }
        });
    }

    public int getPageCount() {
        return session != null && !session.isClosed() ? session.getPageCount() : 0;
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public void jumpTo(int pageIndex, boolean smooth) {
        int count = getPageCount();
        if (count <= 0) return;
        int clamped = Math.max(0, Math.min(count - 1, pageIndex));
        currentPage = clamped;
        if (smooth) {
            recyclerView.smoothScrollToPosition(clamped);
        } else {
            layoutManager.scrollToPositionWithOffset(clamped, 0);
            if (listener != null) {
                listener.onPageChange(clamped, count);
            }
        }
    }

    public float getZoom() {
        return zoom;
    }

    public void zoomWithAnimation(float targetZoom) {
        float clamped = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, targetZoom));
        if (zoomAnimator != null) {
            zoomAnimator.cancel();
        }
        zoomAnimator = ValueAnimator.ofFloat(zoom, clamped);
        zoomAnimator.setDuration(180L);
        zoomAnimator.setInterpolator(new DecelerateInterpolator());
        zoomAnimator.addUpdateListener(anim -> {
            float val = (float) anim.getAnimatedValue();
            applyZoomAndPan(val, val <= 1.01f ? 0f : panX, val <= 1.01f ? 0f : panY);
        });
        zoomAnimator.start();
        scheduleQualityRefresh();
    }

    public void resetZoomWithAnimation() {
        zoomWithAnimation(1.0f);
    }

    public void setFitMode(@NonNull PdfPageAdapter.FitMode mode) {
        this.fitMode = mode;
        if (adapter != null) {
            adapter.setFitMode(mode);
        }
        resetZoomWithAnimation();
    }

    public void rotateClockwise90() {
        rotationDegrees = (rotationDegrees + 90) % 360;
        bitmapCache.clear();
        if (adapter != null) {
            adapter.setRotationDegrees(rotationDegrees);
        }
        applyZoomAndPan(zoom, panX, 0f);
    }

    public int getRotationDegrees() {
        return rotationDegrees;
    }

    public void onTrimMemory() {
        bitmapCache.clear();
    }

    public void recycle() {
        isRecycled = true;
        loadGeneration.incrementAndGet();
        mainHandler.removeCallbacks(qualityRefreshRunnable);
        if (zoomAnimator != null) {
            zoomAnimator.cancel();
        }
        recyclerView.setAdapter(null);
        adapter = null;
        closeCurrentSession();
        ioExecutor.shutdownNow();
    }

    private static ExecutorService createRenderExecutor() {
        return new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new PriorityBlockingQueue<>()
        ) {
            @Override
            protected <T> RunnableFuture<T> newTaskFor(Runnable runnable, T value) {
                if (runnable instanceof PdfPageAdapter.PrioritizedRenderTask) {
                    return new ComparableFutureTask<>(
                            (PdfPageAdapter.PrioritizedRenderTask) runnable,
                            value
                    );
                }
                return super.newTaskFor(runnable, value);
            }
        };
    }

    private static final class ComparableFutureTask<T>
            extends java.util.concurrent.FutureTask<T>
            implements Comparable<ComparableFutureTask<T>> {
        private final PdfPageAdapter.PrioritizedRenderTask task;

        ComparableFutureTask(PdfPageAdapter.PrioritizedRenderTask task, T result) {
            super(task, result);
            this.task = task;
        }

        @Override
        public int compareTo(@NonNull ComparableFutureTask<T> other) {
            return task.compareTo(other.task);
        }
    }

    private void closeCurrentSession() {
        bitmapCache.clear();
        if (session != null) {
            session.close();
            session = null;
        }
    }

    private void applyZoomAndPan(float nextZoom, float nextPanX, float nextPanY) {
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, nextZoom));
        float maxPanX = Math.max(0f, (getWidth() * (this.zoom - 1f)) * 0.5f);
        this.panX = Math.max(-maxPanX, Math.min(maxPanX, nextPanX));
        this.panY = 0f;

        // Keep the RecyclerView viewport unscaled so only the PDF page items zoom in/out.
        recyclerView.setScaleX(1.0f);
        recyclerView.setScaleY(1.0f);
        recyclerView.setTranslationX(0f);
        recyclerView.setTranslationY(0f);

        if (adapter != null) {
            adapter.applyZoomAndPan(recyclerView, this.zoom, this.panX);
        }
    }

    private void scheduleQualityRefresh() {
        mainHandler.removeCallbacks(qualityRefreshRunnable);
        mainHandler.postDelayed(qualityRefreshRunnable, 140L);
    }

    private void notifyScrollProgress() {
        int count = getPageCount();
        if (count <= 0) return;

        int firstVisible = layoutManager.findFirstVisibleItemPosition();
        int lastVisible = layoutManager.findLastVisibleItemPosition();
        int centerY = recyclerView.getHeight() / 2;
        int bestPage = Math.max(0, firstVisible);
        int bestDist = Integer.MAX_VALUE;
        for (int pos = Math.max(0, firstVisible); pos <= Math.min(count - 1, lastVisible); pos++) {
            View child = layoutManager.findViewByPosition(pos);
            if (child != null) {
                int childCenter = (child.getTop() + child.getBottom()) / 2;
                int dist = Math.abs(childCenter - centerY);
                if (dist < bestDist) {
                    bestDist = dist;
                    bestPage = pos;
                }
            }
        }

        if (bestPage != currentPage) {
            currentPage = bestPage;
            if (listener != null) {
                listener.onPageChange(currentPage, count);
            }
        }
        if (listener != null) {
            int range = Math.max(1, recyclerView.computeVerticalScrollRange() - recyclerView.computeVerticalScrollExtent());
            int offset = recyclerView.computeVerticalScrollOffset();
            float fraction = Math.max(0f, Math.min(1f, offset / (float) range));
            listener.onPageScroll(currentPage, fraction);
        }
    }
}
