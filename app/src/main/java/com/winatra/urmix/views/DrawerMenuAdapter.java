package com.winatra.urmix.views;

import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.winatra.urmix.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom luxury RecyclerView adapter for the URMIX navigation drawer.
 * Supports section headers, active capsule pill indicators, optional action views
 * (e.g. PeerTube instance spinner), touch press-scale feedback, and staggered reveals.
 */
public class DrawerMenuAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_SECTION = 0;
    private static final int VIEW_TYPE_ITEM = 1;
    private static final DecelerateInterpolator DECELERATE = new DecelerateInterpolator(1.6f);

    public interface OnItemClickListener {
        void onDrawerItemClick(@NonNull DrawerEntry.Item item);
    }

    public abstract static class DrawerEntry {
        public static final class Section extends DrawerEntry {
            public final String title;
            public final boolean showDivider;

            public Section(@NonNull final String title, final boolean showDivider) {
                this.title = title;
                this.showDivider = showDivider;
            }
        }

        public static final class Item extends DrawerEntry {
            public final int groupId;
            public final int itemId;
            public final String title;
            @DrawableRes
            public final int iconRes;
            @Nullable
            public final View actionView;

            public Item(final int groupId, final int itemId, @NonNull final String title,
                        @DrawableRes final int iconRes, @Nullable final View actionView) {
                this.groupId = groupId;
                this.itemId = itemId;
                this.title = title;
                this.iconRes = iconRes;
                this.actionView = actionView;
            }
        }
    }

    private final List<DrawerEntry> entries = new ArrayList<>();
    private final OnItemClickListener listener;

    private int activeGroupId = Integer.MIN_VALUE;
    private int activeItemId = Integer.MIN_VALUE;
    private int lastAnimatedPosition = -1;
    private boolean animateOnBind = false;

    public DrawerMenuAdapter(@NonNull final OnItemClickListener listener) {
        this.listener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void submitEntries(@NonNull final List<DrawerEntry> newEntries,
                              final boolean animateStagger) {
        entries.clear();
        entries.addAll(newEntries);
        this.animateOnBind = animateStagger;
        this.lastAnimatedPosition = -1;
        notifyDataSetChanged();
    }

    public void setActiveItem(final int groupId, final int itemId) {
        if (this.activeGroupId == groupId && this.activeItemId == itemId) {
            return;
        }
        final int oldPos = findItemPosition(this.activeGroupId, this.activeItemId);
        this.activeGroupId = groupId;
        this.activeItemId = itemId;
        final int newPos = findItemPosition(groupId, itemId);

        if (oldPos >= 0) {
            notifyItemChanged(oldPos);
        }
        if (newPos >= 0) {
            notifyItemChanged(newPos);
        }
    }

    public void clearActiveItem() {
        final int oldPos = findItemPosition(this.activeGroupId, this.activeItemId);
        this.activeGroupId = Integer.MIN_VALUE;
        this.activeItemId = Integer.MIN_VALUE;
        if (oldPos >= 0) {
            notifyItemChanged(oldPos);
        }
    }

    private int findItemPosition(final int groupId, final int itemId) {
        for (int i = 0; i < entries.size(); i++) {
            final DrawerEntry entry = entries.get(i);
            if (entry instanceof DrawerEntry.Item) {
                final DrawerEntry.Item item = (DrawerEntry.Item) entry;
                if (item.groupId == groupId && item.itemId == itemId) {
                    return i;
                }
            }
        }
        return -1;
    }

    @Override
    public int getItemViewType(final int position) {
        return entries.get(position) instanceof DrawerEntry.Section
                ? VIEW_TYPE_SECTION
                : VIEW_TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_SECTION) {
            return new SectionViewHolder(
                    inflater.inflate(R.layout.item_drawer_section, parent, false));
        }
        return new ItemViewHolder(
                inflater.inflate(R.layout.item_drawer_menu, parent, false));
    }

    @Override
    public void onBindViewHolder(
            @NonNull final RecyclerView.ViewHolder holder, final int position) {
        final DrawerEntry entry = entries.get(position);
        if (holder instanceof SectionViewHolder && entry instanceof DrawerEntry.Section) {
            ((SectionViewHolder) holder).bind((DrawerEntry.Section) entry);
        } else if (holder instanceof ItemViewHolder && entry instanceof DrawerEntry.Item) {
            final DrawerEntry.Item item = (DrawerEntry.Item) entry;
            final boolean isActive = item.groupId == activeGroupId && item.itemId == activeItemId;
            ((ItemViewHolder) holder).bind(item, isActive, listener);
        }

        if (animateOnBind && position > lastAnimatedPosition && position < 10) {
            lastAnimatedPosition = position;
            final View v = holder.itemView;
            v.setAlpha(0f);
            v.setTranslationX(-22f);
            v.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(220)
                    .setStartDelay(position * 18L)
                    .setInterpolator(DECELERATE)
                    .start();
        } else {
            holder.itemView.setAlpha(1f);
            holder.itemView.setTranslationX(0f);
        }
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static final class SectionViewHolder extends RecyclerView.ViewHolder {
        private final View divider;
        private final TextView title;

        SectionViewHolder(@NonNull final View itemView) {
            super(itemView);
            divider = itemView.findViewById(R.id.drawer_section_divider);
            title = itemView.findViewById(R.id.drawer_section_title);
        }

        void bind(@NonNull final DrawerEntry.Section section) {
            divider.setVisibility(section.showDivider ? View.VISIBLE : View.GONE);
            title.setText(section.title);
        }
    }

    static final class ItemViewHolder extends RecyclerView.ViewHolder {
        private final View root;
        private final View activeBar;
        private final ImageView icon;
        private final TextView title;
        private final FrameLayout actionContainer;

        ItemViewHolder(@NonNull final View itemView) {
            super(itemView);
            root = itemView.findViewById(R.id.drawer_item_root);
            activeBar = itemView.findViewById(R.id.drawer_item_active_bar);
            icon = itemView.findViewById(R.id.drawer_item_icon);
            title = itemView.findViewById(R.id.drawer_item_title);
            actionContainer = itemView.findViewById(R.id.drawer_item_action_container);
        }

        @SuppressLint("ClickableViewAccessibility")
        void bind(@NonNull final DrawerEntry.Item item,
                  final boolean isActive,
                  @NonNull final OnItemClickListener listener) {
            title.setText(item.title);
            icon.setImageResource(item.iconRes);

            if (isActive) {
                root.setBackgroundResource(R.drawable.bg_drawer_item_active);
                activeBar.setVisibility(View.VISIBLE);
                title.setTextColor(ContextCompat.getColor(
                        itemView.getContext(), R.color.urmix_text_primary));
                title.setTypeface(Typeface.DEFAULT_BOLD);
                ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(
                        ContextCompat.getColor(itemView.getContext(),
                                R.color.urmix_drawer_item_active_accent)));
            } else {
                root.setBackgroundResource(R.drawable.bg_drawer_item_normal);
                activeBar.setVisibility(View.GONE);
                title.setTextColor(ContextCompat.getColor(
                        itemView.getContext(), R.color.urmix_text_secondary));
                title.setTypeface(Typeface.DEFAULT);
                ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(
                        ContextCompat.getColor(itemView.getContext(),
                                R.color.urmix_text_secondary)));
            }

            actionContainer.removeAllViews();
            if (item.actionView != null) {
                if (item.actionView.getParent() instanceof ViewGroup) {
                    ((ViewGroup) item.actionView.getParent()).removeView(item.actionView);
                }
                actionContainer.addView(item.actionView);
                actionContainer.setVisibility(View.VISIBLE);
            } else {
                actionContainer.setVisibility(View.GONE);
            }

            root.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                        break;
                }
                return false;
            });

            root.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                listener.onDrawerItemClick(item);
            });
        }
    }
}
