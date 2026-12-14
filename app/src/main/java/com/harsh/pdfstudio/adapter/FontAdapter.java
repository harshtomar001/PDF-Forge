package com.harsh.pdfstudio.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.FontItem;
import java.util.List;

public class FontAdapter extends RecyclerView.Adapter<FontAdapter.FontViewHolder> {

    private OnFontClickListener listener;
    public interface OnFontClickListener {
        void onFontSelected(FontItem item);
    }

    public void setOnFontClickListener(OnFontClickListener listener) {
        this.listener = listener;
    }

    private final List<FontItem> fontList;
    private int selectedPosition = 0;

    public FontAdapter(List<FontItem> fontList,
                       OnFontClickListener listener) {
        this.fontList = fontList;
        this.listener = listener;
    }

    @NonNull
    @Override
    public FontViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_font, parent, false);
        return new FontViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull FontViewHolder holder,
            int position) {
        FontItem item = fontList.get(position);

        holder.tvFontName.setText(item.getFontName());
        holder.tvFontName.setTypeface(item.getTypeface());

        if (item.isDownloading()) {
            holder.progressFontDownload.setVisibility(View.VISIBLE);
            holder.tvFontStatus.setVisibility(View.GONE);
            holder.imgSelected.setVisibility(View.GONE);
        } else {
            holder.progressFontDownload.setVisibility(View.GONE);
            holder.tvFontStatus.setVisibility(item.isDownloaded() ? View.GONE : View.VISIBLE);
            holder.imgSelected.setVisibility(
                    position == selectedPosition ? View.VISIBLE : View.GONE
            );
        }

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || pos >= fontList.size()) return;

            int old = selectedPosition;
            selectedPosition = pos;

            if (old >= 0 && old < fontList.size()) {
                notifyItemChanged(old);
            }
            notifyItemChanged(selectedPosition);

            if (listener != null) {
                listener.onFontSelected(fontList.get(pos));
            }
        });
    }

    @Override
    public int getItemCount() {
        return fontList.size();
    }

    public void setFontItem(String fontName) {
        if (fontName == null) return;
        for (int i = 0; i < fontList.size(); i++) {
            if (fontName.equals(fontList.get(i).getFontName())) {
                int old = selectedPosition;
                selectedPosition = i;
                if (old >= 0 && old < fontList.size()) {
                    notifyItemChanged(old);
                }
                notifyItemChanged(selectedPosition);
                break;
            }
        }
    }

    public void notifyFontUpdated(String fontName) {
        if (fontName == null) return;
        for (int i = 0; i < fontList.size(); i++) {
            if (fontName.equals(fontList.get(i).getFontName())) {
                notifyItemChanged(i);
                break;
            }
        }
    }

    static class FontViewHolder extends RecyclerView.ViewHolder {
        TextView tvFontName;
        TextView tvFontStatus;
        ProgressBar progressFontDownload;
        ImageView imgSelected;

        FontViewHolder(View itemView) {
            super(itemView);
            tvFontName = itemView.findViewById(R.id.tvFontName);
            tvFontStatus = itemView.findViewById(R.id.tvFontStatus);
            progressFontDownload = itemView.findViewById(R.id.progressFontDownload);
            imgSelected = itemView.findViewById(R.id.imgSelected);
        }
    }
}
