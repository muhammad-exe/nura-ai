package com.bemyeyes.app.activities;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.HistoryItem;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView adapter for saved Smart Reader documents and Object Detection scene scans.
 */
public class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.ViewHolder> {

    public interface HistoryItemListener {
        void onReadItem(@NonNull HistoryItem item);
        void onOpenItem(@NonNull HistoryItem item);
        void onDeleteItem(@NonNull HistoryItem item);
    }

    private final List<HistoryItem> items = new ArrayList<>();
    private final AccessibleButtonHandler buttonHandler;
    private final HistoryItemListener listener;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault());

    public HistoryAdapter(@NonNull AccessibleButtonHandler buttonHandler,
                          @NonNull HistoryItemListener listener) {
        this.buttonHandler = buttonHandler;
        this.listener = listener;
    }

    public void submitList(@NonNull List<HistoryItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_history, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        HistoryItem item = items.get(position);
        boolean isScene = HistoryItem.TYPE_SCENE.equals(item.type);

        holder.tvTypeBadge.setText(isScene ? "OBJECT SCAN" : "SMART READER");
        holder.tvTypeBadge.setTextColor(Color.parseColor(isScene ? "#1B7A43" : "#0B3D2E"));
        holder.tvTypeBadge.setBackgroundColor(Color.parseColor(isScene ? "#E8F5E9" : "#DCEDC8"));

        holder.tvTime.setText(dateFormat.format(new Date(item.timestampMs)));
        holder.tvMeta.setText(item.wordCount + (item.wordCount == 1 ? " word" : " words"));
        holder.tvTitle.setText(item.title);
        holder.tvPreview.setText(item.preview);

        String cardDesc = (isScene ? "Scene scan: " : "Document: ") + item.title
                + ". Dobara tap karein poora matan dekhne aur sunne ke liye.";
        buttonHandler.attachButton(holder.cardRoot, item.title, cardDesc, () -> listener.onOpenItem(item));

        buttonHandler.attachButton(
                holder.btnRead,
                "Read Aloud",
                item.title + " buland awaaz mein sunein",
                () -> listener.onReadItem(item)
        );

        buttonHandler.attachButton(
                holder.btnDelete,
                "Delete",
                item.title + " ko history se delete karein",
                () -> listener.onDeleteItem(item)
        );
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView cardRoot;
        final TextView tvTypeBadge;
        final TextView tvTime;
        final TextView tvMeta;
        final TextView tvTitle;
        final TextView tvPreview;
        final MaterialButton btnRead;
        final MaterialButton btnDelete;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            cardRoot = itemView.findViewById(R.id.cardHistoryItem);
            tvTypeBadge = itemView.findViewById(R.id.tvHistoryTypeBadge);
            tvTime = itemView.findViewById(R.id.tvHistoryTime);
            tvMeta = itemView.findViewById(R.id.tvHistoryMeta);
            tvTitle = itemView.findViewById(R.id.tvHistoryTitle);
            tvPreview = itemView.findViewById(R.id.tvHistoryPreview);
            btnRead = itemView.findViewById(R.id.btnHistoryRead);
            btnDelete = itemView.findViewById(R.id.btnHistoryDelete);
        }
    }
}
