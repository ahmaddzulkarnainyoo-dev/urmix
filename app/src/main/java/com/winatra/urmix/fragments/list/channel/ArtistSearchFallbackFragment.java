package com.winatra.urmix.fragments.list.channel;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.evernote.android.state.State;
import com.winatra.urmix.R;
import com.winatra.urmix.error.UserAction;
import com.winatra.urmix.fragments.list.BaseListInfoFragment;
import com.winatra.urmix.fragments.list.playlist.PlaylistControlViewHolder;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.player.playqueue.SinglePlayQueue;
import com.winatra.urmix.util.ExtractorHelper;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Single;

/**
 * Fallback tab for Topic/Artist channels that do not expose a songs tab.
 * Loads search results for the artist's display name and exposes a PlayQueue.
 */
public class ArtistSearchFallbackFragment extends BaseListInfoFragment<InfoItem, SearchInfo>
        implements PlaylistControlViewHolder {

    @State
    protected String artistQuery;
    @State
    protected String channelName;

    @NonNull
    public static ArtistSearchFallbackFragment getInstance(final int serviceId,
                                                           final String artistQuery,
                                                           final String channelName) {
        final ArtistSearchFallbackFragment instance = new ArtistSearchFallbackFragment();
        instance.serviceId = serviceId;
        instance.artistQuery = artistQuery;
        instance.channelName = channelName;
        return instance;
    }

    public ArtistSearchFallbackFragment() {
        super(UserAction.SEARCHED);
    }

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(false);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_channel_tab, container, false);
    }

    @Override
    public void setTitle(final String title) {
        super.setTitle(channelName);
    }

    @NonNull
    private List<String> getContentFilters() {
        try {
            final StreamingService service = NewPipe.getService(serviceId);
            final String[] available = service.getSearchQHFactory().getAvailableContentFilter();
            if (Arrays.asList(available).contains(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)) {
                return Collections.singletonList(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS);
            }
        } catch (final Exception ignored) {
            // Fall back to unfiltered search when service metadata is unavailable
        }
        return Collections.emptyList();
    }

    @Override
    protected Single<SearchInfo> loadResult(final boolean forceLoad) {
        return ExtractorHelper.searchFor(serviceId, artistQuery, getContentFilters(), "");
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<InfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreSearchItems(
                serviceId, artistQuery, getContentFilters(), "", currentNextPage);
    }

    @Override
    public void handleResult(@NonNull final SearchInfo result) {
        super.handleResult(result);
        final boolean isEmpty = result.getRelatedItems().isEmpty();
        final boolean hasPlayableStreams = infoListAdapter.getItemsList().stream()
                .anyMatch(StreamInfoItem.class::isInstance);
        final Fragment parent = getParentFragment();
        if (parent instanceof ChannelFragment) {
            ((ChannelFragment) parent).onTabContentLoaded(this, isEmpty, hasPlayableStreams);
        }
    }

    @Override
    public PlayQueue getPlayQueue() {
        final List<StreamInfoItem> streamItems = infoListAdapter.getItemsList().stream()
                .filter(StreamInfoItem.class::isInstance)
                .map(StreamInfoItem.class::cast)
                .collect(Collectors.toList());
        return new SinglePlayQueue(streamItems, 0);
    }
}
