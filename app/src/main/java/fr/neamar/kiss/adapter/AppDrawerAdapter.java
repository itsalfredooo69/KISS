package fr.neamar.kiss.adapter;

import android.database.DataSetObserver;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import fr.neamar.kiss.MainActivity;
import fr.neamar.kiss.R;
import fr.neamar.kiss.result.AppResult;
import fr.neamar.kiss.result.Result;
import fr.neamar.kiss.ui.ListPopup;

/**
 * RecyclerView adapter for the optional all-apps grid.
 *
 * <p>It is a projection of {@link RecordAdapter}, not another data provider.
 * Search, exclusions, tags, icons and launch history therefore behave exactly as
 * they do in the original list.</p>
 */
public class AppDrawerAdapter extends RecyclerView.Adapter<AppDrawerAdapter.ViewHolder> {
    private final MainActivity activity;
    private final RecordAdapter records;
    private final List<Result<?>> apps = new ArrayList<>();

    public static class ViewHolder extends RecyclerView.ViewHolder {
        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public AppDrawerAdapter(@NonNull MainActivity activity, @NonNull RecordAdapter records) {
        this.activity = activity;
        this.records = records;
        setHasStableIds(true);
        records.registerDataSetObserver(new DataSetObserver() {
            @Override
            public void onChanged() {
                if (activity.appDrawer != null && activity.appDrawer.getVisibility() == View.VISIBLE) {
                    refresh();
                }
            }

            @Override
            public void onInvalidated() {
                onChanged();
            }
        });
        refresh();
    }

    /** Rebuild the lightweight app-only projection after a search update. */
    public final void refresh() {
        apps.clear();
        for (int i = 0; i < records.getCount(); i++) {
            Result<?> result = records.getItem(i);
            if (result instanceof AppResult) {
                apps.add(result);
            }
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app_grid, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Result<?> result = apps.get(position);
        // AppResult reuses the IDs in item_app_grid, so icons, tags,
        // notification dots and highlighted names follow the normal result path.
        ViewGroup parent = holder.itemView.getParent() instanceof ViewGroup
                ? (ViewGroup) holder.itemView.getParent()
                : (ViewGroup) activity.findViewById(R.id.resultLayout);
        result.display(holder.itemView.getContext(), holder.itemView, parent, records.getFuzzyScore());
        holder.itemView.setContentDescription(result.getPojo().getName());
        holder.itemView.setOnClickListener(v -> {
            int currentPosition = holder.getBindingAdapterPosition();
            if (currentPosition != RecyclerView.NO_POSITION) {
                Result<?> current = apps.get(currentPosition);
                current.launch(v.getContext(), v, activity);
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            int currentPosition = holder.getBindingAdapterPosition();
            if (currentPosition == RecyclerView.NO_POSITION) {
                return true;
            }
            Result<?> current = apps.get(currentPosition);
            ListPopup popup = current.getPopupMenu(v.getContext(), records, v);
            if (popup.getAdapter() != null && popup.getAdapter().getCount() > 0) {
                activity.registerPopup(popup);
                popup.show(v);
            }
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return apps.size();
    }

    @Override
    public long getItemId(int position) {
        return apps.get(position).getUniqueId();
    }
}
