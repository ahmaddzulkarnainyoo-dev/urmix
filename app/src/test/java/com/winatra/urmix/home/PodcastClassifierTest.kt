package com.winatra.urmix.home

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamType

class PodcastClassifierTest {
    @Test
    fun explicitPodcastMetadataWinsEvenForVideoStreams() {
        assertEquals(
            PodcastKind.PODCAST,
            PodcastClassifier.classify(StreamType.VIDEO_STREAM, 3_600, "Episode 12: Arrival", "Show")
        )
        assertEquals(
            PodcastKind.PODCAST,
            PodcastClassifier.classify(StreamType.AUDIO_STREAM, 900, "Late Night Podcast", "Host")
        )
    }

    @Test
    fun durationAloneDoesNotClassifyPodcast() {
        assertEquals(
            PodcastKind.NOT_PODCAST,
            PodcastClassifier.classify(StreamType.VIDEO_STREAM, 7_200, "Full Concert", "Band")
        )
        assertEquals(
            PodcastKind.UNKNOWN,
            PodcastClassifier.classify(StreamType.AUDIO_STREAM, 7_200, "Long recording", "")
        )
    }

    @Test
    fun shortClipsAndEmptyAudioAreNotGuessedAsPodcasts() {
        assertEquals(
            PodcastKind.NOT_PODCAST,
            PodcastClassifier.classify(StreamType.AUDIO_STREAM, 30, "Song", "Artist")
        )
        assertEquals(
            PodcastKind.NOT_PODCAST,
            PodcastClassifier.classify(StreamType.VIDEO_STREAM, 45, "Short clip", "Creator")
        )
        assertEquals(
            PodcastKind.UNKNOWN,
            PodcastClassifier.classify(StreamType.AUDIO_STREAM, 0, "", "")
        )
    }
}
