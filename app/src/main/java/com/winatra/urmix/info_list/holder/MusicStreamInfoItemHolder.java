package com.winatra.urmix.info_list.holder;

import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.winatra.urmix.R;
import com.winatra.urmix.info_list.InfoItemBuilder;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import com.winatra.urmix.local.history.HistoryRecordManager;

public class MusicStreamInfoItemHolder extends StreamInfoItemHolder {
    @Nullable
    private String activeStreamUrl;

    public MusicStreamInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                     final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_music_item, parent);
    }

    public void setActiveStreamUrl(@Nullable final String activeStreamUrl) {
        this.activeStreamUrl = activeStreamUrl;
        final Object boundItem = itemView.getTag();
        final boolean active = boundItem instanceof StreamInfoItem
                && activeStreamUrl != null
                && activeStreamUrl.equals(((StreamInfoItem) boundItem).getUrl());
        itemView.setActivated(active);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        itemView.setTag(infoItem);
        super.updateFromItem(infoItem, historyRecordManager);
        setActiveStreamUrl(activeStreamUrl);
    }
}
