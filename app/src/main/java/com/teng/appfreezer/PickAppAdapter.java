package com.teng.appfreezer;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.checkbox.MaterialCheckBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 新建/编辑配方时选择应用用的列表适配器，已勾选的置顶。 */
public class PickAppAdapter extends RecyclerView.Adapter<PickAppAdapter.Holder> {

    public interface Listener {
        void onSelectionChanged(int count);
    }

    private final List<AppEntry> data = new ArrayList<>();
    private final Set<String> selected;
    private final Listener listener;

    public PickAppAdapter(Set<String> selected, Listener listener) {
        this.selected = selected;
        this.listener = listener;
    }

    public void submit(List<AppEntry> items) {
        List<Snap> old = snapshot();
        dispatch(selectedFirst(items), old);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final RoundedIconView icon;
        final TextView name;
        final TextView pkg;
        final MaterialCheckBox check;

        Holder(View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.icon);
            name = itemView.findViewById(R.id.name);
            pkg = itemView.findViewById(R.id.pkg);
            check = itemView.findViewById(R.id.check);
        }
    }

    private static class Snap {
        final String pkg;
        final boolean selected;

        Snap(String pkg, boolean selected) {
            this.pkg = pkg;
            this.selected = selected;
        }
    }

    private List<Snap> snapshot() {
        List<Snap> snaps = new ArrayList<>(data.size());
        for (AppEntry entry : data) {
            snaps.add(new Snap(entry.pkg, selected.contains(entry.pkg)));
        }
        return snaps;
    }

    private List<AppEntry> selectedFirst(List<AppEntry> items) {
        List<AppEntry> next = new ArrayList<>(items.size());
        for (AppEntry entry : items) {
            if (selected.contains(entry.pkg)) {
                next.add(entry);
            }
        }
        for (AppEntry entry : items) {
            if (!selected.contains(entry.pkg)) {
                next.add(entry);
            }
        }
        return next;
    }

    private void dispatch(List<AppEntry> next, final List<Snap> old) {
        final List<AppEntry> nextItems = new ArrayList<>(next);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return old.size();
            }

            @Override
            public int getNewListSize() {
                return nextItems.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPos, int newPos) {
                return old.get(oldPos).pkg.equals(nextItems.get(newPos).pkg);
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                return old.get(oldPos).selected == selected.contains(nextItems.get(newPos).pkg);
            }
        });
        data.clear();
        data.addAll(nextItems);
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_pick_app, parent, false);
        final Holder holder = new Holder(view);
        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION || position >= data.size()) {
                    return;
                }
                AppEntry entry = data.get(position);
                List<Snap> old = snapshot();
                if (!selected.remove(entry.pkg)) {
                    selected.add(entry.pkg);
                }
                dispatch(selectedFirst(data), old);
                listener.onSelectionChanged(selected.size());
            }
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        AppEntry entry = data.get(position);
        holder.icon.setImageDrawable(entry.icon);
        holder.icon.setDimmed(false);
        holder.name.setText(entry.label);
        holder.pkg.setText(entry.pkg);
        holder.check.setChecked(selected.contains(entry.pkg));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }
}
