package com.winatra.urmix.home

import org.schabi.newpipe.extractor.stream.StreamType

enum class PodcastKind { PODCAST, NOT_PODCAST, UNKNOWN }

object PodcastClassifier {
    private val episodePattern = Regex("\\b(podcast|episode(?:\\s+\\d+)?|ep\\.?\\s*\\d+|chapter(?:\\s+\\d+)?)\\b", RegexOption.IGNORE_CASE)

    fun classify(type: StreamType, durationSeconds: Long, title: String?, uploader: String?): PodcastKind {
        val text = "${title.orEmpty()} ${uploader.orEmpty()}"
        if (episodePattern.containsMatchIn(text)) return PodcastKind.PODCAST
        if (type != StreamType.AUDIO_STREAM && type != StreamType.POST_LIVE_AUDIO_STREAM) {
            return PodcastKind.NOT_PODCAST
        }
        if (durationSeconds <= 0) return PodcastKind.UNKNOWN
        return if (durationSeconds >= 20 * 60) PodcastKind.UNKNOWN else PodcastKind.NOT_PODCAST
    }

    fun isPodcastSourceItem(
        type: StreamType,
        durationSeconds: Long,
        title: String?,
        uploader: String?
    ): Boolean {
        return classify(type, durationSeconds, title, uploader) == PodcastKind.PODCAST
    }
}
