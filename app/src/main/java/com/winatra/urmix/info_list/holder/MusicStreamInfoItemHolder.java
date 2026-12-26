package com.winatra.urmix.info_list.holder;

import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.winatra.urmix.R;
import com.winatra.urmix.info_list.InfoItemBuilder;
import com.winatra.urmix.local.history.HistoryRecordManager;
import com.winatra.urmix.util.Localization;
import com.winatra.urmix.util.StreamTypeUtil;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.Collections;
import java.util.Set;

public class MusicStreamInfoItemHolder extends StreamInfoItemHolder {
    @Nullable
    private String activeStreamUrl;
    private Set<String> downloadedStreamUrls = Collections.emptySet();
    @Nullable
    private final ImageView itemNowPlayingIcon;
    @Nullable
    private final ImageView itemDownloadedIcon;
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
        itemDownloadedIcon = itemView.findViewById(R.id.itemDownloadedIcon);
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
        itemVideoTitleView.setTextColor(ContextCompat.getColor(
                itemBuilder.getContext(),
                active ? R.color.urmix_accent_text : R.color.urmix_text));
    }

    public void setDownloadedStreamUrls(@Nullable final Set<String> urls) {
        this.downloadedStreamUrls = urls == null ? Collections.emptySet() : urls;
        final Object boundItem = itemView.getTag();
        final boolean downloaded = boundItem instanceof StreamInfoItem
                && this.downloadedStreamUrls.contains(((StreamInfoItem) boundItem).getUrl());
        if (itemDownloadedIcon != null) {
            itemDownloadedIcon.setVisibility(downloaded ? View.VISIBLE : View.GONE);
        }
    }

    @NonNull
    protected String formatMusicSubtitle(@NonNull final StreamInfoItem item) {
        final String artist = item.getUploaderName();
        final String duration = !StreamTypeUtil.isLiveStream(item.getStreamType())
                && item.getDuration() > 0
                ? Localization.getColonDurationString(item.getDuration())
                : null;
        if (!TextUtils.isEmpty(artist) && !TextUtils.isEmpty(duration)) {
            return artist + " \u00B7 " + duration;
        }
        if (!TextUtils.isEmpty(artist)) {
            return artist;
        }
        return duration != null ? duration : "";
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        itemView.setTag(infoItem);
        super.updateFromItem(infoItem, historyRecordManager);

        if (infoItem instanceof StreamInfoItem) {
            final StreamInfoItem item = (StreamInfoItem) infoItem;

            itemUploaderView.setText(formatMusicSubtitle(item));
            itemDurationView.setVisibility(View.GONE);
            if (itemAdditionalDetails != null) {
                itemAdditionalDetails.setVisibility(View.GONE);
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
                        itemBuilder.getOnStreamSelectedListener().selected(item);
                    }
                });
            }
        }

        setActiveStreamUrl(activeStreamUrl);
        setDownloadedStreamUrls(downloadedStreamUrls);
    }
}
