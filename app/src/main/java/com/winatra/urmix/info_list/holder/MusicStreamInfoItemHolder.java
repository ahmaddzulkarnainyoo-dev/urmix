package com.winatra.urmix.info_list.holder;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.winatra.urmix.R;
import com.winatra.urmix.info_list.InfoItemBuilder;
import com.winatra.urmix.local.history.HistoryRecordManager;
import com.winatra.urmix.util.StreamTypeUtil;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

public class MusicStreamInfoItemHolder extends StreamInfoItemHolder {
    private static final int ACTIVE_TITLE_COLOR = Color.parseColor("#60A5FA");

    @Nullable
    private String activeStreamUrl;
    @Nullable
    private final ImageView itemNowPlayingIcon;
    @Nullable
    private final View itemMoreButton;
    @Nullable
    private final View itemPlayButton;

    public MusicStreamInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                     final ViewGroup parent) {
        this(infoItemBuilder, R.layout.list_music_item, parent);
    }

    protected MusicStreamInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                        final int layoutId,
                                        final ViewGroup parent) {
        super(infoItemBuilder, layoutId, parent);
        itemNowPlayingIcon = itemView.findViewById(R.id.itemNowPlayingIcon);
        itemMoreButton = itemView.findViewById(R.id.itemMoreButton);
        itemPlayButton = itemView.findViewById(R.id.itemPlayButton);
    }

    public void setActiveStreamUrl(@Nullable final String activeStreamUrl) {
        this.activeStreamUrl = activeStreamUrl;
        final Object boundItem = itemView.getTag();
        final boolean active = boundItem instanceof StreamInfoItem
                && activeStreamUrl != null
                && activeStreamUrl.equals(((StreamInfoItem) boundItem).getUrl());
        itemView.setActivated(active);
        if (itemNowPlayingIcon != null) {
            itemNowPlayingIcon.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        itemVideoTitleView.setTextColor(active
                ? ACTIVE_TITLE_COLOR
                : ContextCompat.getColor(itemBuilder.getContext(), R.color.urmix_text_primary));
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        itemView.setTag(infoItem);
        super.updateFromItem(infoItem, historyRecordManager);

        if (infoItem instanceof StreamInfoItem) {
            final StreamInfoItem item = (StreamInfoItem) infoItem;

            if (!StreamTypeUtil.isLiveStream(item.getStreamType()) && item.getDuration() > 0) {
                itemDurationView.setBackgroundResource(R.drawable.bg_music_duration_chip);
                itemDurationView.setTextColor(ContextCompat.getColor(
                        itemBuilder.getContext(), R.color.urmix_text_secondary));
            }

            if (itemAdditionalDetails != null) {
                final boolean hasDetails = !TextUtils.isEmpty(itemAdditionalDetails.getText());
                itemAdditionalDetails.setVisibility(hasDetails ? View.VISIBLE : View.GONE);
            }

            if (itemMoreButton != null) {
                itemMoreButton.setOnClickListener(view -> {
                    if (itemBuilder.getOnStreamSelectedListener() != null) {
                        itemBuilder.getOnStreamSelectedListener().held(item);
                    }
                });
            }

            if (itemPlayButton != null) {
                itemPlayButton.setOnClickListener(view -> {
                    if (itemBuilder.getOnStreamSelectedListener() != null) {
                        itemBuilder.getOnStreamSelectedListener().quickPlay(item);
                    }
                });
            }
        }

        setActiveStreamUrl(activeStreamUrl);
    }
}
