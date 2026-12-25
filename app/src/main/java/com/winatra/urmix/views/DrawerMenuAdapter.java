package com.winatra.urmix.views;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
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
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.winatra.urmix.R;

import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView adapter for the redesigned URMIX navigation drawer.
 * Supports full-width navigation rows (with optional unread badge or action view),
 * 2x2 library tiles, and 2-column explore chips.
 */
public class DrawerMenuAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_SECTION = 0;
    private static final int VIEW_TYPE_ROW = 1;
    private static final int VIEW_TYPE_TILE = 2;
    private static final int VIEW_TYPE_CHIP = 3;
    private static final DecelerateInterpolator DECELERATE = new DecelerateInterpolator(1.6f);

    public enum DisplayMode {
        ROW,
        TILE,
        CHIP
    }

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
            public final DisplayMode displayMode;
            @Nullable
            public final View actionView;

            public Item(final int groupId, final int itemId, @NonNull final String title,
                        @DrawableRes final int iconRes, @Nullable final View actionView) {
                this(groupId, itemId, title, iconRes, DisplayMode.ROW, actionView);
            }

            public Item(final int groupId, final int itemId, @NonNull final String title,
                        @DrawableRes final int iconRes, @NonNull final DisplayMode displayMode,
                        @Nullable final View actionView) {
                this.groupId = groupId;
                this.itemId = itemId;
                this.title = title;
                this.iconRes = iconRes;
                this.displayMode = displayMode;
                this.actionView = actionView;
            }
        }
    }

    private final List<DrawerEntry> entries = new ArrayList<>();
    private final OnItemClickListener listener;

    private int activeGroupId = Integer.MIN_VALUE;
    private int activeItemId = Integer.MIN_VALUE;
    private int badgeGroupId = Integer.MIN_VALUE;
    private int badgeItemId = Integer.MIN_VALUE;
    private int badgeCount = 0;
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

    public void setItemBadge(final int groupId, final int itemId, final int count) {
        final int clamped = Math.max(0, count);
        if (this.badgeGroupId == groupId && this.badgeItemId == itemId
                && this.badgeCount == clamped) {
            return;
        }
        final int oldPos = findItemPosition(this.badgeGroupId, this.badgeItemId);
        this.badgeGroupId = groupId;
        this.badgeItemId = itemId;
        this.badgeCount = clamped;
        final int newPos = findItemPosition(groupId, itemId);

        if (oldPos >= 0 && oldPos != newPos) {
            notifyItemChanged(oldPos);
        }
        if (newPos >= 0) {
            notifyItemChanged(newPos);
        }
    }

    @NonNull
    public GridLayoutManager.SpanSizeLookup createSpanSizeLookup() {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(final int position) {
                if (position < 0 || position >= entries.size()) {
                    return 2;
                }
                final DrawerEntry entry = entries.get(position);
                if (entry instanceof DrawerEntry.Item) {
                    final DisplayMode mode = ((DrawerEntry.Item) entry).displayMode;
                    if (mode == DisplayMode.TILE || mode == DisplayMode.CHIP) {
                        return 1;
                    }
                }
                return 2;
            }
        };
    }

    @NonNull
    public RecyclerView.ItemDecoration createItemDecoration(@NonNull final Context context) {
        final int gapPx = context.getResources().getDimensionPixelSize(R.dimen.urmix_drawer_gap);
        final int halfGapPx = gapPx / 2;
        return new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull final Rect outRect, @NonNull final View view,
                                       @NonNull final RecyclerView parent,
                                       @NonNull final RecyclerView.State state) {
                final int pos = parent.getChildAdapterPosition(view);
                if (pos == RecyclerView.NO_POSITION || pos >= entries.size()) {
                    return;
                }
                final DrawerEntry entry = entries.get(pos);
                if (entry instanceof DrawerEntry.Section) {
                    outRect.set(0, 0, 0, halfGapPx);
                    return;
                }
                if (entry instanceof DrawerEntry.Item) {
                    final DisplayMode mode = ((DrawerEntry.Item) entry).displayMode;
                    if (mode == DisplayMode.TILE || mode == DisplayMode.CHIP) {
                        final ViewGroup.LayoutParams lp = view.getLayoutParams();
                        if (lp instanceof GridLayoutManager.LayoutParams) {
                            final int spanIndex =
                                    ((GridLayoutManager.LayoutParams) lp).getSpanIndex();
                            outRect.left = spanIndex == 0 ? 0 : halfGapPx;
                            outRect.right = spanIndex == 0 ? halfGapPx : 0;
                        }
                        outRect.bottom = gapPx;
                        return;
                    }
                }
                outRect.set(0, 0, 0, gapPx);
            }
        };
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
        final DrawerEntry entry = entries.get(position);
        if (entry instanceof DrawerEntry.Section) {
            return VIEW_TYPE_SECTION;
        }
        if (entry instanceof DrawerEntry.Item) {
            switch (((DrawerEntry.Item) entry).displayMode) {
                case TILE:
                    return VIEW_TYPE_TILE;
                case CHIP:
                    return VIEW_TYPE_CHIP;
                case ROW:
                default:
                    return VIEW_TYPE_ROW;
            }
        }
        return VIEW_TYPE_ROW;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case VIEW_TYPE_SECTION:
                return new SectionViewHolder(
                        inflater.inflate(R.layout.item_drawer_section, parent, false));
            case VIEW_TYPE_TILE:
                return new GridItemViewHolder(
                        inflater.inflate(R.layout.item_drawer_tile, parent, false),
                        R.id.drawer_tile_root, R.id.drawer_tile_icon, R.id.drawer_tile_title,
                        R.drawable.bg_drawer_item_active, R.drawable.bg_drawer_tile_normal);
            case VIEW_TYPE_CHIP:
                return new GridItemViewHolder(
                        inflater.inflate(R.layout.item_drawer_chip, parent, false),
                        R.id.drawer_chip_root, R.id.drawer_chip_icon, R.id.drawer_chip_title,
                        R.drawable.bg_drawer_chip_active, R.drawable.bg_drawer_chip_normal);
            case VIEW_TYPE_ROW:
            default:
                return new RowViewHolder(
                        inflater.inflate(R.layout.item_drawer_menu, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(
            @NonNull final RecyclerView.ViewHolder holder, final int position) {
        final DrawerEntry entry = entries.get(position);
        if (holder instanceof SectionViewHolder && entry instanceof DrawerEntry.Section) {
            ((SectionViewHolder) holder).bind((DrawerEntry.Section) entry);
        } else if (entry instanceof DrawerEntry.Item) {
            final DrawerEntry.Item item = (DrawerEntry.Item) entry;
            final boolean isActive = item.groupId == activeGroupId && item.itemId == activeItemId;
            if (holder instanceof RowViewHolder) {
                final int itemBadge = (item.groupId == badgeGroupId && item.itemId == badgeItemId)
                        ? badgeCount : 0;
                ((RowViewHolder) holder).bind(item, isActive, itemBadge, listener);
            } else if (holder instanceof GridItemViewHolder) {
                ((GridItemViewHolder) holder).bind(item, isActive, listener);
            }
        }

        if (animateOnBind && position > lastAnimatedPosition && position < 14) {
            lastAnimatedPosition = position;
            final View v = holder.itemView;
            v.setAlpha(0f);
            v.setTranslationX(-16f);
            v.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(200)
                    .setStartDelay(position * 14L)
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

    @SuppressLint("ClickableViewAccessibility")
    private static void bindCommonInteractiveItem(@NonNull final View root,
                                                  @NonNull final ImageView icon,
                                                  @NonNull final TextView title,
                                                  @NonNull final DrawerEntry.Item item,
                                                  final boolean isActive,
                                                  @DrawableRes final int activeBgRes,
                                                  @DrawableRes final int normalBgRes,
                                                  @NonNull final OnItemClickListener listener) {
        title.setText(item.title);
        if (item.iconRes != 0) {
            icon.setImageResource(item.iconRes);
            icon.setVisibility(View.VISIBLE);
        } else {
            icon.setVisibility(View.GONE);
        }

        final Context ctx = root.getContext();
        root.setBackgroundResource(isActive ? activeBgRes : normalBgRes);
        title.setTextColor(ContextCompat.getColor(ctx, R.color.urmix_drawer_text));
        title.setTypeface(isActive ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);

        final int iconColor = ContextCompat.getColor(
                ctx, isActive ? R.color.urmix_drawer_text : R.color.urmix_drawer_text_muted);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconColor));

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

    static final class RowViewHolder extends RecyclerView.ViewHolder {
        private final View root;
        private final ImageView icon;
        private final TextView title;
        private final TextView badge;
        private final FrameLayout actionContainer;

        RowViewHolder(@NonNull final View itemView) {
            super(itemView);
            root = itemView.findViewById(R.id.drawer_item_root);
            icon = itemView.findViewById(R.id.drawer_item_icon);
            title = itemView.findViewById(R.id.drawer_item_title);
            badge = itemView.findViewById(R.id.drawer_item_badge);
            actionContainer = itemView.findViewById(R.id.drawer_item_action_container);
        }

        void bind(@NonNull final DrawerEntry.Item item,
                  final boolean isActive,
                  final int badgeCount,
                  @NonNull final OnItemClickListener listener) {
            bindCommonInteractiveItem(
                    root, icon, title, item, isActive,
                    R.drawable.bg_drawer_item_active, R.drawable.bg_drawer_item_normal, listener);

            if (badgeCount > 0) {
                badge.setText(badgeCount > 99 ? "99+" : String.valueOf(badgeCount));
                badge.setVisibility(View.VISIBLE);
            } else {
                badge.setVisibility(View.GONE);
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
        }
    }

    static final class GridItemViewHolder extends RecyclerView.ViewHolder {
        private final View root;
        private final ImageView icon;
        private final TextView title;
        @DrawableRes
        private final int activeBgRes;
        @DrawableRes
        private final int normalBgRes;

        GridItemViewHolder(@NonNull final View itemView,
                           final int rootId,
                           final int iconId,
                           final int titleId,
                           @DrawableRes final int activeBgRes,
                           @DrawableRes final int normalBgRes) {
            super(itemView);
            this.root = itemView.findViewById(rootId);
            this.icon = itemView.findViewById(iconId);
            this.title = itemView.findViewById(titleId);
            this.activeBgRes = activeBgRes;
            this.normalBgRes = normalBgRes;
        }

        void bind(@NonNull final DrawerEntry.Item item,
                  final boolean isActive,
                  @NonNull final OnItemClickListener listener) {
            bindCommonInteractiveItem(
                    root, icon, title, item, isActive,
                    activeBgRes, normalBgRes, listener);
        }
    }
}
