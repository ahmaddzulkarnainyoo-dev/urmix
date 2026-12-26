package com.winatra.urmix.info_list.holder;

import android.text.TextUtils;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.winatra.urmix.R;
import com.winatra.urmix.info_list.InfoItemBuilder;

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

public class MusicTopResultInfoItemHolder extends MusicStreamInfoItemHolder {
    public MusicTopResultInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                        final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_music_top_result_item, parent);
    }

    @NonNull
    @Override
    protected String formatMusicSubtitle(@NonNull final StreamInfoItem item) {
        final String typeLabel = itemBuilder.getContext().getString(R.string.search_song_type);
        final String base = super.formatMusicSubtitle(item);
        return TextUtils.isEmpty(base) ? typeLabel : typeLabel + " \u00B7 " + base;
    }
}
