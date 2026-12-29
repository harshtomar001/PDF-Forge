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
import com.harsh.pdfstudio.ui.ImageViewActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Inp_ImageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_IMAGE = 0;
    private static final int VIEW_TYPE_ADD_MORE = 1;

    private final ArrayList<Uri> list;
    private final boolean showAddMore;
    private final boolean showRemoveButton;
    private final Set<Uri> selectedUris = new HashSet<>();

    private onImageRemove listener;
    private Runnable onAddMoreClick;
    private OnSelectionChangedListener selectionListener;

    public Inp_ImageAdapter(ArrayList<Uri> list) {
        this(list, true, true);
    }

    public Inp_ImageAdapter(ArrayList<Uri> list, boolean showAddMore, boolean showRemoveButton) {
        this.list = list;
        this.showAddMore = showAddMore;
        this.showRemoveButton = showRemoveButton;
    }

    public void setOnRemove(onImageRemove listener) {
        this.listener = listener;
    }

    public void setOnAddMoreClick(Runnable onAddMoreClick) {
        this.onAddMoreClick = onAddMoreClick;
    }

    public void setOnSelectionChangedListener(OnSelectionChangedListener selectionListener) {
        this.selectionListener = selectionListener;
    }

    public void selectAll() {
        selectedUris.clear();
        for (Uri uri : list) {
            if (uri != null) {
                selectedUris.add(uri);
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

    public List<Uri> getSelectedUris() {
        List<Uri> selected = new ArrayList<>();
        for (Uri uri : list) {
            if (uri != null && selectedUris.contains(uri)) {
                selected.add(uri);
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

    @Override
    public int getItemViewType(int position) {
        if (showAddMore && position == list.size()) {
            return VIEW_TYPE_ADD_MORE;
        }
        return VIEW_TYPE_IMAGE;
    }

    @Override
    public int getItemCount() {
        if (list.isEmpty()) {
            return 0;
        }
        return showAddMore ? list.size() + 1 : list.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_ADD_MORE) {
            View v = inflater.inflate(R.layout.image_add_more_item, parent, false);
            return new AddMoreViewHolder(v);
        }
        View v = inflater.inflate(R.layout.image_preview_item, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof AddMoreViewHolder) {
            holder.itemView.setOnClickListener(v -> {
                if (onAddMoreClick != null) {
                    onAddMoreClick.run();
                }
            });
            return;
        }

        ViewHolder vh = (ViewHolder) holder;
        Uri uri = list.get(position);
        long bytes = File_Size.getFileSize(vh.size.getContext(), uri);
        vh.size.setText(Byte_MB.convertByte(bytes));

        Glide.with(vh.imageView.getContext())
                .load(uri)
                .thumbnail(0.25f)
                .into(vh.imageView);

        boolean isSelected = uri != null && selectedUris.contains(uri);
        if (vh.selectionOverlay != null) {
            vh.selectionOverlay.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        }
        if (vh.selectionCheck != null) {
            vh.selectionCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        }
        if (vh.card != null) {
            int strokeColor = ContextCompat.getColor(
                    vh.card.getContext(),
                    isSelected ? R.color.blue_color : R.color.media_tool_border
            );
            float density = vh.card.getResources().getDisplayMetrics().density;
            vh.card.setStrokeColor(strokeColor);
            vh.card.setStrokeWidth(Math.round((isSelected ? 2f : 1f) * density));
        }

        vh.itemView.setOnClickListener(v -> {
            int pos = vh.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= list.size()) return;
            Uri itemUri = list.get(pos);
            if (!selectedUris.isEmpty()) {
                toggleSelection(pos, itemUri);
                return;
            }
            Intent intent = new Intent(v.getContext(), ImageViewActivity.class);
            intent.putExtra("image_uri", itemUri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            v.getContext().startActivity(intent);
        });

        vh.itemView.setOnLongClickListener(v -> {
            int pos = vh.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= list.size()) return false;
            return toggleSelection(pos, list.get(pos));
        });

        vh.remove.setVisibility(showRemoveButton ? View.VISIBLE : View.GONE);
        vh.remove.setOnClickListener(v -> {
            int index = vh.getBindingAdapterPosition();
            if (index == RecyclerView.NO_POSITION || index >= list.size()) {
                return;
            }
            Uri removed = list.get(index);
            long removedBytes = File_Size.getFileSize(v.getContext(), removed);
            if (removed != null) {
                selectedUris.remove(removed);
            }
            list.remove(index);
            notifyItemRemoved(index);
            notifyItemRangeChanged(index, getItemCount() - index);
            notifySelectionChanged();
            if (listener != null) {
                listener.imageRemove(removedBytes);
            }
        });
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final ImageView imageView;
        final View remove;
        final TextView size;
        final View selectionOverlay;
        final ImageView selectionCheck;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_image_item);
            imageView = itemView.findViewById(R.id.image_preview);
            remove = itemView.findViewById(R.id.removeBtn);
            size = itemView.findViewById(R.id.image_size);
            selectionOverlay = itemView.findViewById(R.id.selectionOverlay);
            selectionCheck = itemView.findViewById(R.id.ivSelectionCheck);
        }
    }

    static class AddMoreViewHolder extends RecyclerView.ViewHolder {
        AddMoreViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public interface onImageRemove {
        void imageRemove(long removedBytes);
    }

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount, int totalCount);
    }
}
