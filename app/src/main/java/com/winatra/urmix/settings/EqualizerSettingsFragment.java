package com.winatra.urmix.settings;

import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;

import com.winatra.urmix.R;
import com.winatra.urmix.player.equalizer.EqualizerManager;

public final class EqualizerSettingsFragment extends BasePreferenceFragment {
    private static final int[][] PRESETS = {
            {0, 0, 0, 0, 0}, {500, 300, 0, 100, 300}, {300, 200, -100, 200, 400},
            {400, 100, 0, 300, 400}, {-200, 100, 300, 100, -100}
    };

    @Override
    public void onCreatePreferences(@Nullable final Bundle savedInstanceState,
                                    @Nullable final String rootKey) {
        addPreferencesFromResourceRegistry();
        final var shared = PreferenceManager.getDefaultSharedPreferences(requireContext());
        final java.util.Set<java.util.UUID> availableEffects = availableEffects();
        setEffectAvailability(availableEffects, Equalizer.EFFECT_TYPE_EQUALIZER,
                new String[]{"audio_equalizer_preset", "audio_equalizer_save_custom",
                        "audio_equalizer_band_0", "audio_equalizer_band_1",
                        "audio_equalizer_band_2", "audio_equalizer_band_3",
                        "audio_equalizer_band_4"});
        setEffectAvailability(availableEffects, BassBoost.EFFECT_TYPE_BASS_BOOST,
                new String[]{EqualizerManager.KEY_BASS});
        setEffectAvailability(availableEffects, Virtualizer.EFFECT_TYPE_VIRTUALIZER,
                new String[]{EqualizerManager.KEY_VIRTUALIZER});
        setEffectAvailability(availableEffects, PresetReverb.EFFECT_TYPE_PRESET_REVERB,
                new String[]{EqualizerManager.KEY_REVERB});
        final ListPreference preset = java.util.Objects.requireNonNull(
                findPreference("audio_equalizer_preset"));
        if (!shared.contains("audio_equalizer_saved_name")) {
            preset.setEntries(java.util.Arrays.copyOf(getResources()
                    .getStringArray(R.array.equalizer_presets), 6));
            preset.setEntryValues(java.util.Arrays.copyOf(getResources()
                    .getStringArray(R.array.equalizer_preset_values), 6));
        } else {
            preset.setSummary(shared.getString("audio_equalizer_saved_name", ""));
        }
        preset.setOnPreferenceChangeListener((preference, newValue) -> {
            if ("saved".equals(newValue.toString())) {
                final var editor = shared.edit();
                for (int band = 0; band < 5; band++) {
                    editor.putInt(EqualizerManager.KEY_GAIN + band,
                            shared.getInt("audio_equalizer_saved_band_" + band, 0));
                }
                editor.putInt(EqualizerManager.KEY_BASS,
                        shared.getInt("audio_equalizer_saved_bass", 0));
                editor.putInt(EqualizerManager.KEY_VIRTUALIZER,
                        shared.getInt("audio_equalizer_saved_virtualizer", 0));
                editor.putString(EqualizerManager.KEY_REVERB,
                        Integer.toString(shared.getInt("audio_equalizer_saved_reverb", 0))).apply();
                preset.setSummary(shared.getString("audio_equalizer_saved_name", ""));
                return true;
            }
            final int index = presetIndex(newValue.toString());
            preset.setSummary(preset.getEntries()[preset.findIndexOfValue(newValue.toString())]);
            if (index >= 0) {
                final var editor = shared.edit();
                for (int band = 0; band < PRESETS[index].length; band++) {
                    editor.putInt(EqualizerManager.KEY_GAIN + band, PRESETS[index][band]);
                }
                editor.apply();
            }
            return true;
        });
        final Preference.OnPreferenceChangeListener custom = (preference, value) -> {
            if (!"custom".equals(preset.getValue())) {
                preset.setValue("custom");
            }
            return true;
        };
        for (int band = 0; band < 5; band++) {
            ((Preference) java.util.Objects.requireNonNull(
                    findPreference(EqualizerManager.KEY_GAIN + band)))
                    .setOnPreferenceChangeListener(custom);
        }
        for (final String key : new String[]{EqualizerManager.KEY_BASS,
                EqualizerManager.KEY_VIRTUALIZER, EqualizerManager.KEY_REVERB}) {
            ((Preference) java.util.Objects.requireNonNull(findPreference(key)))
                    .setOnPreferenceChangeListener(custom);
        }
        ((Preference) java.util.Objects.requireNonNull(
                findPreference("audio_equalizer_save_custom")))
                .setOnPreferenceClickListener(preference -> {
                    final EditText name = new EditText(requireContext());
                    name.setSingleLine(true);
                    name.setInputType(InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                    name.setHint(R.string.equalizer_preset_name);
                    name.setText(shared.getString("audio_equalizer_saved_name", ""));
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.equalizer_save_preset)
                            .setView(name)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                                final String label = name.getText().toString().trim();
                                if (label.isEmpty()) {
                                    return;
                                }
                                final var editor = shared.edit()
                                        .putString("audio_equalizer_saved_name", label)
                                        .putInt("audio_equalizer_saved_bass", shared.getInt(
                                                EqualizerManager.KEY_BASS, 0))
                                        .putInt("audio_equalizer_saved_virtualizer", shared.getInt(
                                                EqualizerManager.KEY_VIRTUALIZER, 0))
                                        .putInt(
                                                "audio_equalizer_saved_reverb",
                                                Integer.parseInt(shared.getString(
                                                        EqualizerManager.KEY_REVERB, "0")));
                                for (int band = 0; band < 5; band++) {
                                    editor.putInt("audio_equalizer_saved_band_" + band,
                                            shared.getInt(EqualizerManager.KEY_GAIN + band, 0));
                                }
                                editor.apply();
                                preset.setEntries(getResources()
                                        .getStringArray(R.array.equalizer_presets));
                                preset.setEntryValues(getResources()
                                        .getStringArray(R.array.equalizer_preset_values));
                                preset.setSummary(label);
                                preset.setValue("saved");
                            })
                            .show();
                    return true;
                });
    }

    private int presetIndex(final String value) {
        switch (value) {
            case "flat":
                return 0;
            case "bass":
                return 1;
            case "classical":
                return 2;
            case "dance":
                return 3;
            case "vocal":
                return 4;
            default:
                return -1;
        }
    }

    private java.util.Set<java.util.UUID> availableEffects() {
        try {
            final AudioEffect.Descriptor[] descriptors = AudioEffect.queryEffects();
            if (descriptors == null) {
                return java.util.Collections.emptySet();
            }
            final java.util.Set<java.util.UUID> types = new java.util.HashSet<>();
            for (final AudioEffect.Descriptor descriptor : descriptors) {
                types.add(descriptor.type);
            }
            return types;
        } catch (final RuntimeException ignored) {
            return java.util.Collections.emptySet();
        }
    }

    private void setEffectAvailability(final java.util.Set<java.util.UUID> availableEffects,
                                       final java.util.UUID type, final String[] preferenceKeys) {
        if (availableEffects.contains(type)) {
            return;
        }
        for (final String key : preferenceKeys) {
            final Preference preference = findPreference(key);
            if (preference != null) {
                preference.setEnabled(false);
                preference.setSummary(R.string.equalizer_effect_unavailable);
            }
        }
    }
}
