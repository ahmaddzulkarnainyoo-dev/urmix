/*
 * SPDX-FileCopyrightText: 2016-2026 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.winatra.urmix.player.playqueue;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;

import com.winatra.urmix.R;
import com.winatra.urmix.player.helper.PlayerHelper;
import com.winatra.urmix.player.playqueue.PlayQueueEvent.AppendEvent;
import com.winatra.urmix.player.playqueue.PlayQueueEvent.ErrorEvent;
import com.winatra.urmix.player.playqueue.PlayQueueEvent.MoveEvent;
import com.winatra.urmix.player.playqueue.PlayQueueEvent.RemoveEvent;
import com.winatra.urmix.player.playqueue.PlayQueueEvent.SelectEvent;
import com.winatra.urmix.util.FallbackViewHolder;

import java.util.List;

import io.reactivex.rxjava3.core.Observer;
import io.reactivex.rxjava3.disposables.Disposable;

public class PlayQueueAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final String TAG = PlayQueueAdapter.class.toString();

    private static final int ITEM_VIEW_TYPE_ID = 0;
    private static final int FOOTER_VIEW_TYPE_ID = 1;
    private static final int AUTOPLAY_HEADER_VIEW_TYPE_ID = 2;

    private final Context context;
    private final PlayQueueItemBuilder playQueueItemBuilder;
    private final PlayQueue playQueue;
    private boolean showFooter = false;
    private boolean showAutoplaySwitch = false;
    private boolean audioVariant = false;
    private View footer = null;

    private Disposable playQueueReactor;

    public PlayQueueAdapter(final Context context, final PlayQueue playQueue) {
        if (playQueue.getBroadcastReceiver() == null) {
            throw new IllegalStateException("Play Queue has not been initialized.");
        }

        this.context = context;
        this.playQueueItemBuilder = new PlayQueueItemBuilder(context);
        this.playQueue = playQueue;

        playQueue.getBroadcastReceiver().toObservable().subscribe(getReactor());
    }

    private Observer<PlayQueueEvent> getReactor() {
        return new Observer<PlayQueueEvent>() {
            @Override
            public void onSubscribe(@NonNull final Disposable d) {
                if (playQueueReactor != null) {
                    playQueueReactor.dispose();
                }
                playQueueReactor = d;
            }

            @Override
            public void onNext(@NonNull final PlayQueueEvent playQueueMessage) {
                if (playQueueReactor != null) {
                    onPlayQueueChanged(playQueueMessage);
                }
            }

            @Override
            public void onError(@NonNull final Throwable e) { }

            @Override
            public void onComplete() {
                dispose();
            }
        };

    }

    private void onPlayQueueChanged(final PlayQueueEvent message) {
        switch (message.type()) {
            case RECOVERY:
                // Do nothing.
                break;
            case SELECT:
                if (showAutoplaySwitch) {
                    notifyDataSetChanged();
                } else {
                    final SelectEvent selectEvent = (SelectEvent) message;
                    notifyItemChanged(selectEvent.getOldIndex());
                    notifyItemChanged(selectEvent.getNewIndex());
                }
                break;
            case APPEND:
                if (showAutoplaySwitch) {
                    notifyDataSetChanged();
                } else {
                    final AppendEvent appendEvent = (AppendEvent) message;
                    notifyItemRangeInserted(playQueue.size(), appendEvent.getAmount());
                }
                break;
            case ERROR:
                if (showAutoplaySwitch) {
                    notifyDataSetChanged();
                } else {
                    final ErrorEvent errorEvent = (ErrorEvent) message;
                    notifyItemChanged(errorEvent.getErrorIndex());
                    notifyItemChanged(errorEvent.getQueueIndex());
                }
                break;
            case REMOVE:
                if (showAutoplaySwitch) {
                    notifyDataSetChanged();
                } else {
                    final RemoveEvent removeEvent = (RemoveEvent) message;
                    notifyItemRemoved(removeEvent.getRemoveIndex());
                    notifyItemChanged(removeEvent.getQueueIndex());
                }
                break;
            case MOVE:
                if (showAutoplaySwitch) {
                    notifyDataSetChanged();
                } else {
                    final MoveEvent moveEvent = (MoveEvent) message;
                    notifyItemMoved(moveEvent.getFromIndex(), moveEvent.getToIndex());
                }
                break;
            case INIT:
            case REORDER:
            default:
                notifyDataSetChanged();
                break;
        }
    }

    public void dispose() {
        if (playQueueReactor != null) {
            playQueueReactor.dispose();
        }
        playQueueReactor = null;
    }

    public void setSelectedListener(final PlayQueueItemBuilder.OnSelectedListener listener) {
        playQueueItemBuilder.setOnSelectedListener(listener);
    }

    public void setAudioVariant(final boolean audioVariant) {
        if (this.audioVariant == audioVariant) {
            return;
        }
        this.audioVariant = audioVariant;
        notifyDataSetChanged();
    }

    public void setShowAutoplaySwitch(final boolean showAutoplaySwitch) {
        if (this.showAutoplaySwitch == showAutoplaySwitch) {
            return;
        }
        this.showAutoplaySwitch = showAutoplaySwitch;
        notifyDataSetChanged();
    }

    public int getAutoplayHeaderPosition() {
        final List<PlayQueueItem> items = playQueue.getStreams();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isAutoQueued()) {
                return i;
            }
        }
        return items.size();
    }

    public int toQueuePosition(final int adapterPosition) {
        if (!showAutoplaySwitch) {
            return adapterPosition;
        }
        final int headerPos = getAutoplayHeaderPosition();
        if (adapterPosition < headerPos) {
            return adapterPosition;
        }
        if (adapterPosition == headerPos) {
            return -1;
        }
        return adapterPosition - 1;
    }

    public int toAdapterPosition(final int queuePosition) {
        if (!showAutoplaySwitch || queuePosition < 0) {
            return queuePosition;
        }
        final int headerPos = getAutoplayHeaderPosition();
        return queuePosition < headerPos ? queuePosition : queuePosition + 1;
    }

    public void unsetSelectedListener() {
        playQueueItemBuilder.setOnSelectedListener(null);
    }

    public void setFooter(final View footer) {
        this.footer = footer;
        notifyItemChanged(getItemCount() - 1);
    }

    public void showFooter(final boolean show) {
        showFooter = show;
        notifyDataSetChanged();
    }

    public List<PlayQueueItem> getItems() {
        return playQueue.getStreams();
    }

    @Override
    public int getItemCount() {
        int count = playQueue.getStreams().size();
        if (showAutoplaySwitch) {
            count++;
        }
        if (footer != null && showFooter) {
            count++;
        }
        return count;
    }

    @Override
    public int getItemViewType(final int position) {
        final int streamCount = playQueue.getStreams().size() + (showAutoplaySwitch ? 1 : 0);
        if (footer != null && position == streamCount && showFooter) {
            return FOOTER_VIEW_TYPE_ID;
        }
        if (showAutoplaySwitch && position == getAutoplayHeaderPosition()) {
            return AUTOPLAY_HEADER_VIEW_TYPE_ID;
        }

        return ITEM_VIEW_TYPE_ID;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int type) {
        switch (type) {
            case FOOTER_VIEW_TYPE_ID:
                return new HFHolder(footer);
            case AUTOPLAY_HEADER_VIEW_TYPE_ID:
                return new AutoplayHeaderHolder(LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.play_queue_autoplay_header, parent, false));
            case ITEM_VIEW_TYPE_ID:
                return new PlayQueueItemHolder(LayoutInflater.from(parent.getContext())
                        .inflate(audioVariant ? R.layout.play_queue_audio_item
                                : R.layout.play_queue_item, parent, false));
            default:
                Log.e(TAG, "Attempting to create view holder with undefined type: " + type);
                return new FallbackViewHolder(new View(parent.getContext()));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder,
                                 final int position) {
        if (holder instanceof PlayQueueItemHolder) {
            final int queuePos = toQueuePosition(position);
            if (queuePos < 0 || queuePos >= playQueue.getStreams().size()) {
                return;
            }
            final PlayQueueItemHolder itemHolder = (PlayQueueItemHolder) holder;

            // Build the list item
            playQueueItemBuilder
                    .buildStreamInfoItem(itemHolder, playQueue.getStreams().get(queuePos));

            // Check if the current item should be selected/highlighted
            final boolean isSelected = playQueue.getIndex() == queuePos;
            itemHolder.itemView.setSelected(isSelected);
            if (itemHolder.itemEqualizerView != null) {
                itemHolder.itemEqualizerView.setVisibility(isSelected ? View.VISIBLE : View.GONE);
                itemHolder.itemVideoTitleView.setTextColor(ContextCompat.getColor(context,
                        isSelected ? R.color.urmix_drawer_accent : R.color.urmix_player_text));
                itemHolder.itemRoot.setBackgroundColor(
                        isSelected ? 0x1F2B50D0 : Color.TRANSPARENT);
            }
        } else if (holder instanceof AutoplayHeaderHolder) {
            final SwitchCompat autoplaySwitch = ((AutoplayHeaderHolder) holder).autoplaySwitch;
            autoplaySwitch.setOnCheckedChangeListener(null);
            autoplaySwitch.setChecked(PlayerHelper.isAutoQueueEnabled(context));
            autoplaySwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                    PreferenceManager.getDefaultSharedPreferences(context)
                            .edit()
                            .putBoolean(context.getString(R.string.auto_queue_key), isChecked)
                            .apply());
        } else if (holder instanceof HFHolder && footer != null && showFooter) {
            ((HFHolder) holder).view = footer;
        }
    }

    public static class AutoplayHeaderHolder extends RecyclerView.ViewHolder {
        final SwitchCompat autoplaySwitch;

        AutoplayHeaderHolder(@NonNull final View itemView) {
            super(itemView);
            autoplaySwitch = itemView.findViewById(R.id.queueAutoplaySwitch);
        }
    }

    public static class HFHolder extends RecyclerView.ViewHolder {
        public View view;

        public HFHolder(final View v) {
            super(v);
            view = v;
        }
    }
}
