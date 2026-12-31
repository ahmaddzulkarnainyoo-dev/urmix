package com.winatra.urmix.player.ui;

import static com.google.android.exoplayer2.Player.REPEAT_MODE_ALL;
import static com.google.android.exoplayer2.Player.REPEAT_MODE_ONE;
import static com.winatra.urmix.MainActivity.DEBUG;
import static com.winatra.urmix.ktx.ViewUtils.animate;
import static com.winatra.urmix.ktx.ViewUtils.animateRotation;
import static com.winatra.urmix.player.Player.RENDERER_UNAVAILABLE;
import static com.winatra.urmix.player.Player.STATE_BUFFERING;
import static com.winatra.urmix.player.Player.STATE_COMPLETED;
import static com.winatra.urmix.player.Player.STATE_PAUSED;
import static com.winatra.urmix.player.Player.STATE_PAUSED_SEEK;
import static com.winatra.urmix.player.Player.STATE_PLAYING;
import static com.winatra.urmix.player.helper.PlayerHelper.formatSpeed;
import static com.winatra.urmix.player.helper.PlayerHelper.getTimeString;
import static com.winatra.urmix.player.helper.PlayerHelper.nextResizeModeAndSaveToPrefs;
import static com.winatra.urmix.player.helper.PlayerHelper.retrieveSeekDurationFromPreferences;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.appcompat.widget.AppCompatImageButton;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.BitmapCompat;
import androidx.core.graphics.Insets;
import androidx.core.math.MathUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player.RepeatMode;
import com.google.android.exoplayer2.Tracks;
import com.google.android.exoplayer2.text.Cue;
import com.google.android.exoplayer2.trackselection.TrackSelectionOverride;
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout;
import com.google.android.exoplayer2.ui.CaptionStyleCompat;
import com.google.android.exoplayer2.ui.SubtitleView;
import com.google.android.exoplayer2.video.VideoSize;

import com.winatra.urmix.App;
import com.winatra.urmix.R;
import com.winatra.urmix.databinding.PlayerBinding;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;
import com.winatra.urmix.fragments.detail.VideoDetailFragment;
import com.winatra.urmix.ktx.AnimationType;
import com.winatra.urmix.player.Player;
import com.winatra.urmix.player.lyrics.LyricLine;
import com.winatra.urmix.player.gesture.BasePlayerGestureListener;
import com.winatra.urmix.player.gesture.DisplayPortion;
import com.winatra.urmix.player.helper.PlayerHelper;
import com.winatra.urmix.player.mediaitem.MediaItemTag;
import com.winatra.urmix.player.playback.SurfaceHolderCallback;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.player.playqueue.PlayQueueItem;
import com.winatra.urmix.player.seekbarpreview.SeekbarPreviewThumbnailHelper;
import com.winatra.urmix.player.seekbarpreview.SeekbarPreviewThumbnailHolder;
import com.winatra.urmix.util.DeviceUtils;
import com.winatra.urmix.util.DisplayMetadata;
import com.winatra.urmix.util.Localization;
import com.winatra.urmix.util.image.CoilHelper;
import com.winatra.urmix.util.external_communication.KoreUtils;
import com.winatra.urmix.util.external_communication.ShareUtils;
import com.winatra.urmix.views.player.PlayerFastSeekOverlay;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public abstract class VideoPlayerUi extends PlayerUi implements SeekBar.OnSeekBarChangeListener,
        PopupMenu.OnMenuItemClickListener, PopupMenu.OnDismissListener {
    private static final String TAG = VideoPlayerUi.class.getSimpleName();

    // time constants
    public static final long DEFAULT_CONTROLS_DURATION = 300; // 300 millis
    public static final long DEFAULT_CONTROLS_HIDE_TIME = 3000;  // 3 Seconds
    public static final long DPAD_CONTROLS_HIDE_TIME = 7000;  // 7 Seconds
    public static final int SEEK_OVERLAY_DURATION = 450; // 450 millis

    // other constants (TODO remove playback speeds and use normal menu for popup, too)
    protected static final float[] PLAYBACK_SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};

    private enum PlayButtonAction {
        PLAY, PAUSE, REPLAY
    }
    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    protected PlayerBinding binding;
    protected final Handler controlsVisibilityHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private SurfaceHolderCallback surfaceHolderCallback;
    boolean surfaceIsSetup = false;
    // URMIX audio-first (v1.0.2): default tampilkan cover art, video hanya bila toggle ON
    private boolean showVideoSurface = false;
    protected boolean hasVideoContent = false;
    private boolean hasQualityOptions = false;
    private boolean hasSubtitleCues = false;
    private boolean hasManualCaptionSelection = false;
    private boolean audioFirstCaptionAutoSelected = false;
    private final List<AudioLyricCue> audioLyricCues = new ArrayList<>();
    private String currentAudioLyricCue = "";
    private boolean useAudioLyricLines = false;
    private boolean externalAudioLyricsLoaded = false;
    private int activeAudioLyricLine = -2;
    protected boolean audioLyricsExpanded = false;
    @Nullable
    private Tracks availableTracks;

    private static final class AudioLyricCue {
        private final long positionMs;
        private final String text;

        private AudioLyricCue(final long positionMs, @NonNull final String text) {
            this.positionMs = positionMs;
            this.text = text;
        }
    }
    /*//////////////////////////////////////////////////////////////////////////
    // Popup menus ("popup" means that they pop up, not that they belong to the popup player)
    //////////////////////////////////////////////////////////////////////////*/

    private static final int POPUP_MENU_ID_QUALITY = 69;
    private static final int POPUP_MENU_ID_AUDIO_TRACK = 70;
    private static final int POPUP_MENU_ID_PLAYBACK_SPEED = 79;
    private static final int POPUP_MENU_ID_CAPTION = 89;

    protected boolean isSomePopupMenuVisible = false;
    private PopupMenu qualityPopupMenu;
    private PopupMenu audioTrackPopupMenu;
    protected PopupMenu playbackSpeedPopupMenu;
    private PopupMenu captionPopupMenu;
    /*//////////////////////////////////////////////////////////////////////////
    // Gestures
    //////////////////////////////////////////////////////////////////////////*/

    private GestureDetector gestureDetector;
    private BasePlayerGestureListener playerGestureListener;
    @Nullable
    private View.OnLayoutChangeListener onLayoutChangeListener = null;

    @NonNull
    private final SeekbarPreviewThumbnailHolder seekbarPreviewThumbnailHolder =
            new SeekbarPreviewThumbnailHolder();
    /*//////////////////////////////////////////////////////////////////////////
    // Constructor, setup, destroy
    //////////////////////////////////////////////////////////////////////////*/
    //region Constructor, setup, destroy

    protected VideoPlayerUi(@NonNull final Player player,
                            @NonNull final PlayerBinding playerBinding) {
        super(player);
        binding = playerBinding;
        setupFromView();
    }

    public void setupFromView() {
        initViews();
        initListeners();
        setupPlayerSeekOverlay();
    }

    private void initViews() {
        setupSubtitleView();

        binding.resizeTextView
                .setText(PlayerHelper.resizeTypeOf(context, binding.surfaceView.getResizeMode()));

        final ContextThemeWrapper themeWrapper = new ContextThemeWrapper(context,
                R.style.DarkPopupMenu);

        qualityPopupMenu = new PopupMenu(themeWrapper, binding.qualityTextView);
        audioTrackPopupMenu = new PopupMenu(themeWrapper, binding.audioTrackTextView);
        playbackSpeedPopupMenu = new PopupMenu(context, binding.playbackSpeed);
        captionPopupMenu = new PopupMenu(themeWrapper, binding.captionTextView);

        binding.progressBarLoadingPanel.getIndeterminateDrawable()
                .setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.MULTIPLY));

        binding.titleTextView.setSelected(true);
        binding.channelTextView.setSelected(true);
        binding.audioTitleTextView.setSelected(true);
        binding.audioChannelTextView.setSelected(true);

        // Prevent hiding of bottom sheet via swipe inside queue
        binding.itemsList.setNestedScrollingEnabled(false);
    }

    abstract BasePlayerGestureListener buildGestureListener();

    /**
     * URMIX audio-first (v1.0.2): default tampilkan cover art, video hanya bila toggle ON.
     * Visibility-only swap — tidak recreate ExoPlayer.
     */
    protected void applyAudioFirstVisibility() {
        final boolean showVideo = showVideoSurface && hasVideoContent;
        binding.surfaceView.setVisibility(showVideo ? View.VISIBLE : View.GONE);
        if (binding.albumArtFull != null) {
            binding.albumArtFull.setVisibility(showVideo ? View.GONE : View.VISIBLE);
        }
        if (this instanceof MainPlayerUi) {
            binding.surfaceForeground.setVisibility(showVideo ? View.VISIBLE : View.GONE);
            if (!showVideo) {
                binding.endScreen.setVisibility(View.GONE);
            }
        }
        if (showVideo) {
            setupSubtitleView();
            binding.subtitleView.setBottomPaddingFraction(
                    SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION);
        } else {
            binding.subtitleView.setApplyEmbeddedStyles(false);
            binding.subtitleView.setStyle(new CaptionStyleCompat(
                    Color.WHITE,
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                    Color.BLACK,
                    null));
            binding.subtitleView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            binding.subtitleView.setBottomPaddingFraction(0.22f);
        }
        binding.subtitleView.setVisibility(
                (showVideo || !(this instanceof MainPlayerUi)) && hasSubtitleCues
                        ? View.VISIBLE : View.GONE);
        updateActiveAudioLyric(player.exoPlayerIsNull()
                ? 0 : (int) player.getExoPlayer().getCurrentPosition());
        if (this instanceof MainPlayerUi) {
            binding.qualityTextView.setVisibility(
                    showVideoSurface && hasQualityOptions ? View.VISIBLE : View.GONE);
            binding.playbackSpeed.setVisibility(
                    showVideoSurface ? View.VISIBLE : View.GONE);
        }
        final int videoToggleDescription = showVideo
                ? R.string.show_audio : R.string.show_video;
        binding.fullScreenButton.setContentDescription(context.getString(videoToggleDescription));
        binding.audioVideoToggleButton.setContentDescription(
                context.getString(videoToggleDescription));
    }

    public boolean isAudioFirstMode() {
        return this instanceof MainPlayerUi && !showVideoSurface;
    }
    protected void toggleVideoSurface() {
        showVideoSurface = !showVideoSurface;
        if (this instanceof MainPlayerUi) {
            player.setMainPlayerVideoModeEnabled(showVideoSurface);
            player.useVideoAndSubtitles(showVideoSurface);
        }
        final int rendererIndex = player.getCaptionRendererIndex();
        if (showVideoSurface) {
            if (audioFirstCaptionAutoSelected && rendererIndex != RENDERER_UNAVAILABLE
                    && !hasManualCaptionSelection
                    && player.getPrefs().getString(
                    context.getString(R.string.caption_user_set_key), null) == null) {
                player.getTrackSelector().setParameters(player.getTrackSelector()
                        .buildUponParameters().setRendererDisabled(rendererIndex, true));
                audioFirstCaptionAutoSelected = false;
            }
        } else if (this instanceof MainPlayerUi && availableTracks != null) {
            autoSelectFirstCaptionTrack(availableTracks.getGroups().stream()
                    .filter(group -> group.getType() == C.TRACK_TYPE_TEXT)
                    .collect(Collectors.toList()));
        }
        if (this instanceof MainPlayerUi && !showVideoSurface
                && ((MainPlayerUi) this).isFullscreen()) {
            ((MainPlayerUi) this).toggleFullscreen();
        }
        applyAudioFirstVisibility();
        if (this instanceof MainPlayerUi) {
            context.sendBroadcast(new Intent(VideoDetailFragment.ACTION_AUDIO_FIRST_MODE_CHANGED)
                    .setPackage(App.PACKAGE_NAME));
        }
    }
    private boolean isMainPlayerAudioFirstMode() {
        return this instanceof MainPlayerUi && !showVideoSurface;
    }

    private void setAudioIdleStatusVisible(final boolean visible) {
        final View idleStatus = binding.getRoot().findViewById(R.id.audioIdleStatus);
        if (idleStatus != null) {
            final boolean controlsVisible = binding.playbackControlRoot.getVisibility()
                    == View.VISIBLE
                    && binding.playbackControlRoot.getAlpha() > 0f;
            idleStatus.setVisibility(isMainPlayerAudioFirstMode() && visible && !controlsVisible
                    ? View.VISIBLE : View.GONE);
        }
    }

    protected void initListeners() {
        binding.qualityTextView.setOnClickListener(makeOnClickListener(this::onQualityClicked));
        binding.audioTrackTextView.setOnClickListener(
                makeOnClickListener(this::onAudioTracksClicked));
        binding.playbackSpeed.setOnClickListener(makeOnClickListener(this::onPlaybackSpeedClicked));

        binding.playbackSeekBar.setOnSeekBarChangeListener(this);
        binding.captionTextView.setOnClickListener(makeOnClickListener(this::onCaptionClicked));
        binding.resizeTextView.setOnClickListener(makeOnClickListener(this::onResizeClicked));
        binding.playbackLiveSync.setOnClickListener(makeOnClickListener(player::seekToDefault));

        playerGestureListener = buildGestureListener();
        gestureDetector = new GestureDetector(context, playerGestureListener);
        binding.getRoot().setOnTouchListener(playerGestureListener);

        binding.repeatButton.setOnClickListener(v -> onRepeatClicked());
        binding.shuffleButton.setOnClickListener(v -> onShuffleClicked());

        binding.playPauseButton.setOnClickListener(makeOnClickListener(player::playPause));
        binding.playPreviousButton.setOnClickListener(makeOnClickListener(player::playPrevious));
        binding.playNextButton.setOnClickListener(makeOnClickListener(player::playNext));

        binding.moreOptionsButton.setOnClickListener(
                makeOnClickListener(this::onMoreOptionsClicked));
        binding.share.setOnClickListener(makeOnClickListener(() -> {
            final PlayQueueItem currentItem = player.getCurrentItem();
            if (currentItem != null) {
                ShareUtils.shareText(context, currentItem.getTitle(),
                        player.getVideoUrlAtCurrentTime(), currentItem.getThumbnails());
            }
        }));
        binding.share.setOnLongClickListener(v -> {
            ShareUtils.copyToClipboard(context, player.getVideoUrlAtCurrentTime());
            return true;
        });
        binding.fullScreenButton.setOnClickListener(
                makeOnClickListener(this::toggleVideoSurface));
        binding.playWithKodi.setOnClickListener(makeOnClickListener(this::onPlayWithKodiClicked));
        binding.openInBrowser.setOnClickListener(makeOnClickListener(this::onOpenInBrowserClicked));
        binding.playerCloseButton.setOnClickListener(makeOnClickListener(() ->
                // set package to this app's package to prevent the intent from being seen outside
                context.sendBroadcast(new Intent(VideoDetailFragment.ACTION_HIDE_MAIN_PLAYER)
                        .setPackage(App.PACKAGE_NAME))
        ));
        binding.switchMute.setOnClickListener(makeOnClickListener(player::toggleMute));

        ViewCompat.setOnApplyWindowInsetsListener(binding.itemsListPanel, (view, windowInsets) -> {
            final Insets cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
            if (!cutout.equals(Insets.NONE)) {
                view.setPadding(cutout.left, cutout.top, cutout.right, cutout.bottom);
            }
            return windowInsets;
        });

        // PlaybackControlRoot already consumed window insets but we should pass them to
        // player_overlays and fast_seek_overlay too. Without it they will be off-centered.
        onLayoutChangeListener =
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    binding.playerOverlays.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
                            v.getPaddingRight(), v.getPaddingBottom());
                    final RelativeLayout.LayoutParams fastSeekParams = (RelativeLayout.LayoutParams)
                            binding.fastSeekOverlay.getLayoutParams();
                    fastSeekParams.leftMargin = -v.getPaddingRight();
                    fastSeekParams.topMargin = -v.getPaddingBottom();
                    fastSeekParams.rightMargin = -v.getPaddingLeft();
                    fastSeekParams.bottomMargin = -v.getPaddingTop();
                };
        binding.playbackControlRoot.addOnLayoutChangeListener(onLayoutChangeListener);
    }

    protected void deinitListeners() {
        binding.qualityTextView.setOnClickListener(null);
        binding.audioTrackTextView.setOnClickListener(null);
        binding.playbackSpeed.setOnClickListener(null);
        binding.playbackSeekBar.setOnSeekBarChangeListener(null);
        binding.captionTextView.setOnClickListener(null);
        binding.resizeTextView.setOnClickListener(null);
        binding.playbackLiveSync.setOnClickListener(null);

        binding.getRoot().setOnTouchListener(null);
        playerGestureListener = null;
        gestureDetector = null;

        binding.repeatButton.setOnClickListener(null);
        binding.shuffleButton.setOnClickListener(null);

        binding.playPauseButton.setOnClickListener(null);
        binding.playPreviousButton.setOnClickListener(null);
        binding.playNextButton.setOnClickListener(null);

        binding.moreOptionsButton.setOnClickListener(null);
        binding.moreOptionsButton.setOnLongClickListener(null);
        binding.share.setOnClickListener(null);
        binding.share.setOnLongClickListener(null);
        binding.fullScreenButton.setOnClickListener(null);
        binding.screenRotationButton.setOnClickListener(null);
        binding.playWithKodi.setOnClickListener(null);
        binding.openInBrowser.setOnClickListener(null);
        binding.playerCloseButton.setOnClickListener(null);
        binding.switchMute.setOnClickListener(null);

        ViewCompat.setOnApplyWindowInsetsListener(binding.itemsListPanel, null);

        binding.playbackControlRoot.removeOnLayoutChangeListener(onLayoutChangeListener);
    }

    /**
     * Initializes the Fast-For/Backward overlay.
     */
    private void setupPlayerSeekOverlay() {
        binding.fastSeekOverlay
                .seekSecondsSupplier(() -> retrieveSeekDurationFromPreferences(player) / 1000)
                .performListener(new PlayerFastSeekOverlay.PerformListener() {

                    @Override
                    public void onDoubleTap() {
                        animate(binding.fastSeekOverlay, true, SEEK_OVERLAY_DURATION);
                    }

                    @Override
                    public void onDoubleTapEnd() {
                        animate(binding.fastSeekOverlay, false, SEEK_OVERLAY_DURATION);
                    }

                    @NonNull
                    @Override
                    public FastSeekDirection getFastSeekDirection(
                            @NonNull final DisplayPortion portion
                    ) {
                        if (player.exoPlayerIsNull()) {
                            // Abort seeking
                            playerGestureListener.endMultiDoubleTap();
                            return FastSeekDirection.NONE;
                        }
                        if (portion == DisplayPortion.LEFT) {
                            // Check if it's possible to rewind
                            // Small puffer to eliminate infinite rewind seeking
                            if (player.getExoPlayer().getCurrentPosition() < 500L) {
                                return FastSeekDirection.NONE;
                            }
                            return FastSeekDirection.BACKWARD;
                        } else if (portion == DisplayPortion.RIGHT) {
                            // Check if it's possible to fast-forward
                            if (player.getCurrentState() == STATE_COMPLETED
                                    || player.getExoPlayer().getCurrentPosition()
                                    >= player.getExoPlayer().getDuration()) {
                                return FastSeekDirection.NONE;
                            }
                            return FastSeekDirection.FORWARD;
                        }
                        /* portion == DisplayPortion.MIDDLE */
                        return FastSeekDirection.NONE;
                    }

                    @Override
                    public void seek(final boolean forward) {
                        playerGestureListener.keepInDoubleTapMode();
                        if (forward) {
                            player.fastForward();
                        } else {
                            player.fastRewind();
                        }
                    }
                });
        playerGestureListener.doubleTapControls(binding.fastSeekOverlay);
    }

    public void deinitPlayerSeekOverlay() {
        binding.fastSeekOverlay
                .seekSecondsSupplier(null)
                .performListener(null);
    }

    @Override
    public void setupAfterIntent() {
        super.setupAfterIntent();
        restoreMainPlayerPresentationMode();
        setupElementsVisibility();
        setupElementsSize(context.getResources());
        binding.getRoot().setVisibility(View.VISIBLE);
        binding.playPauseButton.requestFocus();
    }

    protected void restoreMainPlayerPresentationMode() {
        if (this instanceof MainPlayerUi) {
            showVideoSurface = player.isMainPlayerVideoModeEnabled();
            applyAudioFirstVisibility();
        }
    }

    @Override
    public void initPlayer() {
        super.initPlayer();
        setupVideoSurfaceIfNeeded();
    }

    @Override
    public void initPlayback() {
        super.initPlayback();

        // #6825 - Ensure that the shuffle-button is in the correct state on the UI
        setShuffleButton(player.getExoPlayer().getShuffleModeEnabled());

        // Set repeat button to the correct UI state
        setRepeatButton(player.getExoPlayer().getRepeatMode());

    }

    public abstract void removeViewFromParent();

    @Override
    public void destroyPlayer() {
        super.destroyPlayer();
        clearVideoSurface();
    }

    @Override
    public void destroy() {
        super.destroy();
        binding.endScreen.setImageDrawable(null);
        deinitPlayerSeekOverlay();
        deinitListeners();
    }

    protected void setupElementsVisibility() {
        setMuteButton(player.isMuted());
        animateRotation(binding.moreOptionsButton, DEFAULT_CONTROLS_DURATION, 0);
    }

    protected abstract void setupElementsSize(Resources resources);

    protected void setupElementsSize(final int buttonsMinWidth,
                                     final int playerTopPad,
                                     final int controlsPad,
                                     final int buttonsPad) {
        binding.topControls.setPaddingRelative(controlsPad, playerTopPad, controlsPad, 0);
        binding.bottomControls.setPaddingRelative(controlsPad, 0, controlsPad, 0);
        binding.qualityTextView.setPadding(buttonsPad, buttonsPad, buttonsPad, buttonsPad);
        binding.audioTrackTextView.setPadding(buttonsPad, buttonsPad, buttonsPad, buttonsPad);
        binding.playbackSpeed.setPadding(buttonsPad, buttonsPad, buttonsPad, buttonsPad);
        binding.playbackSpeed.setMinimumWidth(buttonsMinWidth);
        binding.captionTextView.setPadding(buttonsPad, buttonsPad, buttonsPad, buttonsPad);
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
            // When the orientation changes, the screen height might be smaller. If the end screen
            // thumbnail is not re-scaled, it can be larger than the current screen height and thus
            // enlarging the whole player. This causes the seekbar to be out of the visible area.
            updateEndScreenThumbnail(player.getThumbnail());
        }
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Thumbnail
    //////////////////////////////////////////////////////////////////////////*/
    //region Thumbnail

    /**
     * Scale the player audio / end screen thumbnail down if necessary.
     * <p>
     * This is necessary when the thumbnail's height is larger than the device's height
     * and thus is enlarging the player's height
     * causing the bottom playback controls to be out of the visible screen.
     * </p>
     */
    @Override
    public void onThumbnailLoaded(@Nullable final Bitmap bitmap) {
        super.onThumbnailLoaded(bitmap);
        updateEndScreenThumbnail(bitmap);
    }

    private void updateEndScreenThumbnail(@Nullable final Bitmap thumbnail) {
        if (thumbnail == null) {
            // remove end screen thumbnail
            binding.endScreen.setImageDrawable(null);
            return;
        }

        final float endScreenHeight = calculateMaxEndScreenThumbnailHeight(thumbnail);
        final Bitmap endScreenBitmap = BitmapCompat.createScaledBitmap(
                thumbnail,
                (int) (thumbnail.getWidth() / (thumbnail.getHeight() / endScreenHeight)),
                (int) endScreenHeight,
                null,
                true);

        if (DEBUG) {
            Log.d(TAG, "Thumbnail - onThumbnailLoaded() called with: "
                    + "currentThumbnail = [" + thumbnail + "], "
                    + thumbnail.getWidth() + "x" + thumbnail.getHeight()
                    + ", scaled end screen height = " + endScreenHeight
                    + ", scaled end screen width = " + endScreenBitmap.getWidth());
        }

        binding.endScreen.setImageBitmap(endScreenBitmap);
    }

    protected abstract float calculateMaxEndScreenThumbnailHeight(@NonNull Bitmap bitmap);
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Progress loop and updates
    //////////////////////////////////////////////////////////////////////////*/
    //region Progress loop and updates

    @Override
    public void onUpdateProgress(final int currentProgress,
                                 final int duration,
                                 final int bufferPercent) {

        updateActiveAudioLyric(currentProgress);
        if (duration != binding.playbackSeekBar.getMax()) {
            setVideoDurationToControls(duration);
        }
        if (player.getCurrentState() != STATE_PAUSED) {
            updatePlayBackElementsCurrentDuration(currentProgress);
        }
        if (player.isLoading() || bufferPercent > 90) {
            binding.playbackSeekBar.setSecondaryProgress(
                    (int) (binding.playbackSeekBar.getMax() * ((float) bufferPercent / 100)));
        }
        if (DEBUG && bufferPercent % 20 == 0) { //Limit log
            Log.d(TAG, "notifyProgressUpdateToListeners() called with: "
                    + "isVisible = " + isControlsVisible() + ", "
                    + "currentProgress = [" + currentProgress + "], "
                    + "duration = [" + duration + "], bufferPercent = [" + bufferPercent + "]");
        }
        binding.playbackLiveSync.setClickable(!player.isLiveEdge());
    }

    /**
     * Sets the current duration into the corresponding elements.
     *
     * @param currentProgress the current progress, in milliseconds
     */
    private void updatePlayBackElementsCurrentDuration(final int currentProgress) {
        // Don't set seekbar progress while user is seeking
        if (player.getCurrentState() != STATE_PAUSED_SEEK) {
            binding.playbackSeekBar.setProgress(currentProgress);
        }
        binding.playbackCurrentTime.setText(getTimeString(currentProgress));
        final ProgressBar idleProgress = binding.getRoot().findViewById(R.id.audioIdleProgress);
        if (idleProgress != null && binding.playbackSeekBar.getMax() > 0) {
            idleProgress.setProgress((int) ((long) currentProgress * 1000
                    / binding.playbackSeekBar.getMax()));
        }
    }

    /**
     * Sets the video duration time into all control components (e.g. seekbar).
     *
     * @param duration the video duration, in milliseconds
     */
    private void setVideoDurationToControls(final int duration) {
        binding.playbackEndTime.setText(duration > 0 ? getTimeString(duration) : "");

        binding.playbackSeekBar.setMax(Math.max(duration, 0));
        binding.playbackSeekBar.setEnabled(duration > 0);
        // This is important for Android TVs otherwise it would apply the default from
        // setMax/Min methods which is (max - min) / 20
        binding.playbackSeekBar.setKeyProgressIncrement(
                PlayerHelper.retrieveSeekDurationFromPreferences(player));
        final ProgressBar idleProgress = binding.getRoot().findViewById(R.id.audioIdleProgress);
        if (idleProgress != null) {
            idleProgress.setMax(1000);
        }
    }

    @Override // seekbar listener
    public void onProgressChanged(final SeekBar seekBar, final int progress,
                                  final boolean fromUser) {
        // Currently we don't need method execution when fromUser is false
        if (!fromUser) {
            return;
        }
        if (DEBUG) {
            Log.d(TAG, "onProgressChanged() called with: "
                    + "seekBar = [" + seekBar + "], progress = [" + progress + "]");
        }

        binding.currentDisplaySeek.setText(getTimeString(progress));

        // Seekbar Preview Thumbnail
        SeekbarPreviewThumbnailHelper
                .tryResizeAndSetSeekbarPreviewThumbnail(
                        player.getContext(),
                        seekbarPreviewThumbnailHolder.getBitmapAt(progress).orElse(null),
                        binding.currentSeekbarPreviewThumbnail,
                        binding.subtitleView::getWidth);

        adjustSeekbarPreviewContainer();
    }

    private void adjustSeekbarPreviewContainer() {
        try {
            // Should only be required when an error occurred before
            // and the layout was positioned in the center
            binding.bottomSeekbarPreviewLayout.setGravity(Gravity.NO_GRAVITY);

            // Calculate the current left position of seekbar progress in px
            // More info: https://stackoverflow.com/q/20493577
            final int currentSeekbarLeft =
                    binding.playbackSeekBar.getLeft()
                            + binding.playbackSeekBar.getPaddingLeft()
                            + binding.playbackSeekBar.getThumb().getBounds().left;

            // Calculate the (unchecked) left position of the container
            final int uncheckedContainerLeft =
                    currentSeekbarLeft - (binding.seekbarPreviewContainer.getWidth() / 2);

            // Fix the position so it's within the boundaries
            final int checkedContainerLeft = MathUtils.clamp(uncheckedContainerLeft,
                    0, binding.playbackWindowRoot.getWidth()
                            - binding.seekbarPreviewContainer.getWidth());

            // See also: https://stackoverflow.com/a/23249734
            final LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(
                            binding.seekbarPreviewContainer.getLayoutParams());
            params.setMarginStart(checkedContainerLeft);
            binding.seekbarPreviewContainer.setLayoutParams(params);
        } catch (final Exception ex) {
            Log.e(TAG, "Failed to adjust seekbarPreviewContainer", ex);
            // Fallback - position in the middle
            binding.bottomSeekbarPreviewLayout.setGravity(Gravity.CENTER);
        }
    }

    @Override // seekbar listener
    public void onStartTrackingTouch(final SeekBar seekBar) {
        if (DEBUG) {
            Log.d(TAG, "onStartTrackingTouch() called with: seekBar = [" + seekBar + "]");
        }
        if (player.getCurrentState() != STATE_PAUSED_SEEK) {
            player.changeState(STATE_PAUSED_SEEK);
        }

        showControls(0);
        animate(binding.currentDisplaySeek, true, DEFAULT_CONTROLS_DURATION,
                AnimationType.SCALE_AND_ALPHA);
        animate(binding.currentSeekbarPreviewThumbnail, true, DEFAULT_CONTROLS_DURATION,
                AnimationType.SCALE_AND_ALPHA);
    }

    @Override // seekbar listener
    public void onStopTrackingTouch(final SeekBar seekBar) {
        if (DEBUG) {
            Log.d(TAG, "onStopTrackingTouch() called with: seekBar = [" + seekBar + "]");
        }

        player.seekTo(seekBar.getProgress());
        if (player.getExoPlayer().getDuration() == seekBar.getProgress()) {
            player.getExoPlayer().play();
        }

        binding.playbackCurrentTime.setText(getTimeString(seekBar.getProgress()));
        animate(binding.currentDisplaySeek, false, 200, AnimationType.SCALE_AND_ALPHA);
        animate(binding.currentSeekbarPreviewThumbnail, false, 200, AnimationType.SCALE_AND_ALPHA);

        if (player.getCurrentState() == STATE_PAUSED_SEEK) {
            player.changeState(STATE_BUFFERING);
        }
        if (!player.isProgressLoopRunning()) {
            player.startProgressLoop();
        }

        showControlsThenHide();
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Controls showing / hiding
    //////////////////////////////////////////////////////////////////////////*/
    //region Controls showing / hiding

    public boolean isControlsVisible() {
        return binding != null && binding.playbackControlRoot.getVisibility() == View.VISIBLE;
    }

    public void showControlsThenHide() {
        if (DEBUG) {
            Log.d(TAG, "showControlsThenHide() called");
        }

        showOrHideButtons();
        showSystemUIPartially();

        final long hideTime = binding.playbackControlRoot.isInTouchMode()
                ? DEFAULT_CONTROLS_HIDE_TIME
                : DPAD_CONTROLS_HIDE_TIME;

        showHideShadow(true, DEFAULT_CONTROLS_DURATION);
        if (isMainPlayerAudioFirstMode() || !player.isPlaying()) {
            animate(binding.playbackControlRoot, true, DEFAULT_CONTROLS_DURATION);
        } else {
            animate(binding.playbackControlRoot, true, DEFAULT_CONTROLS_DURATION,
                    AnimationType.ALPHA, 0,
                    () -> hideControls(DEFAULT_CONTROLS_DURATION, hideTime));
        }
    }

    public void showControls(final long duration) {
        if (DEBUG) {
            Log.d(TAG, "showControls() called");
        }
        showOrHideButtons();
        showSystemUIPartially();
        controlsVisibilityHandler.removeCallbacksAndMessages(null);
        setAudioIdleStatusVisible(false);
        showHideShadow(true, duration);
        animate(binding.playbackControlRoot, true, duration);
    }

    public void hideControls(final long duration, final long delay) {
        if (DEBUG) {
            Log.d(TAG, "hideControls() called with: duration = [" + duration
                    + "], delay = [" + delay + "]");
        }

        if (isMainPlayerAudioFirstMode() && delay > 0) {
            controlsVisibilityHandler.removeCallbacksAndMessages(null);
            return;
        }

        showOrHideButtons();

        controlsVisibilityHandler.removeCallbacksAndMessages(null);
        controlsVisibilityHandler.postDelayed(() -> {
            showHideShadow(false, duration);
            animate(binding.playbackControlRoot, false, duration, AnimationType.ALPHA,
                    0, () -> {
                        setAudioIdleStatusVisible(true);
                        hideSystemUIIfNeeded();
                    });
        }, delay);
    }

    public void showHideShadow(final boolean show, final long duration) {
        if (isMainPlayerAudioFirstMode()) {
            binding.playbackControlsShadow.setVisibility(View.GONE);
        } else {
            animate(binding.playbackControlsShadow, show, duration, AnimationType.ALPHA, 0, null);
        }
        animate(binding.playerTopShadow, show, duration, AnimationType.ALPHA, 0, null);
        animate(binding.playerBottomShadow, show, duration, AnimationType.ALPHA, 0, null);
    }

    protected void showOrHideButtons() {
        @Nullable final PlayQueue playQueue = player.getPlayQueue();
        if (playQueue == null) {
            return;
        }

        final boolean showPrev = playQueue.getIndex() != 0;
        final boolean showNext = playQueue.getIndex() + 1 != playQueue.getStreams().size();
        if (this instanceof MainPlayerUi) {
            binding.playPreviousButton.setVisibility(View.VISIBLE);
            binding.playPreviousButton.setEnabled(showPrev);
            binding.playPreviousButton.setAlpha(showPrev ? 1.0f : 0.38f);
            binding.playNextButton.setVisibility(View.VISIBLE);
            binding.playNextButton.setEnabled(showNext);
            binding.playNextButton.setAlpha(showNext ? 1.0f : 0.38f);
        } else {
            binding.playPreviousButton.setEnabled(showPrev);
            binding.playPreviousButton.setVisibility(showPrev ? View.VISIBLE : View.INVISIBLE);
            binding.playPreviousButton.setAlpha(showPrev ? 1.0f : 0.0f);
            binding.playNextButton.setEnabled(showNext);
            binding.playNextButton.setVisibility(showNext ? View.VISIBLE : View.INVISIBLE);
            binding.playNextButton.setAlpha(showNext ? 1.0f : 0.0f);
        }
    }

    protected void showSystemUIPartially() {
        // system UI is really changed only by MainPlayerUi, so overridden there
    }

    protected void hideSystemUIIfNeeded() {
        // system UI is really changed only by MainPlayerUi, so overridden there
    }

    protected boolean isAnyListViewOpen() {
        // only MainPlayerUi has list views for the queue and for segments, so overridden there
        return false;
    }

    public boolean isFullscreen() {
        // only MainPlayerUi can be in fullscreen, so overridden there
        return false;
    }

    /**
     * Update the play/pause button ({@link R.id.playPauseButton}) to reflect the action
     * that will be performed when the button is clicked..
     * @param action the action that is performed when the play/pause button is clicked
     */
    private void updatePlayPauseButton(final PlayButtonAction action) {
        final AppCompatImageButton button = binding.playPauseButton;
        switch (action) {
            case PLAY:
                button.setContentDescription(context.getString(R.string.play));
                button.setImageResource(R.drawable.urmix_player_play);
                break;
            case PAUSE:
                button.setContentDescription(context.getString(R.string.pause));
                button.setImageResource(R.drawable.urmix_player_pause);
                break;
            case REPLAY:
                button.setContentDescription(context.getString(R.string.replay));
                button.setImageResource(R.drawable.ic_replay);
                break;
        }
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Playback states
    //////////////////////////////////////////////////////////////////////////*/
    //region Playback states

    @Override
    public void onPrepared() {
        super.onPrepared();
        setVideoDurationToControls(player.getDurationMillis());
        binding.playbackSpeed.setText(formatSpeed(player.getPlaybackSpeed()));
    }

    protected void setPlayButtonLoading(final boolean loading) {
        final View spinner = binding.getRoot().findViewById(R.id.playPauseLoadingSpinner);
        if (spinner == null) {
            return;
        }
        final boolean showSpinner = loading && isMainPlayerAudioFirstMode();
        spinner.setVisibility(showSpinner ? View.VISIBLE : View.GONE);
        binding.playPauseButton.setImageAlpha(showSpinner ? 0 : 255);
    }

    @Override
    public void onBlocked() {
        super.onBlocked();

        setPlayButtonLoading(false);

        // if we are e.g. switching players, hide controls
        hideControls(DEFAULT_CONTROLS_DURATION, 0);

        binding.playbackSeekBar.setEnabled(false);

        binding.loadingPanel.setBackgroundColor(Color.BLACK);
        animate(binding.loadingPanel, true, 0);
        if (isMainPlayerAudioFirstMode()) {
            binding.surfaceForeground.setVisibility(View.GONE);
        } else {
            animate(binding.surfaceForeground, true, 100);
        }

        updatePlayPauseButton(PlayButtonAction.PLAY);
        animatePlayButtons(false, 100);
        binding.getRoot().setKeepScreenOn(false);
    }

    @Override
    public void onPlaying() {
        super.onPlaying();

        updateStreamRelatedViews();
        setPlayButtonLoading(false);

        binding.playbackSeekBar.setEnabled(player.getDurationMillis() > 0);

        binding.loadingPanel.setVisibility(View.GONE);

        animate(binding.currentDisplaySeek, false, 200, AnimationType.SCALE_AND_ALPHA);

        animate(binding.playPauseButton, false, 80, AnimationType.SCALE_AND_ALPHA, 0,
                () -> {
                    updatePlayPauseButton(PlayButtonAction.PAUSE);
                    animatePlayButtons(true, 200);
                    if (!isAnyListViewOpen()) {
                        binding.playPauseButton.requestFocus();
                    }
                });

        binding.getRoot().setKeepScreenOn(true);
    }

    @Override
    public void onBuffering() {
        super.onBuffering();
        if (isMainPlayerAudioFirstMode()) {
            binding.loadingPanel.setVisibility(View.GONE);
            setPlayButtonLoading(true);
        } else {
            binding.loadingPanel.setBackgroundColor(Color.TRANSPARENT);
            binding.loadingPanel.setVisibility(View.VISIBLE);
        }
        binding.getRoot().setKeepScreenOn(true);
    }

    @Override
    public void onPaused() {
        super.onPaused();

        // Don't let UI elements popup during double tap seeking. This state is entered sometimes
        // during seeking/loading. This if-else check ensures that the controls aren't popping up.
        if (!playerGestureListener.isDoubleTapping()) {
            showControls(400);
            setPlayButtonLoading(false);
            binding.loadingPanel.setVisibility(View.GONE);

            animate(binding.playPauseButton, false, 80, AnimationType.SCALE_AND_ALPHA, 0,
                    () -> {
                        updatePlayPauseButton(PlayButtonAction.PLAY);
                        animatePlayButtons(true, 200);
                        if (!isAnyListViewOpen()) {
                            binding.playPauseButton.requestFocus();
                        }
                    });
        }

        binding.getRoot().setKeepScreenOn(false);
    }

    @Override
    public void onPausedSeek() {
        super.onPausedSeek();
        animatePlayButtons(false, 100);
        binding.getRoot().setKeepScreenOn(true);
    }

    @Override
    public void onCompleted() {
        super.onCompleted();

        animate(binding.playPauseButton, false, 0, AnimationType.SCALE_AND_ALPHA, 0,
                () -> {
                    updatePlayPauseButton(PlayButtonAction.REPLAY);
                    animatePlayButtons(true, DEFAULT_CONTROLS_DURATION);
                });

        binding.getRoot().setKeepScreenOn(false);

        // When a (short) video ends the elements have to display the correct values - see #6180
        updatePlayBackElementsCurrentDuration(binding.playbackSeekBar.getMax());

        showControls(500);
        animate(binding.currentDisplaySeek, false, 200, AnimationType.SCALE_AND_ALPHA);
        binding.loadingPanel.setVisibility(View.GONE);
        if (isMainPlayerAudioFirstMode()) {
            binding.surfaceForeground.setVisibility(View.GONE);
        } else {
            animate(binding.surfaceForeground, true, 100);
        }
    }

    private void animatePlayButtons(final boolean show, final long duration) {
        animate(binding.playPauseButton, show, duration, AnimationType.SCALE_AND_ALPHA);

        @Nullable final PlayQueue playQueue = player.getPlayQueue();
        if (playQueue == null) {
            return;
        }

        if (!show || playQueue.getIndex() > 0) {
            animate(binding.playPreviousButton, show, duration, AnimationType.SCALE_AND_ALPHA);
        } else if (this instanceof MainPlayerUi) {
            binding.playPreviousButton.setVisibility(View.VISIBLE);
            binding.playPreviousButton.setAlpha(0.38f);
        }
        if (!show || playQueue.getIndex() + 1 < playQueue.getStreams().size()) {
            animate(binding.playNextButton, show, duration, AnimationType.SCALE_AND_ALPHA);
        } else if (this instanceof MainPlayerUi) {
            binding.playNextButton.setVisibility(View.VISIBLE);
            binding.playNextButton.setAlpha(0.38f);
        }
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Repeat, shuffle, mute
    //////////////////////////////////////////////////////////////////////////*/
    //region Repeat, shuffle, mute

    public void onRepeatClicked() {
        if (DEBUG) {
            Log.d(TAG, "onRepeatClicked() called");
        }
        player.cycleNextRepeatMode();
    }

    public void onShuffleClicked() {
        if (DEBUG) {
            Log.d(TAG, "onShuffleClicked() called");
        }
        player.toggleShuffleModeEnabled();
    }

    @Override
    public void onRepeatModeChanged(@RepeatMode final int repeatMode) {
        super.onRepeatModeChanged(repeatMode);
        setRepeatButton(repeatMode);
    }

    @Override
    public void onShuffleModeEnabledChanged(final boolean shuffleModeEnabled) {
        super.onShuffleModeEnabledChanged(shuffleModeEnabled);
        setShuffleButton(shuffleModeEnabled);
    }

    @Override
    public void onMuteUnmuteChanged(final boolean isMuted) {
        super.onMuteUnmuteChanged(isMuted);
        setMuteButton(isMuted);
    }

    private void setMuteButton(final boolean isMuted) {
        binding.switchMute.setImageDrawable(AppCompatResources.getDrawable(context, isMuted
                ? R.drawable.ic_volume_off : R.drawable.ic_volume_up));
    }

    private void setShuffleButton(final boolean shuffled) {
        binding.shuffleButton.setImageResource(shuffled
                ? R.drawable.urmix_player_shuffle_active
                : R.drawable.urmix_player_shuffle);
        binding.shuffleButton.setColorFilter(ContextCompat.getColor(context, shuffled
                ? R.color.urmix_player_accent : R.color.urmix_player_text_muted));
        binding.shuffleButton.setImageAlpha(255);
        final View dot = binding.getRoot().findViewById(R.id.shuffleActiveDot);
        if (dot != null) {
            dot.setVisibility(shuffled ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void setRepeatButton(final int repeatMode) {
        final boolean active = repeatMode == REPEAT_MODE_ALL || repeatMode == REPEAT_MODE_ONE;
        final int resId;
        if (repeatMode == REPEAT_MODE_ONE) {
            resId = R.drawable.ic_repeat_one;
        } else if (repeatMode == REPEAT_MODE_ALL) {
            resId = R.drawable.urmix_player_repeat_active;
        } else {
            resId = R.drawable.urmix_player_repeat;
        }
        binding.repeatButton.setImageResource(resId);
        binding.repeatButton.setColorFilter(ContextCompat.getColor(context, active
                ? R.color.urmix_player_accent : R.color.urmix_player_text_muted));
        binding.repeatButton.setImageAlpha(255);
        final View dot = binding.getRoot().findViewById(R.id.repeatActiveDot);
        if (dot != null) {
            dot.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        }
    }

    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Other player listeners
    //////////////////////////////////////////////////////////////////////////*/
    //region Other player listeners
    @Override
    public void onPlaybackParametersChanged(@NonNull final PlaybackParameters playbackParameters) {
        super.onPlaybackParametersChanged(playbackParameters);
        binding.playbackSpeed.setText(formatSpeed(playbackParameters.speed));
    }

    @Override
    public void onRenderedFirstFrame() {
        super.onRenderedFirstFrame();
        //TODO check if this causes black screen when switching to fullscreen
        animate(binding.surfaceForeground, false, DEFAULT_CONTROLS_DURATION);
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Metadata & stream related views
    //////////////////////////////////////////////////////////////////////////*/
    //region Metadata & stream related views
    @Override
    public void onMetadataChanged(@NonNull final StreamInfo info) {
        super.onMetadataChanged(info);
        updateStreamRelatedViews();
        setPlayButtonLoading(false);

        final String cleanedTitle = DisplayMetadata.cleanTitle(info.getName());
        final String displayTitle = cleanedTitle.isEmpty() ? info.getName() : cleanedTitle;
        binding.titleTextView.setText(displayTitle);
        binding.channelTextView.setText(DisplayMetadata.artistName(info.getUploaderName()));
        binding.audioTitleTextView.setText(displayTitle);
        binding.audioTitleTextView.setSelected(false);
        binding.audioTitleTextView.setSelected(true);
        binding.audioChannelTextView.setText(DisplayMetadata.artistName(info.getUploaderName()));
        binding.albumArtFull.setContentDescription(displayTitle);
        final TextView idleTitle = binding.getRoot().findViewById(R.id.audioIdleTitle);
        if (idleTitle != null) {
            idleTitle.setText(displayTitle);
        }

        this.seekbarPreviewThumbnailHolder.resetFrom(player.getContext(), info.getPreviewFrames());
    }

    private void updateStreamRelatedViews() {
        player.getCurrentStreamInfo().ifPresent(info -> {
            hasVideoContent = false;
            binding.qualityTextView.setVisibility(View.GONE);
            binding.audioTrackTextView.setVisibility(View.GONE);
            binding.playbackSpeed.setVisibility(View.GONE);

            binding.playbackEndTime.setVisibility(View.GONE);
            binding.playbackLiveSync.setVisibility(View.GONE);
            hasSubtitleCues = false;
            hasQualityOptions = false;
            availableTracks = null;
            clearAudioLyrics();
            applyAudioFirstVisibility();
            CoilHelper.INSTANCE.loadPlayerThumbnail(
                    binding.albumArtFull,
                    info.getThumbnails(),
                    R.drawable.urmix_fallback_cover_9_16);

            switch (info.getStreamType()) {
                case AUDIO_STREAM:
                case POST_LIVE_AUDIO_STREAM:
                    binding.surfaceView.setVisibility(View.GONE);
                    binding.endScreen.setVisibility(View.VISIBLE);
                    binding.playbackEndTime.setVisibility(View.VISIBLE);
                    break;

                case AUDIO_LIVE_STREAM:
                    binding.surfaceView.setVisibility(View.GONE);
                    binding.endScreen.setVisibility(View.VISIBLE);
                    binding.playbackLiveSync.setVisibility(View.VISIBLE);
                    break;

                case LIVE_STREAM:
                    hasVideoContent = true;
                    binding.surfaceView.setVisibility(View.VISIBLE);
                    binding.endScreen.setVisibility(View.GONE);
                    binding.playbackLiveSync.setVisibility(View.VISIBLE);
                    break;

                case VIDEO_STREAM:
                case POST_LIVE_STREAM:
                    binding.endScreen.setVisibility(View.GONE);
                    binding.playbackEndTime.setVisibility(View.VISIBLE);
                    if (player.getCurrentMetadata() != null
                            && player.getCurrentMetadata().getMaybeQuality().isEmpty()
                            || (info.getVideoStreams().isEmpty()
                            && info.getVideoOnlyStreams().isEmpty())) {
                        break;
                    }

                    hasVideoContent = true;
                    buildQualityMenu();
                    buildAudioTrackMenu();
                    hasQualityOptions = true;

                    binding.qualityTextView.setVisibility(
                            this instanceof MainPlayerUi && !showVideoSurface
                                    ? View.GONE : View.VISIBLE);
                    binding.surfaceView.setVisibility(View.VISIBLE);
                    break;
                default:
                    binding.endScreen.setVisibility(View.GONE);
                    binding.playbackEndTime.setVisibility(View.VISIBLE);
                    break;
            }

            if (this instanceof MainPlayerUi) {
                applyAudioFirstVisibility();
            }

            buildPlaybackSpeedMenu();
            binding.playbackSpeed.setVisibility(
                    this instanceof MainPlayerUi && !showVideoSurface
                            ? View.GONE : View.VISIBLE);
        });
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Popup menus ("popup" means that they pop up, not that they belong to the popup player)
    //////////////////////////////////////////////////////////////////////////*/
    //region Popup menus ("popup" means that they pop up, not that they belong to the popup player)
    private void buildQualityMenu() {
        if (qualityPopupMenu == null) {
            return;
        }
        qualityPopupMenu.getMenu().removeGroup(POPUP_MENU_ID_QUALITY);

        final List<VideoStream> availableStreams = Optional.ofNullable(player.getCurrentMetadata())
                .flatMap(MediaItemTag::getMaybeQuality)
                .map(MediaItemTag.Quality::getSortedVideoStreams)
                .orElse(null);
        if (availableStreams == null) {
            return;
        }

        for (int i = 0; i < availableStreams.size(); i++) {
            final VideoStream videoStream = availableStreams.get(i);
            qualityPopupMenu.getMenu().add(POPUP_MENU_ID_QUALITY, i, Menu.NONE, MediaFormat
                    .getNameById(videoStream.getFormatId()) + " " + videoStream.getResolution());
        }
        qualityPopupMenu.setOnMenuItemClickListener(this);
        qualityPopupMenu.setOnDismissListener(this);

        player.getSelectedVideoStream()
                .ifPresent(s -> binding.qualityTextView.setText(s.getResolution()));
    }

    private void buildAudioTrackMenu() {
        if (audioTrackPopupMenu == null) {
            return;
        }
        audioTrackPopupMenu.getMenu().removeGroup(POPUP_MENU_ID_AUDIO_TRACK);

        final List<AudioStream> availableStreams = Optional.ofNullable(player.getCurrentMetadata())
                .flatMap(MediaItemTag::getMaybeAudioTrack)
                .map(MediaItemTag.AudioTrack::getAudioStreams)
                .orElse(null);
        if (availableStreams == null || availableStreams.size() < 2) {
            return;
        }

        for (int i = 0; i < availableStreams.size(); i++) {
            final AudioStream audioStream = availableStreams.get(i);
            audioTrackPopupMenu.getMenu().add(POPUP_MENU_ID_AUDIO_TRACK, i, Menu.NONE,
                    Localization.audioTrackName(context, audioStream));
        }

        player.getSelectedAudioStream()
                .ifPresent(s -> binding.audioTrackTextView.setText(
                        Localization.audioTrackName(context, s)));
        binding.audioTrackTextView.setVisibility(View.VISIBLE);
        audioTrackPopupMenu.setOnMenuItemClickListener(this);
        audioTrackPopupMenu.setOnDismissListener(this);
    }

    private void buildPlaybackSpeedMenu() {
        if (playbackSpeedPopupMenu == null) {
            return;
        }
        playbackSpeedPopupMenu.getMenu().removeGroup(POPUP_MENU_ID_PLAYBACK_SPEED);

        for (int i = 0; i < PLAYBACK_SPEEDS.length; i++) {
            playbackSpeedPopupMenu.getMenu().add(POPUP_MENU_ID_PLAYBACK_SPEED, i, Menu.NONE,
                    formatSpeed(PLAYBACK_SPEEDS[i]));
        }
        binding.playbackSpeed.setText(formatSpeed(player.getPlaybackSpeed()));
        playbackSpeedPopupMenu.setOnMenuItemClickListener(this);
        playbackSpeedPopupMenu.setOnDismissListener(this);
    }

    private void buildCaptionMenu(@NonNull final List<String> availableLanguages) {
        if (captionPopupMenu == null) {
            return;
        }
        captionPopupMenu.getMenu().removeGroup(POPUP_MENU_ID_CAPTION);

        captionPopupMenu.setOnDismissListener(this);

        // Add option for turning off caption
        final MenuItem captionOffItem = captionPopupMenu.getMenu().add(POPUP_MENU_ID_CAPTION,
                0, Menu.NONE, R.string.caption_none);
        captionOffItem.setOnMenuItemClickListener(menuItem -> {
            hasManualCaptionSelection = true;
            audioFirstCaptionAutoSelected = false;
            final int textRendererIndex = player.getCaptionRendererIndex();
            if (textRendererIndex != RENDERER_UNAVAILABLE) {
                player.getTrackSelector().setParameters(player.getTrackSelector()
                        .buildUponParameters().setRendererDisabled(textRendererIndex, true));
            }
            player.getPrefs().edit()
                    .remove(context.getString(R.string.caption_user_set_key)).apply();
            return true;
        });

        // Add all available captions
        for (int i = 0; i < availableLanguages.size(); i++) {
            final String captionLanguage = availableLanguages.get(i);
            final MenuItem captionItem = captionPopupMenu.getMenu().add(POPUP_MENU_ID_CAPTION,
                    i + 1, Menu.NONE, captionLanguage);
            captionItem.setOnMenuItemClickListener(menuItem -> {
                hasManualCaptionSelection = true;
                audioFirstCaptionAutoSelected = false;
                final int textRendererIndex = player.getCaptionRendererIndex();
                if (textRendererIndex != RENDERER_UNAVAILABLE) {
                    // DefaultTrackSelector will select for text tracks in the following order.
                    // When multiple tracks share the same rank, a random track will be chosen.
                    // 1. ANY track exactly matching preferred language name
                    // 2. ANY track exactly matching preferred language stem
                    // 3. ROLE_FLAG_CAPTION track matching preferred language stem
                    // 4. ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND track matching preferred language stem
                    // This means if a caption track of preferred language is not available,
                    // then an auto-generated track of that language will be chosen automatically.
                    player.getTrackSelector().setParameters(player.getTrackSelector()
                            .buildUponParameters()
                            .setPreferredTextLanguages(captionLanguage,
                                    PlayerHelper.captionLanguageStemOf(captionLanguage))
                            .setPreferredTextRoleFlags(C.ROLE_FLAG_CAPTION)
                            .setRendererDisabled(textRendererIndex, false));
                    player.getPrefs().edit().putString(context.getString(
                            R.string.caption_user_set_key), captionLanguage).apply();
                }
                return true;
            });
        }
        captionPopupMenu.setOnDismissListener(this);

        // apply caption language from previous user preference
        final int textRendererIndex = player.getCaptionRendererIndex();
        if (textRendererIndex == RENDERER_UNAVAILABLE) {
            return;
        }

        // If user prefers to show no caption, then disable the renderer.
        // Otherwise, DefaultTrackSelector may automatically find an available caption
        // and display that.
        final String userPreferredLanguage =
                player.getPrefs().getString(context.getString(R.string.caption_user_set_key), null);
        if (userPreferredLanguage == null) {
            if (!isMainPlayerAudioFirstMode() || hasManualCaptionSelection) {
                player.getTrackSelector().setParameters(player.getTrackSelector()
                        .buildUponParameters().setRendererDisabled(textRendererIndex, true));
            }
            return;
        }

        // Only set preferred language if it does not match the user preference,
        // otherwise there might be an infinite cycle at onTextTracksChanged.
        final List<String> selectedPreferredLanguages =
                player.getTrackSelector().getParameters().preferredTextLanguages;
        if (!selectedPreferredLanguages.contains(userPreferredLanguage)) {
            player.getTrackSelector().setParameters(player.getTrackSelector().buildUponParameters()
                    .setPreferredTextLanguages(userPreferredLanguage,
                            PlayerHelper.captionLanguageStemOf(userPreferredLanguage))
                    .setPreferredTextRoleFlags(C.ROLE_FLAG_CAPTION)
                    .setRendererDisabled(textRendererIndex, false));
        }
    }

    protected abstract void onPlaybackSpeedClicked();

    protected void onQualityClicked() {
        qualityPopupMenu.show();
        isSomePopupMenuVisible = true;

        player.getSelectedVideoStream()
                .map(s -> MediaFormat.getNameById(s.getFormatId()) + " " + s.getResolution())
                .ifPresent(binding.qualityTextView::setText);
    }

    protected void onAudioTracksClicked() {
        audioTrackPopupMenu.show();
        isSomePopupMenuVisible = true;
    }

    /**
     * Called when an item of the quality selector or the playback speed selector is selected.
     */
    @Override
    public boolean onMenuItemClick(@NonNull final MenuItem menuItem) {
        if (DEBUG) {
            Log.d(TAG, "onMenuItemClick() called with: "
                    + "menuItem = [" + menuItem + "], "
                    + "menuItem.getItemId = [" + menuItem.getItemId() + "]");
        }

        if (menuItem.getGroupId() == POPUP_MENU_ID_QUALITY) {
            onQualityItemClick(menuItem);
            return true;
        } else if (menuItem.getGroupId() == POPUP_MENU_ID_AUDIO_TRACK) {
            onAudioTrackItemClick(menuItem);
            return true;
        } else if (menuItem.getGroupId() == POPUP_MENU_ID_PLAYBACK_SPEED) {
            final int speedIndex = menuItem.getItemId();
            final float speed = PLAYBACK_SPEEDS[speedIndex];

            player.setPlaybackSpeed(speed);
            binding.playbackSpeed.setText(formatSpeed(speed));
        }

        return false;
    }

    private void onQualityItemClick(@NonNull final MenuItem menuItem) {
        final int menuItemIndex = menuItem.getItemId();
        @Nullable final MediaItemTag currentMetadata = player.getCurrentMetadata();
        if (currentMetadata == null || currentMetadata.getMaybeQuality().isEmpty()) {
            return;
        }

        final MediaItemTag.Quality quality = currentMetadata.getMaybeQuality().get();
        final List<VideoStream> availableStreams = quality.getSortedVideoStreams();
        final int selectedStreamIndex = quality.getSelectedVideoStreamIndex();
        if (selectedStreamIndex == menuItemIndex || availableStreams.size() <= menuItemIndex) {
            return;
        }

        final String newResolution = availableStreams.get(menuItemIndex).getResolution();
        player.setPlaybackQuality(newResolution);

        binding.qualityTextView.setText(menuItem.getTitle());
    }

    private void onAudioTrackItemClick(@NonNull final MenuItem menuItem) {
        final int menuItemIndex = menuItem.getItemId();
        @Nullable final MediaItemTag currentMetadata = player.getCurrentMetadata();
        if (currentMetadata == null || currentMetadata.getMaybeAudioTrack().isEmpty()) {
            return;
        }

        final MediaItemTag.AudioTrack audioTrack =
                currentMetadata.getMaybeAudioTrack().get();
        final List<AudioStream> availableStreams = audioTrack.getAudioStreams();
        final int selectedStreamIndex = audioTrack.getSelectedAudioStreamIndex();
        if (selectedStreamIndex == menuItemIndex || availableStreams.size() <= menuItemIndex) {
            return;
        }

        final String newAudioTrack = availableStreams.get(menuItemIndex).getAudioTrackId();
        player.setAudioTrack(newAudioTrack);

        binding.audioTrackTextView.setText(menuItem.getTitle());
    }

    /**
     * Called when some popup menu is dismissed.
     */
    @Override
    public void onDismiss(@Nullable final PopupMenu menu) {
        if (DEBUG) {
            Log.d(TAG, "onDismiss() called with: menu = [" + menu + "]");
        }
        isSomePopupMenuVisible = false; //TODO check if this works
        player.getSelectedVideoStream()
                .ifPresent(s -> binding.qualityTextView.setText(s.getResolution()));

        if (player.isPlaying()) {
            hideControls(DEFAULT_CONTROLS_DURATION, 0);
            hideSystemUIIfNeeded();
        }
    }

    protected void onCaptionClicked() {
        if (DEBUG) {
            Log.d(TAG, "onCaptionClicked() called");
        }
        captionPopupMenu.show();
        isSomePopupMenuVisible = true;
    }

    public boolean isSomePopupMenuVisible() {
        return isSomePopupMenuVisible;
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Captions (text tracks)
    //////////////////////////////////////////////////////////////////////////*/
    //region Captions (text tracks)
    @Override
    public void onTextTracksChanged(@NonNull final Tracks currentTracks) {
        super.onTextTracksChanged(currentTracks);
        availableTracks = currentTracks;

        final boolean trackTypeTextSupported = !currentTracks.containsType(C.TRACK_TYPE_TEXT)
                || currentTracks.isTypeSupported(C.TRACK_TYPE_TEXT, false);
        if (getPlayer().getTrackSelector().getCurrentMappedTrackInfo() == null
                || !trackTypeTextSupported) {
            binding.captionTextView.setVisibility(View.GONE);
            return;
        }

        // Extract all loaded languages
        final List<Tracks.Group> textTracks = currentTracks
                .getGroups()
                .stream()
                .filter(trackGroupInfo -> C.TRACK_TYPE_TEXT == trackGroupInfo.getType())
                .collect(Collectors.toList());
        final List<String> availableLanguages = textTracks.stream()
                .map(Tracks.Group::getMediaTrackGroup)
                .filter(textTrack -> textTrack.length > 0)
                .map(textTrack -> textTrack.getFormat(0).language)
                .collect(Collectors.toList());

        // Find selected text track
        final Optional<Format> selectedTracks = textTracks.stream()
                .filter(Tracks.Group::isSelected)
                .filter(info -> info.getMediaTrackGroup().length >= 1)
                .map(info -> info.getMediaTrackGroup().getFormat(0))
                .findFirst();

        // Build UI
        buildCaptionMenu(availableLanguages);
        autoSelectFirstCaptionTrack(textTracks);
        if (player.getTrackSelector().getParameters().getRendererDisabled(
                player.getCaptionRendererIndex()) || selectedTracks.isEmpty()) {
            binding.captionTextView.setText(R.string.caption_none);
        } else {
            binding.captionTextView.setText(selectedTracks.get().language);
        }
        binding.captionTextView.setVisibility(
                availableLanguages.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void autoSelectFirstCaptionTrack(@NonNull final List<Tracks.Group> textTracks) {
        if (!isMainPlayerAudioFirstMode() || hasManualCaptionSelection
                || player.getPrefs().getString(
                context.getString(R.string.caption_user_set_key), null) != null
                || textTracks.isEmpty()) {
            return;
        }

        final int rendererIndex = player.getCaptionRendererIndex();
        if (rendererIndex == RENDERER_UNAVAILABLE) {
            return;
        }

        final boolean rendererDisabled = player.getTrackSelector().getParameters()
                .getRendererDisabled(rendererIndex);
        final boolean hasSelectedTrack = textTracks.stream().anyMatch(Tracks.Group::isSelected);
        if (!rendererDisabled && hasSelectedTrack) {
            return;
        }

        final Tracks.Group firstTrack = textTracks.get(0);
        if (firstTrack.getMediaTrackGroup().length == 0) {
            return;
        }

        player.getTrackSelector().setParameters(player.getTrackSelector().buildUponParameters()
                .setOverrideForType(new TrackSelectionOverride(
                        firstTrack.getMediaTrackGroup(), 0))
                .setRendererDisabled(rendererIndex, false));
        audioFirstCaptionAutoSelected = true;
    }

    @Override
    public void onCues(@NonNull final List<Cue> cues) {
        super.onCues(cues);
        binding.subtitleView.setCues(cues);
        hasSubtitleCues = !cues.isEmpty();
        binding.subtitleView.setVisibility(
                (showVideoSurface || !(this instanceof MainPlayerUi)) && hasSubtitleCues
                        ? View.VISIBLE : View.GONE);
        if (externalAudioLyricsLoaded) {
            return;
        }

        final StringBuilder lyrics = new StringBuilder();
        for (final Cue cue : cues) {
            if (cue.text == null) {
                continue;
            }
            if (lyrics.length() > 0) {
                lyrics.append('\n');
            }
            lyrics.append(cue.text);
        }
        updateAudioLyrics(lyrics.toString(), player.getExoPlayer().getCurrentPosition());
    }

    private void updateAudioLyrics(@NonNull final String cueText, final long positionMs) {
        if (!cueText.equals(currentAudioLyricCue)) {
            currentAudioLyricCue = cueText;
            // ExoPlayer reports active cue text, so capture its playback position on each change.
            if (audioLyricCues.isEmpty()
                    || audioLyricCues.get(audioLyricCues.size() - 1).positionMs != positionMs) {
                audioLyricCues.add(new AudioLyricCue(positionMs, cueText));
            } else {
                audioLyricCues.set(audioLyricCues.size() - 1,
                        new AudioLyricCue(positionMs, cueText));
            }
            audioLyricCues.sort(Comparator.comparingLong(cue -> cue.positionMs));
            final long nonEmptyCueCount = audioLyricCues.stream()
                    .filter(cue -> !cue.text.isEmpty())
                    .count();
            if (nonEmptyCueCount >= 3) {
                useAudioLyricLines = true;
                renderAudioLyricLines();
            }
        }

        if (!useAudioLyricLines) {
            binding.audioLyricsFallback.setText(cueText);
            binding.audioLyricsFallback.setVisibility(
                    cueText.isEmpty() ? View.GONE : View.VISIBLE);
            binding.audioLyricsScroll.setVisibility(View.GONE);
        }
        updateActiveAudioLyric((int) positionMs);
    }

    private void renderAudioLyricLines() {
        binding.audioLyricsLines.removeAllViews();
        for (final AudioLyricCue cue : audioLyricCues) {
            if (cue.text.isEmpty()) {
                continue;
            }
            final TextView line = new TextView(context);
            line.setText(cue.text);
            line.setGravity(Gravity.CENTER);
            line.setTextColor(Color.WHITE);
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            line.setAlpha(0.4f);
            line.setPadding(0, DeviceUtils.dpToPx(4, context), 0, DeviceUtils.dpToPx(4, context));
            binding.audioLyricsLines.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        activeAudioLyricLine = -2;
        binding.audioLyricsFallback.setVisibility(View.GONE);
        binding.audioLyricsScroll.setVisibility(View.VISIBLE);
    }

    protected boolean hasAudioLyrics() {
        return !currentAudioLyricCue.isEmpty()
                || audioLyricCues.stream().anyMatch(cue -> !cue.text.isEmpty());
    }

    protected void setExternalAudioLyrics(@NonNull final List<LyricLine> lines) {
        audioLyricCues.clear();
        externalAudioLyricsLoaded = true;
        currentAudioLyricCue = "";
        useAudioLyricLines = false;
        activeAudioLyricLine = -2;
        final List<LyricLine> synced = lines.stream()
                .filter(line -> line.getPositionMs() != null)
                .sorted(Comparator.comparingLong(line -> line.getPositionMs()))
                .collect(java.util.stream.Collectors.toList());
        if (synced.size() >= 2) {
            synced.forEach(line -> audioLyricCues.add(
                    new AudioLyricCue(line.getPositionMs(), line.getText())));
            useAudioLyricLines = true;
            renderAudioLyricLines();
        } else {
            currentAudioLyricCue = lines.stream().map(LyricLine::getText)
                    .filter(text -> !text.isBlank())
                    .collect(java.util.stream.Collectors.joining("\n"));
        }
        updateActiveAudioLyric(player.exoPlayerIsNull()
                ? 0 : (int) player.getExoPlayer().getCurrentPosition());
    }

    protected void onAudioLyricsStateChanged() {
    }

    protected void updateActiveAudioLyric(final int currentPositionMs) {
        onAudioLyricsStateChanged();
        if (!isMainPlayerAudioFirstMode() || !audioLyricsExpanded) {
            binding.audioLyricsView.setVisibility(View.GONE);
            return;
        }
        if (!useAudioLyricLines) {
            final boolean hasCue = !currentAudioLyricCue.isEmpty();
            binding.audioLyricsFallback.setText(hasCue
                    ? currentAudioLyricCue : context.getString(R.string.player_lyrics_empty));
            binding.audioLyricsFallback.setVisibility(View.VISIBLE);
            binding.audioLyricsScroll.setVisibility(View.GONE);
            binding.audioLyricsView.setVisibility(View.VISIBLE);
            return;
        }
        int activeCueIndex = -1;
        for (int i = 0; i < audioLyricCues.size(); i++) {
            if (audioLyricCues.get(i).positionMs > currentPositionMs) {
                break;
            }
            activeCueIndex = i;
        }
        final String activeCueText = activeCueIndex < 0
                ? "" : audioLyricCues.get(activeCueIndex).text;
        if (activeCueText.isEmpty()) {
            activeAudioLyricLine = -1;
            return;
        }
        int activeLineIndex = -1;
        for (int i = 0; i <= activeCueIndex; i++) {
            if (!audioLyricCues.get(i).text.isEmpty()) {
                activeLineIndex++;
            }
        }
        binding.audioLyricsFallback.setVisibility(View.GONE);
        binding.audioLyricsScroll.setVisibility(View.VISIBLE);
        binding.audioLyricsView.setVisibility(View.VISIBLE);
        if (activeLineIndex == activeAudioLyricLine) {
            return;
        }
        activeAudioLyricLine = activeLineIndex;
        final int lineIndexToCenter = activeLineIndex;
        for (int i = 0; i < binding.audioLyricsLines.getChildCount(); i++) {
            final TextView line = (TextView) binding.audioLyricsLines.getChildAt(i);
            final boolean active = i == activeLineIndex;
            line.setAlpha(active ? 1.0f : 0.42f);
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, active ? 21 : 16);
            line.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
        }
        final int postedLineIndex = activeLineIndex;
        binding.audioLyricsScroll.post(() -> {
            if (lineIndexToCenter >= binding.audioLyricsLines.getChildCount()) {
                return;
            }
            final View line = binding.audioLyricsLines.getChildAt(lineIndexToCenter);
            final int targetScrollY = line.getTop()
                    - (binding.audioLyricsScroll.getHeight() - line.getHeight()) / 2;
            ObjectAnimator.ofInt(binding.audioLyricsScroll, "scrollY",
                    binding.audioLyricsScroll.getScrollY(), Math.max(0, targetScrollY))
                    .setDuration(300)
                    .start();
        });
    }

    private void clearAudioLyrics() {
        audioLyricCues.clear();
        externalAudioLyricsLoaded = false;
        currentAudioLyricCue = "";
        useAudioLyricLines = false;
        activeAudioLyricLine = -2;
        audioLyricsExpanded = false;
        binding.audioLyricsFallback.setText("");
        binding.audioLyricsFallback.setVisibility(View.GONE);
        binding.audioLyricsLines.removeAllViews();
        binding.audioLyricsScroll.setVisibility(View.GONE);
        binding.audioLyricsView.setVisibility(View.GONE);
        onAudioLyricsStateChanged();
    }

    private void setupSubtitleView() {
        setupSubtitleView(PlayerHelper.getCaptionScale(context));
        final CaptionStyleCompat captionStyle = PlayerHelper.getCaptionStyle(context);
        binding.subtitleView.setApplyEmbeddedStyles(captionStyle == CaptionStyleCompat.DEFAULT);
        binding.subtitleView.setStyle(captionStyle);
    }

    /**
     *
     * @param captionScale Value returned by {@link PlayerHelper#getCaptionScale}.
     */
    protected abstract void setupSubtitleView(float captionScale);
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Click listeners
    //////////////////////////////////////////////////////////////////////////*/
    //region Click listeners
    /**
     * Create on-click listener which manages the player controls after the view on-click action.
     *
     * @param runnable The action to be executed.
     * @return The view click listener.
     */
    protected View.OnClickListener makeOnClickListener(@NonNull final Runnable runnable) {
        return v -> {
            if (DEBUG) {
                Log.d(TAG, "onClick() called with: v = [" + v + "]");
            }

            runnable.run();

            // Manages the player controls after handling the view click.
            if (player.getCurrentState() == STATE_COMPLETED) {
                return;
            }
            controlsVisibilityHandler.removeCallbacksAndMessages(null);
            showHideShadow(true, DEFAULT_CONTROLS_DURATION);
            animate(binding.playbackControlRoot, true, DEFAULT_CONTROLS_DURATION,
                    AnimationType.ALPHA, 0, () -> {
                        if (player.getCurrentState() == STATE_PLAYING && !isSomePopupMenuVisible) {
                            if (v == binding.playPauseButton
                                    // Hide controls in fullscreen immediately
                                    || (v == binding.screenRotationButton && isFullscreen())) {
                                hideControls(0, 0);
                            } else {
                                hideControls(DEFAULT_CONTROLS_DURATION, DEFAULT_CONTROLS_HIDE_TIME);
                            }
                        }
                    });
        };
    }

    public boolean onKeyDown(final int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
                if (DeviceUtils.isTv(context) && isControlsVisible()) {
                    hideControls(0, 0);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if ((binding.getRoot().hasFocus() && !binding.playbackControlRoot.hasFocus())
                        || isAnyListViewOpen()) {
                    // do not interfere with focus in playlist and play queue etc.
                    break;
                }

                if (player.getCurrentState() == com.winatra.urmix.player.Player.STATE_BLOCKED) {
                    return true;
                }

                if (isControlsVisible()) {
                    hideControls(DEFAULT_CONTROLS_DURATION, DPAD_CONTROLS_HIDE_TIME);
                } else {
                    binding.playPauseButton.requestFocus();
                    showControlsThenHide();
                    showSystemUIPartially();
                    return true;
                }
                break;
            default:
                break; // ignore other keys
        }

        return false;
    }

    protected void onMoreOptionsClicked() {
        if (DEBUG) {
            Log.d(TAG, "onMoreOptionsClicked() called");
        }

        final boolean isMoreControlsVisible =
                binding.secondaryControls.getVisibility() == View.VISIBLE;

        animateRotation(binding.moreOptionsButton, DEFAULT_CONTROLS_DURATION,
                isMoreControlsVisible ? 0 : 180);
        animate(binding.secondaryControls, !isMoreControlsVisible, DEFAULT_CONTROLS_DURATION,
                AnimationType.SLIDE_AND_ALPHA, 0, () -> {
                    // Fix for a ripple effect on background drawable.
                    // When view returns from GONE state it takes more milliseconds than returning
                    // from INVISIBLE state. And the delay makes ripple background end to fast
                    if (isMoreControlsVisible) {
                        binding.secondaryControls.setVisibility(View.INVISIBLE);
                    }
                });
        showControls(DEFAULT_CONTROLS_DURATION);
    }

    private void onPlayWithKodiClicked() {
        if (player.getCurrentMetadata() != null) {
            player.pause();
            KoreUtils.playWithKore(context, Uri.parse(player.getVideoUrl()));
        }
    }

    private void onOpenInBrowserClicked() {
        player.getCurrentStreamInfo().ifPresent(streamInfo ->
                ShareUtils.openUrlInBrowser(player.getContext(), streamInfo.getOriginalUrl()));
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Video size
    //////////////////////////////////////////////////////////////////////////*/
    //region Video size
    protected void setResizeMode(@AspectRatioFrameLayout.ResizeMode final int resizeMode) {
        binding.surfaceView.setResizeMode(resizeMode);
        binding.resizeTextView.setText(PlayerHelper.resizeTypeOf(context, resizeMode));
    }

    void onResizeClicked() {
        setResizeMode(nextResizeModeAndSaveToPrefs(player, binding.surfaceView.getResizeMode()));
    }

    @Override
    public void onVideoSizeChanged(@NonNull final VideoSize videoSize) {
        super.onVideoSizeChanged(videoSize);
        // Starting with ExoPlayer 2.19.0, the VideoSize will report a width and height of 0
        // if the renderer is disabled. In that case, we skip updating the aspect ratio.
        if (videoSize.width == 0 || videoSize.height == 0) {
            return;
        }
        binding.surfaceView.setAspectRatio(((float) videoSize.width) / videoSize.height);
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // SurfaceHolderCallback helpers
    //////////////////////////////////////////////////////////////////////////*/
    //region SurfaceHolderCallback helpers
    /**
     * Connects the video surface to the exo player. This can be called anytime without the risk for
     * issues to occur, since the player will run just fine when no surface is connected. Therefore
     * the video surface will be setup only when all of these conditions are true: it is not already
     * setup (this just prevents wasting resources to setup the surface again), there is an exo
     * player, the root view is attached to a parent and the surface view is valid/unreleased (the
     * latter two conditions prevent "The surface has been released" errors). So this function can
     * be called many times and even while the UI is in unready states.
     */
    public void setupVideoSurfaceIfNeeded() {
        if (!surfaceIsSetup && player.getExoPlayer() != null
                && binding.getRoot().getParent() != null) {
            // make sure there is nothing left over from previous calls
            clearVideoSurface();

            surfaceHolderCallback = new SurfaceHolderCallback(context, player.getExoPlayer());
            binding.surfaceView.getHolder().addCallback(surfaceHolderCallback);

            // ensure player is using an unreleased surface, which the surfaceView might not be
            // when starting playback on background or during player switching
            if (binding.surfaceView.getHolder().getSurface().isValid()) {
                // initially set the surface manually otherwise
                // onRenderedFirstFrame() will not be called
                player.getExoPlayer().setVideoSurfaceHolder(binding.surfaceView.getHolder());
            }

            surfaceIsSetup = true;
        }
    }

    private void clearVideoSurface() {
        if (surfaceHolderCallback != null) {
            binding.surfaceView.getHolder().removeCallback(surfaceHolderCallback);
            surfaceHolderCallback.release();
            surfaceHolderCallback = null;
        }
        Optional.ofNullable(player.getExoPlayer()).ifPresent(ExoPlayer::clearVideoSurface);
        surfaceIsSetup = false;
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // Getters
    //////////////////////////////////////////////////////////////////////////*/
    //region Getters

    public PlayerBinding getBinding() {
        return binding;
    }

    public GestureDetector getGestureDetector() {
        return gestureDetector;
    }
    //endregion
}
