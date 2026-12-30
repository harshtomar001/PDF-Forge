package com.harsh.pdfstudio.adapter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.databinding.ItemMergePdfBinding;
import com.harsh.pdfstudio.model.MergePdfItem;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.HistoryThumbnailCache;

import java.util.concurrent.Future;


public class MergePdfAdapter
        extends ListAdapter<MergePdfItem, MergePdfAdapter.PdfViewHolder> {

    public interface Listener {

        void onItemClicked(MergePdfItem item);

        void onItemDeleted(MergePdfItem item);

        void onItemMoved(
                int fromPosition,
                int toPosition
        );

        void onDragHandleTouched(
                PdfViewHolder holder
        );
    }

    private static final int THUMBNAIL_MAX_PX = 160;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private final Listener listener;

    private static final DiffUtil.ItemCallback<MergePdfItem>
            DIFF_CALLBACK =
            new DiffUtil.ItemCallback<MergePdfItem>() {

                @Override
                public boolean areItemsTheSame(
                        @NonNull MergePdfItem oldItem,
                        @NonNull MergePdfItem newItem
                ) {
                    return oldItem.getId()
                            .equals(newItem.getId());
                }

                @Override
                public boolean areContentsTheSame(
                        @NonNull MergePdfItem oldItem,
                        @NonNull MergePdfItem newItem
                ) {
                    return oldItem.equals(newItem);
                }
            };


    public MergePdfAdapter(Listener listener) {

        super(DIFF_CALLBACK);

        this.listener = listener;
    }


    @NonNull
    @Override
    public PdfViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType
    ) {

        ItemMergePdfBinding binding =
                ItemMergePdfBinding.inflate(
                        LayoutInflater.from(parent.getContext()),
                        parent,
                        false
                );

        return new PdfViewHolder(binding);
    }


    @Override
    public void onBindViewHolder(
            @NonNull PdfViewHolder holder,
            int position
    ) {

        MergePdfItem item = getItem(position);

        holder.binding.tvOrderBadge.setText(
                String.valueOf(position + 1)
        );

        holder.binding.tvFileName.setText(
                item.getName()
        );

        holder.binding.tvFileSize.setText(
                item.getFormattedSize()
        );

        bindThumbnail(holder, item);

        holder.itemView.setOnClickListener(v -> {
            int adapterPosition = holder.getBindingAdapterPosition();
            if (adapterPosition == RecyclerView.NO_POSITION) {
                return;
            }
            MergePdfItem clickedItem = getItem(adapterPosition);
            if (listener != null) {
                listener.onItemClicked(clickedItem);
            }
        });


        holder.binding.ivDelete.setOnClickListener(v -> {

            int adapterPosition =
                    holder.getBindingAdapterPosition();

            if (adapterPosition ==
                    RecyclerView.NO_POSITION) {
                return;
            }

            MergePdfItem deleteItem =
                    getItem(adapterPosition);

            if (listener != null) {

                listener.onItemDeleted(
                        deleteItem
                );
            }
        });


        holder.binding.ivDragHandle.setOnTouchListener(
                (v, event) -> {

                    if (event.getAction() ==
                            MotionEvent.ACTION_DOWN) {

                        if (listener != null) {

                            listener.onDragHandleTouched(
                                    holder
                            );
                        }
                    }

                    return true;
                }
        );
    }


    /**
     * Called by ItemTouchHelper when
     * an item is moved.
     *
     * This just forwards to the listener, which calls
     * MergePdfViewModel.swapPDFS() -> pdfs.setValue(updated). Because
     * setValue() dispatches to observers synchronously when called on the
     * main thread, MergePdfInputFragment's observer re-invokes
     * adapter.submitList(files) within this same call stack — so the
     * adapter still gets its "immediate" update per the ItemTouchHelper
     * contract, without this method also submitting locally first (which
     * would diff the same swap twice for no benefit).
     */
    public void onItemMove(
            int fromPosition,
            int toPosition
    ) {

        if (listener != null) {

            listener.onItemMoved(
                    fromPosition,
                    toPosition
            );
        }
    }


    @Override
    public void onViewRecycled(@NonNull PdfViewHolder holder) {
        super.onViewRecycled(holder);
        cancelPendingThumbnail(holder);
        holder.boundKey = null;
        setFallbackIcon(holder);
    }

    private void bindThumbnail(@NonNull PdfViewHolder holder, @NonNull MergePdfItem item) {
        cancelPendingThumbnail(holder);

        Uri uri = item.getUri();
        if (uri == null) {
            holder.boundKey = null;
            setFallbackIcon(holder);
            return;
        }

        String cacheKey = "merge_input|" + uri.toString() + "|" + item.getSize();
        holder.boundKey = cacheKey;

        Bitmap cached = HistoryThumbnailCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            setThumbnailBitmap(holder, cached);
            return;
        }

        setFallbackIcon(holder);

        final Context appContext = holder.itemView.getContext().getApplicationContext();
        holder.pendingThumbnailTask = AppExecutors.diskIo().submit(() -> {
            if (!cacheKey.equals(holder.boundKey)) {
                return;
            }
            Bitmap rendered = renderFirstPageThumbnail(appContext, uri);
            if (rendered == null) {
                return;
            }
            HistoryThumbnailCache.put(cacheKey, rendered);
            MAIN_HANDLER.post(() -> {
                if (cacheKey.equals(holder.boundKey)) {
                    setThumbnailBitmap(holder, rendered);
                }
            });
        });
    }

    private void cancelPendingThumbnail(@NonNull PdfViewHolder holder) {
        if (holder.pendingThumbnailTask != null) {
            holder.pendingThumbnailTask.cancel(false);
            holder.pendingThumbnailTask = null;
        }
    }

    private void setThumbnailBitmap(@NonNull PdfViewHolder holder, @NonNull Bitmap bitmap) {
        ImageView iv = holder.binding.ivPdfThumbnail;
        iv.setPadding(0, 0, 0, 0);
        iv.setImageTintList(null);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(bitmap);
    }

    private void setFallbackIcon(@NonNull PdfViewHolder holder) {
        ImageView iv = holder.binding.ivPdfThumbnail;
        int padPx = Math.round(7f * iv.getResources().getDisplayMetrics().density);
        iv.setPadding(padPx, padPx, padPx, padPx);
        iv.setImageTintList(null);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageResource(R.drawable.ic_pdf_file_badge);
    }

    private static Bitmap renderFirstPageThumbnail(Context context, Uri uri) {
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) {
                return null;
            }
            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                if (renderer.getPageCount() <= 0) {
                    return null;
                }
                try (PdfRenderer.Page page = renderer.openPage(0)) {
                    int pageWidth = Math.max(1, page.getWidth());
                    int pageHeight = Math.max(1, page.getHeight());
                    float scale = Math.min(
                            (float) THUMBNAIL_MAX_PX / pageWidth,
                            (float) THUMBNAIL_MAX_PX / pageHeight
                    );
                    int targetWidth = Math.max(1, Math.round(pageWidth * scale));
                    int targetHeight = Math.max(1, Math.round(pageHeight * scale));
                    Bitmap bitmap = Bitmap.createBitmap(
                            targetWidth,
                            targetHeight,
                            Bitmap.Config.ARGB_8888
                    );
                    Canvas canvas = new Canvas(bitmap);
                    canvas.drawColor(Color.WHITE);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return bitmap;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    static public class PdfViewHolder
            extends RecyclerView.ViewHolder {

        final ItemMergePdfBinding binding;
        volatile String boundKey;
        Future<?> pendingThumbnailTask;

        PdfViewHolder(
                ItemMergePdfBinding binding
        ) {

            super(binding.getRoot());

            this.binding = binding;
        }
    }
}