package com.winatra.urmix.util;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

/**
 * Shared motion durations and reduced-motion checks (Stage 6).
 */
public final class UrmixMotion {

    public static final long SHEET_DURATION_MS = 250L;
    public static final long CHIP_DURATION_MS = 150L;

    private UrmixMotion() {
    }

    /**
     * Returns true when system animator scale is non-zero and animators are enabled.
     * @param context Context used to read the system animator scale, or null.
     * @return true when system animations are enabled.
     */
    public static boolean areAnimatorsEnabled(@Nullable final Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !ValueAnimator.areAnimatorsEnabled()) {
            return false;
        }
        if (context == null) {
            return true;
        }
        try {
            final float scale = Settings.Global.getFloat(
                    context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f);
            return scale > 0.0f;
        } catch (final Exception ignored) {
            return true;
        }
    }

    public static long sheetDuration(@Nullable final Context context) {
        return areAnimatorsEnabled(context) ? SHEET_DURATION_MS : 0L;
    }

    public static long chipDuration(@Nullable final Context context) {
        return areAnimatorsEnabled(context) ? CHIP_DURATION_MS : 0L;
    }

    public static void animateChipSelection(@NonNull final View chip) {
        chip.animate().cancel();
        final long duration = chipDuration(chip.getContext());
        if (duration <= 0L) {
            chip.setScaleX(1.0f);
            chip.setScaleY(1.0f);
            chip.setAlpha(1.0f);
            return;
        }
        chip.setScaleX(0.95f);
        chip.setScaleY(0.95f);
        chip.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .setDuration(duration)
                .setInterpolator(new FastOutSlowInInterpolator())
                .start();
    }
}
