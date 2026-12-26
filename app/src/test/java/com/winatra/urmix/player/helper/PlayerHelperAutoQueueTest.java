package com.winatra.urmix.player.helper;

import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.player.playqueue.PlayQueueItem;

import org.junit.Test;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PlayerHelperAutoQueueTest {
    private static PlayQueueItem queueItem(final String url) {
        final StreamInfo info = mock(StreamInfo.class);
        when(info.getUrl()).thenReturn(url);
        when(info.getStreamType()).thenReturn(StreamType.VIDEO_STREAM);
        return new PlayQueueItem(info);
    }

    private static StreamInfoItem streamItem(final String url) {
        return new StreamInfoItem(0, url, "Track " + url, StreamType.VIDEO_STREAM);
    }

    private static StreamInfoItem streamItem(final String url,
                                             final StreamType type,
                                             final long durationSeconds) {
        final StreamInfoItem item = new StreamInfoItem(0, url, "Track " + url, type);
        item.setDuration(durationSeconds);
        return item;
    }

    @Test
    public void returnsBatchUpToDefaultSizeWithFirstRelatedItemFirst() {
        final StreamInfo info = mock(StreamInfo.class);
        final List<InfoItem> related = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            related.add(streamItem("https://example.com/watch?v=" + i));
        }
        when(info.getRelatedItems()).thenReturn(related);

        final PlayQueue result = PlayerHelper.autoQueueOf(info, List.of());

        assertNotNull(result);
        assertEquals(8, result.size());
        assertEquals("https://example.com/watch?v=0", result.getStreams().get(0).getUrl());

        final Set<String> seen = new HashSet<>();
        for (final PlayQueueItem item : result.getStreams()) {
            assertTrue(item.isAutoQueued());
            assertTrue(seen.add(item.getUrl()));
        }
    }

    @Test
    public void skipsExistingItemsAndNonStreamItemsAndDuplicates() {
        final StreamInfo info = mock(StreamInfo.class);
        final List<InfoItem> related = List.of(
                streamItem("https://example.com/watch?v=existing"),
                new ChannelInfoItem(0, "https://example.com/channel/1", "Channel"),
                streamItem("https://example.com/watch?v=fresh1"),
                streamItem("https://example.com/watch?v=fresh1"),
                streamItem("https://example.com/watch?v=fresh2")
        );
        when(info.getRelatedItems()).thenReturn(related);

        final List<PlayQueueItem> existing = List.of(
                queueItem("https://example.com/watch?v=existing")
        );

        final PlayQueue result = PlayerHelper.autoQueueOf(info, existing);

        assertNotNull(result);
        assertEquals(2, result.size());
        final Set<String> urls = new HashSet<>();
        for (final PlayQueueItem item : result.getStreams()) {
            assertTrue(item.isAutoQueued());
            urls.add(item.getUrl());
        }
        assertTrue(urls.contains("https://example.com/watch?v=fresh1"));
        assertTrue(urls.contains("https://example.com/watch?v=fresh2"));
    }

    @Test
    public void returnsNullWhenExhaustedOrInvalidMaxItems() {
        final StreamInfo info = mock(StreamInfo.class);
        when(info.getRelatedItems()).thenReturn(List.of(
                streamItem("https://example.com/watch?v=only")
        ));

        final List<PlayQueueItem> existing = List.of(
                queueItem("https://example.com/watch?v=only")
        );

        assertNull(PlayerHelper.autoQueueOf(info, existing));
        assertNull(PlayerHelper.autoQueueOf(info, List.of(), 0));
    }

    @Test
    public void skipsLiveStreamsAndAppliesMusicDurationFilter() {
        final StreamInfo info = mock(StreamInfo.class);
        final List<InfoItem> related = List.of(
                streamItem("https://example.com/watch?v=live", StreamType.LIVE_STREAM, -1),
                streamItem("https://example.com/watch?v=short", StreamType.VIDEO_STREAM, 20),
                streamItem("https://example.com/watch?v=podcast", StreamType.VIDEO_STREAM, 3600),
                streamItem("https://example.com/watch?v=song1", StreamType.VIDEO_STREAM, 210),
                streamItem("https://example.com/watch?v=song2", StreamType.AUDIO_STREAM, 185)
        );
        when(info.getRelatedItems()).thenReturn(related);

        final PlayQueue result = PlayerHelper.autoQueueOf(info, List.of(), 0, 8, true);

        assertNotNull(result);
        assertEquals(2, result.size());
        final Set<String> urls = new HashSet<>();
        for (final PlayQueueItem item : result.getStreams()) {
            urls.add(item.getUrl());
        }
        assertTrue(urls.contains("https://example.com/watch?v=song1"));
        assertTrue(urls.contains("https://example.com/watch?v=song2"));
    }

    @Test
    public void slidingWindowAllowsOldTracksWhileBlockingRecentTracks() {
        final List<PlayQueueItem> existing = new ArrayList<>();
        for (int i = 0; i < 45; i++) {
            existing.add(queueItem("https://example.com/watch?v=" + i));
        }

        final StreamInfo info = mock(StreamInfo.class);
        when(info.getRelatedItems()).thenReturn(List.of(
                streamItem("https://example.com/watch?v=0"),
                streamItem("https://example.com/watch?v=44")
        ));

        final PlayQueue result = PlayerHelper.autoQueueOf(info, existing, 44, 8, false);

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("https://example.com/watch?v=0", result.getStreams().get(0).getUrl());
    }
}
