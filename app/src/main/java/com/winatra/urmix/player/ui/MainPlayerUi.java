package com.winatra.urmix.player.ui;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static com.winatra.urmix.MainActivity.DEBUG;
import static com.winatra.urmix.QueueItemMenuUtil.openPopupMenu;
import static org.schabi.newpipe.extractor.ServiceList.YouTube;
import static com.winatra.urmix.ktx.ViewUtils.animate;
import static com.winatra.urmix.player.Player.STATE_COMPLETED;
import static com.winatra.urmix.player.Player.STATE_PAUSED;
import static com.winatra.urmix.player.helper.PlayerHelper.MinimizeMode.MINIMIZE_ON_EXIT_MODE_BACKGROUND;
import static com.winatra.urmix.player.helper.PlayerHelper.MinimizeMode.MINIMIZE_ON_EXIT_MODE_NONE;
import static com.winatra.urmix.player.helper.PlayerHelper.MinimizeMode.MINIMIZE_ON_EXIT_MODE_POPUP;
import static com.winatra.urmix.player.helper.PlayerHelper.getMinimizeOnExitAction;
import static com.winatra.urmix.player.helper.PlayerHelper.getTimeString;
import static com.winatra.urmix.player.helper.PlayerHelper.globalScreenOrientationLocked;
import static com.winatra.urmix.player.notification.NotificationConstants.ACTION_PLAY_PAUSE;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.exoplayer2.ui.SubtitleView;
import com.google.android.exoplayer2.video.VideoSize;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.winatra.urmix.App;
import com.google.android.material.snackbar.Snackbar;
import com.winatra.urmix.R;
import com.winatra.urmix.databinding.PlayerBinding;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamSegment;
import org.schabi.newpipe.extractor.stream.VideoStream;
import com.winatra.urmix.fragments.OnScrollBelowItemsListener;
import com.winatra.urmix.fragments.detail.VideoDetailFragment;
import com.winatra.urmix.info_list.StreamSegmentAdapter;
import com.winatra.urmix.info_list.StreamSegmentItem;
import com.winatra.urmix.ktx.AnimationType;
import com.winatra.urmix.local.dialog.PlaylistDialog;
import com.winatra.urmix.local.playlist.LikedSongsManager;
import com.winatra.urmix.player.Player;
import com.winatra.urmix.player.event.PlayerServiceEventListener;
import com.winatra.urmix.player.gesture.BasePlayerGestureListener;
import com.winatra.urmix.player.gesture.MainPlayerGestureListener;
import com.winatra.urmix.player.helper.PlaybackParameterDialog;
import com.winatra.urmix.player.lyrics.LyricsRepository;
import com.winatra.urmix.player.helper.PlayerHelper;
import com.winatra.urmix.player.mediaitem.MediaItemTag;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.player.playqueue.PlayQueueAdapter;
import com.winatra.urmix.player.playqueue.PlayQueueItem;
import com.winatra.urmix.player.playqueue.PlayQueueItemBuilder;
import com.winatra.urmix.player.playqueue.PlayQueueItemHolder;
import com.winatra.urmix.player.playqueue.PlayQueueItemTouchCallback;
import com.winatra.urmix.util.DeviceUtils;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.external_communication.KoreUtils;
import com.winatra.urmix.util.external_communication.ShareUtils;
import com.winatra.urmix.views.AudioVisualBackgroundView;
import com.winatra.urmix.views.AudioWaveView;
import com.winatra.urmix.views.NewPipeTextView;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.Optional;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public final class MainPlayerUi extends VideoPlayerUi implements View.OnLayoutChangeListener {
    private static final String TAG = MainPlayerUi.class.getSimpleName();

    // see the Javadoc of calculateMaxEndScreenThumbnailHeight for information
    private static final int DETAIL_ROOT_MINIMUM_HEIGHT = 85; // dp
    private static final int DETAIL_TITLE_TEXT_SIZE_TV = 16; // sp
    private static final int DETAIL_TITLE_TEXT_SIZE_TABLET = 15; // sp
    private static final int MIN_AUDIO_ARTWORK_HEIGHT = 72; // dp
    private static final String PREF_AMBIENT_MOTION = "player_ambient_motion_enabled";
    private static final String PREF_VISUAL_BACKGROUND_MODE = "player_visual_backdrop_mode";

    private boolean isFullscreen = false;
    private boolean isVerticalVideo = false;
    private boolean fragmentIsVisible = false;
    private boolean lastHasAudioLyrics = false;
    private boolean lastAudioLyricsExpanded = false;
    @AudioVisualBackgroundView.VisualMode
    private int audioVisualMode = AudioVisualBackgroundView.MODE_AURORA;

    private ContentObserver settingsContentObserver;
    @Nullable
    private View.OnLayoutChangeListener audioBoundsLayoutListener;

    private PlayQueueAdapter playQueueAdapter;
    private StreamSegmentAdapter segmentAdapter;
    private final CompositeDisposable likedSongsDisposables = new CompositeDisposable();
    private final CompositeDisposable lyricsDisposables = new CompositeDisposable();
    private long lyricsRequestId;
    @Nullable
    private StreamInfo lyricsInfo;
    private boolean isQueueVisible = false;
    private boolean areSegmentsVisible = false;
    @NonNull
    private PlayerUiState currentUiState = PlayerUiState.EXPANDED;
    @Nullable
    private Consumer<Boolean> onQueueStateChangeListener;
    private float queuePanelTouchStartY;

    // fullscreen player
    private ItemTouchHelper itemTouchHelper;


    /*//////////////////////////////////////////////////////////////////////////
    // Constructor, setup, destroy
    //////////////////////////////////////////////////////////////////////////*/
    //region Constructor, setup, destroy

    public MainPlayerUi(@NonNull final Player player,
                        @NonNull final PlayerBinding playerBinding) {
        super(player, playerBinding);
        if (player.getPrefs().contains(PREF_VISUAL_BACKGROUND_MODE)) {
            audioVisualMode = AudioVisualBackgroundView.clampMode(
                    player.getPrefs().getInt(PREF_VISUAL_BACKGROUND_MODE,
                            AudioVisualBackgroundView.MODE_AURORA));
        } else {
            final boolean legacyEnabled = player.getPrefs().getBoolean(
                    PREF_AMBIENT_MOTION, true);
            audioVisualMode = legacyEnabled
                    ? AudioVisualBackgroundView.MODE_AURORA
                    : AudioVisualBackgroundView.MODE_OFF;
        }
        binding.audioVisualBackground.setVisualMode(audioVisualMode, false);
    }

    /**
     * Open fullscreen on tablets where the option to have the main player start automatically in
     * fullscreen mode is on. Rotating the device to landscape is already done in {@link
     * VideoDetailFragment#openVideoPlayer(boolean)} when the thumbnail is clicked, and that's
     * enough for phones, but not for tablets since the mini player can be also shown in landscape.
     */
    private void directlyOpenFullscreenIfNeeded() {
        if (!isAudioFirstMode()
                && PlayerHelper.isStartMainPlayerFullscreenEnabled(player.getService())
                && DeviceUtils.isTablet(player.getService())
                && PlayerHelper.globalScreenOrientationLocked(player.getService())) {
            player.getFragmentListener().ifPresent(
                    PlayerServiceEventListener::onScreenRotationButtonClicked);
        }
    }

    @Override
    public void setupAfterIntent() {
        restoreMainPlayerPresentationMode();

        // needed for tablets, check the function for a better explanation
        directlyOpenFullscreenIfNeeded();

        super.setupAfterIntent();

        initVideoPlayer();
        // Android TV: without it focus will frame the whole player
        binding.playPauseButton.requestFocus();

        // Note: This is for automatically playing (when "Resume playback" is off), see #6179
        if (player.getPlayWhenReady()) {
            player.play();
        } else {
            player.pause();
        }
    }

    @Override
    BasePlayerGestureListener buildGestureListener() {
        return new MainPlayerGestureListener(this);
    }

    @Override
    protected void initListeners() {
        super.initListeners();

        binding.screenRotationButton.setOnClickListener(makeOnClickListener(() -> {
            // Only if it's not a vertical video or vertical video but in landscape with locked
            // orientation a screen orientation can be changed automatically
            if (!isVerticalVideo || (isLandscape() && globalScreenOrientationLocked(context))) {
                player.getFragmentListener()
                        .ifPresent(PlayerServiceEventListener::onScreenRotationButtonClicked);
            } else {
                toggleFullscreen();
            }
        }));
        binding.queueButton.setOnClickListener(v -> onQueueClicked());
        binding.segmentsButton.setOnClickListener(v -> onSegmentsClicked());
        binding.playerLikeButton.setOnClickListener(v -> toggleLikedSong());
        binding.audioVideoToggleButton.setOnClickListener(v -> toggleVideoSurface());
        binding.audioMinimizeButton.setOnClickListener(v -> context.sendBroadcast(
                new Intent(VideoDetailFragment.ACTION_COLLAPSE_MAIN_PLAYER)
                        .setPackage(App.PACKAGE_NAME)));
        binding.playerCloseButton.setOnClickListener(v -> {
            if (isFullscreen) {
                if (!isVerticalVideo || (isLandscape() && globalScreenOrientationLocked(context))) {
                    player.getFragmentListener()
                            .ifPresent(PlayerServiceEventListener::onScreenRotationButtonClicked);
                } else {
                    toggleFullscreen();
                }
            } else {
                context.sendBroadcast(
                        new Intent(VideoDetailFragment.ACTION_COLLAPSE_MAIN_PLAYER)
                                .setPackage(App.PACKAGE_NAME));
            }
        });
        binding.audioModeAudioTab.setOnClickListener(v -> {
            if (!isAudioFirstMode()) {
                toggleVideoSurface();
            }
        });
        binding.audioModeVideoTab.setOnClickListener(v -> {
            if (isAudioFirstMode() && hasVideoContent) {
                toggleVideoSurface();
            }
        });
        binding.audioMoreMenuButton.setOnClickListener(v -> showAudioMoreMenu());
        binding.sleepTimerButton.setOnClickListener(v -> showSleepTimerDialog());
        binding.audioLyricsButton.setOnClickListener(v -> toggleAudioLyrics());
        binding.audioSavePlaylistButton.setOnClickListener(v -> openAddToPlaylistDialog());
        binding.audioErrorRetryButton.setOnClickListener(v -> retryAudioPlayback());
        binding.audioLyricsView.setOnClickListener(v -> toggleAudioLyrics());
        binding.audioLyricsFallback.setOnClickListener(v -> loadAudioLyrics(lyricsInfo, true));

        ViewCompat.setOnApplyWindowInsetsListener(binding.itemsListPanel,
                (view, windowInsets) -> {
                    final Insets bars = windowInsets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                                    | WindowInsetsCompat.Type.displayCutout());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    return windowInsets;
                });
        ViewCompat.setOnApplyWindowInsetsListener(binding.playbackControlRoot,
                (view, windowInsets) -> {
                    final Insets bars = windowInsets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                                    | WindowInsetsCompat.Type.displayCutout());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    view.post(() -> {
                        updateAudioArtworkBounds();
                        if (isQueueVisible) {
                            updateQueuePanelBounds(true);
                        }
                    });
                    return windowInsets;
                });
        audioBoundsLayoutListener = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (isAudioFirstMode()) {
                updateAudioArtworkBounds();
            }
        };
        binding.topControls.addOnLayoutChangeListener(audioBoundsLayoutListener);
        binding.audioMetadataRow.addOnLayoutChangeListener(audioBoundsLayoutListener);
        binding.itemsListControl.setOnTouchListener((view, event) -> {
            if (!isQueueVisible) {
                return false;
            }

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    queuePanelTouchStartY = event.getY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    return true;
                case MotionEvent.ACTION_UP:
                    if (event.getY() - queuePanelTouchStartY
                            > DeviceUtils.dpToPx(48, context)) {
                        closeItemsList();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return false;
            }
        });

        binding.addToPlaylistButton.setOnClickListener(v ->
                getParentActivity().map(FragmentActivity::getSupportFragmentManager)
                        .ifPresent(fragmentManager ->
                                PlaylistDialog.showForPlayQueue(player, fragmentManager)));

        settingsContentObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(final boolean selfChange) {
                setupScreenRotationButton();
            }
        };
        context.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false,
                settingsContentObserver);

        binding.getRoot().addOnLayoutChangeListener(this);

        binding.moreOptionsButton.setOnLongClickListener(v -> {
            player.getFragmentListener()
                    .ifPresent(PlayerServiceEventListener::onMoreOptionsLongClicked);
            hideControls(0, 0);
            hideSystemUIIfNeeded();
            return true;
        });
    }

    @Override
    protected void deinitListeners() {
        super.deinitListeners();

        binding.queueButton.setOnClickListener(null);
        binding.segmentsButton.setOnClickListener(null);
        binding.addToPlaylistButton.setOnClickListener(null);
        binding.playerLikeButton.setOnClickListener(null);
        binding.audioVideoToggleButton.setOnClickListener(null);
        binding.audioMinimizeButton.setOnClickListener(null);
        binding.audioModeAudioTab.setOnClickListener(null);
        binding.audioModeVideoTab.setOnClickListener(null);
        binding.audioMoreMenuButton.setOnClickListener(null);
        binding.sleepTimerButton.setOnClickListener(null);
        binding.audioLyricsButton.setOnClickListener(null);
        binding.audioSavePlaylistButton.setOnClickListener(null);
        binding.audioLyricsView.setOnClickListener(null);
        binding.audioLyricsFallback.setOnClickListener(null);
        lyricsDisposables.clear();
        ViewCompat.setOnApplyWindowInsetsListener(binding.itemsListPanel, null);
        ViewCompat.setOnApplyWindowInsetsListener(binding.playbackControlRoot, null);
        if (audioBoundsLayoutListener != null) {
            binding.topControls.removeOnLayoutChangeListener(audioBoundsLayoutListener);
            binding.audioMetadataRow.removeOnLayoutChangeListener(audioBoundsLayoutListener);
            audioBoundsLayoutListener = null;
        }
        binding.itemsListControl.setOnTouchListener(null);
        binding.playerLikeButton.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        binding.playerLikeButton.animate().cancel();
        binding.playerLikeButton.setScaleX(1f);
        binding.playerLikeButton.setScaleY(1f);
        binding.playerLikeButton.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .setDuration(100)
                .withEndAction(() -> binding.playerLikeButton.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(100)
                        .start())
                .start();

        likedSongsDisposables.clear();

        context.getContentResolver().unregisterContentObserver(settingsContentObserver);

        binding.getRoot().removeOnLayoutChangeListener(this);
    }

    @Override
    public void initPlayback() {
        super.initPlayback();

        if (playQueueAdapter != null) {
            playQueueAdapter.dispose();
        }
        playQueueAdapter = new PlayQueueAdapter(context,
                Objects.requireNonNull(player.getPlayQueue()));
        playQueueAdapter.setAudioVariant(isAudioFirstMode());
        playQueueAdapter.setShowAutoplaySwitch(true);
        segmentAdapter = new StreamSegmentAdapter(getStreamSegmentListener());

        // Make sure video and text tracks are enabled if the user is in the app, in the case user
        // switched from background player to main player
        player.useVideoAndSubtitles(
                fragmentIsVisible && player.isMainPlayerVideoModeEnabled());
    }

    @Override
    public void removeViewFromParent() {
        // view was added to fragment
        final ViewParent parent = binding.getRoot().getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(binding.getRoot());
        }
    }

    @Override
    public void destroy() {
        stopAudioAmbientMotion();
        super.destroy();

        // Exit from fullscreen when user closes the player via notification
        if (isFullscreen) {
            toggleFullscreen();
        }

        removeViewFromParent();
    }

    @Override
    public void destroyPlayer() {
        super.destroyPlayer();

        if (playQueueAdapter != null) {
            playQueueAdapter.unsetSelectedListener();
            playQueueAdapter.dispose();
        }
    }

    @Override
    public void smoothStopForImmediateReusing() {
        super.smoothStopForImmediateReusing();
        // Android TV will handle back button in case controls will be visible
        // (one more additional unneeded click while the player is hidden)
        hideControls(0, 0);
    }

    private void initVideoPlayer() {
        // restore last resize mode
        setResizeMode(PlayerHelper.retrieveResizeModeFromPrefs(player));
        binding.getRoot().setLayoutParams(new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
    }

    @Override
    protected void applyAudioFirstVisibility() {
        super.applyAudioFirstVisibility();
        applyMainPlayerLayoutMode(isAudioFirstMode());
    }

    @Override
    protected void setupElementsVisibility() {
        super.setupElementsVisibility();

        showHideKodiButton();
        binding.moreOptionsButton.setImageDrawable(AppCompatResources.getDrawable(context,
                R.drawable.ic_more_vert));
        updateVideoTopLeftButton();
        binding.audioTrackTextView.setMaxWidth(Integer.MAX_VALUE);
        render(currentUiState);
    }

    private void applyMainPlayerLayoutMode(final boolean audioFirst) {
        binding.fullScreenButton.setVisibility(View.GONE);
        binding.audioAmbientBackdrop.setVisibility(audioFirst ? View.VISIBLE : View.GONE);
        binding.audioIdleStatus.setVisibility(View.GONE);
        binding.audioHeaderRow.setVisibility(audioFirst ? View.VISIBLE : View.GONE);
        binding.audioMetadataRow.setVisibility(audioFirst ? View.VISIBLE : View.GONE);
        binding.audioUtilityBar.setVisibility(audioFirst ? View.VISIBLE : View.GONE);
        if (playQueueAdapter != null) {
            playQueueAdapter.setAudioVariant(audioFirst);
        }

        final boolean showModePill = hasVideoContent;
        binding.audioModePill.setVisibility(
                audioFirst && showModePill ? View.VISIBLE : View.GONE);
        binding.audioNowPlayingLabel.setVisibility(
                audioFirst && !showModePill ? View.VISIBLE : View.GONE);
        updateAudioModePillState(audioFirst);

        binding.primaryControls.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.audioSecondaryControls.setVisibility(
                !audioFirst && hasVideoContent ? View.VISIBLE : View.GONE);
        binding.audioVideoToggleButton.setVisibility(
                !audioFirst && hasVideoContent ? View.VISIBLE : View.GONE);
        binding.secondaryControls.setVisibility(audioFirst ? View.GONE : View.INVISIBLE);
        final ViewGroup.LayoutParams playPauseParams = binding.playPauseButton.getLayoutParams();
        final int playButtonSize = DeviceUtils.dpToPx(audioFirst ? 76 : 64, context);
        final int playButtonPadding = DeviceUtils.dpToPx(audioFirst ? 22 : 18, context);
        playPauseParams.width = playButtonSize;
        playPauseParams.height = playButtonSize;
        binding.playPauseButton.setLayoutParams(playPauseParams);
        binding.playPauseButton.setPadding(playButtonPadding, playButtonPadding,
                playButtonPadding, playButtonPadding);
        final ViewGroup.LayoutParams playContainerParams =
                binding.playPauseContainer.getLayoutParams();
        playContainerParams.width = playButtonSize;
        playContainerParams.height = playButtonSize;
        binding.playPauseContainer.setLayoutParams(playContainerParams);

        final View metadataView = binding.getRoot().findViewById(R.id.metadataView);
        final View audioTrackContainer = (View) binding.audioTrackTextView.getParent();
        metadataView.setVisibility(audioFirst || isFullscreen ? View.VISIBLE : View.INVISIBLE);
        audioTrackContainer.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.titleTextView.setGravity(Gravity.START);
        binding.channelTextView.setGravity(Gravity.START);
        binding.titleTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        binding.channelTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        if (metadataView instanceof LinearLayout) {
            ((LinearLayout) metadataView).setGravity(Gravity.START);
        }

        binding.moreOptionsButton.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.moreOptionsButton.setImageDrawable(AppCompatResources.getDrawable(context,
                R.drawable.ic_more_vert));
        binding.resizeTextView.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.share.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.openInBrowser.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.switchMute.setVisibility(audioFirst ? View.GONE : View.VISIBLE);
        binding.shuffleContainer.setVisibility(audioFirst ? View.VISIBLE : View.GONE);
        binding.repeatContainer.setVisibility(audioFirst ? View.VISIBLE : View.GONE);
        binding.shuffleButton.setVisibility(View.VISIBLE);
        binding.repeatButton.setVisibility(View.VISIBLE);
        updateVideoTopLeftButton();
        styleVideoTopPills(!audioFirst);
        binding.primaryControls.getLayoutParams().width = MATCH_PARENT;
        binding.topControls.setOrientation(LinearLayout.VERTICAL);
        binding.topControls.setClickable(!audioFirst);
        binding.topControls.setFocusable(!audioFirst);

        final RelativeLayout.LayoutParams topParams =
                (RelativeLayout.LayoutParams) binding.topControls.getLayoutParams();
        topParams.removeRule(RelativeLayout.ABOVE);
        topParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        binding.topControls.setLayoutParams(topParams);

        final RelativeLayout.LayoutParams mainParams =
                (RelativeLayout.LayoutParams) binding.mainPlaybackControls.getLayoutParams();
        final RelativeLayout.LayoutParams bottomParams =
                (RelativeLayout.LayoutParams) binding.bottomControls.getLayoutParams();
        final RelativeLayout.LayoutParams previewParams = (RelativeLayout.LayoutParams)
                binding.bottomSeekbarPreviewLayout.getLayoutParams();

        if (audioFirst) {
            final int margin24 = DeviceUtils.dpToPx(24, context);
            binding.topControls.setPaddingRelative(
                    margin24, binding.topControls.getPaddingTop(), margin24, 0);
            mainParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            mainParams.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            mainParams.addRule(RelativeLayout.ABOVE, R.id.audioUtilityBar);
            binding.mainPlaybackControls.setPaddingRelative(
                    margin24,
                    DeviceUtils.dpToPx(4, context),
                    margin24,
                    DeviceUtils.dpToPx(4, context));

            bottomParams.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            bottomParams.addRule(RelativeLayout.ABOVE, R.id.mainPlaybackControls);
            previewParams.addRule(RelativeLayout.ABOVE, R.id.audioMetadataRow);
            binding.screenRotationButton.setVisibility(View.GONE);
            applyStackedSeekbarLayout(true);
            binding.albumArtContainer.setVisibility(
                    audioLyricsExpanded ? View.INVISIBLE : View.VISIBLE);
            binding.audioLyricsView.setVisibility(
                    audioLyricsExpanded ? View.VISIBLE : View.GONE);
            binding.playbackControlRoot.post(this::updateAudioArtworkBounds);
        } else {
            final int defaultControlsPad = context.getResources()
                    .getDimensionPixelSize(R.dimen.player_main_controls_padding);
            binding.topControls.setPaddingRelative(
                    defaultControlsPad, binding.topControls.getPaddingTop(),
                    defaultControlsPad, 0);
            mainParams.height = MATCH_PARENT;
            mainParams.removeRule(RelativeLayout.ABOVE);
            mainParams.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            binding.mainPlaybackControls.setPadding(
                    DeviceUtils.dpToPx(16, context), 0,
                    DeviceUtils.dpToPx(16, context), 0);

            bottomParams.removeRule(RelativeLayout.ABOVE);
            bottomParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            previewParams.addRule(RelativeLayout.ABOVE, R.id.bottomControls);
            applyStackedSeekbarLayout(false);
            binding.albumArtContainer.setVisibility(View.GONE);
            binding.audioLyricsView.setVisibility(View.GONE);
            setupScreenRotationButton();
        }
        binding.mainPlaybackControls.setLayoutParams(mainParams);
        binding.bottomControls.setLayoutParams(bottomParams);
        binding.bottomSeekbarPreviewLayout.setLayoutParams(previewParams);
        updateAudioLyricsButtonAppearance();
        showOrHideButtons();
        updateAudioAmbientMotion(audioFirst);
    }

    private void updateAudioAmbientMotion(final boolean audioFirst) {
        if (binding == null || binding.audioVisualBackground == null) {
            return;
        }
        final boolean showVisual = audioFirst && !isQueueVisible;
        binding.audioVisualBackground.setVisibility(showVisual ? View.VISIBLE : View.GONE);
        binding.audioVisualBackground.setVisualMode(audioVisualMode, false);
        binding.audioVisualBackground.setActive(showVisual && fragmentIsVisible);
        binding.audioVisualBackground.setPlaying(player.isPlaying());
    }

    private void stopAudioAmbientMotion() {
        if (binding != null && binding.audioVisualBackground != null) {
            binding.audioVisualBackground.setPlaying(false);
            binding.audioVisualBackground.setActive(false);
        }
    }

    private void applyStackedSeekbarLayout(final boolean stacked) {
        final RelativeLayout.LayoutParams seekParams =
                (RelativeLayout.LayoutParams) binding.playbackSeekBar.getLayoutParams();
        final RelativeLayout.LayoutParams curParams =
                (RelativeLayout.LayoutParams) binding.playbackCurrentTime.getLayoutParams();
        final RelativeLayout.LayoutParams endParams =
                (RelativeLayout.LayoutParams) binding.playbackEndTime.getLayoutParams();
        final RelativeLayout.LayoutParams liveParams =
                (RelativeLayout.LayoutParams) binding.playbackLiveSync.getLayoutParams();
        final int padH = DeviceUtils.dpToPx(stacked ? 24 : 16, context);
        binding.bottomControls.setPaddingRelative(padH, 0, padH,
                DeviceUtils.dpToPx(stacked ? 6 : 0, context));

        seekParams.removeRule(RelativeLayout.CENTER_VERTICAL);
        seekParams.removeRule(RelativeLayout.ALIGN_PARENT_TOP);
        seekParams.removeRule(RelativeLayout.ALIGN_PARENT_START);
        seekParams.removeRule(RelativeLayout.ALIGN_PARENT_END);
        seekParams.removeRule(RelativeLayout.END_OF);
        seekParams.removeRule(RelativeLayout.START_OF);

        curParams.removeRule(RelativeLayout.CENTER_VERTICAL);
        curParams.removeRule(RelativeLayout.BELOW);
        endParams.removeRule(RelativeLayout.CENTER_VERTICAL);
        endParams.removeRule(RelativeLayout.BELOW);
        endParams.removeRule(RelativeLayout.START_OF);
        endParams.removeRule(RelativeLayout.ALIGN_PARENT_END);
        liveParams.removeRule(RelativeLayout.CENTER_VERTICAL);
        liveParams.removeRule(RelativeLayout.BELOW);
        liveParams.removeRule(RelativeLayout.START_OF);
        liveParams.removeRule(RelativeLayout.ALIGN_PARENT_END);

        if (stacked) {
            seekParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            seekParams.addRule(RelativeLayout.ALIGN_PARENT_START);
            seekParams.addRule(RelativeLayout.ALIGN_PARENT_END);
            binding.playbackSeekBar.setPadding(
                    DeviceUtils.dpToPx(4, context), 0,
                    DeviceUtils.dpToPx(4, context), 0);

            curParams.addRule(RelativeLayout.BELOW, R.id.playbackSeekBar);
            curParams.topMargin = DeviceUtils.dpToPx(2, context);
            curParams.setMarginStart(DeviceUtils.dpToPx(4, context));

            endParams.addRule(RelativeLayout.BELOW, R.id.playbackSeekBar);
            endParams.addRule(RelativeLayout.ALIGN_PARENT_END);
            endParams.topMargin = DeviceUtils.dpToPx(2, context);
            endParams.setMarginEnd(DeviceUtils.dpToPx(4, context));

            liveParams.addRule(RelativeLayout.BELOW, R.id.playbackSeekBar);
            liveParams.addRule(RelativeLayout.ALIGN_PARENT_END);
            liveParams.topMargin = DeviceUtils.dpToPx(2, context);
            liveParams.setMarginEnd(DeviceUtils.dpToPx(4, context));
        } else {
            seekParams.addRule(RelativeLayout.CENTER_VERTICAL);
            seekParams.addRule(RelativeLayout.END_OF, R.id.playbackCurrentTime);
            seekParams.addRule(RelativeLayout.START_OF, R.id.playbackEndTime);
            binding.playbackSeekBar.setPadding(
                    DeviceUtils.dpToPx(10, context), 0,
                    DeviceUtils.dpToPx(10, context), 0);

            curParams.addRule(RelativeLayout.CENTER_VERTICAL);
            curParams.topMargin = 0;
            curParams.setMarginStart(0);

            endParams.addRule(RelativeLayout.CENTER_VERTICAL);
            endParams.addRule(RelativeLayout.START_OF, R.id.playbackLiveSync);
            endParams.topMargin = 0;
            endParams.setMarginEnd(0);

            liveParams.addRule(RelativeLayout.CENTER_VERTICAL);
            liveParams.addRule(RelativeLayout.START_OF, R.id.screenRotationButton);
            liveParams.topMargin = 0;
            liveParams.setMarginEnd(0);
        }
        binding.playbackSeekBar.setLayoutParams(seekParams);
        binding.playbackCurrentTime.setLayoutParams(curParams);
        binding.playbackEndTime.setLayoutParams(endParams);
        binding.playbackLiveSync.setLayoutParams(liveParams);
    }

    private void updateAudioModePillState(final boolean audioFirst) {
        final int activeText = ContextCompat.getColor(context, R.color.white);
        final int inactiveText = 0xCCFFFFFF;
        binding.audioModeAudioTab.setBackgroundResource(
                audioFirst ? R.drawable.bg_player_mode_tab_active : 0);
        binding.audioModeAudioTab.setTextColor(audioFirst ? activeText : inactiveText);
        binding.audioModeVideoTab.setBackgroundResource(
                audioFirst ? 0 : R.drawable.bg_player_mode_tab_active);
        binding.audioModeVideoTab.setTextColor(audioFirst ? inactiveText : activeText);
    }

    private void updateAudioArtworkBounds() {
        if (!isAudioFirstMode() || binding.albumArtContainer.getHeight() <= 0) {
            return;
        }
        final int padTop = binding.playbackControlRoot.getPaddingTop();
        final int topY = padTop + binding.topControls.getBottom();
        final int bottomY = padTop + binding.audioMetadataRow.getTop();
        if (bottomY - topY < DeviceUtils.dpToPx(MIN_AUDIO_ARTWORK_HEIGHT, context)) {
            if (!audioLyricsExpanded) {
                binding.albumArtContainer.setVisibility(View.INVISIBLE);
            }
            return;
        }
        if (!audioLyricsExpanded) {
            binding.albumArtContainer.setVisibility(View.VISIBLE);
        }
        final ConstraintLayout.LayoutParams topGuide =
                (ConstraintLayout.LayoutParams) binding.albumArtTopGuide.getLayoutParams();
        final ConstraintLayout.LayoutParams bottomGuide =
                (ConstraintLayout.LayoutParams) binding.albumArtBottomGuide.getLayoutParams();
        if (topGuide.guideBegin != topY || bottomGuide.guideBegin != bottomY) {
            topGuide.guidePercent = ConstraintLayout.LayoutParams.UNSET;
            topGuide.guideBegin = topY;
            bottomGuide.guidePercent = ConstraintLayout.LayoutParams.UNSET;
            bottomGuide.guideBegin = bottomY;
            binding.albumArtTopGuide.setLayoutParams(topGuide);
            binding.albumArtBottomGuide.setLayoutParams(bottomGuide);
        }
    }

    private void toggleAudioLyrics() {
        final boolean expanding = !audioLyricsExpanded;
        audioLyricsExpanded = expanding;
        binding.albumArtContainer.animate().cancel();
        binding.audioLyricsView.animate().cancel();
        if (expanding) {
            binding.audioLyricsView.setAlpha(0f);
            binding.audioLyricsView.setVisibility(View.VISIBLE);
            binding.albumArtContainer.animate()
                    .alpha(0f)
                    .setDuration(180)
                    .withEndAction(() -> binding.albumArtContainer.setVisibility(View.INVISIBLE))
                    .start();
            binding.audioLyricsView.animate()
                    .alpha(1f)
                    .setDuration(220)
                    .start();
        } else {
            binding.albumArtContainer.setAlpha(0f);
            binding.albumArtContainer.setVisibility(View.VISIBLE);
            binding.albumArtContainer.animate()
                    .alpha(1f)
                    .setDuration(220)
                    .start();
            binding.audioLyricsView.animate()
                    .alpha(0f)
                    .setDuration(180)
                    .withEndAction(() -> binding.audioLyricsView.setVisibility(View.GONE))
                    .start();
        }
        updateActiveAudioLyric(player.exoPlayerIsNull()
                ? 0 : (int) player.getExoPlayer().getCurrentPosition());
        if (expanding && !hasAudioLyrics()) {
            binding.audioLyricsFallback.setText(R.string.player_lyrics_loading);
            binding.audioLyricsFallback.setVisibility(View.VISIBLE);
            loadAudioLyrics(lyricsInfo, false);
        }
        updateAudioLyricsButtonAppearance();
    }

    @Override
    protected void onAudioLyricsStateChanged() {
        final boolean hasLyrics = hasAudioLyrics();
        if (hasLyrics != lastHasAudioLyrics || audioLyricsExpanded != lastAudioLyricsExpanded) {
            lastHasAudioLyrics = hasLyrics;
            lastAudioLyricsExpanded = audioLyricsExpanded;
            updateAudioLyricsButtonAppearance();
        }
    }

    private void updateAudioLyricsButtonAppearance() {
        final boolean available = isAudioFirstMode();
        final boolean active = audioLyricsExpanded;
        if (available && binding.audioLyricsButton.getVisibility() != View.VISIBLE) {
            binding.audioLyricsButton.animate().cancel();
            binding.audioLyricsButton.setAlpha(0f);
            binding.audioLyricsButton.setScaleX(0.9f);
            binding.audioLyricsButton.setScaleY(0.9f);
            binding.audioLyricsButton.setVisibility(View.VISIBLE);
            binding.audioLyricsButton.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180)
                    .start();
        } else if (!available) {
            binding.audioLyricsButton.animate().cancel();
            binding.audioLyricsButton.setVisibility(View.GONE);
            binding.audioLyricsButton.setAlpha(1f);
            binding.audioLyricsButton.setScaleX(1f);
            binding.audioLyricsButton.setScaleY(1f);
        }
        binding.audioLyricsButton.setActivated(active);
        final int color = active
                ? ContextCompat.getColor(context, R.color.urmix_accent)
                : Color.WHITE;
        binding.audioLyricsButtonIcon.setColorFilter(color);
        binding.audioLyricsButtonLabel.setTextColor(color);
        binding.audioLyricsButtonLabel.setAlpha(1.0f);
    }

    private void loadAudioLyrics(@Nullable final StreamInfo info, final boolean forceRefresh) {
        if (info == null || !isAudioFirstMode()) {
            return;
        }
        if (audioLyricsExpanded) {
            binding.audioLyricsFallback.setText(R.string.player_lyrics_loading);
            binding.audioLyricsFallback.setVisibility(View.VISIBLE);
            binding.audioLyricsScroll.setVisibility(View.GONE);
        }
        lyricsInfo = info;
        final long requestId = ++lyricsRequestId;
        lyricsDisposables.clear();
        lyricsDisposables.add(Single.fromCallable(() -> LyricsRepository.get(context,
                        info.getName(), info.getUploaderName(), info.getDuration(), forceRefresh))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(lines -> {
                    if (requestId != lyricsRequestId) {
                        return;
                    }
                    if (lines.isEmpty()) {
                        if (audioLyricsExpanded) {
                            binding.audioLyricsFallback.setText(R.string.player_lyrics_unavailable);
                            binding.audioLyricsFallback.setVisibility(View.VISIBLE);
                        }
                    } else {
                        setExternalAudioLyrics(lines);
                    }
                    updateAudioLyricsButtonAppearance();
                }, error -> {
                    if (requestId == lyricsRequestId && audioLyricsExpanded) {
                        binding.audioLyricsFallback.setText(R.string.player_lyrics_unavailable);
                        binding.audioLyricsFallback.setVisibility(View.VISIBLE);
                    }
                }));
    }

    private void openAddToPlaylistDialog() {
        getParentActivity().map(FragmentActivity::getSupportFragmentManager)
                .ifPresent(fm -> PlaylistDialog.showForPlayQueue(player, fm));
    }

    private void showAudioMoreMenu() {
        getParentActivity().ifPresent(activity -> {
            final BottomSheetDialog dialog = new BottomSheetDialog(
                    activity, R.style.UrmixBottomSheetDialogTheme);
            final View sheet = activity.getLayoutInflater()
                    .inflate(R.layout.player_more_sheet, null, false);
            final View chapters = sheet.findViewById(R.id.playerMoreChapters);
            final boolean hasChapters = !player.getCurrentStreamInfo()
                    .map(StreamInfo::getStreamSegments)
                    .map(List::isEmpty)
                    .orElse(true);

            chapters.setVisibility(hasChapters ? View.VISIBLE : View.GONE);
            dialog.setContentView(sheet);
            dialog.getBehavior().setSkipCollapsed(true);
            dialog.setOnDismissListener(d -> isSomePopupMenuVisible = false);
            isSomePopupMenuVisible = true;

            final int sheetBottomPadding = sheet.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(sheet, (view, insets) -> {
                final Insets systemBars = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars()
                                | WindowInsetsCompat.Type.displayCutout());
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(),
                        view.getPaddingRight(), sheetBottomPadding + systemBars.bottom);
                return insets;
            });

            sheet.findViewById(R.id.playerMoreAddToPlaylist).setOnClickListener(v -> {
                dialog.dismiss();
                openAddToPlaylistDialog();
            });
            sheet.findViewById(R.id.playerMorePlaybackSpeed).setOnClickListener(v -> {
                dialog.dismiss();
                onPlaybackSpeedClicked();
            });
            sheet.findViewById(R.id.playerMoreShare).setOnClickListener(v -> {
                dialog.dismiss();
                final PlayQueueItem current = player.getCurrentItem();
                if (current != null) {
                    ShareUtils.shareText(context, current.getTitle(),
                            player.getVideoUrlAtCurrentTime(), current.getThumbnails());
                }
            });
            chapters.setOnClickListener(v -> {
                dialog.dismiss();
                onSegmentsClicked();
            });
            sheet.findViewById(R.id.playerMoreOpenBrowser).setOnClickListener(v -> {
                dialog.dismiss();
                player.getCurrentStreamInfo().ifPresent(info ->
                        ShareUtils.openUrlInBrowser(context, info.getOriginalUrl()));
            });
            sheet.findViewById(R.id.playerMoreSleepTimer).setOnClickListener(v -> {
                dialog.dismiss();
                showSleepTimerDialog();
            });

            final NewPipeTextView visualValue =
                    sheet.findViewById(R.id.playerMoreVisualBackgroundValue);
            visualValue.setText(getVisualModeTitle(audioVisualMode));
            sheet.findViewById(R.id.playerMoreVisualBackground).setOnClickListener(v -> {
                dialog.dismiss();
                showVisualBackgroundSheet();
            });

            dialog.setOnShowListener(d -> {
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                }
            });
            dialog.show();
            ViewCompat.requestApplyInsets(sheet);
        });
    }

    @NonNull
    private String getVisualModeTitle(@AudioVisualBackgroundView.VisualMode final int mode) {
        switch (mode) {
            case AudioVisualBackgroundView.MODE_WAVES:
                return context.getString(R.string.player_visual_waves_title);
            case AudioVisualBackgroundView.MODE_PARTICLES:
                return context.getString(R.string.player_visual_particles_title);
            case AudioVisualBackgroundView.MODE_OFF:
                return context.getString(R.string.player_visual_off_title);
            case AudioVisualBackgroundView.MODE_AURORA:
            default:
                return context.getString(R.string.player_visual_aurora_title);
        }
    }

    private void showVisualBackgroundSheet() {
        getParentActivity().ifPresent(activity -> {
            final BottomSheetDialog dialog = new BottomSheetDialog(
                    activity, R.style.UrmixBottomSheetDialogTheme);
            final View sheet = activity.getLayoutInflater()
                    .inflate(R.layout.player_visual_background_sheet, null, false);
            dialog.setContentView(sheet);
            dialog.getBehavior().setSkipCollapsed(true);
            dialog.setOnDismissListener(d -> isSomePopupMenuVisible = false);
            isSomePopupMenuVisible = true;

            final int sheetBottomPadding = sheet.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(sheet, (view, insets) -> {
                final Insets systemBars = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars()
                                | WindowInsetsCompat.Type.displayCutout());
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(),
                        view.getPaddingRight(), sheetBottomPadding + systemBars.bottom);
                return insets;
            });

            final int[] modes = {
                    AudioVisualBackgroundView.MODE_AURORA,
                    AudioVisualBackgroundView.MODE_WAVES,
                    AudioVisualBackgroundView.MODE_PARTICLES,
                    AudioVisualBackgroundView.MODE_OFF
            };
            final int[] cardIds = {
                    R.id.visualCardAurora,
                    R.id.visualCardWaves,
                    R.id.visualCardParticles,
                    R.id.visualCardOff
            };
            final int[] previewIds = {
                    R.id.visualPreviewAurora,
                    R.id.visualPreviewWaves,
                    R.id.visualPreviewParticles,
                    R.id.visualPreviewOff
            };
            final int[] checkIds = {
                    R.id.visualCheckAurora,
                    R.id.visualCheckWaves,
                    R.id.visualCheckParticles,
                    R.id.visualCheckOff
            };

            final Runnable updateSelection = () -> {
                for (int i = 0; i < modes.length; i++) {
                    final boolean selected = audioVisualMode == modes[i];
                    sheet.findViewById(cardIds[i]).setBackgroundResource(selected
                            ? R.drawable.bg_visual_preview_card_selected
                            : R.drawable.bg_visual_preview_card);
                    sheet.findViewById(checkIds[i]).setVisibility(
                            selected ? View.VISIBLE : View.GONE);
                }
            };

            for (int i = 0; i < modes.length; i++) {
                final int mode = modes[i];
                final AudioVisualBackgroundView preview = sheet.findViewById(previewIds[i]);
                preview.setPreviewMode(true);
                preview.setVisualMode(mode, false);
                sheet.findViewById(cardIds[i]).setOnClickListener(v -> {
                    audioVisualMode = mode;
                    player.getPrefs().edit()
                            .putInt(PREF_VISUAL_BACKGROUND_MODE, mode)
                            .putBoolean(PREF_AMBIENT_MOTION,
                                    mode != AudioVisualBackgroundView.MODE_OFF)
                            .apply();
                    if (binding != null && binding.audioVisualBackground != null) {
                        binding.audioVisualBackground.setVisualMode(mode, true);
                        updateAudioAmbientMotion(isAudioFirstMode());
                    }
                    updateSelection.run();
                });
            }
            updateSelection.run();

            dialog.setOnShowListener(d -> {
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                }
            });
            dialog.show();
            ViewCompat.requestApplyInsets(sheet);
        });
    }

    private void showSleepTimerDialog() {
        getParentActivity().ifPresent(activity -> {
            final var service = player.getService();
            final long remaining = service.getSleepTimerRemainingMillis();
            final String title = service.isSleepTimerAfterCurrentTrack()
                    ? context.getString(R.string.sleep_timer_active_after_track)
                    : remaining > 0
                    ? context.getString(R.string.sleep_timer_active,
                            PlayerHelper.getTimeString(remaining))
                    : context.getString(R.string.sleep_timer);
            final String[] options = {
                    context.getString(R.string.sleep_timer_minutes, 15),
                    context.getString(R.string.sleep_timer_minutes, 30),
                    context.getString(R.string.sleep_timer_minutes, 45),
                    context.getString(R.string.sleep_timer_minutes, 60),
                    context.getString(R.string.sleep_timer_after_track),
                    context.getString(R.string.sleep_timer_cancel)
            };
            new AlertDialog.Builder(activity)
                    .setTitle(title)
                    .setItems(options, (dialog, which) -> {
                        if (which < 4) {
                            service.setSleepTimer((which + 1L) * 15 * 60 * 1000);
                            Toast.makeText(context, context.getString(
                                    R.string.sleep_timer_started, options[which]),
                                    Toast.LENGTH_SHORT).show();
                        } else if (which == 4) {
                            service.setSleepTimerAfterCurrentTrack();
                            Toast.makeText(context, R.string.sleep_timer_after_track_started,
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            service.cancelSleepTimer();
                            Toast.makeText(context, R.string.sleep_timer_cancelled,
                                    Toast.LENGTH_SHORT).show();
                        }
                    })
                    .show();
        });
    }

    @Override
    protected void setupElementsSize(final Resources resources) {
        setupElementsSize(
                resources.getDimensionPixelSize(R.dimen.player_main_buttons_min_width),
                resources.getDimensionPixelSize(R.dimen.player_main_top_padding),
                resources.getDimensionPixelSize(R.dimen.player_main_controls_padding),
                resources.getDimensionPixelSize(R.dimen.player_main_buttons_padding)
        );
        if (isAudioFirstMode()) {
            applyStackedSeekbarLayout(true);
        }
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Broadcast receiver
    //////////////////////////////////////////////////////////////////////////*/
    //region Broadcast receiver

    @Override
    public void onBroadcastReceived(final Intent intent) {
        super.onBroadcastReceived(intent);
        if (Intent.ACTION_CONFIGURATION_CHANGED.equals(intent.getAction())) {
            render(currentUiState);
        } else if (ACTION_PLAY_PAUSE.equals(intent.getAction())) {
            // Ensure that we have audio-only stream playing when a user
            // started to play from notification's play button from outside of the app
            if (!fragmentIsVisible) {
                onFragmentStopped();
            }
        } else if (VideoDetailFragment.ACTION_VIDEO_FRAGMENT_STOPPED.equals(intent.getAction())) {
            fragmentIsVisible = false;
            stopAudioAmbientMotion();
            onFragmentStopped();
        } else if (VideoDetailFragment.ACTION_VIDEO_FRAGMENT_RESUMED.equals(intent.getAction())) {
            // Restore video source when user returns to the fragment
            fragmentIsVisible = true;
            player.useVideoAndSubtitles(player.isMainPlayerVideoModeEnabled());
            updateAudioAmbientMotion(isAudioFirstMode());

            // When a user returns from background, the system UI will always be shown even if
            // controls are invisible: hide it in that case
            if (!isControlsVisible()) {
                hideSystemUIIfNeeded();
            }
        }
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Fragment binding
    //////////////////////////////////////////////////////////////////////////*/
    //region Fragment binding

    @Override
    public void onFragmentListenerSet() {
        super.onFragmentListenerSet();
        fragmentIsVisible = true;
        updateAudioAmbientMotion(isAudioFirstMode());
        // Request fresh insets so Audio Mode stays safely inside status & navigation bars
        if (!isFullscreen) {
            ViewCompat.requestApplyInsets(binding.playbackControlRoot);
        }
        ViewCompat.requestApplyInsets(binding.itemsListPanel);
        player.getFragmentListener().ifPresent(PlayerServiceEventListener::onViewCreated);
    }

    /**
     * This will be called when a user goes to another app/activity, turns off a screen.
     * We don't want to interrupt playback and don't want to see notification so
     * next lines of code will enable audio-only playback only if needed
     */
    private void onFragmentStopped() {
        if (player.isPlaying() || player.isLoading()) {
            switch (getMinimizeOnExitAction(context)) {
                case MINIMIZE_ON_EXIT_MODE_BACKGROUND:
                    player.useVideoAndSubtitles(false);
                    break;
                case MINIMIZE_ON_EXIT_MODE_POPUP:
                    getParentActivity().ifPresent(activity -> {
                        player.setRecovery();
                        NavigationHelper.playOnPopupPlayer(activity, player.getPlayQueue(), true);
                    });
                    break;
                case MINIMIZE_ON_EXIT_MODE_NONE: default:
                    player.pause();
                    break;
            }
        }
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Playback states
    //////////////////////////////////////////////////////////////////////////*/
    //region Playback states

    @Override
    public void onUpdateProgress(final int currentProgress,
                                 final int duration,
                                 final int bufferPercent) {
        super.onUpdateProgress(currentProgress, duration, bufferPercent);

        if (areSegmentsVisible) {
            segmentAdapter.selectSegmentAt(getNearestStreamSegmentPosition(currentProgress));
        }
        if (isQueueVisible) {
            updateQueueTime(currentProgress);
        }
    }

    public void showAudioError(@Nullable final String message) {
        if (binding == null) {
            return;
        }
        setPlayButtonLoading(false);
        binding.audioErrorText.setText(
                message != null && !message.trim().isEmpty()
                        ? message
                        : context.getString(R.string.general_error));
        binding.audioErrorContainer.setVisibility(View.VISIBLE);
    }

    public void hideAudioError() {
        if (binding != null) {
            binding.audioErrorContainer.setVisibility(View.GONE);
        }
    }

    private void retryAudioPlayback() {
        hideAudioError();
        if (isAudioFirstMode()) {
            setPlayButtonLoading(true);
        }
        if (player.getExoPlayer() != null) {
            player.getExoPlayer().prepare();
        }
        player.play();
    }

    @Override
    public void onPlaying() {
        super.onPlaying();
        hideAudioError();
        updateAudioAmbientMotion(isAudioFirstMode());
        checkLandscape();
    }

    @Override
    public void onPaused() {
        super.onPaused();
        if (binding != null && binding.audioVisualBackground != null) {
            binding.audioVisualBackground.setPlaying(false);
        }
    }

    @Override
    public void onBlocked() {
        super.onBlocked();
        if (binding != null && binding.audioVisualBackground != null) {
            binding.audioVisualBackground.setPlaying(false);
        }
    }

    @Override
    public void onCompleted() {
        super.onCompleted();
        if (binding != null && binding.audioVisualBackground != null) {
            binding.audioVisualBackground.setPlaying(false);
        }
        if (isFullscreen) {
            toggleFullscreen();
        }
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Controls showing / hiding
    //////////////////////////////////////////////////////////////////////////*/
    //region Controls showing / hiding

    @Override
    protected void showOrHideButtons() {
        super.showOrHideButtons();
        @Nullable final PlayQueue playQueue = player.getPlayQueue();
        if (playQueue == null) {
            return;
        }

        final boolean showQueue = !playQueue.getStreams().isEmpty();
        final boolean showSegment = !player.getCurrentStreamInfo()
                .map(StreamInfo::getStreamSegments)
                .map(List::isEmpty)
                .orElse(/*no stream info=*/true);

        binding.queueButton.setVisibility(showQueue ? View.VISIBLE : View.GONE);
        binding.queueButton.setAlpha(showQueue ? 1.0f : 0.38f);
        binding.queueButton.setEnabled(showQueue);
        binding.segmentsButton.setVisibility(showSegment ? View.VISIBLE : View.GONE);
        binding.segmentsButton.setAlpha(showSegment ? 1.0f : 0.0f);
    }

    @Override
    public void showSystemUIPartially() {
        if (isFullscreen) {
            getParentActivity().map(Activity::getWindow).ifPresent(window -> {
                window.setStatusBarColor(Color.TRANSPARENT);
                window.setNavigationBarColor(Color.TRANSPARENT);
                final int visibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
                window.getDecorView().setSystemUiVisibility(visibility);
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            });
        }
    }

    @Override
    public void hideSystemUIIfNeeded() {
        player.getFragmentListener().ifPresent(PlayerServiceEventListener::hideSystemUiIfNeeded);
    }

    /**
     * Calculate the maximum allowed height for the {@link R.id.endScreen}
     * to prevent it from enlarging the player.
     * <p>
     * The calculating follows these rules:
     * <ul>
     * <li>
     *     Show at least stream title and content creator on TVs and tablets when in landscape
     *     (always the case for TVs) and not in fullscreen mode. This requires to have at least
     *     {@link #DETAIL_ROOT_MINIMUM_HEIGHT} free space for {@link R.id.detail_root} and
     *     additional space for the stream title text size ({@link R.id.detail_title_root_layout}).
     *     The text size is {@link #DETAIL_TITLE_TEXT_SIZE_TABLET} on tablets and
     *     {@link #DETAIL_TITLE_TEXT_SIZE_TV} on TVs, see {@link R.id.titleTextView}.
     * </li>
     * <li>
     *     Otherwise, the max thumbnail height is the screen height.
     * </li>
     * </ul>
     *
     * @param bitmap the bitmap that needs to be resized to fit the end screen
     * @return the maximum height for the end screen thumbnail
     */
    @Override
    protected float calculateMaxEndScreenThumbnailHeight(@NonNull final Bitmap bitmap) {
        final int screenHeight = context.getResources().getDisplayMetrics().heightPixels;

        if (DeviceUtils.isTv(context) && !isFullscreen()) {
            final int videoInfoHeight = DeviceUtils.dpToPx(DETAIL_ROOT_MINIMUM_HEIGHT, context)
                    + DeviceUtils.spToPx(DETAIL_TITLE_TEXT_SIZE_TV, context);
            return Math.min(bitmap.getHeight(), screenHeight - videoInfoHeight);
        } else if (DeviceUtils.isTablet(context) && isLandscape() && !isFullscreen()) {
            final int videoInfoHeight = DeviceUtils.dpToPx(DETAIL_ROOT_MINIMUM_HEIGHT, context)
                    + DeviceUtils.spToPx(DETAIL_TITLE_TEXT_SIZE_TABLET, context);
            return Math.min(bitmap.getHeight(), screenHeight - videoInfoHeight);
        } else { // fullscreen player: max height is the device height
            return Math.min(bitmap.getHeight(), screenHeight);
        }
    }

    private void showHideKodiButton() {
        // show kodi button if it supports the current service and it is enabled in settings
        @Nullable final PlayQueue playQueue = player.getPlayQueue();
        binding.playWithKodi.setVisibility(playQueue != null && playQueue.getItem() != null
                && KoreUtils.shouldShowPlayWithKodi(context, playQueue.getItem().getServiceId())
                ? View.VISIBLE : View.GONE);
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Captions (text tracks)
    //////////////////////////////////////////////////////////////////////////*/
    //region Captions (text tracks)

    @Override
    protected void setupSubtitleView(final float captionScale) {
        binding.subtitleView.setFractionalTextSize(
                SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * captionScale);
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Gestures
    //////////////////////////////////////////////////////////////////////////*/
    //region Gestures

    @SuppressWarnings("checkstyle:ParameterNumber")
    @Override
    public void onLayoutChange(final View view, final int l, final int t, final int r, final int b,
                               final int ol, final int ot, final int or, final int ob) {
        if (l != ol || t != ot || r != or || b != ob) {
            // Use a smaller value to be consistent across screen orientations, and to make usage
            // easier. Multiply by 3/4 to ensure the user does not need to move the finger up to the
            // screen border, in order to reach the maximum volume/brightness.
            final int width = r - l;
            final int height = b - t;
            final int min = Math.min(width, height);
            final int maxGestureLength = (int) (min * 0.75);

            if (DEBUG) {
                Log.d(TAG, "maxGestureLength = " + maxGestureLength);
            }

            binding.volumeProgressBar.setMax(maxGestureLength);
            binding.brightnessProgressBar.setMax(maxGestureLength);

            setInitialGestureValues();
            if (isQueueVisible) {
                updateQueuePanelBounds(true);
            } else {
                binding.itemsListPanel.getLayoutParams().height =
                        height - binding.itemsListPanel.getTop();
            }
        }
    }

    private void setInitialGestureValues() {
        if (player.getAudioReactor() != null) {
            final float currentVolumeNormalized = (float) player.getAudioReactor().getVolume()
                    / player.getAudioReactor().getMaxVolume();
            binding.volumeProgressBar.setProgress(
                    (int) (binding.volumeProgressBar.getMax() * currentVolumeNormalized));
        }
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Play queue, segments and streams
    //////////////////////////////////////////////////////////////////////////*/
    //region Play queue, segments and streams

    @Override
    public void onThumbnailLoaded(@Nullable final Bitmap bitmap) {
        super.onThumbnailLoaded(bitmap);
        applyAmbientBackdrop(bitmap);
    }

    private void applyAmbientBackdrop(@Nullable final Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            binding.audioAmbientBackdrop.setBackgroundResource(
                    R.drawable.bg_player_ambient_gradient);
            return;
        }
        try {
            final Bitmap sample = Bitmap.createScaledBitmap(bitmap, 12, 12, true);
            long rSum = 0;
            long gSum = 0;
            long bSum = 0;
            int count = 0;
            for (int y = 0; y < 12; y++) {
                for (int x = 0; x < 12; x++) {
                    final int px = sample.getPixel(x, y);
                    final int r = Color.red(px);
                    final int g = Color.green(px);
                    final int b = Color.blue(px);
                    final int max = Math.max(r, Math.max(g, b));
                    final int min = Math.min(r, Math.min(g, b));
                    if (max < 25 || min > 235) {
                        continue;
                    }
                    rSum += r;
                    gSum += g;
                    bSum += b;
                    count++;
                }
            }
            if (sample != bitmap) {
                sample.recycle();
            }
            if (count == 0) {
                binding.audioAmbientBackdrop.setBackgroundResource(
                        R.drawable.bg_player_ambient_gradient);
                return;
            }
            final int avg = Color.rgb((int) (rSum / count), (int) (gSum / count),
                    (int) (bSum / count));
            final float[] hsv = new float[3];
            Color.colorToHSV(avg, hsv);
            hsv[1] = Math.min(hsv[1] * 1.15f, 0.55f);
            hsv[2] = 0.28f;
            final int topColor = Color.HSVToColor(hsv);
            hsv[2] = 0.14f;
            final int midColor = Color.HSVToColor(hsv);
            final GradientDrawable gradient = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{topColor, midColor, 0xFF0A0D14});
            binding.audioAmbientBackdrop.setBackground(gradient);
        } catch (final Exception ex) {
            Log.w(TAG, "Failed to build ambient backdrop gradient", ex);
            binding.audioAmbientBackdrop.setBackgroundResource(
                    R.drawable.bg_player_ambient_gradient);
        }
    }

    @Override
    public void onMetadataChanged(@NonNull final StreamInfo info) {
        super.onMetadataChanged(info);
        lyricsInfo = info;
        ++lyricsRequestId;
        lyricsDisposables.clear();
        if (isAudioFirstMode()) {
            loadAudioLyrics(info, false);
        }
        refreshLikedSongState(info);
        animateAudioArtworkEntry();
        showHideKodiButton();
        if (areSegmentsVisible) {
            if (segmentAdapter.setItems(info)) {
                final int adapterPosition = getNearestStreamSegmentPosition(
                        player.getExoPlayer().getCurrentPosition());
                segmentAdapter.selectSegmentAt(adapterPosition);
                binding.itemsList.scrollToPosition(adapterPosition);
            } else if (areSegmentsVisible) {
                closeItemsList();
            }
        }
    }

    private void animateAudioArtworkEntry() {
        if (!isAudioFirstMode()) {
            return;
        }

        binding.albumArtFull.animate().cancel();
        if (!AudioWaveView.areSystemAnimationsEnabled(context)) {
            binding.albumArtFull.setAlpha(1f);
            binding.albumArtFull.setScaleX(1f);
            binding.albumArtFull.setScaleY(1f);
            return;
        }
        binding.albumArtFull.setAlpha(0.72f);
        binding.albumArtFull.setScaleX(0.96f);
        binding.albumArtFull.setScaleY(0.96f);
        binding.albumArtFull.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(320)
                .start();
    }

    private void refreshLikedSongState(@NonNull final StreamInfo info) {
        binding.playerLikeButton.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        binding.playerLikeButton.animate().cancel();
        binding.playerLikeButton.setScaleX(1f);
        binding.playerLikeButton.setScaleY(1f);
        binding.playerLikeButton.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .setDuration(100)
                .withEndAction(() -> binding.playerLikeButton.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(100)
                        .start())
                .start();

        likedSongsDisposables.clear();
        final String streamUrl = info.getUrl();
        if (streamUrl == null || streamUrl.isEmpty()) {
            setLikedSongButton(false);
            return;
        }

        final Context queryContext = context.getApplicationContext();
        likedSongsDisposables.add(Single.fromCallable(
                        () -> LikedSongsManager.isLiked(queryContext, streamUrl))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(liked -> {
                    if (player.getCurrentStreamInfo()
                            .map(StreamInfo::getUrl)
                            .filter(streamUrl::equals)
                            .isPresent()) {
                        setLikedSongButton(liked);
                    }
                }, throwable -> Log.w(TAG, "Could not refresh liked song state", throwable)));
    }

    private void toggleLikedSong() {
        final StreamInfo info = player.getCurrentStreamInfo().orElse(null);
        if (info == null || info.getUrl() == null || info.getUrl().isEmpty()) {
            return;
        }

        binding.playerLikeButton.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        binding.playerLikeButton.animate().cancel();
        binding.playerLikeButton.setScaleX(1f);
        binding.playerLikeButton.setScaleY(1f);
        binding.playerLikeButton.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .setDuration(100)
                .withEndAction(() -> binding.playerLikeButton.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(100)
                        .start())
                .start();

        likedSongsDisposables.clear();
        final String streamUrl = info.getUrl();
        final Context toggleContext = context.getApplicationContext();
        likedSongsDisposables.add(LikedSongsManager.toggleMaybe(toggleContext, info)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(newLiked -> {
                    if (player.getCurrentStreamInfo()
                            .map(StreamInfo::getUrl)
                            .filter(streamUrl::equals)
                            .isPresent()) {
                        setLikedSongButton(newLiked);
                        Toast.makeText(context,
                                newLiked ? R.string.like_added : R.string.like_removed,
                                Toast.LENGTH_SHORT).show();
                    }
                }, throwable -> {
                    Log.w(TAG, "Could not toggle liked song state", throwable);
                    Toast.makeText(context, R.string.general_error, Toast.LENGTH_SHORT).show();
                }, () -> Toast.makeText(context, R.string.general_error, Toast.LENGTH_SHORT)
                        .show()));
    }

    private void setLikedSongButton(final boolean liked) {
        binding.playerLikeButton.setImageTintList(null);
        binding.playerLikeButton.setImageResource(
                liked ? R.drawable.ic_heart_liked : R.drawable.ic_heart_outline);
        binding.playerLikeButton.setContentDescription(
                context.getString(liked ? R.string.unlike_song : R.string.like_song));
    }

    @Override
    public void onPlayQueueEdited() {
        super.onPlayQueueEdited();
        showOrHideButtons();
    }

    public void setOnQueueStateChangeListener(@Nullable final Consumer<Boolean> listener) {
        this.onQueueStateChangeListener = listener;
    }

    public void render(@NonNull final PlayerUiState state) {
        currentUiState = state;
        if (binding == null) {
            return;
        }

        binding.itemsListPanel.animate().cancel();

        if (state == PlayerUiState.HIDDEN || state == PlayerUiState.MINI) {
            isQueueVisible = false;
            areSegmentsVisible = false;
            binding.queueButton.setActivated(false);
            binding.itemsListPanel.setVisibility(View.GONE);
            binding.itemsListPanel.setTranslationY(0f);
            binding.playbackControlRoot.setVisibility(View.GONE);
            stopAudioAmbientMotion();
            return;
        }

        if (state == PlayerUiState.QUEUE) {
            isQueueVisible = true;
            areSegmentsVisible = false;
            binding.queueButton.setActivated(true);
            hideSystemUIIfNeeded();
            buildQueue();
            updateQueuePanelBounds(true);

            binding.itemsListHeaderTitle.setText(R.string.player_utility_queue);
            binding.itemsListHeaderTitle.setVisibility(View.VISIBLE);
            binding.itemsListHeaderDuration.setVisibility(View.VISIBLE);
            binding.shuffleButton.setVisibility(View.VISIBLE);
            binding.repeatButton.setVisibility(View.VISIBLE);
            binding.addToPlaylistButton.setVisibility(View.VISIBLE);

            binding.itemsListPanel.setTranslationY(0f);
            binding.itemsListPanel.setAlpha(1f);
            binding.itemsListPanel.setVisibility(View.VISIBLE);
            binding.itemsListPanel.requestFocus();

            @Nullable final PlayQueue playQueue = player.getPlayQueue();
            if (playQueue != null) {
                binding.itemsList.scrollToPosition(
                        playQueueAdapter.toAdapterPosition(playQueue.getIndex()));
            }
            if (player.getExoPlayer() != null) {
                updateQueueTime((int) player.getExoPlayer().getCurrentPosition());
            }
            return;
        }

        // PlayerUiState.EXPANDED
        isQueueVisible = false;
        binding.queueButton.setActivated(false);
        if (!areSegmentsVisible) {
            binding.itemsListPanel.setVisibility(View.GONE);
            binding.itemsListPanel.setTranslationY(0f);
        }
        updateQueuePanelBounds(false);
        controlsVisibilityHandler.removeCallbacksAndMessages(null);
        binding.playbackControlRoot.animate().cancel();
        binding.audioIdleStatus.setVisibility(View.GONE);
        binding.playbackControlRoot.setVisibility(View.VISIBLE);
        binding.playbackControlRoot.setAlpha(1f);
        binding.surfaceForeground.setVisibility(View.VISIBLE);
        if (!isAudioFirstMode() && player.getCurrentState() != STATE_COMPLETED) {
            binding.surfaceView.setVisibility(View.VISIBLE);
        }
        applyMainPlayerLayoutMode(isAudioFirstMode());
    }

    private void onQueueClicked() {
        if (onQueueStateChangeListener != null) {
            onQueueStateChangeListener.accept(true);
        } else {
            render(PlayerUiState.QUEUE);
        }
    }

    private void buildQueue() {
        binding.itemsList.setAdapter(playQueueAdapter);
        binding.itemsList.setClickable(true);
        binding.itemsList.setLongClickable(true);

        binding.itemsList.clearOnScrollListeners();
        binding.itemsList.addOnScrollListener(getQueueScrollListener());

        itemTouchHelper = new ItemTouchHelper(getItemTouchCallback());
        itemTouchHelper.attachToRecyclerView(binding.itemsList);

        playQueueAdapter.setSelectedListener(getOnSelectedListener());

        binding.itemsListClose.setOnClickListener(view -> closeItemsList());
    }

    private void onSegmentsClicked() {
        areSegmentsVisible = true;
        binding.queueButton.setActivated(false);

        hideSystemUIIfNeeded();
        buildSegments();

        binding.itemsListHeaderTitle.setText(R.string.chapters);
        binding.itemsListHeaderTitle.setVisibility(View.VISIBLE);
        binding.itemsListHeaderDuration.setVisibility(View.GONE);
        binding.shuffleButton.setVisibility(View.GONE);
        binding.repeatButton.setVisibility(View.GONE);
        binding.addToPlaylistButton.setVisibility(View.GONE);

        hideControls(0, 0);
        binding.itemsListPanel.requestFocus();
        animate(binding.itemsListPanel, true, DEFAULT_CONTROLS_DURATION,
                AnimationType.SLIDE_AND_ALPHA);

        final int adapterPosition = getNearestStreamSegmentPosition(
                player.getExoPlayer().getCurrentPosition());
        segmentAdapter.selectSegmentAt(adapterPosition);
        binding.itemsList.scrollToPosition(adapterPosition);
    }

    private void buildSegments() {
        binding.itemsList.setAdapter(segmentAdapter);
        binding.itemsList.setClickable(true);
        binding.itemsList.setLongClickable(true);

        binding.itemsList.clearOnScrollListeners();
        if (itemTouchHelper != null) {
            itemTouchHelper.attachToRecyclerView(null);
        }

        player.getCurrentStreamInfo().ifPresent(segmentAdapter::setItems);

        binding.shuffleButton.setVisibility(View.GONE);
        binding.repeatButton.setVisibility(View.GONE);
        binding.addToPlaylistButton.setVisibility(View.GONE);
        binding.itemsListClose.setOnClickListener(view -> closeItemsList());
    }

    public void closeItemsList() {
        if (isQueueVisible || areSegmentsVisible) {
            final boolean closingQueue = isQueueVisible;
            isQueueVisible = false;
            areSegmentsVisible = false;
            binding.queueButton.setActivated(false);

            if (itemTouchHelper != null) {
                itemTouchHelper.attachToRecyclerView(null);
            }

            if (closingQueue && onQueueStateChangeListener != null) {
                onQueueStateChangeListener.accept(false);
            } else {
                binding.itemsListPanel.animate().cancel();
                binding.itemsListPanel.setVisibility(View.GONE);
                binding.itemsListPanel.setTranslationY(0f);
                if (closingQueue) {
                    updateQueuePanelBounds(false);
                }
            }
            binding.shuffleButton.setVisibility(View.VISIBLE);
            binding.repeatButton.setVisibility(View.VISIBLE);

            // clear focus, otherwise a white rectangle remains on top of the player
            binding.itemsListClose.clearFocus();
            binding.playPauseButton.requestFocus();
        }
    }

    public boolean isItemsListVisible() {
        return isQueueVisible;
    }

    private void updateQueuePanelBounds(final boolean queueVisible) {
        final RelativeLayout.LayoutParams panelParams =
                (RelativeLayout.LayoutParams) binding.itemsListPanel.getLayoutParams();
        panelParams.height = MATCH_PARENT;
        panelParams.bottomMargin = 0;
        panelParams.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        binding.itemsListPanel.setTranslationY(0f);
        binding.itemsListPanel.setLayoutParams(panelParams);

        if (queueVisible) {
            binding.itemsListPanel.setPadding(
                    binding.playbackControlRoot.getPaddingLeft(),
                    binding.playbackControlRoot.getPaddingTop(),
                    binding.playbackControlRoot.getPaddingRight(),
                    binding.playbackControlRoot.getPaddingBottom());
            binding.playbackControlRoot.setVisibility(View.GONE);
            binding.albumArtContainer.setVisibility(View.GONE);
            binding.audioAmbientBackdrop.setVisibility(View.GONE);
            binding.audioVisualBackground.setVisibility(View.GONE);
            binding.surfaceView.setVisibility(View.GONE);
            binding.endScreen.setVisibility(View.GONE);
            binding.surfaceForeground.setVisibility(View.GONE);
            stopAudioAmbientMotion();
            return;
        }

        final RelativeLayout.LayoutParams windowParams =
                (RelativeLayout.LayoutParams) binding.playbackWindowRoot.getLayoutParams();
        windowParams.height = MATCH_PARENT;
        windowParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        binding.playbackWindowRoot.setLayoutParams(windowParams);

        final RelativeLayout.LayoutParams ambientParams =
                (RelativeLayout.LayoutParams) binding.audioAmbientBackdrop.getLayoutParams();
        ambientParams.height = MATCH_PARENT;
        binding.audioAmbientBackdrop.setLayoutParams(ambientParams);
        setPlayerContentHeight(binding.albumArtContainer, MATCH_PARENT,
                RelativeLayout.ALIGN_PARENT_BOTTOM);
        setPlayerContentHeight(binding.audioVisualBackground, MATCH_PARENT,
                RelativeLayout.ALIGN_PARENT_BOTTOM);
        setPlayerContentHeight(binding.surfaceView, MATCH_PARENT,
                RelativeLayout.CENTER_IN_PARENT);
        setPlayerContentHeight(binding.subtitleView, MATCH_PARENT,
                RelativeLayout.CENTER_IN_PARENT);
        setPlayerContentHeight(binding.endScreen, MATCH_PARENT,
                RelativeLayout.ALIGN_PARENT_BOTTOM);

        final RelativeLayout.LayoutParams foregroundParams =
                (RelativeLayout.LayoutParams) binding.surfaceForeground.getLayoutParams();
        foregroundParams.height = MATCH_PARENT;
        foregroundParams.removeRule(RelativeLayout.ALIGN_BOTTOM);
        foregroundParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        binding.surfaceForeground.setLayoutParams(foregroundParams);
        binding.playbackControlRoot.post(this::updateAudioArtworkBounds);
    }

    private void setPlayerContentHeight(final View view, final int height,
                                        final int ruleToRemove) {
        final RelativeLayout.LayoutParams params =
                (RelativeLayout.LayoutParams) view.getLayoutParams();
        params.height = height;
        params.removeRule(ruleToRemove);
        params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        view.setLayoutParams(params);
    }

    private OnScrollBelowItemsListener getQueueScrollListener() {
        return new OnScrollBelowItemsListener() {
            @Override
            public void onScrolledDown(final RecyclerView recyclerView) {
                @Nullable final PlayQueue playQueue = player.getPlayQueue();
                if (playQueue != null && !playQueue.isComplete()) {
                    playQueue.fetch();
                } else if (binding != null) {
                    binding.itemsList.clearOnScrollListeners();
                }
            }
        };
    }

    private StreamSegmentAdapter.StreamSegmentListener getStreamSegmentListener() {
        return new StreamSegmentAdapter.StreamSegmentListener() {
            @Override
            public void onItemClick(@NonNull final StreamSegmentItem item, final int seconds) {
                segmentAdapter.selectSegment(item);
                player.seekTo(seconds * 1000L);
                player.triggerProgressUpdate();
            }

            @Override
            public void onItemLongClick(@NonNull final StreamSegmentItem item, final int seconds) {
                @Nullable final MediaItemTag currentMetadata = player.getCurrentMetadata();
                if (currentMetadata == null
                        || currentMetadata.getServiceId() != YouTube.getServiceId()) {
                    return;
                }

                final PlayQueueItem currentItem = player.getCurrentItem();
                if (currentItem != null) {
                    String videoUrl = player.getVideoUrl();
                    videoUrl += ("&t=" + seconds);
                    ShareUtils.shareText(context, currentItem.getTitle(),
                            videoUrl, currentItem.getThumbnails());
                }
            }
        };
    }

    private int getNearestStreamSegmentPosition(final long playbackPosition) {
        final List<StreamSegment> segments = player.getCurrentStreamInfo()
                .map(StreamInfo::getStreamSegments)
                .orElse(Collections.emptyList());

        int nearestPosition = 0;
        for (final var segment : segments) {
            if (segment.getStartTimeSeconds() * 1000L > playbackPosition) {
                break;
            }
            nearestPosition++;
        }
        return Math.max(0, nearestPosition - 1);
    }

    private ItemTouchHelper.SimpleCallback getItemTouchCallback() {
        return new PlayQueueItemTouchCallback() {
            @Override
            public void onMove(final int sourceIndex, final int targetIndex) {
                @Nullable final PlayQueue playQueue = player.getPlayQueue();
                if (playQueue == null || playQueueAdapter == null) {
                    return;
                }
                final int fromQueue = playQueueAdapter.toQueuePosition(sourceIndex);
                final int toQueue = playQueueAdapter.toQueuePosition(targetIndex);
                if (fromQueue >= 0 && toQueue >= 0) {
                    playQueue.move(fromQueue, toQueue);
                }
            }

            @Override
            public void onSwiped(final int index) {
                @Nullable final PlayQueue playQueue = player.getPlayQueue();
                if (playQueue == null || playQueueAdapter == null || index == -1) {
                    return;
                }
                final int queueIndex = playQueueAdapter.toQueuePosition(index);
                final List<PlayQueueItem> streams = playQueue.getStreams();
                if (queueIndex < 0 || queueIndex >= streams.size()) {
                    return;
                }
                final PlayQueueItem removedItem = streams.get(queueIndex);
                playQueue.remove(queueIndex);
                Snackbar.make(binding.itemsListPanel,
                                R.string.queue_item_removed,
                                Snackbar.LENGTH_LONG)
                        .setAction(R.string.undo, v -> {
                            playQueue.append(Collections.singletonList(removedItem));
                            final int appendedIndex = playQueue.size() - 1;
                            if (queueIndex < appendedIndex) {
                                playQueue.move(appendedIndex, queueIndex);
                            }
                        })
                        .show();
            }
        };
    }

    private PlayQueueItemBuilder.OnSelectedListener getOnSelectedListener() {
        return new PlayQueueItemBuilder.OnSelectedListener() {
            @Override
            public void selected(final PlayQueueItem item, final View view) {
                player.selectQueueItem(item);
            }

            @Override
            public void held(final PlayQueueItem item, final View view) {
                @Nullable final PlayQueue playQueue = player.getPlayQueue();
                @Nullable final AppCompatActivity parentActivity = getParentActivity().orElse(null);
                if (playQueue != null && parentActivity != null && playQueue.indexOf(item) != -1) {
                    openPopupMenu(player.getPlayQueue(), item, view, true,
                            parentActivity.getSupportFragmentManager(), context);
                }
            }

            @Override
            public void onStartDrag(final PlayQueueItemHolder viewHolder) {
                if (itemTouchHelper != null) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }
        };
    }

    private void updateQueueTime(final int currentTime) {
        @Nullable final PlayQueue playQueue = player.getPlayQueue();
        if (playQueue == null) {
            return;
        }

        final int currentStream = playQueue.getIndex();
        final List<PlayQueueItem> streams = playQueue.getStreams();
        if (streams.isEmpty() || currentStream < 0 || currentStream >= streams.size()) {
            binding.itemsListHeaderDuration.setText(context.getString(
                    R.string.queue_count_duration,
                    streams.size(),
                    getTimeString(0),
                    getTimeString(0)));
            return;
        }

        final long before = streams.subList(0, currentStream).stream()
                .mapToLong(item -> Math.max(item.getDuration(), 0L))
                .sum() * 1000;

        final long after = streams.subList(currentStream, streams.size()).stream()
                .mapToLong(item -> Math.max(item.getDuration(), 0L))
                .sum() * 1000;

        binding.itemsListHeaderDuration.setText(context.getString(
                R.string.queue_count_duration,
                streams.size(),
                getTimeString(currentTime + before),
                getTimeString(before + after)));
    }

    @Override
    protected boolean isAnyListViewOpen() {
        return isQueueVisible || areSegmentsVisible;
    }

    @Override
    public boolean isFullscreen() {
        return isFullscreen;
    }

    public boolean isVerticalVideo() {
        return isVerticalVideo;
    }

    public void switchToAudioMode() {
        if (!isAudioFirstMode()) {
            toggleVideoSurface();
        }
    }

    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Click listeners
    //////////////////////////////////////////////////////////////////////////*/
    //region Click listeners

    @Override
    protected void onPlaybackSpeedClicked() {
        if (isAudioFirstMode()) {
            getParentActivity().ifPresent(activity ->
                    PlaybackParameterDialog.newInstance(player.getPlaybackSpeed(),
                                    player.getPlaybackPitch(), player.getPlaybackSkipSilence(),
                                    player::setPlaybackParameters)
                            .show(activity.getSupportFragmentManager(), null));
            return;
        }

        final String[] labels = new String[PLAYBACK_SPEEDS.length];
        int activeIndex = -1;
        final float currentSpeed = player.getPlaybackSpeed();
        for (int i = 0; i < PLAYBACK_SPEEDS.length; i++) {
            labels[i] = PlayerHelper.formatSpeed(PLAYBACK_SPEEDS[i]);
            if (Math.abs(PLAYBACK_SPEEDS[i] - currentSpeed) < 0.01f) {
                activeIndex = i;
            }
        }
        showCheckedOptionSheet(
                context.getString(R.string.player_speed_menu),
                labels,
                activeIndex,
                index -> {
                    final float speed = PLAYBACK_SPEEDS[index];
                    player.setPlaybackSpeed(speed);
                    binding.playbackSpeed.setText(PlayerHelper.formatSpeed(speed));
                });
    }

    @Override
    protected void onQualityClicked() {
        @Nullable final MediaItemTag currentMetadata = player.getCurrentMetadata();
        if (currentMetadata == null || currentMetadata.getMaybeQuality().isEmpty()) {
            return;
        }
        final MediaItemTag.Quality quality = currentMetadata.getMaybeQuality().get();
        final List<VideoStream> availableStreams = quality.getSortedVideoStreams();
        if (availableStreams.isEmpty()) {
            return;
        }
        final String[] labels = new String[availableStreams.size()];
        for (int i = 0; i < availableStreams.size(); i++) {
            final VideoStream s = availableStreams.get(i);
            labels[i] = s.getResolution() + " (" + MediaFormat.getNameById(s.getFormatId()) + ")";
        }
        final int activeIndex = quality.getSelectedVideoStreamIndex();
        showCheckedOptionSheet(
                context.getString(R.string.player_quality_menu),
                labels,
                activeIndex,
                index -> {
                    if (index != activeIndex && index >= 0 && index < availableStreams.size()) {
                        final String newResolution = availableStreams.get(index).getResolution();
                        player.setPlaybackQuality(newResolution);
                        binding.qualityTextView.setText(newResolution);
                    }
                });
    }

    @Override
    protected void onMoreOptionsClicked() {
        if (isAudioFirstMode()) {
            super.onMoreOptionsClicked();
            return;
        }
        showVideoMoreMenu();
    }

    private void updateVideoTopLeftButton() {
        if (binding == null) {
            return;
        }
        if (isAudioFirstMode()) {
            binding.playerCloseButton.setVisibility(View.GONE);
            return;
        }
        binding.playerCloseButton.setVisibility(View.VISIBLE);
        binding.playerCloseButton.setImageDrawable(AppCompatResources.getDrawable(context,
                isFullscreen ? R.drawable.ic_arrow_back : R.drawable.ic_expand_more));
        binding.playerCloseButton.setContentDescription(context.getString(
                isFullscreen ? R.string.player_exit_fullscreen : R.string.player_minimize));
    }

    private void styleVideoTopPills(final boolean videoMode) {
        if (!videoMode) {
            return;
        }
        final int minSize = DeviceUtils.dpToPx(48, context);
        final int padH = DeviceUtils.dpToPx(12, context);
        final int padV = DeviceUtils.dpToPx(6, context);
        for (final NewPipeTextView pill : new NewPipeTextView[]{
                binding.qualityTextView, binding.playbackSpeed}) {
            pill.setBackgroundResource(R.drawable.bg_player_mode_pill);
            pill.setMinWidth(minSize);
            pill.setMinimumWidth(minSize);
            pill.setMinHeight(minSize);
            pill.setMinimumHeight(minSize);
            pill.setPaddingRelative(padH, padV, padH, padV);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        }
    }

    private void showCheckedOptionSheet(@NonNull final String title,
                                        @NonNull final String[] options,
                                        final int activeIndex,
                                        @NonNull final Consumer<Integer> onSelected) {
        getParentActivity().ifPresent(activity -> {
            final BottomSheetDialog dialog = new BottomSheetDialog(
                    activity, R.style.UrmixBottomSheetDialogTheme);
            final LinearLayout container = new LinearLayout(activity);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setBackgroundResource(R.drawable.bg_player_more_sheet);
            final int padH = DeviceUtils.dpToPx(20, activity);
            final int padV = DeviceUtils.dpToPx(12, activity);
            container.setPadding(0, padV, 0, padV);

            final View handle = new View(activity);
            handle.setBackgroundResource(R.drawable.bg_player_sheet_handle);
            final LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(
                    DeviceUtils.dpToPx(36, activity), DeviceUtils.dpToPx(4, activity));
            handleParams.gravity = Gravity.CENTER_HORIZONTAL;
            container.addView(handle, handleParams);

            final NewPipeTextView header = new NewPipeTextView(activity);
            header.setText(title);
            header.setTextColor(ContextCompat.getColor(activity, R.color.urmix_player_text));
            header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            header.setTypeface(null, android.graphics.Typeface.BOLD);
            header.setPadding(padH, DeviceUtils.dpToPx(14, activity), padH, padV);
            container.addView(header);

            final int minRowH = DeviceUtils.dpToPx(48, activity);
            final int iconSize = DeviceUtils.dpToPx(20, activity);
            final int accentColor = ContextCompat.getColor(activity, R.color.urmix_accent_text);
            final int normalColor = ContextCompat.getColor(activity, R.color.urmix_player_text);

            for (int i = 0; i < options.length; i++) {
                final int index = i;
                final boolean selected = i == activeIndex;
                final LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(minRowH);
                row.setPadding(padH, padV, padH, padV);
                final TypedValue outValue = new TypedValue();
                activity.getTheme().resolveAttribute(
                        android.R.attr.selectableItemBackground, outValue, true);
                row.setBackgroundResource(outValue.resourceId);

                final NewPipeTextView label = new NewPipeTextView(activity);
                label.setText(options[i]);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                label.setTextColor(selected ? accentColor : normalColor);
                if (selected) {
                    label.setTypeface(null, android.graphics.Typeface.BOLD);
                }
                row.addView(label, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                final ImageView check = new ImageView(activity);
                check.setImageResource(R.drawable.ic_done);
                check.setColorFilter(accentColor);
                check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
                row.addView(check, new LinearLayout.LayoutParams(iconSize, iconSize));

                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    onSelected.accept(index);
                });
                container.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            dialog.setContentView(container);
            dialog.getBehavior().setSkipCollapsed(true);
            dialog.setOnDismissListener(d -> {
                isSomePopupMenuVisible = false;
                if (player.isPlaying()) {
                    hideControls(DEFAULT_CONTROLS_DURATION, 0);
                }
            });
            isSomePopupMenuVisible = true;
            dialog.setOnShowListener(d -> {
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                }
            });
            dialog.show();
        });
    }

    private void showVideoMoreMenu() {
        getParentActivity().ifPresent(activity -> {
            final BottomSheetDialog dialog = new BottomSheetDialog(
                    activity, R.style.UrmixBottomSheetDialogTheme);
            final LinearLayout container = new LinearLayout(activity);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setBackgroundResource(R.drawable.bg_player_more_sheet);
            final int padH = DeviceUtils.dpToPx(20, activity);
            final int padV = DeviceUtils.dpToPx(12, activity);
            container.setPadding(0, padV, 0, padV);

            final View handle = new View(activity);
            handle.setBackgroundResource(R.drawable.bg_player_sheet_handle);
            final LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(
                    DeviceUtils.dpToPx(36, activity), DeviceUtils.dpToPx(4, activity));
            handleParams.gravity = Gravity.CENTER_HORIZONTAL;
            container.addView(handle, handleParams);

            final NewPipeTextView header = new NewPipeTextView(activity);
            header.setText(R.string.player_more_options);
            header.setTextColor(ContextCompat.getColor(activity, R.color.urmix_player_text));
            header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            header.setTypeface(null, android.graphics.Typeface.BOLD);
            header.setPadding(padH, DeviceUtils.dpToPx(14, activity), padH, padV);
            container.addView(header);

            final boolean shuffled = !player.exoPlayerIsNull()
                    && player.getExoPlayer().getShuffleModeEnabled();
            final int repeatMode = player.exoPlayerIsNull()
                    ? com.google.android.exoplayer2.Player.REPEAT_MODE_OFF
                    : player.getExoPlayer().getRepeatMode();
            final String repeatState = repeatMode
                    == com.google.android.exoplayer2.Player.REPEAT_MODE_ONE
                    ? "1"
                    : (repeatMode == com.google.android.exoplayer2.Player.REPEAT_MODE_ALL
                            ? "ON"
                            : "OFF");

            addVideoMoreRow(activity, dialog, container, R.drawable.urmix_player_shuffle,
                    context.getString(R.string.notification_action_shuffle),
                    shuffled ? "ON" : "OFF",
                    () -> onShuffleClicked());

            addVideoMoreRow(activity, dialog, container, R.drawable.urmix_player_repeat,
                    context.getString(R.string.notification_action_repeat),
                    repeatState,
                    () -> onRepeatClicked());

            if (binding.captionTextView.getVisibility() == View.VISIBLE) {
                addVideoMoreRow(activity, dialog, container, R.drawable.ic_subtitles,
                        context.getString(R.string.caption_setting_title),
                        binding.captionTextView.getText().toString(),
                        this::onCaptionClicked);
            }

            addVideoMoreRow(activity, dialog, container, R.drawable.ic_fullscreen,
                    context.getString(R.string.resize_fit) + " / "
                            + context.getString(R.string.resize_fill),
                    PlayerHelper.resizeTypeOf(context, binding.surfaceView.getResizeMode()),
                    this::onResizeClicked);

            if (binding.audioTrackTextView.getVisibility() == View.VISIBLE) {
                addVideoMoreRow(activity, dialog, container, R.drawable.ic_headset,
                        context.getString(R.string.play_queue_audio_settings),
                        binding.audioTrackTextView.getText().toString(),
                        this::onAudioTracksClicked);
            }

            final boolean hasChapters = !player.getCurrentStreamInfo()
                    .map(StreamInfo::getStreamSegments)
                    .map(List::isEmpty)
                    .orElse(true);
            if (hasChapters) {
                addVideoMoreRow(activity, dialog, container, R.drawable.ic_art_track,
                        context.getString(R.string.chapters),
                        "",
                        this::onSegmentsClicked);
            }

            addVideoMoreRow(activity, dialog, container, R.drawable.ic_watch_later,
                    context.getString(R.string.sleep_timer),
                    "",
                    this::showSleepTimerDialog);

            addVideoMoreRow(activity, dialog, container, R.drawable.ic_playlist_add,
                    context.getString(R.string.add_to_playlist),
                    "",
                    this::openAddToPlaylistDialog);

            addVideoMoreRow(activity, dialog, container, R.drawable.ic_share,
                    context.getString(R.string.share),
                    "",
                    () -> {
                        final PlayQueueItem current = player.getCurrentItem();
                        if (current != null) {
                            ShareUtils.shareText(context, current.getTitle(),
                                    player.getVideoUrlAtCurrentTime(), current.getThumbnails());
                        }
                    });

            addVideoMoreRow(activity, dialog, container, R.drawable.ic_public,
                    context.getString(R.string.open_in_browser),
                    "",
                    () -> player.getCurrentStreamInfo().ifPresent(info ->
                            ShareUtils.openUrlInBrowser(context, info.getOriginalUrl())));

            dialog.setContentView(container);
            dialog.getBehavior().setSkipCollapsed(true);
            dialog.setOnDismissListener(d -> isSomePopupMenuVisible = false);
            isSomePopupMenuVisible = true;
            dialog.setOnShowListener(d -> {
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                }
            });
            dialog.show();
        });
    }

    private void addVideoMoreRow(@NonNull final AppCompatActivity activity,
                                 @NonNull final BottomSheetDialog dialog,
                                 @NonNull final LinearLayout container,
                                 final int iconRes,
                                 @NonNull final String title,
                                 @NonNull final String value,
                                 @NonNull final Runnable action) {
        final int padH = DeviceUtils.dpToPx(20, activity);
        final int padV = DeviceUtils.dpToPx(12, activity);
        final int minRowH = DeviceUtils.dpToPx(48, activity);
        final int iconSize = DeviceUtils.dpToPx(22, activity);

        final LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(minRowH);
        row.setPadding(padH, padV, padH, padV);
        final TypedValue outValue = new TypedValue();
        activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, outValue, true);
        row.setBackgroundResource(outValue.resourceId);

        final ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        icon.setColorFilter(ContextCompat.getColor(activity, R.color.urmix_player_text));
        final LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd(DeviceUtils.dpToPx(16, activity));
        row.addView(icon, iconParams);

        final NewPipeTextView label = new NewPipeTextView(activity);
        label.setText(title);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        label.setTextColor(ContextCompat.getColor(activity, R.color.urmix_player_text));
        row.addView(label, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!value.isEmpty()) {
            final NewPipeTextView valView = new NewPipeTextView(activity);
            valView.setText(value);
            valView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            valView.setTextColor(ContextCompat.getColor(activity, R.color.urmix_player_text_muted));
            row.addView(valView);
        }

        row.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        container.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    public boolean onKeyDown(final int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_SPACE && isFullscreen) {
            player.playPause();
            if (player.isPlaying()) {
                hideControls(0, 0);
            }
            return true;
        }
        return super.onKeyDown(keyCode);
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Video size, orientation, fullscreen
    //////////////////////////////////////////////////////////////////////////*/
    //region Video size, orientation, fullscreen

    private void setupScreenRotationButton() {
        binding.screenRotationButton.setVisibility(!isAudioFirstMode()
                && (globalScreenOrientationLocked(context)
                || isVerticalVideo || DeviceUtils.isTablet(context)
                ) ? View.VISIBLE : View.GONE);
        binding.screenRotationButton.setImageDrawable(AppCompatResources.getDrawable(context,
                isFullscreen ? R.drawable.ic_fullscreen_exit
                        : R.drawable.ic_fullscreen));
    }

    @Override
    public void onVideoSizeChanged(@NonNull final VideoSize videoSize) {
        super.onVideoSizeChanged(videoSize);
        isVerticalVideo = videoSize.width < videoSize.height;

        if (globalScreenOrientationLocked(context)
                && isFullscreen
                && isLandscape() == isVerticalVideo
                && !DeviceUtils.isTv(context)
                && !DeviceUtils.isTablet(context)) {
            // set correct orientation
            player.getFragmentListener().ifPresent(
                    PlayerServiceEventListener::onScreenRotationButtonClicked);
        }

        setupScreenRotationButton();
    }

    public void toggleFullscreen() {
        if (DEBUG) {
            Log.d(TAG, "toggleFullscreen() called");
        }
        final PlayerServiceEventListener fragmentListener = player.getFragmentListener()
                .orElse(null);
        if (fragmentListener == null || player.exoPlayerIsNull()) {
            return;
        }

        isFullscreen = !isFullscreen;
        if (isFullscreen) {
            // Android needs tens milliseconds to send new insets but a user is able to see
            // how controls changes it's position from `0` to `nav bar height` padding.
            // So just hide the controls to hide this visual inconsistency
            hideControls(0, 0);
        } else {
            ViewCompat.requestApplyInsets(binding.playbackControlRoot);
        }
        fragmentListener.onFullscreenStateChanged(isFullscreen);

        binding.metadataView.setVisibility(
                isAudioFirstMode() || isFullscreen ? View.VISIBLE : View.INVISIBLE);
        updateVideoTopLeftButton();
        setupScreenRotationButton();
    }

    public void checkLandscape() {
        // check if landscape is correct
        final boolean videoInLandscapeButNotInFullscreen = isLandscape()
                && !isFullscreen
                && !isAudioFirstMode()
                && !player.isAudioOnly();
        final boolean notPaused = player.getCurrentState() != STATE_COMPLETED
                && player.getCurrentState() != STATE_PAUSED;

        if (videoInLandscapeButNotInFullscreen
                && notPaused
                && !DeviceUtils.isTablet(context)) {
            toggleFullscreen();
        }
    }
    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Getters
    //////////////////////////////////////////////////////////////////////////*/
    //region Getters

    private Optional<Context> getParentContext() {
        return Optional.ofNullable(binding.getRoot().getParent())
                .filter(ViewGroup.class::isInstance)
                .map(parent -> ((ViewGroup) parent).getContext());
    }

    public Optional<AppCompatActivity> getParentActivity() {
        return getParentContext()
                .filter(AppCompatActivity.class::isInstance)
                .map(AppCompatActivity.class::cast);
    }

    public boolean isLandscape() {
        // DisplayMetrics from activity context knows about MultiWindow feature
        // while DisplayMetrics from app context doesn't
        return DeviceUtils.isLandscape(getParentContext().orElse(player.getService()));
    }
    //endregion
}
