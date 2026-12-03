package com.harsh.pdfstudio.adapter;

import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ui.ImageViewActivity;
import com.harsh.pdfstudio.utils.Byte_MB;
import com.harsh.pdfstudio.utils.File_Size;

import java.util.ArrayList;

public class Inp_ImageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_IMAGE = 0;
    private static final int VIEW_TYPE_ADD_MORE = 1;

    private final ArrayList<Uri> list;
    private final boolean showAddMore;
    private final boolean showRemoveButton;

    private onImageRemove listener;
    private Runnable onAddMoreClick;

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

        vh.itemView.setOnClickListener(v -> {
            int pos = vh.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= list.size()) return;
            Intent intent = new Intent(v.getContext(), ImageViewActivity.class);
            intent.putExtra("image_uri", list.get(pos));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            v.getContext().startActivity(intent);
        });

        vh.remove.setVisibility(showRemoveButton ? View.VISIBLE : View.GONE);
        vh.remove.setOnClickListener(v -> {
            int index = vh.getBindingAdapterPosition();
            if (index == RecyclerView.NO_POSITION || index >= list.size()) {
                return;
            }
            long removedBytes = File_Size.getFileSize(v.getContext(), list.get(index));
            list.remove(index);
            notifyItemRemoved(index);
            notifyItemRangeChanged(index, getItemCount() - index);
            if (listener != null) {
                listener.imageRemove(removedBytes);
            }
        });
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView imageView;
        final View remove;
        final TextView size;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            imageView = itemView.findViewById(R.id.image_preview);
            remove = itemView.findViewById(R.id.removeBtn);
            size = itemView.findViewById(R.id.image_size);
        }
    }

    static class AddMoreViewHolder extends RecyclerView.ViewHolder {
        AddMoreViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public interface onImageRemove {
        void imageRemove(Long size);
    }
}
