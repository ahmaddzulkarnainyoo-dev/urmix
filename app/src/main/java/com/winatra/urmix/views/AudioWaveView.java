package com.winatra.urmix.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/** Lightweight ambient synthwave lines for the audio-first player. */
public final class AudioWaveView extends View {
    private static final int WAVE_STEPS = 40;
    private static final long FRAME_INTERVAL_MS = 33L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean animating;
    private float waveCenterY = -1f;

    public AudioWaveView(final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * getResources().getDisplayMetrics().density);
    }

    public static boolean areSystemAnimationsEnabled(final Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return Settings.Global.getFloat(
                context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f) > 0f;
    }

    public void setAnimating(final boolean enabled) {
        final boolean effectiveEnabled = enabled && areSystemAnimationsEnabled(getContext());
        if (animating == effectiveEnabled) {
            return;
        }
        animating = effectiveEnabled;
        invalidate();
    }

    public void setWaveCenterY(final float centerY) {
        if (Math.abs(this.waveCenterY - centerY) >= 1f) {
            this.waveCenterY = centerY;
            invalidate();
        }
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        super.onDraw(canvas);
        final float width = getWidth();
        final float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        final float baseCenterY = waveCenterY > 0f ? waveCenterY : height * 0.60f;
        final boolean canAnimate = animating && areSystemAnimationsEnabled(getContext());
        final float time = canAnimate ? SystemClock.uptimeMillis() / 1000f : 0f;
        drawWave(canvas, width, baseCenterY, height * 0.020f,
                time * 0.55f, 0x6677D7FF);
        drawWave(canvas, width, baseCenterY + height * 0.014f, height * 0.026f,
                time * 0.42f + 1.8f, 0x557B61FF);
        drawWave(canvas, width, baseCenterY - height * 0.014f, height * 0.015f,
                time * 0.68f + 3.2f, 0x4489F7FF);

        if (canAnimate && getVisibility() == VISIBLE) {
            postInvalidateDelayed(FRAME_INTERVAL_MS);
        }
    }

    private void drawWave(final Canvas canvas, final float width, final float centerY,
                          final float amplitude, final float phase, final int color) {
        paint.setColor(color);
        path.reset();
        for (int i = 0; i <= WAVE_STEPS; i++) {
            final float x = width * i / WAVE_STEPS;
            final float position = (float) (i * Math.PI * 2 / WAVE_STEPS);
            final float y = centerY + (float) Math.sin(position + phase) * amplitude
                    + (float) Math.sin(position * 0.48f - phase * 0.7f) * amplitude * 0.35f;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        canvas.drawPath(path, paint);
    }

    @Override
    protected void onDetachedFromWindow() {
        animating = false;
        super.onDetachedFromWindow();
    }
}
