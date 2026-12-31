package com.winatra.urmix.player.equalizer

import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.util.Log

class EqualizerManager(private val preferences: SharedPreferences) {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var attachedSession = 0
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applySettings() }

    init {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    @Synchronized
    fun attach(audioSessionId: Int) {
        if (audioSessionId <= 0 || attachedSession == audioSessionId) return
        releaseEffects()
        attachedSession = audioSessionId
        equalizer = runCatching { Equalizer(0, audioSessionId) }.onFailure(::logUnavailable).getOrNull()
        bassBoost = runCatching { BassBoost(0, audioSessionId) }.onFailure(::logUnavailable).getOrNull()
        virtualizer = runCatching { Virtualizer(0, audioSessionId) }.onFailure(::logUnavailable).getOrNull()
        reverb = runCatching { PresetReverb(0, audioSessionId) }.onFailure(::logUnavailable).getOrNull()
        applySettings()
    }

    @Synchronized
    fun detach() {
        releaseEffects()
        attachedSession = 0
    }

    @Synchronized
    fun dispose() {
        detach()
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
    }

    @Synchronized
    private fun applySettings() {
        val enabled = preferences.getBoolean(KEY_ENABLED, false)
        equalizer?.let { eq ->
            runCatching {
                eq.enabled = enabled
                if (!enabled) return@runCatching
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                repeat(bands) { band ->
                    val source = if (bands <= 1) 0 else band * 4 / (bands - 1)
                    val gain = preferences.getInt("$KEY_GAIN$source", 0)
                        .coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(band.toShort(), gain.toShort())
                }
            }
                .onFailure(::logUnavailable)
        }
        bassBoost?.let { effect ->
            runCatching {
                effect.enabled = enabled
                if (enabled) {
                    effect.setStrength(
                        preferences.getInt(KEY_BASS, 0).coerceIn(0, 1000).toShort()
                    )
                }
            }.onFailure(::logUnavailable)
        }
        virtualizer?.let { effect ->
            runCatching {
                effect.enabled = enabled
                if (enabled) {
                    effect.setStrength(
                        preferences.getInt(KEY_VIRTUALIZER, 0)
                            .coerceIn(0, 1000).toShort()
                    )
                }
            }.onFailure(::logUnavailable)
        }
        reverb?.let { effect ->
            runCatching {
                effect.enabled = enabled
                if (enabled) {
                    effect.preset = (
                        preferences.getString(KEY_REVERB, "0")?.toIntOrNull()
                            ?: PresetReverb.PRESET_NONE.toInt()
                        ).coerceIn(
                        PresetReverb.PRESET_NONE.toInt(),
                        PresetReverb.PRESET_PLATE.toInt()
                    ).toShort()
                }
            }.onFailure(::logUnavailable)
        }
    }

    private fun logUnavailable(error: Throwable) {
        Log.w("UrmixEqualizer", "Audio effect unavailable for this device/session", error)
    }

    private fun releaseEffects() {
        listOf(equalizer, bassBoost, virtualizer, reverb).forEach { effect ->
            runCatching { effect?.release() }
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        reverb = null
    }

    companion object {
        const val KEY_ENABLED = "audio_equalizer_enabled"
        const val KEY_GAIN = "audio_equalizer_band_"
        const val KEY_BASS = "audio_equalizer_bass"
        const val KEY_VIRTUALIZER = "audio_equalizer_virtualizer"
        const val KEY_REVERB = "audio_equalizer_reverb"
    }
}
