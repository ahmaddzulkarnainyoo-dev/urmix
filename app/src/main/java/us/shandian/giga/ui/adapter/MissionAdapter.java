package us.shandian.giga.ui.adapter;

import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static android.content.Intent.FLAG_GRANT_PREFIX_URI_PERMISSION;
import static android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION;
import static android.content.Intent.createChooser;
import static us.shandian.giga.get.DownloadMission.ERROR_CONNECT_HOST;
import static us.shandian.giga.get.DownloadMission.ERROR_FILE_CREATION;
import static us.shandian.giga.get.DownloadMission.ERROR_HTTP_NO_CONTENT;
import static us.shandian.giga.get.DownloadMission.ERROR_INSUFFICIENT_STORAGE;
import static us.shandian.giga.get.DownloadMission.ERROR_NOTHING;
import static us.shandian.giga.get.DownloadMission.ERROR_PATH_CREATION;
import static us.shandian.giga.get.DownloadMission.ERROR_PERMISSION_DENIED;
import static us.shandian.giga.get.DownloadMission.ERROR_POSTPROCESSING;
import static us.shandian.giga.get.DownloadMission.ERROR_POSTPROCESSING_HOLD;
import static us.shandian.giga.get.DownloadMission.ERROR_POSTPROCESSING_STOPPED;
import static us.shandian.giga.get.DownloadMission.ERROR_PROGRESS_LOST;
import static us.shandian.giga.get.DownloadMission.ERROR_RESOURCE_GONE;
import static us.shandian.giga.get.DownloadMission.ERROR_SSL_EXCEPTION;
import static us.shandian.giga.get.DownloadMission.ERROR_TIMEOUT;
import static us.shandian.giga.get.DownloadMission.ERROR_UNKNOWN_EXCEPTION;
import static us.shandian.giga.get.DownloadMission.ERROR_UNKNOWN_HOST;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.text.TextUtils;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.os.HandlerCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.RecyclerView.Adapter;
import androidx.recyclerview.widget.RecyclerView.ViewHolder;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.winatra.urmix.BuildConfig;
import com.winatra.urmix.R;
import com.winatra.urmix.error.ErrorInfo;
import com.winatra.urmix.error.ErrorUtil;
import com.winatra.urmix.error.UserAction;
import com.winatra.urmix.streams.io.StoredFileHelper;
import com.winatra.urmix.util.Localization;
import com.winatra.urmix.util.external_communication.ShareUtils;
import com.winatra.urmix.util.image.CoilHelper;

import org.schabi.newpipe.extractor.NewPipe;

import java.io.File;
import java.net.URI;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.Mission;
import us.shandian.giga.get.MissionRecoveryInfo;
import us.shandian.giga.service.DownloadManager;
import us.shandian.giga.service.DownloadManagerService;
import us.shandian.giga.ui.common.Deleter;
import us.shandian.giga.util.Utility;

public class MissionAdapter extends Adapter<ViewHolder> implements Handler.Callback {
    private static final String TAG = "MissionAdapter";
    private static final String DEFAULT_MIME_TYPE = "*/*";
    private static final String PREFS_LIKED = "urmix_liked_downloads";
    private static final String UPDATER = "updater";

    public static final int VIEW_TYPE_HEADER = 1;
    public static final int VIEW_TYPE_ITEM = 0;

    public enum FilterType {
        ALL, AUDIO, VIDEO
    }

    public enum SortType {
        NEWEST, OLDEST, NAME_AZ, SIZE_DESC
    }

    public interface AdapterCallbacks {
        void onSelectionChanged(int count, long totalBytes, boolean allSelected);
        void onPlayFinishedMission(@NonNull FinishedMission mission, @NonNull List<FinishedMission> visibleFinished);
        void onPlayNextMission(@NonNull FinishedMission mission);
        void onEnqueueMission(@NonNull FinishedMission mission);
        void onAddToPlaylist(@NonNull Mission mission);
        void onViewArtist(@NonNull FinishedMission mission);
        void onStateUpdated(int visibleFinishedCount, int totalItemCount, long totalUsedBytes);
    }

    private static class DisplayRow {
        final boolean isHeader;
        final String headerTitle;
        final String headerActionText;
        final Runnable headerAction;
        final Mission mission;

        DisplayRow(String headerTitle, String headerActionText, Runnable headerAction) {
            this.isHeader = true;
            this.headerTitle = headerTitle;
            this.headerActionText = headerActionText;
            this.headerAction = headerAction;
            this.mission = null;
        }

        DisplayRow(Mission mission) {
            this.isHeader = false;
            this.headerTitle = null;
            this.headerActionText = null;
            this.headerAction = null;
            this.mission = mission;
        }
    }

    private final Context mContext;
    private final LayoutInflater mInflater;
    private final DownloadManager mDownloadManager;
    private final Deleter mDeleter;
    private final DownloadManager.MissionIterator mIterator;
    private final ArrayList<ViewHolderItem> mPendingDownloadsItems = new ArrayList<>();
    private final Handler mHandler;
    private final View mEmptyMessage;
    private final SharedPreferences mLikedPrefs;

    private RecoverHelper mRecover;
    private AdapterCallbacks mCallbacks;

    private final List<DisplayRow> mRows = new ArrayList<>();
    private final List<FinishedMission> mVisibleFinished = new ArrayList<>();
    private final Set<Mission> mSelectedMissions = new HashSet<>();

    private FilterType mFilterType = FilterType.ALL;
    private SortType mSortType = SortType.NEWEST;
    private String mSearchQuery = "";
    private boolean mSelectionMode = false;

    public MissionAdapter(Context context, @NonNull DownloadManager downloadManager, View emptyMessage, View root) {
        mContext = context;
        mDownloadManager = downloadManager;
        mInflater = LayoutInflater.from(mContext);
        mHandler = new Handler(context.getMainLooper());
        mEmptyMessage = emptyMessage;
        mIterator = downloadManager.getIterator();
        mDeleter = new Deleter(root, mContext, this, mDownloadManager, mIterator, mHandler);
        mLikedPrefs = context.getSharedPreferences(PREFS_LIKED, Context.MODE_PRIVATE);

        rebuildRows();
        onResume();
    }

    public void setCallbacks(@Nullable AdapterCallbacks callbacks) {
        mCallbacks = callbacks;
        notifyStateCounts();
    }

    public void setRecover(@NonNull RecoverHelper callback) {
        mRecover = callback;
    }

    public void setFilterType(@NonNull FilterType filterType) {
        if (mFilterType == filterType) return;
        mFilterType = filterType;
        rebuildRows();
    }

    public void setSortType(@NonNull SortType sortType) {
        if (mSortType == sortType) return;
        mSortType = sortType;
        rebuildRows();
    }

    public void setSearchQuery(@Nullable String query) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (mSearchQuery.equals(normalized)) return;
        mSearchQuery = normalized;
        rebuildRows();
    }

    public boolean isSelectionMode() {
        return mSelectionMode;
    }

    public void exitSelectionMode() {
        if (!mSelectionMode) return;
        mSelectionMode = false;
        mSelectedMissions.clear();
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    public void toggleSelectAll() {
        if (!mSelectionMode) return;
        if (mSelectedMissions.size() >= mVisibleFinished.size() && !mVisibleFinished.isEmpty()) {
            mSelectedMissions.clear();
        } else {
            mSelectedMissions.clear();
            mSelectedMissions.addAll(mVisibleFinished);
        }
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    public List<FinishedMission> getSelectedMissions() {
        return new ArrayList<>(mSelectedMissions.size()) {{
            for (FinishedMission fm : mVisibleFinished) {
                if (mSelectedMissions.contains(fm)) add(fm);
            }
        }};
    }

    public void deleteSelectedMissions() {
        if (mSelectedMissions.isEmpty()) return;
        List<Mission> toDelete = new ArrayList<>(mSelectedMissions);
        exitSelectionMode();
        mDeleter.appendAll(toDelete, true);
        applyChanges();
    }

    public void shareSelectedMissions() {
        List<FinishedMission> selected = getSelectedMissions();
        if (selected.isEmpty()) return;
        if (selected.size() == 1) {
            shareFile(selected.get(0));
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        for (FinishedMission fm : selected) {
            if (fm.storage != null && fm.storage.existsAsFile()) {
                uris.add(resolveShareableUri(fm));
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(mContext, R.string.missing_file, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent shareIntent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        shareIntent.setType("*/*");
        shareIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        shareIntent.addFlags(FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = createChooser(shareIntent, null);
        chooser.addFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_GRANT_READ_URI_PERMISSION);
        mContext.startActivity(chooser);
    }

    public List<FinishedMission> getVisibleFinished() {
        return new ArrayList<>(mVisibleFinished);
    }

    private void enterSelectionMode(@NonNull FinishedMission initial) {
        mSelectionMode = true;
        mSelectedMissions.clear();
        mSelectedMissions.add(initial);
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    private void toggleSelection(@NonNull FinishedMission mission) {
        if (mSelectedMissions.contains(mission)) {
            mSelectedMissions.remove(mission);
            if (mSelectedMissions.isEmpty()) {
                exitSelectionMode();
                return;
            }
        } else {
            mSelectedMissions.add(mission);
        }
        notifyDataSetChanged();
        notifySelectionChanged();
    }

    private void notifySelectionChanged() {
        if (mCallbacks == null) return;
        long totalBytes = 0;
        for (Mission m : mSelectedMissions) {
            totalBytes += Math.max(0, m.length);
        }
        boolean allSelected = !mVisibleFinished.isEmpty() && mSelectedMissions.size() >= mVisibleFinished.size();
        mCallbacks.onSelectionChanged(mSelectedMissions.size(), totalBytes, allSelected);
    }

    private void rebuildRows() {
        mRows.clear();
        mVisibleFinished.clear();
        mPendingDownloadsItems.clear();

        List<DownloadMission> activeList = new ArrayList<>();
        List<DownloadMission> failedList = new ArrayList<>();
        List<FinishedMission> finishedList = new ArrayList<>();

        long totalUsedBytes = 0;
        int count = mIterator.getOldListSize();
        for (int i = 0; i < count; i++) {
            DownloadManager.MissionItem item = mIterator.getItem(i);
            if (item.mission == null) continue;
            if (item.mission instanceof FinishedMission) {
                totalUsedBytes += Math.max(0, item.mission.length);
            }
            if (!matchesFilterAndSearch(item.mission)) continue;

            if (item.mission instanceof DownloadMission) {
                DownloadMission dm = (DownloadMission) item.mission;
                if (dm.hasInvalidStorage() || dm.errCode != ERROR_NOTHING) {
                    failedList.add(dm);
                } else {
                    activeList.add(dm);
                }
            } else if (item.mission instanceof FinishedMission) {
                finishedList.add((FinishedMission) item.mission);
            }
        }

        sortFinishedList(finishedList);
        mVisibleFinished.addAll(finishedList);

        if (!activeList.isEmpty()) {
            boolean anyRunning = false;
            for (DownloadMission dm : activeList) {
                if (dm.running) {
                    anyRunning = true;
                    break;
                }
            }
            String header = mContext.getString(R.string.download_section_active, activeList.size());
            String actionLabel = mContext.getString(anyRunning ? R.string.download_pause_all : R.string.download_resume_all);
            final boolean shouldPause = anyRunning;
            mRows.add(new DisplayRow(header, actionLabel, () -> {
                if (shouldPause) {
                    mDownloadManager.pauseAllMissions(false);
                } else {
                    mDownloadManager.startAllMissions();
                }
                applyChanges();
            }));
            for (DownloadMission dm : activeList) {
                mRows.add(new DisplayRow(dm));
            }
        }

        if (!failedList.isEmpty()) {
            mRows.add(new DisplayRow(mContext.getString(R.string.download_section_failed), null, null));
            for (DownloadMission dm : failedList) {
                mRows.add(new DisplayRow(dm));
            }
        }

        if (!finishedList.isEmpty()) {
            if (!activeList.isEmpty() || !failedList.isEmpty()) {
                mRows.add(new DisplayRow(mContext.getString(R.string.download_section_finished), null, null));
            }
            for (FinishedMission fm : finishedList) {
                mRows.add(new DisplayRow(fm));
            }
        }

        notifyDataSetChanged();
        checkEmptyMessageVisibility();
        notifyStateCounts(totalUsedBytes);
    }

    private boolean matchesFilterAndSearch(@NonNull Mission mission) {
        if (mFilterType != FilterType.ALL) {
            Utility.FileType type = Utility.getFileType(mission.kind,
                    mission.storage != null ? mission.storage.getName() : "");
            if (mFilterType == FilterType.AUDIO && type != Utility.FileType.MUSIC) return false;
            if (mFilterType == FilterType.VIDEO && type != Utility.FileType.VIDEO) return false;
        }
        if (!mSearchQuery.isEmpty()) {
            String title = getDisplayTitle(mission).toLowerCase(Locale.ROOT);
            String artist = mission.uploader != null ? mission.uploader.toLowerCase(Locale.ROOT) : "";
            String fileName = mission.storage != null && mission.storage.getName() != null
                    ? mission.storage.getName().toLowerCase(Locale.ROOT) : "";
            return title.contains(mSearchQuery) || artist.contains(mSearchQuery) || fileName.contains(mSearchQuery);
        }
        return true;
    }

    private void sortFinishedList(@NonNull List<FinishedMission> list) {
        Comparator<FinishedMission> comparator;
        switch (mSortType) {
            case OLDEST:
                comparator = (a, b) -> Long.compare(a.timestamp, b.timestamp);
                break;
            case NAME_AZ:
                comparator = (a, b) -> getDisplayTitle(a).compareToIgnoreCase(getDisplayTitle(b));
                break;
            case SIZE_DESC:
                comparator = (a, b) -> Long.compare(b.length, a.length);
                break;
            case NEWEST:
            default:
                comparator = (a, b) -> Long.compare(b.timestamp, a.timestamp);
                break;
        }
        Collections.sort(list, comparator);
    }

    private void notifyStateCounts() {
        long totalUsedBytes = 0;
        int count = mIterator.getOldListSize();
        for (int i = 0; i < count; i++) {
            Mission m = mIterator.getItem(i).mission;
            if (m instanceof FinishedMission) {
                totalUsedBytes += Math.max(0, m.length);
            }
        }
        notifyStateCounts(totalUsedBytes);
    }

    private void notifyStateCounts(long totalUsedBytes) {
        if (mCallbacks != null) {
            int totalItems = 0;
            for (DisplayRow row : mRows) {
                if (!row.isHeader) totalItems++;
            }
            mCallbacks.onStateUpdated(mVisibleFinished.size(), totalItems, totalUsedBytes);
        }
    }

    @Override
    @NonNull
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == VIEW_TYPE_HEADER) {
            return new ViewHolderHeader(mInflater.inflate(R.layout.missions_header, parent, false));
        }
        return new ViewHolderItem(mInflater.inflate(R.layout.mission_item_linear, parent, false));
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder view) {
        super.onViewRecycled(view);
        if (view instanceof ViewHolderHeader) return;
        ViewHolderItem h = (ViewHolderItem) view;
        if (h.mission instanceof DownloadMission) {
            mPendingDownloadsItems.remove(h);
        }
        h.mission = null;
        h.resetSpeedMeasure();
    }

    @Override
    @SuppressLint("SetTextI18n")
    public void onBindViewHolder(@NonNull ViewHolder view, @SuppressLint("RecyclerView") int pos) {
        DisplayRow row = mRows.get(pos);

        if (view instanceof ViewHolderHeader) {
            ViewHolderHeader hh = (ViewHolderHeader) view;
            hh.header.setText(row.headerTitle);
            if (!TextUtils.isEmpty(row.headerActionText) && row.headerAction != null) {
                hh.action.setVisibility(View.VISIBLE);
                hh.action.setText(row.headerActionText);
                hh.action.setOnClickListener(v -> row.headerAction.run());
            } else {
                hh.action.setVisibility(View.GONE);
                hh.action.setOnClickListener(null);
            }
            return;
        }

        ViewHolderItem h = (ViewHolderItem) view;
        Mission mission = row.mission;
        h.mission = mission;

        String fileName = mission.storage != null ? mission.storage.getName() : "";
        Utility.FileType type = Utility.getFileType(mission.kind, fileName);

        h.name.setText(getDisplayTitle(mission));
        bindThumbnailOrIcon(h, mission, type);

        if (mission instanceof DownloadMission) {
            DownloadMission dm = (DownloadMission) mission;
            h.checkbox.setVisibility(View.GONE);
            h.bkg.setBackgroundResource(R.drawable.bg_home_glass_card);
            h.moreButton.setVisibility(View.GONE);
            h.cancelAction.setVisibility(View.VISIBLE);
            h.cancelAction.setOnClickListener(v -> {
                dm.psContinue(false);
                mDownloadManager.deleteMission(dm, true);
                applyChanges();
            });

            if (dm.hasInvalidStorage() || dm.errCode != ERROR_NOTHING) {
                h.progressBar.setVisibility(View.GONE);
                h.size.setTextColor(Color.parseColor("#F87171"));
                h.size.setText(getConciseErrorText(dm));
                h.quickAction.setVisibility(View.VISIBLE);
                h.quickAction.setImageResource(R.drawable.ic_refresh);
                h.quickAction.setOnClickListener(v -> retryMission(dm));
            } else {
                h.size.setTextColor(ContextCompat.getColor(mContext, R.color.urmix_home_text_muted));
                h.progressBar.setVisibility(View.VISIBLE);
                updateProgress(h);
                mPendingDownloadsItems.add(h);
            }
        } else {
            FinishedMission fm = (FinishedMission) mission;
            h.progressBar.setVisibility(View.GONE);
            h.quickAction.setVisibility(View.GONE);
            h.cancelAction.setVisibility(View.GONE);
            h.size.setTextColor(ContextCompat.getColor(mContext, R.color.urmix_home_text_muted));
            h.size.setText(buildFinishedSubtitle(fm, fileName));

            if (mSelectionMode) {
                boolean selected = mSelectedMissions.contains(fm);
                h.checkbox.setVisibility(View.VISIBLE);
                h.checkbox.setChecked(selected);
                h.moreButton.setVisibility(View.GONE);
                h.bkg.setBackgroundResource(selected
                        ? R.drawable.bg_download_item_selected
                        : R.drawable.bg_home_glass_card);
            } else {
                h.checkbox.setVisibility(View.GONE);
                h.moreButton.setVisibility(View.VISIBLE);
                h.bkg.setBackgroundResource(R.drawable.bg_home_glass_card);
            }
        }
    }

    @Override
    public int getItemCount() {
        return mRows.size();
    }

    @Override
    public int getItemViewType(int position) {
        return mRows.get(position).isHeader ? VIEW_TYPE_HEADER : VIEW_TYPE_ITEM;
    }

    private void bindThumbnailOrIcon(@NonNull ViewHolderItem h, @NonNull Mission mission, @NonNull Utility.FileType type) {
        if (!TextUtils.isEmpty(mission.thumbnailUrl)) {
            h.thumbnail.setVisibility(View.VISIBLE);
            h.icon.setVisibility(View.GONE);
            CoilHelper.INSTANCE.loadThumbnail(h.thumbnail, mission.thumbnailUrl);
        } else {
            h.thumbnail.setVisibility(View.GONE);
            h.icon.setVisibility(View.VISIBLE);
            h.icon.setImageResource(Utility.getIconForFileType(type));
            int bgRes = type == Utility.FileType.VIDEO
                    ? R.drawable.bg_download_icon_video
                    : (type == Utility.FileType.MUSIC ? R.drawable.bg_download_icon_audio : R.drawable.bg_download_icon_other);
            int tint = type == Utility.FileType.VIDEO
                    ? Color.parseColor("#38BDF8")
                    : ContextCompat.getColor(mContext, R.color.urmix_home_accent_soft);
            h.iconContainer.setBackgroundResource(bgRes);
            h.icon.setImageTintList(ColorStateList.valueOf(tint));
        }
    }

    @NonNull
    public static String getDisplayTitle(@NonNull Mission mission) {
        if (!TextUtils.isEmpty(mission.title)) {
            return mission.title;
        }
        String raw = mission.storage != null && mission.storage.getName() != null
                ? mission.storage.getName() : "";
        int dotIdx = raw.lastIndexOf('.');
        if (dotIdx > 0 && dotIdx >= raw.length() - 6) {
            return raw.substring(0, dotIdx);
        }
        return raw;
    }

    @NonNull
    private String buildFinishedSubtitle(@NonNull FinishedMission mission, @NonNull String fileName) {
        List<String> parts = new ArrayList<>();
        if (!TextUtils.isEmpty(mission.uploader)) {
            parts.add(mission.uploader);
        }
        if (mission.duration > 0) {
            parts.add(Utility.stringifySeconds(mission.duration));
        }
        String ext = Utility.getFileExt(fileName);
        if (ext != null && ext.length() > 1) {
            parts.add(ext.substring(1).toUpperCase(Locale.ROOT));
        }
        parts.add(Utility.formatBytes(mission.length));
        return TextUtils.join(" · ", parts);
    }

    @NonNull
    private String getConciseErrorText(@NonNull DownloadMission mission) {
        switch (mission.errCode) {
            case ERROR_INSUFFICIENT_STORAGE:
                return mContext.getString(R.string.error_insufficient_storage_left);
            case ERROR_UNKNOWN_HOST:
            case ERROR_CONNECT_HOST:
            case ERROR_TIMEOUT:
            case ERROR_SSL_EXCEPTION:
                return mContext.getString(R.string.error_connect_host);
            case 404:
                return mContext.getString(R.string.error_http_not_found);
            case ERROR_RESOURCE_GONE:
                return mContext.getString(R.string.error_download_resource_gone);
            default:
                return mContext.getString(R.string.download_failed);
        }
    }

    @SuppressLint("DefaultLocale")
    private void updateProgress(ViewHolderItem h) {
        if (h == null || !(h.mission instanceof DownloadMission)) return;
        DownloadMission mission = (DownloadMission) h.mission;
        double done = mission.done;
        long length = mission.getLength();
        long now = System.currentTimeMillis();
        boolean hasError = mission.errCode != ERROR_NOTHING;

        boolean indeterminate = mission.isRecovering() || (!hasError && (!mission.isInitialized() || mission.unknownLength));
        h.progressBar.setIndeterminate(indeterminate);

        double progress = mission.unknownLength || length <= 0 ? Double.NaN : (done / length);
        int pct = isNotFinite(progress) ? 0 : (int) Math.max(0, Math.min(100, Math.round(progress * 100)));
        h.progressBar.setProgress(isNotFinite(progress) ? 0 : (int) Math.max(0, Math.min(1000, Math.round(progress * 1000))));

        updatePendingQuickAction(h, mission);

        if (mDownloadManager.isWaitingForWifi(mission)) {
            h.size.setText(R.string.download_waiting_wifi);
            h.resetSpeedMeasure();
            return;
        }
        if (!mission.running) {
            h.size.setText(mission.enqueued ? R.string.queued : R.string.paused);
            h.resetSpeedMeasure();
            return;
        }
        if (mission.isPsRunning()) {
            h.size.setText(R.string.post_processing);
            h.resetSpeedMeasure();
            return;
        }

        if (h.lastTimestamp < 0) {
            h.size.setText(mContext.getString(R.string.download_progress_detail_no_eta,
                    pct, Utility.formatBytes((long) done), Utility.formatBytes(length)));
            h.lastTimestamp = now;
            h.lastDone = done;
            return;
        }

        long deltaTime = now - h.lastTimestamp;
        double deltaDone = done - h.lastDone;
        if (h.lastDone > done) {
            h.lastDone = done;
            return;
        }

        if (deltaDone > 0 && deltaTime > 0) {
            float speed = (float) ((deltaDone * 1000d) / deltaTime);
            float avgSpeed = speed;
            if (h.lastSpeedIdx < 0) {
                Arrays.fill(h.lastSpeed, speed);
                h.lastSpeedIdx = 0;
            } else {
                for (float s : h.lastSpeed) avgSpeed += s;
                avgSpeed /= (h.lastSpeed.length + 1.0f);
            }
            if (!mission.unknownLength && avgSpeed > 0) {
                long eta = (long) Math.ceil((length - done) / avgSpeed);
                h.size.setText(mContext.getString(R.string.download_progress_detail,
                        pct, Utility.formatBytes((long) done), Utility.formatBytes(length), Utility.stringifySeconds(eta)));
            } else {
                h.size.setText(mContext.getString(R.string.download_progress_detail_no_eta,
                        pct, Utility.formatBytes((long) done), Utility.formatBytes(length)));
            }
            h.lastTimestamp = now;
            h.lastDone = done;
            h.lastSpeed[h.lastSpeedIdx++] = speed;
            if (h.lastSpeedIdx >= h.lastSpeed.length) h.lastSpeedIdx = 0;
        }
    }

    private void updatePendingQuickAction(@NonNull ViewHolderItem h, @NonNull DownloadMission mission) {
        if (mission.running && !mission.isPsRunning()) {
            h.quickAction.setVisibility(View.VISIBLE);
            h.quickAction.setImageResource(R.drawable.ic_pause);
            h.quickAction.setOnClickListener(v -> {
                mDownloadManager.pauseMission(mission);
                applyChanges();
            });
        } else if (!mission.running && !mission.isPsFailed() && mission.urls.length > 0) {
            h.quickAction.setVisibility(View.VISIBLE);
            h.quickAction.setImageResource(R.drawable.ic_play_arrow);
            h.quickAction.setOnClickListener(v -> {
                mDownloadManager.resumeMission(mission);
                applyChanges();
            });
        } else {
            h.quickAction.setVisibility(View.GONE);
        }
    }

    private void retryMission(@NonNull DownloadMission mission) {
        if (mission.isPsRunning()) {
            mission.psContinue(true);
        } else {
            mDownloadManager.tryRecover(mission);
            if (mission.storage != null && mission.storage.isInvalid() && mRecover != null) {
                mRecover.tryRecover(mission);
            } else {
                recoverMission(mission);
            }
        }
    }

    private void showFinishedItemBottomSheet(@NonNull FinishedMission mission) {
        BottomSheetDialog dialog = new BottomSheetDialog(mContext, R.style.UrmixBottomSheetDialogTheme);
        View sheetView = mInflater.inflate(R.layout.download_item_bottom_sheet, null);
        dialog.setContentView(sheetView);

        ImageView thumbView = sheetView.findViewById(R.id.sheet_thumbnail);
        if (!TextUtils.isEmpty(mission.thumbnailUrl)) {
            CoilHelper.INSTANCE.loadThumbnail(thumbView, mission.thumbnailUrl);
        }

        TextView titleView = sheetView.findViewById(R.id.sheet_title);
        titleView.setText(getDisplayTitle(mission));

        TextView artistView = sheetView.findViewById(R.id.sheet_artist);
        if (!TextUtils.isEmpty(mission.uploader)) {
            artistView.setText(mission.uploader);
            artistView.setVisibility(View.VISIBLE);
        } else {
            artistView.setVisibility(View.GONE);
        }

        View playNext = sheetView.findViewById(R.id.sheet_play_next);
        View enqueueRow = sheetView.findViewById(R.id.sheet_enqueue);
        View addPlaylist = sheetView.findViewById(R.id.sheet_add_playlist);
        View viewArtistRow = sheetView.findViewById(R.id.sheet_view_artist);
        View shareRow = sheetView.findViewById(R.id.sheet_share);
        View infoRow = sheetView.findViewById(R.id.sheet_info);
        View deleteRow = sheetView.findViewById(R.id.sheet_delete);

        playNext.setOnClickListener(v -> {
            dialog.dismiss();
            if (mCallbacks != null) mCallbacks.onPlayNextMission(mission);
        });

        enqueueRow.setOnClickListener(v -> {
            dialog.dismiss();
            if (mCallbacks != null) mCallbacks.onEnqueueMission(mission);
        });

        addPlaylist.setOnClickListener(v -> {
            dialog.dismiss();
            if (mCallbacks != null) mCallbacks.onAddToPlaylist(mission);
        });

        if (TextUtils.isEmpty(mission.source)) {
            viewArtistRow.setVisibility(View.GONE);
        } else {
            viewArtistRow.setOnClickListener(v -> {
                dialog.dismiss();
                if (mCallbacks != null) mCallbacks.onViewArtist(mission);
            });
        }

        shareRow.setOnClickListener(v -> {
            dialog.dismiss();
            shareFile(mission);
        });

        infoRow.setOnClickListener(v -> {
            dialog.dismiss();
            showFileInfoDialog(mission);
        });

        deleteRow.setOnClickListener(v -> {
            dialog.dismiss();
            mDeleter.append(mission, true);
            applyChanges();
        });

        dialog.show();
    }

    private void updateLikeRow(ImageView icon, TextView text, boolean liked) {
        icon.setImageResource(liked ? R.drawable.ic_heart_liked : R.drawable.ic_heart);
        icon.setImageTintList(ColorStateList.valueOf(liked
                ? Color.parseColor("#60A5FA")
                : ContextCompat.getColor(mContext, R.color.urmix_home_text_title)));
        text.setText(liked ? R.string.download_menu_liked : R.string.download_menu_like);
    }

    @NonNull
    private String getLikeKey(@NonNull Mission mission) {
        if (!TextUtils.isEmpty(mission.source)) return mission.source;
        if (mission.storage != null && mission.storage.getUri() != null) {
            return mission.storage.getUri().toString();
        }
        return String.valueOf(mission.timestamp);
    }

    private void showFileInfoDialog(@NonNull FinishedMission mission) {
        String fileName = mission.storage != null ? mission.storage.getName() : "";
        String ext = Utility.getFileExt(fileName);
        String format = (ext != null && ext.length() > 1)
                ? ext.substring(1).toUpperCase(Locale.ROOT)
                : mContext.getString(R.string.download_unknown);
        String artist = !TextUtils.isEmpty(mission.uploader)
                ? mission.uploader : mContext.getString(R.string.download_unknown);
        String dur = mission.duration > 0
                ? Utility.stringifySeconds(mission.duration) : mContext.getString(R.string.download_unknown);
        String date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
                .format(new Date(mission.timestamp));
        String path = mission.storage != null && mission.storage.getUri() != null
                ? mission.storage.getUri().toString() : "";

        String message = mContext.getString(R.string.download_info_title) + ": " + getDisplayTitle(mission) + "\n\n"
                + mContext.getString(R.string.download_info_artist) + ": " + artist + "\n"
                + mContext.getString(R.string.download_info_duration) + ": " + dur + "\n"
                + mContext.getString(R.string.download_info_format) + ": " + format + "\n"
                + mContext.getString(R.string.download_info_size) + ": " + Utility.formatBytes(mission.length) + "\n"
                + mContext.getString(R.string.download_info_date) + ": " + date + "\n\n"
                + mContext.getString(R.string.download_info_path) + ":\n" + path;

        new AlertDialog.Builder(mContext)
                .setTitle(R.string.download_menu_file_info)
                .setMessage(message)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    public void viewWithFileProvider(Mission mission) {
        if (checkInvalidFile(mission)) return;

        String mimeType = resolveMimeType(mission);
        Intent viewIntent = new Intent(Intent.ACTION_VIEW);
        viewIntent.setDataAndType(resolveShareableUri(mission), mimeType);
        viewIntent.addFlags(FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PREFIX_URI_PERMISSION);

        Intent chooserIntent = createChooser(viewIntent, null);
        chooserIntent.addFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PREFIX_URI_PERMISSION);
        ShareUtils.openIntentInApp(mContext, chooserIntent);
    }

    private void shareFile(Mission mission) {
        if (checkInvalidFile(mission)) return;

        final Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType(resolveMimeType(mission));
        shareIntent.putExtra(Intent.EXTRA_STREAM, resolveShareableUri(mission));
        shareIntent.addFlags(FLAG_GRANT_READ_URI_PERMISSION);

        final Intent intent = createChooser(shareIntent, null);
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.O_MR1) {
            intent.putExtra(Intent.EXTRA_TITLE, mContext.getString(R.string.share_dialog_title));
        }
        intent.addFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_GRANT_READ_URI_PERMISSION);
        mContext.startActivity(intent);
    }

    private Uri resolveShareableUri(Mission mission) {
        if (mission.storage.isDirect()) {
            return FileProvider.getUriForFile(
                    mContext,
                    BuildConfig.APPLICATION_ID + ".provider",
                    new File(URI.create(mission.storage.getUri().toString()))
            );
        }
        return mission.storage.getUri();
    }

    private static String resolveMimeType(@NonNull Mission mission) {
        if (!mission.storage.isInvalid()) {
            String mimeType = mission.storage.getType();
            if (mimeType != null && !mimeType.isEmpty() && !mimeType.equals(StoredFileHelper.DEFAULT_MIME)) {
                return mimeType;
            }
        }
        String ext = Utility.getFileExt(mission.storage.getName());
        if (ext == null) return DEFAULT_MIME_TYPE;
        String mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.substring(1));
        return mimeType == null ? DEFAULT_MIME_TYPE : mimeType;
    }

    private boolean checkInvalidFile(@NonNull Mission mission) {
        if (mission.storage != null && mission.storage.existsAsFile()) return false;
        Toast.makeText(mContext, R.string.missing_file, Toast.LENGTH_SHORT).show();
        return true;
    }

    private ViewHolderItem getViewHolder(Object mission) {
        for (ViewHolderItem h : mPendingDownloadsItems) {
            if (h.mission == mission) return h;
        }
        return null;
    }

    @Override
    public boolean handleMessage(@NonNull Message msg) {
        switch (msg.what) {
            case DownloadManagerService.MESSAGE_ERROR:
            case DownloadManagerService.MESSAGE_FINISHED:
            case DownloadManagerService.MESSAGE_DELETED:
            case DownloadManagerService.MESSAGE_PAUSED:
                break;
            default:
                return false;
        }

        if (msg.what == DownloadManagerService.MESSAGE_FINISHED
                || msg.what == DownloadManagerService.MESSAGE_DELETED
                || msg.what == DownloadManagerService.MESSAGE_ERROR
                || msg.what == DownloadManagerService.MESSAGE_PAUSED) {
            applyChanges();
            return true;
        }

        ViewHolderItem h = getViewHolder(msg.obj);
        if (h != null) updateProgress(h);
        return true;
    }

    private void showError(@NonNull DownloadMission mission) {
        @StringRes int msg = R.string.general_error;
        String msgEx = null;

        switch (mission.errCode) {
            case 416:
                msg = R.string.error_http_unsupported_range;
                break;
            case 404:
                msg = R.string.error_http_not_found;
                break;
            case ERROR_NOTHING:
                return;
            case ERROR_FILE_CREATION:
                msg = R.string.error_file_creation;
                break;
            case ERROR_HTTP_NO_CONTENT:
                msg = R.string.error_http_no_content;
                break;
            case ERROR_PATH_CREATION:
                msg = R.string.error_path_creation;
                break;
            case ERROR_PERMISSION_DENIED:
                msg = R.string.permission_denied;
                break;
            case ERROR_SSL_EXCEPTION:
                msg = R.string.error_ssl_exception;
                break;
            case ERROR_UNKNOWN_HOST:
                msg = R.string.error_unknown_host;
                break;
            case ERROR_CONNECT_HOST:
                msg = R.string.error_connect_host;
                break;
            case ERROR_POSTPROCESSING_STOPPED:
                msg = R.string.error_postprocessing_stopped;
                break;
            case ERROR_POSTPROCESSING:
            case ERROR_POSTPROCESSING_HOLD:
                showError(mission, UserAction.DOWNLOAD_POSTPROCESSING, R.string.error_postprocessing_failed);
                return;
            case ERROR_INSUFFICIENT_STORAGE:
                msg = R.string.error_insufficient_storage_left;
                break;
            case ERROR_UNKNOWN_EXCEPTION:
                if (mission.errObject != null) {
                    showError(mission, UserAction.DOWNLOAD_FAILED, R.string.general_error);
                    return;
                } else {
                    msg = R.string.msg_error;
                    break;
                }
            case ERROR_PROGRESS_LOST:
                msg = R.string.error_progress_lost;
                break;
            case ERROR_TIMEOUT:
                msg = R.string.error_timeout;
                break;
            case ERROR_RESOURCE_GONE:
                msg = R.string.error_download_resource_gone;
                break;
            default:
                if (mission.errCode >= 100 && mission.errCode < 600) {
                    msgEx = "HTTP " + mission.errCode;
                } else if (mission.errObject != null) {
                    showError(mission, UserAction.DOWNLOAD_FAILED, msg);
                    return;
                }
                break;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(mContext);
        if (msgEx != null) builder.setMessage(msgEx);
        else builder.setMessage(msg);

        if (mission.errObject != null && (mission.errCode < 100 || mission.errCode >= 600)) {
            @StringRes final int mMsg = msg;
            builder.setPositiveButton(R.string.error_report_title, (dialog, which) ->
                    showError(mission, UserAction.DOWNLOAD_FAILED, mMsg));
        }

        builder.setNegativeButton(R.string.ok, (dialog, which) -> dialog.cancel())
                .setTitle(getDisplayTitle(mission))
                .show();
    }

    private void showError(DownloadMission mission, UserAction action, @StringRes int reason) {
        StringBuilder request = new StringBuilder(256);
        request.append(mission.source).append(" [");
        if (mission.recoveryInfo != null) {
            for (MissionRecoveryInfo recovery : mission.recoveryInfo) {
                request.append(' ').append(recovery.toString()).append(' ');
            }
        }
        request.append(']');

        Integer service;
        try {
            service = NewPipe.getServiceByUrl(mission.source).getServiceId();
        } catch (Exception e) {
            service = null;
        }

        ErrorUtil.createNotification(mContext,
                new ErrorInfo(ErrorInfo.Companion.throwableToStringList(mission.errObject), action,
                        request.toString(), service, reason));
    }

    public void applyChanges() {
        mIterator.start();
        mIterator.end();
        rebuildRows();
    }

    public void forceUpdate() {
        applyChanges();
    }

    private void checkEmptyMessageVisibility() {
        int flag = mRows.isEmpty() ? View.VISIBLE : View.GONE;
        if (mEmptyMessage.getVisibility() != flag) mEmptyMessage.setVisibility(flag);
    }

    public void onDestroy() {
        mDeleter.dispose();
    }

    public void onResume() {
        mDeleter.resume();
        HandlerCompat.postDelayed(mHandler, this::updater, UPDATER, 0);
    }

    public void onPaused() {
        mDeleter.pause();
        mHandler.removeCallbacksAndMessages(UPDATER);
    }

    public void recoverMission(DownloadMission mission) {
        mission.errObject = null;
        mission.resetState(true, false, DownloadMission.ERROR_NOTHING);
        mDownloadManager.resumeMission(mission);
        applyChanges();
    }

    private void updater() {
        for (ViewHolderItem h : mPendingDownloadsItems) {
            if (h.mission instanceof DownloadMission && ((DownloadMission) h.mission).running) {
                updateProgress(h);
            }
        }
        HandlerCompat.postDelayed(mHandler, this::updater, UPDATER, 1000);
    }

    private boolean isNotFinite(double value) {
        return Double.isNaN(value) || Double.isInfinite(value);
    }

    class ViewHolderItem extends RecyclerView.ViewHolder {
        Mission mission;

        View bkg;
        CheckBox checkbox;
        ImageView thumbnail;
        ImageView icon;
        View iconContainer;
        TextView name;
        TextView size;
        ProgressBar progressBar;
        ImageView quickAction;
        ImageView cancelAction;
        ImageView moreButton;

        long lastTimestamp = -1;
        double lastDone;
        int lastSpeedIdx;
        float[] lastSpeed = new float[3];

        ViewHolderItem(View view) {
            super(view);
            bkg = view.findViewById(R.id.item_bkg);
            checkbox = view.findViewById(R.id.item_checkbox);
            thumbnail = view.findViewById(R.id.item_thumbnail);
            icon = view.findViewById(R.id.item_icon);
            iconContainer = view.findViewById(R.id.item_icon_container);
            name = view.findViewById(R.id.item_name);
            size = view.findViewById(R.id.item_size);
            progressBar = view.findViewById(R.id.item_progress_bar);
            quickAction = view.findViewById(R.id.item_quick_action);
            cancelAction = view.findViewById(R.id.item_cancel_action);
            moreButton = view.findViewById(R.id.item_more);

            moreButton.setOnClickListener(v -> {
                if (mission instanceof FinishedMission) {
                    showFinishedItemBottomSheet((FinishedMission) mission);
                }
            });

            view.setHapticFeedbackEnabled(true);

            view.setOnClickListener(v -> {
                if (mission instanceof FinishedMission) {
                    FinishedMission fm = (FinishedMission) mission;
                    if (mSelectionMode) {
                        toggleSelection(fm);
                    } else if (mCallbacks != null) {
                        mCallbacks.onPlayFinishedMission(fm, getVisibleFinished());
                    } else {
                        viewWithFileProvider(fm);
                    }
                } else if (mission instanceof DownloadMission) {
                    DownloadMission dm = (DownloadMission) mission;
                    if (dm.errCode != ERROR_NOTHING) {
                        showError(dm);
                    }
                }
            });

            view.setOnLongClickListener(v -> {
                if (mission instanceof FinishedMission) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    FinishedMission fm = (FinishedMission) mission;
                    if (!mSelectionMode) {
                        enterSelectionMode(fm);
                    } else {
                        toggleSelection(fm);
                    }
                    return true;
                }
                return false;
            });
        }

        void resetSpeedMeasure() {
            lastTimestamp = -1;
            lastSpeedIdx = -1;
        }
    }

    static class ViewHolderHeader extends RecyclerView.ViewHolder {
        TextView header;
        TextView action;

        ViewHolderHeader(View view) {
            super(view);
            header = view.findViewById(R.id.item_name);
            action = view.findViewById(R.id.header_action);
        }
    }

    public interface RecoverHelper {
        void tryRecover(DownloadMission mission);
    }
}
