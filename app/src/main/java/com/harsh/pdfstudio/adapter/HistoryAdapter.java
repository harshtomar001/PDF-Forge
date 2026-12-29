package com.harsh.pdfstudio.adapter;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.RecentFileItem;
import com.harsh.pdfstudio.utils.GetFirstPage;
import com.harsh.pdfstudio.utils.HistoryFileTypeHelper;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.utils.HistoryThumbnailCache;
import android.widget.Toast;

public class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.ViewHolder> {

    public static final int THUMBNAIL_MAX_DIM_PX = HistoryThumbnailCache.THUMBNAIL_MAX_DIM_PX;

    private static final class InFlightEntry {
        Future<?> future;
        final List<PendingTarget> waiters = new ArrayList<>();

        InFlightEntry(Future<?> future) {
            this.future = future;
        }
    }

    private static final class PendingTarget {
        final WeakReference<ViewHolder> holderRef;
        final String cacheKey;
        volatile boolean cancelled = false;

        PendingTarget(ViewHolder holder, String cacheKey) {
            this.holderRef = new WeakReference<>(holder);
            this.cacheKey = cacheKey;
        }
    }

    private onRemoveFile listener;
    private ArrayList<RecentFileItem> recentFileItems;
    private final Context appContext;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExecutorService executor = createExecutor();
    private volatile boolean isShutdown = false;

    private final Map<ViewHolder, PendingTarget> holderTargets = new HashMap<>();
    private final Map<String, InFlightEntry> inFlightByKey = new HashMap<>();

    private final AtomicInteger cacheHitCount = new AtomicInteger(0);
    private final AtomicInteger renderInvocationCount = new AtomicInteger(0);

    public HistoryAdapter(ArrayList<RecentFileItem> recentFileItems, Context context) {
        this.recentFileItems = recentFileItems != null ? recentFileItems : new ArrayList<>();
        this.appContext = context.getApplicationContext();
    }

    private static ExecutorService createExecutor() {
        return Executors.newFixedThreadPool(2);
    }

    public void setOnRemoveFile(onRemoveFile listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.pdf_item_file, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        isShutdown = false;
        cancelHolderPending(holder);

        RecentFileItem recentFileItem = recentFileItems.get(position);
        String rawName = recentFileItem.getPdfName() != null ? recentFileItem.getPdfName() : "";
        String name = rawName.length() > 24 ? rawName.substring(0, 23) : rawName;
        String size = recentFileItem.getPdfSize();
        int pages = recentFileItem.getPdfPages();
        String uriStr = recentFileItem.getPdfUri() != null ? recentFileItem.getPdfUri() : "";
        Uri uri = Uri.parse(uriStr);
        String date = recentFileItem.getPdfDate();

        final HistoryFileTypeHelper.FileKind kind = HistoryFileTypeHelper.detectKind(rawName, uriStr);

        holder.pdfName.setText(name);
        holder.pdfDate.setText(date);
        holder.pagesCount.setText(HistoryFileTypeHelper.getSecondaryMetaLabel(rawName, kind, pages));
        holder.pdfSize.setText(size);
        if (holder.opBadge != null) {
            holder.opBadge.setText(com.harsh.pdfstudio.utils.HistorySourceStore.resolveSourceLabel(
                    appContext, uriStr, rawName));
        }

        if (holder.card != null) {
            holder.card.setOnClickListener(v -> holder.viewPdf.performClick());
        }

        final String cacheKey = buildCacheKey(recentFileItem);
        holder.imageView.setTag(cacheKey);
        Glide.with(holder.imageView.getContext()).clear(holder.imageView);

        if (kind == HistoryFileTypeHelper.FileKind.IMAGE) {
            holder.imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            holder.imageView.setPadding(0, 0, 0, 0);
            Glide.with(holder.imageView.getContext())
                    .load(uri)
                    .thumbnail(0.25f)
                    .centerCrop()
                    .placeholder(R.drawable.ic_media_gallery)
                    .error(R.drawable.ic_media_gallery)
                    .into(holder.imageView);
            holder.waterMark.setText(HistoryFileTypeHelper.getCornerBadgeText(rawName, kind));
            holder.waterMark.setVisibility(View.VISIBLE);
        } else if (kind == HistoryFileTypeHelper.FileKind.TEXT) {
            int pad = Math.round(8f * holder.imageView.getResources().getDisplayMetrics().density);
            holder.imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            holder.imageView.setPadding(pad, pad, pad, pad);
            holder.imageView.setImageResource(R.drawable.ic_txt_file_thumb);
            holder.waterMark.setText("TXT");
            holder.waterMark.setVisibility(View.VISIBLE);
        } else {
            holder.imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            holder.imageView.setPadding(0, 0, 0, 0);
            holder.waterMark.setText("PDF");
            Bitmap cached = HistoryThumbnailCache.get(cacheKey);
            if (cached != null && !cached.isRecycled()) {
                cacheHitCount.incrementAndGet();
                holder.imageView.setImageBitmap(cached);
                holder.waterMark.setVisibility(View.VISIBLE);
            } else {
                holder.imageView.setImageResource(R.drawable.pdf_icon_2);
                holder.waterMark.setVisibility(View.GONE);
                enqueueThumbnailLoad(holder, uri, cacheKey);
            }
        }

        holder.viewPdf.setOnClickListener(v ->
                HistoryFileTypeHelper.openHistoryItem(v.getContext(), uri, rawName, kind)
        );

        holder.deletePdf.setOnClickListener(v -> {

            int pos = holder.getBindingAdapterPosition();

            if (pos == RecyclerView.NO_POSITION
                    || pos < 0
                    || pos >= recentFileItems.size()) {
                return;
            }

            RecentFileItem item = recentFileItems.get(pos);
            long recordId = item.getId();

            if (recordId <= 0) {
                Toast.makeText(
                        v.getContext(),
                        "Unable to identify this history record.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            int currentPosition = recentFileItems.indexOf(item);
            if (currentPosition == -1) {
                return;
            }

            recentFileItems.remove(currentPosition);
            invalidateCacheKey(buildCacheKey(item));
            notifyItemRemoved(currentPosition);
            notifyItemRangeChanged(currentPosition, recentFileItems.size());
            if (listener != null) {
                listener.onRemove();
            }

            final int restoreIndex = currentPosition;
            final java.util.concurrent.atomic.AtomicBoolean undone = new java.util.concurrent.atomic.AtomicBoolean(false);
            String label = item.getPdfName() != null && !item.getPdfName().trim().isEmpty()
                    ? item.getPdfName()
                    : "file";
            com.google.android.material.snackbar.Snackbar snackbar =
                    com.google.android.material.snackbar.Snackbar.make(
                            v,
                            "Removed " + label,
                            com.google.android.material.snackbar.Snackbar.LENGTH_LONG
                    );
            snackbar.setAction("Undo", undoView -> {
                undone.set(true);
                int insertAt = Math.max(0, Math.min(restoreIndex, recentFileItems.size()));
                recentFileItems.add(insertAt, item);
                notifyItemInserted(insertAt);
                notifyItemRangeChanged(insertAt, recentFileItems.size());
                if (listener != null) {
                    listener.onRemove();
                }
            });
            snackbar.addCallback(new com.google.android.material.snackbar.Snackbar.Callback() {
                @Override
                public void onDismissed(com.google.android.material.snackbar.Snackbar transientBottomBar, int event) {
                    if (undone.get() || event == DISMISS_EVENT_ACTION) {
                        return;
                    }
                    HistoryRepository.getInstance(appContext).deleteRecentFile(
                            recordId,
                            new HistoryRepository.ResultCallback<Integer>() {
                                @Override
                                public void onSuccess(Integer deletedCount) {
                                }

                                @Override
                                public void onError(Exception exception) {
                                    Toast.makeText(
                                            appContext,
                                            "Unable to delete history record.",
                                            Toast.LENGTH_SHORT
                                    ).show();
                                }
                            }
                    );
                }
            });
            snackbar.show();
        });

    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        super.onViewRecycled(holder);
        cancelHolderPending(holder);
        holder.imageView.setTag(null);
        Glide.with(holder.imageView.getContext()).clear(holder.imageView);
        holder.imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        holder.imageView.setPadding(0, 0, 0, 0);
        holder.imageView.setImageResource(R.drawable.pdf_icon_2);
        holder.waterMark.setText("PDF");
        holder.waterMark.setVisibility(View.GONE);
    }

    private void enqueueThumbnailLoad(ViewHolder holder, Uri uri, String cacheKey) {
        if (uri == null || uri.toString().isEmpty()) {
            return;
        }
        PendingTarget target = new PendingTarget(holder, cacheKey);
        synchronized (inFlightByKey) {
            holderTargets.put(holder, target);
            InFlightEntry existing = inFlightByKey.get(cacheKey);
            if (existing != null) {
                existing.waiters.add(target);
                return;
            }
            if (executor == null || executor.isShutdown() || executor.isTerminated()) {
                executor = createExecutor();
            }
            final InFlightEntry entry = new InFlightEntry(null);
            entry.waiters.add(target);
            inFlightByKey.put(cacheKey, entry);

            Future<?> future = executor.submit(() -> {
                Bitmap rendered = null;
                try {
                    if (!Thread.currentThread().isInterrupted()) {
                        renderInvocationCount.incrementAndGet();
                        rendered = GetFirstPage.getFirstPageThumbnail(appContext, uri, THUMBNAIL_MAX_DIM_PX);
                        if (rendered != null && !rendered.isRecycled()) {
                            HistoryThumbnailCache.put(cacheKey, rendered);
                        }
                    }
                } finally {
                    final List<PendingTarget> waitersCopy;
                    synchronized (inFlightByKey) {
                        inFlightByKey.remove(cacheKey);
                        waitersCopy = new ArrayList<>(entry.waiters);
                    }
                    final Bitmap resultBitmap = rendered;
                    handler.post(() -> {
                        if (isShutdown) {
                            return;
                        }
                        for (PendingTarget waiter : waitersCopy) {
                            ViewHolder vh = waiter.holderRef.get();
                            if (vh != null) {
                                synchronized (inFlightByKey) {
                                    if (holderTargets.get(vh) == waiter) {
                                        holderTargets.remove(vh);
                                    }
                                }
                            }
                            if (waiter.cancelled || vh == null) {
                                continue;
                            }
                            Object tag = vh.imageView.getTag();
                            if (!waiter.cacheKey.equals(tag)) {
                                continue;
                            }
                            if (resultBitmap != null && !resultBitmap.isRecycled()) {
                                vh.imageView.setImageBitmap(resultBitmap);
                                vh.waterMark.setVisibility(View.VISIBLE);
                            } else {
                                vh.imageView.setImageResource(R.drawable.pdf_icon_2);
                                vh.waterMark.setVisibility(View.GONE);
                            }
                        }
                    });
                }
            });
            entry.future = future;
        }
    }

    private void cancelHolderPending(ViewHolder holder) {
        synchronized (inFlightByKey) {
            PendingTarget prev = holderTargets.remove(holder);
            if (prev != null) {
                prev.cancelled = true;
                InFlightEntry entry = inFlightByKey.get(prev.cacheKey);
                if (entry != null) {
                    entry.waiters.remove(prev);
                    boolean anyActive = false;
                    for (PendingTarget w : entry.waiters) {
                        if (!w.cancelled) {
                            anyActive = true;
                            break;
                        }
                    }
                    if (!anyActive && entry.future != null) {
                        entry.future.cancel(true);
                        inFlightByKey.remove(prev.cacheKey);
                    }
                }
            }
        }
    }

    public void shutdown() {
        isShutdown = true;
        synchronized (inFlightByKey) {
            for (PendingTarget target : holderTargets.values()) {
                target.cancelled = true;
            }
            holderTargets.clear();
            for (InFlightEntry entry : inFlightByKey.values()) {
                if (entry.future != null) {
                    entry.future.cancel(true);
                }
            }
            inFlightByKey.clear();
        }
        if (executor != null && !executor.isShutdown()) {
            executor.shutdownNow();
        }
    }

    public static String buildCacheKey(RecentFileItem item) {
        return HistoryThumbnailCache.buildCacheKey(item);
    }

    public static void invalidateCacheKey(String key) {
        HistoryThumbnailCache.invalidate(key);
    }

    public static void clearCache() {
        HistoryThumbnailCache.clear();
    }

    public static int getCacheSizeKb() {
        return HistoryThumbnailCache.getCacheSizeKb();
    }

    public static int getCacheCurrentKb() {
        return HistoryThumbnailCache.getCacheCurrentKb();
    }

    public static Bitmap getCachedBitmapForTest(String key) {
        return HistoryThumbnailCache.get(key);
    }

    public int getCacheHitCount() {
        return cacheHitCount.get();
    }

    public int getRenderInvocationCount() {
        return renderInvocationCount.get();
    }

    public boolean isExecutorShutdown() {
        return executor == null || executor.isShutdown();
    }

    @Override
    public int getItemCount() {
        return recentFileItems.size();
    }

    public void updateList(ArrayList<RecentFileItem> list) {
        this.recentFileItems = list != null ? list : new ArrayList<>();
        notifyDataSetChanged();
    }

    private static String inferOperationLabel(String fileName) {
        if (fileName == null) {
            return "PDF Document";
        }
        String lower = fileName.toLowerCase(java.util.Locale.US);
        if (lower.contains("merge")) return "Merged";
        if (lower.contains("compress")) return "Compressed";
        if (lower.contains("ocr")) return "OCR";
        if (lower.contains("split")) return "Split";
        if (lower.contains("edit") || lower.contains("sign") || lower.contains("watermark")) return "Edited";
        if (lower.contains("rotate") || lower.contains("reverse") || lower.contains("convert") || lower.contains("docx") || lower.contains("pptx")) return "Converted";
        if (lower.contains("img") || lower.contains("image") || lower.contains("scan") || lower.contains("receipt")) return "Images to PDF";
        return "PDF Document";
    }

    static class ViewHolder extends RecyclerView.ViewHolder {

        View card;
        ImageView imageView;
        TextView pdfName;
        TextView opBadge;
        TextView pdfSize;
        TextView pagesCount;
        TextView pdfDate;
        ImageView viewPdf;
        ImageView deletePdf;
        TextView waterMark;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.pdfHistoryCard);
            imageView = itemView.findViewById(R.id.pagePreview);
            pdfName = itemView.findViewById(R.id.pdfName);
            opBadge = itemView.findViewById(R.id.pdfOpBadge);
            pdfSize = itemView.findViewById(R.id.pdfSize);
            pdfDate = itemView.findViewById(R.id.pdfDate);
            pagesCount = itemView.findViewById(R.id.pdfPages);
            viewPdf = itemView.findViewById(R.id.viewPDF);
            deletePdf = itemView.findViewById(R.id.deletePDF);
            waterMark = itemView.findViewById(R.id.textPDF);
        }
    }

    public interface onRemoveFile {
        void onRemove();
    }
}
