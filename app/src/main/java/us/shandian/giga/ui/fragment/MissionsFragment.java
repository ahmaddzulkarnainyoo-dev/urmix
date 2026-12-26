package us.shandian.giga.ui.fragment;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.os.StatFs;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SearchView;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.nononsenseapps.filepicker.Utils;
import com.winatra.urmix.R;
import com.winatra.urmix.database.stream.model.StreamEntity;
import com.winatra.urmix.local.dialog.PlaylistAppendDialog;
import com.winatra.urmix.settings.NewPipeSettings;
import com.winatra.urmix.streams.io.NoFileManagerSafeGuard;
import com.winatra.urmix.streams.io.StoredFileHelper;
import com.winatra.urmix.util.FilePickerActivityHelper;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.SparseItemUtil;
import com.winatra.urmix.util.image.CoilHelper;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.Mission;
import us.shandian.giga.service.DownloadManager;
import us.shandian.giga.service.DownloadManagerService;
import us.shandian.giga.service.DownloadManagerService.DownloadManagerBinder;
import us.shandian.giga.ui.adapter.MissionAdapter;
import us.shandian.giga.ui.common.OfflineDownloadPlayer;
import us.shandian.giga.util.Utility;

public class MissionsFragment extends Fragment implements
        MissionAdapter.AdapterCallbacks,
        OfflineDownloadPlayer.Listener {

    private static final String TAG = "MissionsFragment";

    private SharedPreferences mPrefs;

    private RecyclerView mList;
    private View mEmpty;
    private View mEmptyCta;
    private TextView mFilterAll;
    private TextView mFilterAudio;
    private TextView mFilterVideo;

    private View mStorageContainer;
    private TextView mStorageUsedText;
    private TextView mStorageFreeText;
    private ProgressBar mStorageProgressBar;

    private View mPlaybackActionsRow;
    private View mBtnPlayAll;
    private View mBtnShuffle;

    private View mCountSortRow;
    private TextView mFileCountText;
    private View mSortSelector;
    private TextView mSortLabel;

    private View mSelectionToolbar;
    private View mSelectionClose;
    private TextView mSelectionCount;
    private TextView mSelectionSelectAll;
    private View mSelectionBottomBar;
    private View mSelectionToPlaylist;
    private View mSelectionShare;
    private View mSelectionDelete;
    private TextView mSelectionDeleteLabel;

    private View mMiniPlayerContainer;
    private ImageView mMiniPlayerThumb;
    private ImageView mMiniPlayerFallbackIcon;
    private TextView mMiniPlayerTitle;
    private ImageView mMiniPlayerPlayPause;

    private MissionAdapter mAdapter;
    private OfflineDownloadPlayer mOfflinePlayer;
    private Context mContext;

    private DownloadManagerBinder mBinder;
    private boolean mForceUpdate;

    private DownloadMission unsafeMissionTarget = null;
    private final ActivityResultLauncher<Intent> requestDownloadSaveAsLauncher =
            registerForActivityResult(new StartActivityForResult(), this::requestDownloadSaveAsResult);

    private final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mBinder = (DownloadManagerBinder) binder;
            mBinder.clearDownloadNotifications();

            mAdapter = new MissionAdapter(mContext, mBinder.getDownloadManager(), mEmpty, getView());
            mAdapter.setRecover(MissionsFragment.this::recoverMission);
            mAdapter.setCallbacks(MissionsFragment.this);

            mBinder.addMissionEventListener(mAdapter);
            mBinder.enableNotifications(false);

            mList.setLayoutManager(new LinearLayoutManager(getActivity()));
            mList.setAdapter(mAdapter);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
        }
    };

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.missions, container, false);

        mPrefs = PreferenceManager.getDefaultSharedPreferences(requireActivity());
        mOfflinePlayer = new OfflineDownloadPlayer(requireContext(), this);

        mContext.bindService(new Intent(mContext, DownloadManagerService.class), mConnection, Context.BIND_AUTO_CREATE);

        mEmpty = v.findViewById(R.id.list_empty_view);
        mEmptyCta = v.findViewById(R.id.download_empty_cta);
        mList = v.findViewById(R.id.mission_recycler);
        mFilterAll = v.findViewById(R.id.filter_all);
        mFilterAudio = v.findViewById(R.id.filter_audio);
        mFilterVideo = v.findViewById(R.id.filter_video);

        mStorageContainer = v.findViewById(R.id.storage_info_container);
        mStorageUsedText = v.findViewById(R.id.storage_used_text);
        mStorageFreeText = v.findViewById(R.id.storage_free_text);
        mStorageProgressBar = v.findViewById(R.id.storage_progress_bar);

        mPlaybackActionsRow = v.findViewById(R.id.playback_actions_row);
        mBtnPlayAll = v.findViewById(R.id.btn_play_all);
        mBtnShuffle = v.findViewById(R.id.btn_shuffle);

        mCountSortRow = v.findViewById(R.id.count_sort_row);
        mFileCountText = v.findViewById(R.id.file_count_text);
        mSortSelector = v.findViewById(R.id.sort_selector);
        mSortLabel = v.findViewById(R.id.sort_label);

        mSelectionToolbar = v.findViewById(R.id.selection_toolbar);
        mSelectionClose = v.findViewById(R.id.selection_close);
        mSelectionCount = v.findViewById(R.id.selection_count);
        mSelectionSelectAll = v.findViewById(R.id.selection_select_all);
        mSelectionBottomBar = v.findViewById(R.id.selection_bottom_bar);
        mSelectionToPlaylist = v.findViewById(R.id.selection_to_playlist);
        mSelectionShare = v.findViewById(R.id.selection_share);
        mSelectionDelete = v.findViewById(R.id.selection_delete);
        mSelectionDeleteLabel = v.findViewById(R.id.selection_delete_label);

        mMiniPlayerContainer = v.findViewById(R.id.mini_player_container);
        mMiniPlayerThumb = v.findViewById(R.id.mini_player_thumb);
        mMiniPlayerFallbackIcon = v.findViewById(R.id.mini_player_fallback_icon);
        mMiniPlayerTitle = v.findViewById(R.id.mini_player_title);
        mMiniPlayerPlayPause = v.findViewById(R.id.mini_player_play_pause);

        setupFilterPills();
        setupActions();
        setupSelectionControls();
        setupMiniPlayer();

        setHasOptionsMenu(true);
        return v;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        mContext = context;
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onAttach(@NonNull Activity activity) {
        super.onAttach(activity);
        mContext = activity;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mOfflinePlayer != null) {
            mOfflinePlayer.release();
        }
        if (mBinder == null || mAdapter == null) return;

        mBinder.removeMissionEventListener(mAdapter);
        mBinder.enableNotifications(true);
        mContext.unbindService(mConnection);
        mAdapter.onDestroy();

        mBinder = null;
        mAdapter = null;
    }

    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        MenuItem searchItem = menu.findItem(R.id.action_search);
        if (searchItem != null && searchItem.getActionView() instanceof SearchView) {
            SearchView searchView = (SearchView) searchItem.getActionView();
            searchView.setQueryHint(getString(R.string.download_search_hint));
            searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                @Override
                public boolean onQueryTextSubmit(String query) {
                    if (mAdapter != null) mAdapter.setSearchQuery(query);
                    return true;
                }

                @Override
                public boolean onQueryTextChange(String newText) {
                    if (mAdapter != null) mAdapter.setSearchQuery(newText);
                    return true;
                }
            });
        }
    }

    @Override
    public void onPrepareOptionsMenu(@NonNull Menu menu) {
        MenuItem wifiOnly = menu.findItem(R.id.wifi_only);
        if (wifiOnly != null) {
            boolean checked = mPrefs.getBoolean(getString(R.string.downloads_cross_network), false);
            wifiOnly.setChecked(checked);
        }
        super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.wifi_only) {
            boolean next = !item.isChecked();
            item.setChecked(next);
            mPrefs.edit().putBoolean(getString(R.string.downloads_cross_network), next).apply();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public boolean handleBackPressed() {
        if (mAdapter != null && mAdapter.isSelectionMode()) {
            mAdapter.exitSelectionMode();
            return true;
        }
        return false;
    }

    private void setupFilterPills() {
        mFilterAll.setOnClickListener(v -> {
            selectFilterPill(mFilterAll);
            if (mAdapter != null) mAdapter.setFilterType(MissionAdapter.FilterType.ALL);
        });
        mFilterAudio.setOnClickListener(v -> {
            selectFilterPill(mFilterAudio);
            if (mAdapter != null) mAdapter.setFilterType(MissionAdapter.FilterType.AUDIO);
        });
        mFilterVideo.setOnClickListener(v -> {
            selectFilterPill(mFilterVideo);
            if (mAdapter != null) mAdapter.setFilterType(MissionAdapter.FilterType.VIDEO);
        });
    }

    private void selectFilterPill(@NonNull TextView selected) {
        TextView[] pills = {mFilterAll, mFilterAudio, mFilterVideo};
        for (TextView pill : pills) {
            if (pill == null) continue;
            boolean isSelected = pill == selected;
            pill.setBackgroundResource(isSelected ? R.drawable.bg_home_pill_primary : R.drawable.bg_home_pill);
            pill.setTextColor(requireContext().getColor(
                    isSelected ? R.color.urmix_home_text_title : R.color.urmix_home_text_muted));
        }
    }

    private void setupActions() {
        if (mEmptyCta != null) {
            mEmptyCta.setOnClickListener(v -> NavigationHelper.openSearch(requireContext(), 0, ""));
        }

        mBtnPlayAll.setOnClickListener(v -> {
            if (mAdapter == null) return;
            List<FinishedMission> playable = filterPlayableAudio(mAdapter.getVisibleFinished());
            if (playable.isEmpty()) {
                List<FinishedMission> all = mAdapter.getVisibleFinished();
                if (!all.isEmpty()) mAdapter.viewWithFileProvider(all.get(0));
                return;
            }
            mOfflinePlayer.playAll(playable);
        });

        mBtnShuffle.setOnClickListener(v -> {
            if (mAdapter == null) return;
            List<FinishedMission> playable = filterPlayableAudio(mAdapter.getVisibleFinished());
            if (playable.isEmpty()) {
                List<FinishedMission> all = mAdapter.getVisibleFinished();
                if (!all.isEmpty()) mAdapter.viewWithFileProvider(all.get(0));
                return;
            }
            mOfflinePlayer.playShuffled(playable);
        });

        mSortSelector.setOnClickListener(v -> showSortMenu());
    }

    private void showSortMenu() {
        PopupMenu popup = new PopupMenu(requireContext(), mSortSelector);
        popup.getMenu().add(0, 0, 0, R.string.download_sort_newest);
        popup.getMenu().add(0, 1, 1, R.string.download_sort_oldest);
        popup.getMenu().add(0, 2, 2, R.string.download_sort_name);
        popup.getMenu().add(0, 3, 3, R.string.download_sort_size);
        popup.setOnMenuItemClickListener(item -> {
            if (mAdapter == null) return false;
            switch (item.getItemId()) {
                case 0:
                    mSortLabel.setText(R.string.download_sort_newest);
                    mAdapter.setSortType(MissionAdapter.SortType.NEWEST);
                    return true;
                case 1:
                    mSortLabel.setText(R.string.download_sort_oldest);
                    mAdapter.setSortType(MissionAdapter.SortType.OLDEST);
                    return true;
                case 2:
                    mSortLabel.setText(R.string.download_sort_name);
                    mAdapter.setSortType(MissionAdapter.SortType.NAME_AZ);
                    return true;
                case 3:
                    mSortLabel.setText(R.string.download_sort_size);
                    mAdapter.setSortType(MissionAdapter.SortType.SIZE_DESC);
                    return true;
                default:
                    return false;
            }
        });
        popup.show();
    }

    private void setupSelectionControls() {
        mSelectionClose.setOnClickListener(v -> {
            if (mAdapter != null) mAdapter.exitSelectionMode();
        });
        mSelectionSelectAll.setOnClickListener(v -> {
            if (mAdapter != null) mAdapter.toggleSelectAll();
        });
        mSelectionToPlaylist.setOnClickListener(v -> {
            if (mAdapter == null) return;
            List<FinishedMission> selected = mAdapter.getSelectedMissions();
            List<StreamEntity> entities = new ArrayList<>();
            for (FinishedMission fm : selected) {
                StreamEntity entity = toStreamEntity(fm);
                if (entity != null) entities.add(entity);
            }
            if (entities.isEmpty()) {
                Toast.makeText(mContext, R.string.download_no_source_playlist, Toast.LENGTH_SHORT).show();
                return;
            }
            mAdapter.exitSelectionMode();
            PlaylistAppendDialog.newInstance(entities).show(getParentFragmentManager(), "PlaylistAppendDialog");
        });
        mSelectionShare.setOnClickListener(v -> {
            if (mAdapter != null) mAdapter.shareSelectedMissions();
        });
        mSelectionDelete.setOnClickListener(v -> {
            if (mAdapter != null) mAdapter.deleteSelectedMissions();
        });
    }

    private void setupMiniPlayer() {
        mMiniPlayerPlayPause.setOnClickListener(v -> {
            if (mOfflinePlayer != null) mOfflinePlayer.togglePlayPause();
        });
    }

    @NonNull
    private List<FinishedMission> filterPlayableAudio(@NonNull List<FinishedMission> items) {
        List<FinishedMission> out = new ArrayList<>();
        for (FinishedMission fm : items) {
            Utility.FileType type = Utility.getFileType(fm.kind,
                    fm.storage != null ? fm.storage.getName() : "");
            if (type == Utility.FileType.MUSIC) {
                out.add(fm);
            }
        }
        return out.isEmpty() ? items : out;
    }

    @Nullable
    private StreamEntity toStreamEntity(@NonNull Mission mission) {
        if (TextUtils.isEmpty(mission.source)) return null;
        int serviceId = 0;
        try {
            serviceId = NewPipe.getServiceByUrl(mission.source).getServiceId();
        } catch (Exception ignored) {
        }
        StreamType streamType = mission.kind == 'a' ? StreamType.AUDIO_STREAM : StreamType.VIDEO_STREAM;
        String title = MissionAdapter.getDisplayTitle(mission);
        String uploader = !TextUtils.isEmpty(mission.uploader) ? mission.uploader : "";
        return new StreamEntity(
                0L,
                serviceId,
                mission.source,
                title,
                streamType,
                mission.duration,
                uploader,
                null,
                mission.thumbnailUrl,
                null,
                null,
                null,
                null
        );
    }

    private void updateStorageInfo(long usedBytes) {
        long freeBytes = 0;
        try {
            File target = requireContext().getExternalFilesDir(null);
            if (target == null) target = Environment.getDataDirectory();
            StatFs stat = new StatFs(target.getAbsolutePath());
            freeBytes = stat.getAvailableBytes();
        } catch (Exception ignored) {
        }

        mStorageUsedText.setText(getString(R.string.download_storage_used, Utility.formatBytes(usedBytes)));
        mStorageFreeText.setText(getString(R.string.download_storage_free, Utility.formatBytes(freeBytes)));

        long total = usedBytes + freeBytes;
        int progress = total > 0 ? (int) Math.max(10, Math.min(1000, (usedBytes * 1000L) / total)) : 0;
        mStorageProgressBar.setProgress(usedBytes > 0 ? progress : 0);
    }

    @Override
    public void onSelectionChanged(int count, long totalBytes, boolean allSelected) {
        boolean inSelection = mAdapter != null && mAdapter.isSelectionMode();
        mSelectionToolbar.setVisibility(inSelection ? View.VISIBLE : View.GONE);
        mSelectionBottomBar.setVisibility(inSelection ? View.VISIBLE : View.GONE);

        if (inSelection) {
            mSelectionCount.setText(getString(R.string.download_selected_count, count));
            mSelectionSelectAll.setText(allSelected ? R.string.download_deselect_all : R.string.download_select_all);
            mSelectionDeleteLabel.setText(getString(R.string.download_action_delete_size, Utility.formatBytes(totalBytes)));
            mMiniPlayerContainer.setVisibility(View.GONE);
        } else if (mOfflinePlayer != null && mOfflinePlayer.getCurrentMission() != null) {
            mMiniPlayerContainer.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onPlayFinishedMission(@NonNull FinishedMission mission, @NonNull List<FinishedMission> visibleFinished) {
        Utility.FileType type = Utility.getFileType(mission.kind,
                mission.storage != null ? mission.storage.getName() : "");
        if (type == Utility.FileType.VIDEO) {
            if (mAdapter != null) mAdapter.viewWithFileProvider(mission);
        } else {
            mOfflinePlayer.playSingle(mission, filterPlayableAudio(visibleFinished));
        }
    }

    @Override
    public void onPlayNextMission(@NonNull FinishedMission mission) {
        mOfflinePlayer.addNext(mission);
        Toast.makeText(mContext, R.string.download_added_play_next, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onEnqueueMission(@NonNull FinishedMission mission) {
        mOfflinePlayer.addToQueue(mission);
        Toast.makeText(mContext, R.string.download_added_to_queue, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onViewArtist(@NonNull FinishedMission mission) {
        if (TextUtils.isEmpty(mission.source)) {
            return;
        }
        try {
            int serviceId = NewPipe.getServiceByUrl(mission.source).getServiceId();
            SparseItemUtil.fetchStreamInfoAndSaveToDatabase(
                    requireContext(), serviceId, mission.source, info -> {
                        if (!isAdded()) return;
                        if (!TextUtils.isEmpty(info.getUploaderUrl())) {
                            NavigationHelper.openChannelFragment(
                                    getParentFragmentManager(),
                                    info.getServiceId(),
                                    info.getUploaderUrl(),
                                    info.getUploaderName());
                        }
                    });
        } catch (Exception ignored) {
            Toast.makeText(mContext, R.string.general_error, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onAddToPlaylist(@NonNull Mission mission) {
        StreamEntity entity = toStreamEntity(mission);
        if (entity == null) {
            Toast.makeText(mContext, R.string.download_no_source_playlist, Toast.LENGTH_SHORT).show();
            return;
        }
        List<StreamEntity> list = new ArrayList<>(1);
        list.add(entity);
        PlaylistAppendDialog.newInstance(list).show(getParentFragmentManager(), "PlaylistAppendDialog");
    }

    @Override
    public void onStateUpdated(int visibleFinishedCount, int totalItemCount, long totalUsedBytes) {
        updateStorageInfo(totalUsedBytes);
        boolean hasFinished = visibleFinishedCount > 0;
        boolean hasAny = totalItemCount > 0;

        mPlaybackActionsRow.setVisibility(hasFinished ? View.VISIBLE : View.GONE);
        mCountSortRow.setVisibility(hasAny ? View.VISIBLE : View.GONE);
        mStorageContainer.setVisibility(hasAny || totalUsedBytes > 0 ? View.VISIBLE : View.GONE);

        if (hasAny) {
            mFileCountText.setText(getResources().getQuantityString(
                    R.plurals.download_file_count, totalItemCount, totalItemCount));
        }
    }

    @Override
    public void onPlaybackStateChanged(@Nullable FinishedMission current, boolean isPlaying) {
        if (!isAdded()) return;
        if (current == null || (mAdapter != null && mAdapter.isSelectionMode())) {
            mMiniPlayerContainer.setVisibility(View.GONE);
            return;
        }
        mMiniPlayerContainer.setVisibility(View.VISIBLE);
        mMiniPlayerTitle.setText(MissionAdapter.getDisplayTitle(current));
        mMiniPlayerPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play_arrow);

        if (!TextUtils.isEmpty(current.thumbnailUrl)) {
            mMiniPlayerThumb.setVisibility(View.VISIBLE);
            mMiniPlayerFallbackIcon.setVisibility(View.GONE);
            CoilHelper.INSTANCE.loadThumbnail(mMiniPlayerThumb, current.thumbnailUrl);
        } else {
            mMiniPlayerThumb.setVisibility(View.GONE);
            mMiniPlayerFallbackIcon.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onPlaybackError(@NonNull FinishedMission mission) {
        if (!isAdded()) return;
        Toast.makeText(mContext, R.string.missing_file, Toast.LENGTH_SHORT).show();
    }

    private void recoverMission(@NonNull DownloadMission mission) {
        unsafeMissionTarget = mission;

        final Uri initialPath;
        if (NewPipeSettings.useStorageAccessFramework(mContext)) {
            initialPath = null;
        } else {
            final File initialSavePath;
            if (DownloadManager.TAG_AUDIO.equals(mission.storage.getType())) {
                initialSavePath = NewPipeSettings.getDir(Environment.DIRECTORY_MUSIC);
            } else {
                initialSavePath = NewPipeSettings.getDir(Environment.DIRECTORY_MOVIES);
            }
            initialPath = Uri.parse(initialSavePath.getAbsolutePath());
        }

        NoFileManagerSafeGuard.launchSafe(
                requestDownloadSaveAsLauncher,
                StoredFileHelper.getNewPicker(mContext, mission.storage.getName(),
                        mission.storage.getType(), initialPath),
                TAG,
                mContext
        );
    }

    @Override
    public void onResume() {
        super.onResume();

        if (mAdapter != null) {
            mAdapter.onResume();
            if (mForceUpdate) {
                mForceUpdate = false;
                mAdapter.forceUpdate();
            }
            mBinder.addMissionEventListener(mAdapter);
        }
        if (mBinder != null) mBinder.enableNotifications(false);
    }

    @Override
    public void onPause() {
        super.onPause();

        if (mAdapter != null) {
            mForceUpdate = true;
            mBinder.removeMissionEventListener(mAdapter);
            mAdapter.onPaused();
        }
        if (mBinder != null) mBinder.enableNotifications(true);
    }

    private void requestDownloadSaveAsResult(final ActivityResult result) {
        if (result.getResultCode() != Activity.RESULT_OK) {
            return;
        }
        if (unsafeMissionTarget == null || result.getData() == null) {
            return;
        }
        try {
            Uri fileUri = result.getData().getData();
            if (fileUri.getAuthority() != null && FilePickerActivityHelper.isOwnFileUri(mContext, fileUri)) {
                fileUri = Uri.fromFile(Utils.getFileForUri(fileUri));
            }
            String tag = unsafeMissionTarget.storage.getTag();
            unsafeMissionTarget.storage = new StoredFileHelper(mContext, null, fileUri, tag);
            mAdapter.recoverMission(unsafeMissionTarget);
        } catch (IOException e) {
            Toast.makeText(mContext, R.string.general_error, Toast.LENGTH_LONG).show();
        }
    }
}
