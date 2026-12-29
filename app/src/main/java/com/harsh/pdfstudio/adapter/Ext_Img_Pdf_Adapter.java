package com.harsh.pdfstudio.adapter;

import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.ImageItem;
import com.harsh.pdfstudio.ui.ImageViewActivity;
import com.harsh.pdfstudio.utils.Byte_MB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Ext_Img_Pdf_Adapter extends RecyclerView.Adapter<Ext_Img_Pdf_Adapter.VH> {

    ArrayList<ImageItem> list;
    private final Set<Uri> selectedUris = new HashSet<>();

    private imageRemoved listener;
    private OnSelectionChangedListener selectionListener;

    public Ext_Img_Pdf_Adapter(ArrayList<ImageItem> list) {
        this.list = list;
    }

    public void setOnRemoveImgClick(imageRemoved listener) {
        this.listener = listener;
    }

    public void setOnSelectionChangedListener(OnSelectionChangedListener selectionListener) {
        this.selectionListener = selectionListener;
    }

    public void selectAll() {
        selectedUris.clear();
        for (ImageItem item : list) {
            if (item != null && item.getUri() != null) {
                selectedUris.add(item.getUri());
            }
        }
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    public void clearSelection() {
        if (!selectedUris.isEmpty()) {
            selectedUris.clear();
            notifyDataSetChanged();
            notifySelectionChanged();
        }
    }

    public int getSelectedCount() {
        return selectedUris.size();
    }

    public List<ImageItem> getSelectedItems() {
        List<ImageItem> selected = new ArrayList<>();
        for (ImageItem item : list) {
            if (item != null && item.getUri() != null && selectedUris.contains(item.getUri())) {
                selected.add(item);
            }
        }
        return selected;
    }

    private void notifySelectionChanged() {
        if (selectionListener != null) {
            selectionListener.onSelectionChanged(selectedUris.size(), list.size());
        }
    }

    private boolean toggleSelection(int pos, Uri uri) {
        if (uri == null) return false;
        if (selectedUris.contains(uri)) {
            selectedUris.remove(uri);
        } else {
            selectedUris.add(uri);
        }
        notifyItemChanged(pos);
        notifySelectionChanged();
        return true;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.img_prev_item_ext_pdf, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        ImageItem item = list.get(position);
        Glide.with(holder.image.getContext()).load(item.getUri()).thumbnail(0.2f).into(holder.image);
        holder.imgFormat.setText(item.getFormat().toUpperCase());
        holder.imgSize.setText(Byte_MB.convertByte(item.getSize()));

        boolean isSelected = item.getUri() != null && selectedUris.contains(item.getUri());
        holder.selectionOverlay.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        holder.selectionCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        if (holder.card != null) {
            int strokeColor = ContextCompat.getColor(
                    holder.card.getContext(),
                    isSelected ? R.color.blue_color : R.color.media_tool_border
            );
            float density = holder.card.getResources().getDisplayMetrics().density;
            holder.card.setStrokeColor(strokeColor);
            holder.card.setStrokeWidth(Math.round((isSelected ? 2f : 1f) * density));
        }

        holder.image.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= list.size()) return;
            Uri uri = list.get(pos).getUri();
            if (!selectedUris.isEmpty()) {
                toggleSelection(pos, uri);
                return;
            }
            Intent intent = new Intent(v.getContext(), ImageViewActivity.class);
            intent.putExtra("image_uri", uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            v.getContext().startActivity(intent);
        });

        holder.image.setOnLongClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= list.size()) return false;
            return toggleSelection(pos, list.get(pos).getUri());
        });

        holder.remove.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= list.size()) return;

            ImageItem removed = list.get(pos);
            Long fileSize = removed.getSize();
            if (removed.getUri() != null) {
                selectedUris.remove(removed.getUri());
            }
            list.remove(pos);
            notifyItemRemoved(pos);
            notifyItemRangeChanged(pos, list.size() - pos);
            notifySelectionChanged();

            if (listener != null) {
                listener.onImageRemove(fileSize);
            }
        });
    }

    @Override
    public int getItemCount() {
        return list.size();
    }

    class VH extends RecyclerView.ViewHolder {
        MaterialCardView card;
        ImageView image;
        View remove;
        TextView imgSize;
        TextView imgFormat;
        View selectionOverlay;
        ImageView selectionCheck;

        VH(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_image_item_1);
            image = itemView.findViewById(R.id.image_preview_1);
            remove = itemView.findViewById(R.id.removeBtn_1);
            imgSize = itemView.findViewById(R.id.image_size_1);
            imgFormat = itemView.findViewById(R.id.image_format_1);
            selectionOverlay = itemView.findViewById(R.id.selectionOverlay_1);
            selectionCheck = itemView.findViewById(R.id.ivSelectionCheck_1);
        }
    }

    public interface imageRemoved {
        void onImageRemove(long size);
    }

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount, int totalCount);
    }
}
