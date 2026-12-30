package com.harsh.pdfstudio.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.DevicePdfItem;
import com.harsh.pdfstudio.utils.Byte_MB;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class HomePdfLibraryAdapter extends RecyclerView.Adapter<HomePdfLibraryAdapter.ViewHolder> {

    public interface ItemActionListener {
        void onOpen(@NonNull DevicePdfItem item);
        void onShare(@NonNull DevicePdfItem item);
        void onRename(@NonNull DevicePdfItem item);
        void onDelete(@NonNull DevicePdfItem item);
        default void onRemoveFromLibrary(@NonNull DevicePdfItem item) {}
        default void onSelectionChanged(int selectedCount, boolean selectionMode) {}
    }

    private static final String PAYLOAD_SELECTION = "payload_selection";

    private final List<DevicePdfItem> items = new ArrayList<>();
    private final Set<String> selectedUris = new LinkedHashSet<>();
    private boolean selectionMode = false;
    private final ItemActionListener listener;
    private final DateFormat dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault());

    public HomePdfLibraryAdapter(@NonNull ItemActionListener listener) {
        this.listener = listener;
    }

    public void submitList(@NonNull List<DevicePdfItem> newItems) {
        List<DevicePdfItem> oldItems = new ArrayList<>(this.items);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldItems.size();
            }

            @Override
            public int getNewListSize() {
                return newItems.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return oldItems.get(oldItemPosition).getUri()
                        .equals(newItems.get(newItemPosition).getUri());
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                DevicePdfItem a = oldItems.get(oldItemPosition);
                DevicePdfItem b = newItems.get(newItemPosition);
                return a.getName().equals(b.getName())
                        && a.getSizeBytes() == b.getSizeBytes()
                        && a.getLastModifiedMs() == b.getLastModifiedMs()
                        && a.getSourceLabel().equals(b.getSourceLabel())
                        && a.getAllSources().equals(b.getAllSources());
            }
        });
        items.clear();
        items.addAll(newItems);
        retainValidSelections(newItems);
        diff.dispatchUpdatesTo(this);
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public int getSelectedCount() {
        return selectedUris.size();
    }

    public boolean areAllSelected() {
        return !items.isEmpty() && selectedUris.size() == items.size();
    }

    public void selectAll() {
        if (items.isEmpty()) {
            return;
        }
        selectedUris.clear();
        for (DevicePdfItem item : items) {
            selectedUris.add(item.getUri().toString());
        }
        selectionMode = !selectedUris.isEmpty();
        notifyItemRangeChanged(0, items.size(), PAYLOAD_SELECTION);
        listener.onSelectionChanged(selectedUris.size(), selectionMode);
    }

    @NonNull
    public List<DevicePdfItem> getSelectedItems() {
        List<DevicePdfItem> selected = new ArrayList<>();
        for (DevicePdfItem item : items) {
            if (selectedUris.contains(item.getUri().toString())) {
                selected.add(item);
            }
        }
        return selected;
    }

    public void clearSelection() {
        if (!selectionMode && selectedUris.isEmpty()) {
            return;
        }
        selectedUris.clear();
        selectionMode = false;
        if (!items.isEmpty()) {
            notifyItemRangeChanged(0, items.size(), PAYLOAD_SELECTION);
        }
        listener.onSelectionChanged(0, false);
    }

    private void retainValidSelections(@NonNull List<DevicePdfItem> currentItems) {
        if (selectedUris.isEmpty()) {
            selectionMode = false;
            return;
        }
        Set<String> validKeys = new LinkedHashSet<>();
        for (DevicePdfItem item : currentItems) {
            validKeys.add(item.getUri().toString());
        }
        boolean changed = selectedUris.retainAll(validKeys);
        if (selectedUris.isEmpty()) {
            selectionMode = false;
            changed = true;
        }
        if (changed) {
            listener.onSelectionChanged(selectedUris.size(), selectionMode);
        }
    }

    private void toggleSelection(@NonNull DevicePdfItem item, int position) {
        String key = item.getUri().toString();
        boolean wasSelectionMode = selectionMode;
        if (selectedUris.contains(key)) {
            selectedUris.remove(key);
        } else {
            selectedUris.add(key);
        }
        selectionMode = !selectedUris.isEmpty();
        if (wasSelectionMode != selectionMode) {
            if (!items.isEmpty()) {
                notifyItemRangeChanged(0, items.size(), PAYLOAD_SELECTION);
            }
        } else if (position >= 0 && position < items.size()) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
        listener.onSelectionChanged(selectedUris.size(), selectionMode);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_home_pdf_library, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull ViewHolder holder,
            int position,
            @NonNull List<Object> payloads
    ) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_SELECTION)) {
            DevicePdfItem item = items.get(position);
            bindSelectionState(holder, item);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DevicePdfItem item = items.get(position);
        holder.title.setText(item.getName());
        if (holder.sourceTag != null) {
            holder.sourceTag.setText(item.getConciseSourceTag());
        }

        String sizeStr = Byte_MB.convertByte(item.getSizeBytes());
        String dateStr = item.getLastModifiedMs() > 0
                ? dateFormat.format(new Date(item.getLastModifiedMs()))
                : "";
        StringBuilder meta = new StringBuilder(sizeStr);
        if (!dateStr.isEmpty()) {
            meta.append(" • ").append(dateStr);
        }
        String location = item.getRelativePath();
        if (location != null && !location.isEmpty()) {
            meta.append(" • ").append(location);
        } else if (!item.getSourceLabel().isEmpty()) {
            meta.append(" • ").append(item.getSourceLabel());
        }
        holder.meta.setText(meta.toString());

        bindSelectionState(holder, item);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            DevicePdfItem clicked = items.get(pos);
            if (selectionMode) {
                toggleSelection(clicked, pos);
            } else {
                listener.onOpen(clicked);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return false;
            DevicePdfItem clicked = items.get(pos);
            if (!selectionMode) {
                selectionMode = true;
                selectedUris.add(clicked.getUri().toString());
                notifyItemRangeChanged(0, items.size(), PAYLOAD_SELECTION);
                listener.onSelectionChanged(selectedUris.size(), true);
            } else {
                toggleSelection(clicked, pos);
            }
            return true;
        });
        holder.moreBtn.setOnClickListener(v -> showItemMenu(v, item));
    }

    private void bindSelectionState(@NonNull ViewHolder holder, @NonNull DevicePdfItem item) {
        boolean isSelected = selectedUris.contains(item.getUri().toString());
        if (holder.selectionCheck != null) {
            holder.selectionCheck.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
            holder.selectionCheck.setChecked(isSelected);
        }
        holder.moreBtn.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        if (holder.card != null) {
            float density = holder.itemView.getResources().getDisplayMetrics().density;
            holder.card.setStrokeWidth(Math.round((isSelected ? 1.8f : 1.0f) * density));
            holder.card.setStrokeColor(ContextCompat.getColor(
                    holder.itemView.getContext(),
                    isSelected ? R.color.blue_color : R.color.color_border
            ));
            holder.card.setCardBackgroundColor(ContextCompat.getColor(
                    holder.itemView.getContext(),
                    isSelected ? R.color.color_surface_variant : R.color.color_surface
            ));
        }
    }

    private void showItemMenu(@NonNull View anchor, @NonNull DevicePdfItem item) {
        PopupMenu menu = new PopupMenu(
                anchor.getContext(),
                anchor,
                android.view.Gravity.END,
                0,
                R.style.PopupMenuStyle
        );
        menu.getMenu().add(0, 1, 0, "Open");
        menu.getMenu().add(0, 2, 1, "Share");
        if (item.isCanRename()) {
            menu.getMenu().add(0, 3, 2, "Rename");
        }
        if (item.getAllSources().contains(DevicePdfItem.SourceType.PICKED_PDF)) {
            menu.getMenu().add(0, 5, 3, "Remove from library");
        }
        if (item.isCanDelete() || com.harsh.pdfstudio.data.repository.DevicePdfLibraryRepository.isMediaStoreDeleteConsentRequired(item)) {
            menu.getMenu().add(0, 4, 4, "Delete from device");
        }
        menu.setOnMenuItemClickListener(menuItem -> {
            int id = menuItem.getItemId();
            if (id == 1) {
                listener.onOpen(item);
                return true;
            } else if (id == 2) {
                listener.onShare(item);
                return true;
            } else if (id == 3) {
                listener.onRename(item);
                return true;
            } else if (id == 4) {
                listener.onDelete(item);
                return true;
            } else if (id == 5) {
                listener.onRemoveFromLibrary(item);
                return true;
            }
            return false;
        });
        menu.show();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView title;
        final TextView sourceTag;
        final TextView meta;
        final CheckBox selectionCheck;
        final ImageButton moreBtn;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView instanceof MaterialCardView ? (MaterialCardView) itemView : null;
            title = itemView.findViewById(R.id.tvPdfTitle);
            sourceTag = itemView.findViewById(R.id.tvPdfSourceTag);
            meta = itemView.findViewById(R.id.tvPdfMeta);
            selectionCheck = itemView.findViewById(R.id.cbLibrarySelect);
            moreBtn = itemView.findViewById(R.id.btnPdfMore);
        }
    }
}
