package com.winatra.urmix.home

import org.schabi.newpipe.extractor.stream.StreamType

enum class PodcastKind { PODCAST, NOT_PODCAST, UNKNOWN }

object PodcastClassifier {
    private val episodePattern = Regex("\\b(podcast|episode|ep\\.?\\s*\\d+|chapter)\\b", RegexOption.IGNORE_CASE)

    fun classify(type: StreamType, durationSeconds: Long, title: String?, uploader: String?): PodcastKind {
        if (type != StreamType.AUDIO_STREAM && type != StreamType.POST_LIVE_AUDIO_STREAM) {
            return PodcastKind.NOT_PODCAST
        }
        val text = "${title.orEmpty()} ${uploader.orEmpty()}"
        if (episodePattern.containsMatchIn(text)) return PodcastKind.PODCAST
        if (durationSeconds <= 0) return PodcastKind.UNKNOWN
        return if (durationSeconds >= 20 * 60) PodcastKind.UNKNOWN else PodcastKind.NOT_PODCAST
    }

    fun isPodcastSourceItem(type: StreamType, durationSeconds: Long, title: String?, uploader: String?) =
        classify(type, durationSeconds, title, uploader) == PodcastKind.PODCAST
}
