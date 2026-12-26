package us.shandian.giga.ui.common;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import us.shandian.giga.get.FinishedMission;

/**
 * Lightweight offline media player for downloaded audio/media in the Downloads screen.
 * Works completely offline (including airplane mode) with both direct file URIs and SAF URIs.
 */
public class OfflineDownloadPlayer {
    private static final String TAG = "OfflineDownloadPlayer";

    public interface Listener {
        void onPlaybackStateChanged(@Nullable FinishedMission current, boolean isPlaying);
        void onPlaybackError(@NonNull FinishedMission mission);
    }

    private final Context mContext;
    private final Listener mListener;
    private MediaPlayer mMediaPlayer;
    private final List<FinishedMission> mQueue = new ArrayList<>();
    private int mCurrentIndex = -1;
    private boolean mIsPlaying = false;

    public OfflineDownloadPlayer(@NonNull Context context, @NonNull Listener listener) {
        mContext = context.getApplicationContext();
        mListener = listener;
    }

    public void playSingle(@NonNull FinishedMission mission, @NonNull List<FinishedMission> contextQueue) {
        mQueue.clear();
        if (contextQueue.isEmpty()) {
            mQueue.add(mission);
            mCurrentIndex = 0;
        } else {
            mQueue.addAll(contextQueue);
            int idx = mQueue.indexOf(mission);
            mCurrentIndex = idx >= 0 ? idx : 0;
        }
        startCurrent();
    }

    public void playAll(@NonNull List<FinishedMission> items) {
        if (items.isEmpty()) return;
        mQueue.clear();
        mQueue.addAll(items);
        mCurrentIndex = 0;
        startCurrent();
    }

    public void playShuffled(@NonNull List<FinishedMission> items) {
        if (items.isEmpty()) return;
        mQueue.clear();
        mQueue.addAll(items);
        Collections.shuffle(mQueue);
        mCurrentIndex = 0;
        startCurrent();
    }

    public void addNext(@NonNull FinishedMission mission) {
        if (mQueue.isEmpty() || mCurrentIndex < 0) {
            mQueue.clear();
            mQueue.add(mission);
            mCurrentIndex = 0;
            startCurrent();
            return;
        }
        int insertIndex = Math.min(mCurrentIndex + 1, mQueue.size());
        mQueue.add(insertIndex, mission);
    }

    public void addToQueue(@NonNull FinishedMission mission) {
        if (mQueue.isEmpty()) {
            mQueue.add(mission);
            mCurrentIndex = 0;
            startCurrent();
            return;
        }
        mQueue.add(mission);
    }

    public void togglePlayPause() {
        if (mMediaPlayer == null) {
            if (mCurrentIndex >= 0 && mCurrentIndex < mQueue.size()) {
                startCurrent();
            }
            return;
        }
        try {
            if (mMediaPlayer.isPlaying()) {
                mMediaPlayer.pause();
                mIsPlaying = false;
            } else {
                mMediaPlayer.start();
                mIsPlaying = true;
            }
            notifyState();
        } catch (IllegalStateException e) {
            Log.w(TAG, "togglePlayPause failed", e);
        }
    }

    public void playNext() {
        if (mQueue.isEmpty()) return;
        if (mCurrentIndex + 1 < mQueue.size()) {
            mCurrentIndex++;
            startCurrent();
        } else {
            mIsPlaying = false;
            notifyState();
        }
    }

    @Nullable
    public FinishedMission getCurrentMission() {
        if (mCurrentIndex >= 0 && mCurrentIndex < mQueue.size()) {
            return mQueue.get(mCurrentIndex);
        }
        return null;
    }

    public boolean isPlaying() {
        return mIsPlaying;
    }

    public void release() {
        releasePlayerOnly();
        mQueue.clear();
        mCurrentIndex = -1;
        mIsPlaying = false;
    }

    private void releasePlayerOnly() {
        if (mMediaPlayer != null) {
            try {
                mMediaPlayer.reset();
                mMediaPlayer.release();
            } catch (Exception ignored) {
            }
            mMediaPlayer = null;
        }
    }

    private void startCurrent() {
        FinishedMission mission = getCurrentMission();
        if (mission == null || mission.storage == null || !mission.storage.existsAsFile()) {
            if (mission != null) {
                mListener.onPlaybackError(mission);
            }
            mIsPlaying = false;
            notifyState();
            return;
        }

        releasePlayerOnly();

        try {
            Uri uri = mission.storage.getUri();
            mMediaPlayer = new MediaPlayer();
            mMediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build());
            mMediaPlayer.setDataSource(mContext, uri);
            mMediaPlayer.setOnPreparedListener(mp -> {
                mp.start();
                mIsPlaying = true;
                notifyState();
            });
            mMediaPlayer.setOnCompletionListener(mp -> playNext());
            mMediaPlayer.setOnErrorListener((mp, what, extra) -> {
                Log.e(TAG, "MediaPlayer error: what=" + what + " extra=" + extra);
                mIsPlaying = false;
                notifyState();
                mListener.onPlaybackError(mission);
                return true;
            });
            mMediaPlayer.prepareAsync();
        } catch (Exception e) {
            Log.e(TAG, "Failed to start offline playback", e);
            mIsPlaying = false;
            notifyState();
            mListener.onPlaybackError(mission);
        }
    }

    private void notifyState() {
        mListener.onPlaybackStateChanged(getCurrentMission(), mIsPlaying);
    }
}
