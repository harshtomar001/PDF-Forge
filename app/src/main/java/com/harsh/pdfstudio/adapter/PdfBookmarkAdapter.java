package com.harsh.pdfstudio.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.utils.PdfBookmarkStore;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

public class PdfBookmarkAdapter extends RecyclerView.Adapter<PdfBookmarkAdapter.BookmarkViewHolder> {

    public interface BookmarkActionListener {
        void onBookmarkClicked(int pageIndex);
        void onBookmarkDeleted(int pageIndex);
    }

    private final List<PdfBookmarkStore.BookmarkItem> items;
    private final BookmarkActionListener listener;
    private final DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);

    public PdfBookmarkAdapter(List<PdfBookmarkStore.BookmarkItem> items, BookmarkActionListener listener) {
        this.items = items;
        this.listener = listener;
    }

    public void updateItems(List<PdfBookmarkStore.BookmarkItem> updated) {
        items.clear();
        items.addAll(updated);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public BookmarkViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_pdf_bookmark, parent, false);
        return new BookmarkViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BookmarkViewHolder holder, int position) {
        PdfBookmarkStore.BookmarkItem item = items.get(position);
        Context ctx = holder.itemView.getContext();
        holder.tvTitle.setText(ctx.getString(R.string.pdf_bookmark_page_label, item.pageIndex + 1));
        holder.tvSubtitle.setText(dateFormat.format(new Date(item.savedAtMillis)));

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onBookmarkClicked(item.pageIndex);
            }
        });

        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) {
                listener.onBookmarkDeleted(item.pageIndex);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class BookmarkViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle;
        final TextView tvSubtitle;
        final ImageButton btnDelete;

        BookmarkViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvBookmarkTitle);
            tvSubtitle = itemView.findViewById(R.id.tvBookmarkSubtitle);
            btnDelete = itemView.findViewById(R.id.btnDeleteBookmark);
        }
    }
}
