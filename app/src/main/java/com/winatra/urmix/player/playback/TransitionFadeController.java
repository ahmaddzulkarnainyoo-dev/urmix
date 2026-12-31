package com.winatra.urmix.player.playback;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import java.util.function.Consumer;

/** Single-player volume ramp; deliberately does not overlap media windows. */
public final class TransitionFadeController {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Consumer<Float> setVolume;
    private final Runnable tick = this::update;
    private long startedAt;
    private long duration;
    private float baseVolume = 1f;
    private boolean fading;

    public TransitionFadeController(@NonNull final Consumer<Float> setVolume) {
        this.setVolume = setVolume;
    }

    public void start(final long durationMs, final float volume) {
        if (durationMs <= 0) {
            return;
        }
        cancel(false);
        duration = durationMs;
        startedAt = SystemClock.elapsedRealtime();
        baseVolume = volume;
        fading = true;
        update();
    }

    public void cancel(final boolean restoreVolume) {
        handler.removeCallbacks(tick);
        if (fading && restoreVolume) {
            setVolume.accept(baseVolume);
        }
        fading = false;
    }

    public boolean isFading() {
        return fading;
    }

    private void update() {
        if (!fading) {
            return;
        }
        final float fraction = Math.min(1f,
                (float) (SystemClock.elapsedRealtime() - startedAt) / duration);
        setVolume.accept(baseVolume * (1f - fraction));
        if (fraction < 1f) {
            handler.postDelayed(tick, 40);
        }
    }
}
