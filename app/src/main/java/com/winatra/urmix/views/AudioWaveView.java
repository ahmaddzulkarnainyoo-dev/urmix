package com.winatra.urmix.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.app.ActivityManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/** Reusable low-cost synthwave layer for the home header, mood cards and player. */
public final class AudioWaveView extends View {
    private static final int WAVE_STEPS = 48;
    private static final long FRAME_INTERVAL_MS = 33L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final boolean reducedDetail;
    private LinearGradient gradient;
    private boolean animating;
    private boolean requestedAnimating;
    private boolean playing = true;
    private float amplitudeFactor = 1f;
    private float targetAmplitude = 1f;
    private long amplitudeTransitionAt;
    private float waveCenterY = -1f;
    private long startedAt = SystemClock.uptimeMillis();

    public AudioWaveView(final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        reducedDetail = ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE))
                .isLowRamDevice();
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    public static boolean areSystemAnimationsEnabled(final Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            final PowerManager power = (PowerManager) context.getSystemService(
                    Context.POWER_SERVICE);
            if (power != null && power.isPowerSaveMode()) {
                return false;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return Settings.Global.getFloat(
                context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f) > 0f;
    }

    public void setAnimating(final boolean enabled) {
        requestedAnimating = enabled;
        final boolean effectiveEnabled = enabled && areSystemAnimationsEnabled(getContext());
        if (animating == effectiveEnabled) {
            return;
        }
        animating = effectiveEnabled;
        if (effectiveEnabled) {
            startedAt = SystemClock.uptimeMillis();
        }
        invalidate();
    }

    public void setPlaying(final boolean value) {
        playing = value;
        targetAmplitude = value ? 1f : .8f;
        amplitudeTransitionAt = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onSizeChanged(final int width, final int height,
                                 final int oldWidth, final int oldHeight) {
        gradient = new LinearGradient(0f, 0f, Math.max(1, width), 0f,
                new int[]{0xff3B5BFF, 0xff4FD8E8, 0xff9B6BFF}, null, Shader.TileMode.CLAMP);
        paint.setShader(gradient);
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
        final boolean canAnimate = animating && getVisibility() == VISIBLE
                && areSystemAnimationsEnabled(getContext());
        final float time = canAnimate ? (SystemClock.uptimeMillis() - startedAt) / 1000f : 0f;
        final float phase = (float) (time * Math.PI * 2d / 8d);
        final float transition = Math.min(1f,
                (SystemClock.uptimeMillis() - amplitudeTransitionAt) / 600f);
        amplitudeFactor += (targetAmplitude - amplitudeFactor) * transition;
        final float amplitude = height * 0.20f * amplitudeFactor;
        paint.setShadowLayer(reducedDetail ? 0f : 5f, 0f, 0f, 0xff4FD8E8);
        paint.setStrokeWidth(Math.max(1f, height * .012f));
        drawWave(canvas, width, baseCenterY, amplitude, phase, 0f);
        drawWave(canvas, width, baseCenterY + height * .04f, amplitude * .78f, phase + 1.7f, .8f);
        drawWave(canvas, width, baseCenterY - height * .04f, amplitude * .62f, phase + 3.1f, 1.4f);
        if (!reducedDetail) {
            paint.setShadowLayer(0f, 0f, 0f, 0);
            paint.setStrokeWidth(Math.max(.6f, height * .005f));
            for (int i = 0; i < 7; i++) {
                drawWave(canvas, width, baseCenterY + (i - 3) * height * .025f,
                        amplitude * (.30f + i % 3 * .04f), phase + i * .45f, i * .37f);
            }
        }

        if (canAnimate && getVisibility() == VISIBLE) {
            postInvalidateDelayed(FRAME_INTERVAL_MS);
        }
    }

    @Override
    protected void onVisibilityChanged(final View changedView, final int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        animating = visibility == VISIBLE && requestedAnimating
                && areSystemAnimationsEnabled(getContext());
        if (animating) {
            startedAt = SystemClock.uptimeMillis();
        }
        invalidate();
    }

    private void drawWave(final Canvas canvas, final float width, final float centerY,
                          final float amplitude, final float phase, final float phaseOffset) {
        path.reset();
        for (int i = 0; i <= WAVE_STEPS; i++) {
            final float x = width * i / WAVE_STEPS;
            final float position = (float) (i * Math.PI * 2 / WAVE_STEPS);
            final float y = centerY + (float) Math.sin(position + phase + phaseOffset) * amplitude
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
