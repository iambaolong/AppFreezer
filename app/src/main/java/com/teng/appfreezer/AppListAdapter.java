package com.teng.appfreezer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.List;

/** 应用列表适配器（Material 3 卡片列表）。 */
public class AppListAdapter extends RecyclerView.Adapter<AppListAdapter.Holder> {

    public interface Listener {
        void onToggle(AppEntry entry);

        void onDetails(AppEntry entry);
    }

    private final List<AppEntry> data;
    private final Listener listener;

    public AppListAdapter(List<AppEntry> data, Listener listener) {
        this.data = data;
        this.listener = listener;
    }

    /** 用 DiffUtil 更新列表，让冻结后置顶等位置变化带移动动画。 */
    public void submit(List<AppEntry> newItems) {
        final List<AppEntry> oldItems = new java.util.ArrayList<>(data.size());
        for (AppEntry entry : data) {
            oldItems.add(entry.copy());
        }
        final List<AppEntry> nextItems = new java.util.ArrayList<>(newItems);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldItems.size();
            }

            @Override
            public int getNewListSize() {
                return nextItems.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPos, int newPos) {
                return oldItems.get(oldPos).pkg.equals(nextItems.get(newPos).pkg);
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                AppEntry a = oldItems.get(oldPos);
                AppEntry b = nextItems.get(newPos);
                return a.frozen == b.frozen
                        && a.pending == b.pending
                        && a.label.equals(b.label);
            }
        });
        data.clear();
        data.addAll(nextItems);
        diff.dispatchUpdatesTo(this);
    }

    public static class Holder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final RoundedIconView icon;
        final TextView name;
        final TextView pkg;
        final ProgressBar pending;
        final MaterialSwitch toggle;

        Holder(View itemView) {
            super(itemView);
            card = (MaterialCardView) itemView;
            icon = itemView.findViewById(R.id.icon);
            name = itemView.findViewById(R.id.name);
            pkg = itemView.findViewById(R.id.pkg);
            pending = itemView.findViewById(R.id.pending);
            toggle = itemView.findViewById(R.id.toggle);
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_app, parent, false);
        final Holder holder = new Holder(view);
        holder.card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int position = holder.getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION && position < data.size()) {
                    listener.onToggle(data.get(position));
                }
            }
        });
        holder.card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                int position = holder.getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION && position < data.size()) {
                    listener.onDetails(data.get(position));
                }
                return true;
            }
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        AppEntry entry = data.get(position);
        Context context = holder.itemView.getContext();

        holder.icon.setImageDrawable(entry.icon);
        holder.icon.setDimmed(entry.frozen);
        holder.name.setText(entry.label);
        holder.name.setTextColor(context.getColor(
                entry.frozen ? R.color.md_text_frozen : R.color.md_on_surface));
        holder.pkg.setText(entry.system ? entry.pkg + " · 系统应用" : entry.pkg);
        holder.toggle.setChecked(entry.frozen);
        holder.pending.setVisibility(entry.pending ? View.VISIBLE : View.GONE);
        holder.toggle.setVisibility(entry.pending ? View.INVISIBLE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return data.size();
    }
}
