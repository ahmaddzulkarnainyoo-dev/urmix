package com.winatra.urmix.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.winatra.urmix.MainActivity;
import com.winatra.urmix.R;
import com.winatra.urmix.databinding.FragmentMainSettingsBinding;
import com.winatra.urmix.databinding.ItemSettingsDashboardRowBinding;

public class MainSettingsFragment extends Fragment {
    public static final boolean DEBUG = MainActivity.DEBUG;

    private FragmentMainSettingsBinding binding;
    private MenuItem searchMenuItem;

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        binding = FragmentMainSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull final View view,
                              @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.settingsSearchPill.setOnClickListener(v -> {
            if (getActivity() instanceof SettingsActivity) {
                ((SettingsActivity) getActivity()).setSearchActive(true);
            }
        });

        bindDashboardRows();
    }

    @Override
    public void onResume() {
        super.onResume();
        requireActivity().setTitle(R.string.settings);
        if (binding != null) {
            bindDashboardRows();
        }
    }

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);

        // Search is handled by SettingsActivity
        inflater.inflate(R.menu.menu_settings_main_fragment, menu);
        searchMenuItem = menu.findItem(R.id.action_search);

        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).setMenuSearchItem(searchMenuItem);
        }
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            if (getActivity() instanceof SettingsActivity) {
                ((SettingsActivity) getActivity()).setSearchActive(true);
            }
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onDestroyView() {
        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).setMenuSearchItem(null);
        }
        binding = null;
        super.onDestroyView();
    }

    private void bindDashboardRows() {
        final SharedPreferences prefs =
                PreferenceManager.getDefaultSharedPreferences(requireContext());

        // Video & Audio
        final String resolution = prefs.getString(
                getString(R.string.default_resolution_key),
                getString(R.string.default_resolution_value));
        final String autoplayKey = prefs.getString(
                getString(R.string.autoplay_key),
                getString(R.string.autoplay_value));
        final String autoplayLabel = resolveArrayLabel(
                R.array.autoplay_type_key,
                R.array.autoplay_type_description,
                autoplayKey);
        configureRow(
                binding.rowVideoAudio,
                R.string.settings_category_video_audio_title,
                getString(R.string.settings_summary_video_audio, resolution, autoplayLabel),
                R.drawable.ic_headset,
                VideoAudioSettingsFragment.class.getName()
        );

        // Downloads
        final boolean askDownload = prefs.getBoolean(
                getString(R.string.downloads_storage_ask), true);
        configureRow(
                binding.rowDownloads,
                R.string.settings_category_downloads_title,
                getString(askDownload
                        ? R.string.settings_summary_downloads_ask
                        : R.string.settings_summary_downloads_auto),
                R.drawable.ic_file_download,
                DownloadSettingsFragment.class.getName()
        );

        // Appearance
        final String themeKey = prefs.getString(
                getString(R.string.theme_key),
                getString(R.string.default_theme_value));
        final String themeLabel = resolveArrayLabel(
                R.array.theme_values_list,
                R.array.theme_description_list,
                themeKey);
        configureRow(
                binding.rowAppearance,
                R.string.settings_category_appearance_title,
                getString(R.string.settings_summary_appearance, themeLabel),
                R.drawable.ic_palette,
                AppearanceSettingsFragment.class.getName()
        );

        // Content
        final String defaultLoc = getString(R.string.default_localization_key);
        final String countryCode = prefs.getString(
                getString(R.string.content_country_key), defaultLoc);
        final String languageCode = prefs.getString(
                getString(R.string.content_language_key), defaultLoc);
        final String country = resolveArrayLabel(
                R.array.country_codes, R.array.country_names, countryCode);
        final String language = resolveArrayLabel(
                R.array.language_codes, R.array.language_names, languageCode);
        configureRow(
                binding.rowContent,
                R.string.content,
                getString(R.string.settings_summary_content, country, language),
                R.drawable.ic_language,
                ContentSettingsFragment.class.getName()
        );

        // Notifications
        final boolean notifEnabled = prefs.getBoolean(
                getString(R.string.enable_streams_notifications), false);
        configureRow(
                binding.rowNotifications,
                R.string.notifications,
                getString(notifEnabled
                        ? R.string.settings_summary_notifications_on
                        : R.string.settings_summary_notifications_off),
                R.drawable.ic_notifications,
                NotificationSettingsFragment.class.getName()
        );

        // History & Cache
        final boolean watchHistory = prefs.getBoolean(
                getString(R.string.enable_watch_history_key), true);
        final boolean searchHistory = prefs.getBoolean(
                getString(R.string.enable_search_history_key), true);
        configureRow(
                binding.rowHistory,
                R.string.settings_category_history_title,
                getString((watchHistory && searchHistory)
                        ? R.string.settings_summary_history_active
                        : R.string.settings_summary_history_partial),
                R.drawable.ic_history,
                HistorySettingsFragment.class.getName()
        );

        // Backup & Restore
        configureRow(
                binding.rowBackupRestore,
                R.string.settings_category_backup_restore_title,
                getString(R.string.settings_summary_backup),
                R.drawable.ic_settings_backup_restore,
                BackupRestoreSettingsFragment.class.getName()
        );

        // Debug (only shown in debug builds)
        if (DEBUG) {
            binding.groupAdvancedContainer.setVisibility(View.VISIBLE);
            configureRow(
                    binding.rowDebug,
                    R.string.settings_category_debug_title,
                    getString(R.string.settings_summary_debug),
                    R.drawable.ic_bug_report,
                    DebugSettingsFragment.class.getName()
            );
        } else {
            binding.groupAdvancedContainer.setVisibility(View.GONE);
        }
    }

    private void configureRow(@NonNull final ItemSettingsDashboardRowBinding row,
                              @StringRes final int titleRes,
                              @NonNull final String summary,
                              @DrawableRes final int iconRes,
                              @NonNull final String fragmentClassName) {
        row.rowTitle.setText(titleRes);
        row.rowSummary.setText(summary);
        row.rowIcon.setImageResource(iconRes);
        row.getRoot().setOnClickListener(v -> {
            if (getActivity() instanceof SettingsActivity) {
                ((SettingsActivity) getActivity()).openSettingsFragment(fragmentClassName);
            }
        });
    }

    @NonNull
    private String resolveArrayLabel(final int keysArrayRes,
                                     final int labelsArrayRes,
                                     @NonNull final String targetKey) {
        final String[] keys = getResources().getStringArray(keysArrayRes);
        final String[] labels = getResources().getStringArray(labelsArrayRes);
        for (int i = 0; i < Math.min(keys.length, labels.length); i++) {
            if (keys[i].equals(targetKey)) {
                return labels[i];
            }
        }
        return targetKey;
    }
}
