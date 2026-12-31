package com.winatra.urmix.player.lyrics

import android.content.Context
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

data class LyricLine(val positionMs: Long?, val text: String)

object LyricsRepository {
    private const val CACHE_TTL = 24 * 60 * 60 * 1000L
    private const val MAX_RESPONSE_BYTES = 512 * 1024

    @JvmStatic
    fun get(
        context: Context,
        title: String,
        artist: String,
        durationSeconds: Long,
        forceRefresh: Boolean
    ): List<LyricLine> {
        val preferences = context.getSharedPreferences("lyrics_cache", Context.MODE_PRIVATE)
        val key = MessageDigest.getInstance("SHA-256")
            .digest("${title.trim()}\u0000${artist.trim()}".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val cachedAt = preferences.getLong("$key.time", 0)
        if (!forceRefresh && System.currentTimeMillis() - cachedAt < CACHE_TTL) {
            return decode(preferences.getString(key, null))
        }

        val uri = Uri.parse("https://lrclib.net/api/get").buildUpon()
            .appendQueryParameter("track_name", title)
            .appendQueryParameter("artist_name", artist)
            .apply { if (durationSeconds > 0) appendQueryParameter("duration", durationSeconds.toString()) }
            .build()
        val connection = URL(uri.toString()).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 3_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("User-Agent", "URMIX/1.0 (Android)")
            if (connection.responseCode !in 200..299) return emptyList()
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_BYTES) return emptyList()
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val lines = parse(json.optString("syncedLyrics")).ifEmpty {
                parse(json.optString("plainLyrics"))
            }
            preferences.edit().putString(key, encode(lines)).putLong("$key.time", System.currentTimeMillis()).apply()
            lines
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(source: String): List<LyricLine> = source.lineSequence().mapNotNull { line ->
        val match = Regex("^\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?]\\s*(.*)$").matchEntire(line.trim())
        if (match != null) {
            val ms = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0
            LyricLine((match.groupValues[1].toLong() * 60 + match.groupValues[2].toLong()) * 1000 + ms, match.groupValues[4])
        } else if (line.isNotBlank() && !line.trim().startsWith("[")) {
            LyricLine(null, line.trim())
        } else {
            null
        }
    }.filter { it.text.isNotBlank() }.toList()

    private fun encode(lines: List<LyricLine>): String = lines.joinToString("\n") {
        "${it.positionMs ?: -1}\t${it.text.replace("\n", " ")}"
    }

    private fun decode(source: String?): List<LyricLine> = source.orEmpty().lineSequence().mapNotNull {
        val tab = it.indexOf('\t')
        if (tab < 0) null else LyricLine(it.substring(0, tab).toLongOrNull()?.takeIf { time -> time >= 0 }, it.substring(tab + 1))
    }.toList()
}
