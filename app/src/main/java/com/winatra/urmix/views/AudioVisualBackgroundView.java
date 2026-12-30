package com.winatra.urmix.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Time-driven atmospheric background view for the audio-first player and its mode previews.
 * Supports four modes: Aurora, Waves (Gelombang), Particles (Partikel), and Off (Mati).
 */
public final class AudioVisualBackgroundView extends View {
    public static final int MODE_AURORA = 0;
    public static final int MODE_WAVES = 1;
    public static final int MODE_PARTICLES = 2;
    public static final int MODE_OFF = 3;

    @IntDef({MODE_AURORA, MODE_WAVES, MODE_PARTICLES, MODE_OFF})
    @Retention(RetentionPolicy.SOURCE)
    public @interface VisualMode { }

    private static final int BASE_BG_COLOR = 0xFF0B0C10;
    private static final float CROSSFADE_DURATION_SEC = 0.600f;
    private static final float PAUSE_DECEL_DURATION_SEC = 0.800f;
    private static final float PLAY_ACCEL_DURATION_SEC = 0.400f;
    private static final float MAX_DT_SEC = 0.050f;
    private static final int WAVE_STEPS = 48;
    private static final int PARTICLE_COUNT = 70;

    private static final int[] LAYER_RGB = {
            Color.rgb(40, 110, 95),
            Color.rgb(80, 55, 140),
            Color.rgb(35, 70, 150)
    };
    private static final float[] AURORA_PERIOD_X = {18f, 23f, 28f};
    private static final float[] AURORA_PERIOD_Y = {23f, 27f, 29f};
    private static final float[] AURORA_PHASE_X = {0f, 2f, 4f};
    private static final float[] AURORA_PHASE_Y = {0f, 1f, 2f};

    private final Paint auroraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrimPaint = new Paint();
    private final Path wavePath = new Path();
    private final Matrix shaderMatrix = new Matrix();
    private final RadialGradient[] auroraShaders = new RadialGradient[LAYER_RGB.length];
    @Nullable
    private LinearGradient bottomScrimShader;

    @VisualMode
    private int currentMode = MODE_AURORA;
    @VisualMode
    private int previousMode = MODE_AURORA;

    private boolean active = true;
    private boolean playing = true;
    private boolean previewMode = false;

    private float animTimeSec = 0f;
    private float speed = 1f;
    private float fadeProgress = 1f;
    private long lastFrameUptimeMs = 0L;
    private boolean windowVisible = true;

    public AudioVisualBackgroundView(@NonNull final Context context) {
        this(context, null);
    }

    public AudioVisualBackgroundView(@NonNull final Context context,
                                     @Nullable final AttributeSet attrs) {
        super(context, attrs);
        waveGlowPaint.setStyle(Paint.Style.STROKE);
        waveGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        waveCorePaint.setStyle(Paint.Style.STROKE);
        waveCorePaint.setStrokeCap(Paint.Cap.ROUND);
        particlePaint.setStyle(Paint.Style.FILL);
    }

    @VisualMode
    public static int clampMode(final int rawMode) {
        if (rawMode < MODE_AURORA || rawMode > MODE_OFF) {
            return MODE_AURORA;
        }
        return rawMode;
    }

    @VisualMode
    public int getVisualMode() {
        return currentMode;
    }

    public void setVisualMode(@VisualMode final int mode, final boolean crossfade) {
        final int clamped = clampMode(mode);
        if (clamped == currentMode && fadeProgress >= 1f) {
            return;
        }
        if (crossfade && getWidth() > 0 && getHeight() > 0 && clamped != currentMode) {
            previousMode = currentMode;
            currentMode = clamped;
            fadeProgress = 0f;
        } else {
            previousMode = clamped;
            currentMode = clamped;
            fadeProgress = 1f;
        }
        lastFrameUptimeMs = SystemClock.uptimeMillis();
        invalidate();
    }

    public void setPlaying(final boolean isPlaying) {
        if (this.playing == isPlaying) {
            return;
        }
        this.playing = isPlaying;
        lastFrameUptimeMs = SystemClock.uptimeMillis();
        invalidate();
    }

    public void setActive(final boolean isActive) {
        if (this.active == isActive) {
            return;
        }
        this.active = isActive;
        if (isActive) {
            lastFrameUptimeMs = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    public void setPreviewMode(final boolean isPreview) {
        if (this.previewMode == isPreview) {
            return;
        }
        this.previewMode = isPreview;
        if (isPreview) {
            animTimeSec = 1.8f;
            speed = 0f;
            fadeProgress = 1f;
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(final int w, final int h, final int oldW, final int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w <= 0 || h <= 0) {
            return;
        }
        final float radius = Math.max(w, h) * 0.55f;
        for (int i = 0; i < LAYER_RGB.length; i++) {
            final int rgb = LAYER_RGB[i];
            final int centerColor = Color.argb(153,
                    Color.red(rgb), Color.green(rgb), Color.blue(rgb));
            final int edgeColor = Color.argb(0,
                    Color.red(rgb), Color.green(rgb), Color.blue(rgb));
            auroraShaders[i] = new RadialGradient(
                    0f, 0f, radius, centerColor, edgeColor, Shader.TileMode.CLAMP);
        }
        bottomScrimShader = new LinearGradient(
                0f, h * 0.42f, 0f, h,
                new int[]{0x000B0C10, 0x9E0B0C10, 0xEC0B0C10},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP);
        scrimPaint.setShader(bottomScrimShader);
    }

    @Override
    protected void onVisibilityChanged(@NonNull final View changedView, final int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) {
            lastFrameUptimeMs = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(final int visibility) {
        super.onWindowVisibilityChanged(visibility);
        windowVisible = visibility == VISIBLE;
        if (windowVisible) {
            lastFrameUptimeMs = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        super.onDraw(canvas);
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final long nowMs = SystemClock.uptimeMillis();
        if (lastFrameUptimeMs == 0L) {
            lastFrameUptimeMs = nowMs;
        }
        final float dt = Math.min((nowMs - lastFrameUptimeMs) / 1000f, MAX_DT_SEC);
        lastFrameUptimeMs = nowMs;

        final boolean reduceMotion = !AudioWaveView.areSystemAnimationsEnabled(getContext());
        final boolean canRunClock = !previewMode && active && windowVisible
                && getVisibility() == VISIBLE && !reduceMotion;

        if (canRunClock) {
            final float targetSpeed = playing && currentMode != MODE_OFF ? 1f : 0f;
            if (targetSpeed < speed) {
                speed = Math.max(0f, speed - dt / PAUSE_DECEL_DURATION_SEC);
            } else if (targetSpeed > speed) {
                speed = Math.min(1f, speed + dt / PLAY_ACCEL_DURATION_SEC);
            }
            animTimeSec += dt * speed;
            if (fadeProgress < 1f) {
                fadeProgress = Math.min(1f, fadeProgress + dt / CROSSFADE_DURATION_SEC);
            }
        } else if (reduceMotion && !previewMode) {
            speed = 0f;
            fadeProgress = 1f;
        }

        canvas.drawColor(BASE_BG_COLOR);

        final float effectiveTime = reduceMotion && !previewMode ? 0f : animTimeSec;
        if (fadeProgress < 1f && previousMode != currentMode) {
            drawMode(canvas, w, h, previousMode, effectiveTime, 1f - fadeProgress);
            drawMode(canvas, w, h, currentMode, effectiveTime, fadeProgress);
        } else {
            drawMode(canvas, w, h, currentMode, effectiveTime, 1f);
        }

        if (bottomScrimShader != null) {
            canvas.drawRect(0f, h * 0.42f, w, h, scrimPaint);
        }

        final boolean needsNextFrame = canRunClock
                && (fadeProgress < 1f
                || (currentMode != MODE_OFF && (playing || speed > 0f)));
        if (needsNextFrame) {
            postInvalidateOnAnimation();
        }
    }

    private void drawMode(@NonNull final Canvas canvas,
                          final int w,
                          final int h,
                          @VisualMode final int mode,
                          final float t,
                          final float alpha) {
        if (alpha <= 0.001f) {
            return;
        }
        switch (mode) {
            case MODE_AURORA:
                drawAurora(canvas, w, h, t, alpha);
                break;
            case MODE_WAVES:
                drawWaves(canvas, w, h, t, alpha);
                break;
            case MODE_PARTICLES:
                drawParticles(canvas, w, h, t, alpha);
                break;
            case MODE_OFF:
                drawAurora(canvas, w, h, 0f, alpha * 0.55f);
                break;
            default:
                break;
        }
    }

    private void drawAurora(@NonNull final Canvas canvas,
                            final int w,
                            final int h,
                            final float t,
                            final float alpha) {
        final int paintAlpha = Math.round(255f * alpha);
        auroraPaint.setAlpha(paintAlpha);
        for (int i = 0; i < LAYER_RGB.length; i++) {
            final RadialGradient shader = auroraShaders[i];
            if (shader == null) {
                continue;
            }
            final double angleX = t * Math.PI * 2.0 / AURORA_PERIOD_X[i] + AURORA_PHASE_X[i];
            final double angleY = t * Math.PI * 2.0 / AURORA_PERIOD_Y[i] + AURORA_PHASE_Y[i];
            final float cx = w * (0.5f + 0.45f * (float) Math.sin(angleX));
            final float cy = h * (0.6f + 0.25f * (float) Math.cos(angleY));
            shaderMatrix.setTranslate(cx, cy);
            shader.setLocalMatrix(shaderMatrix);
            auroraPaint.setShader(shader);
            canvas.drawRect(0f, 0f, w, h, auroraPaint);
        }
    }

    private void drawWaves(@NonNull final Canvas canvas,
                           final int w,
                           final int h,
                           final float t,
                           final float alpha) {
        final float glowStroke = Math.max(4f, h * 0.013f);
        final float coreStroke = Math.max(1.5f, h * 0.0042f);
        waveGlowPaint.setStrokeWidth(glowStroke);
        waveCorePaint.setStrokeWidth(coreStroke);

        final float waveLen1 = Math.max(1f, w * 0.28f);
        final float waveLen2 = Math.max(1f, w * 0.145f);
        final float amp1 = h * 0.047f;
        final float amp2 = h * 0.017f;

        for (int i = 0; i < LAYER_RGB.length; i++) {
            final int rgb = LAYER_RGB[i];
            waveGlowPaint.setColor(Color.argb(
                    Math.round(68f * alpha), Color.red(rgb), Color.green(rgb), Color.blue(rgb)));
            waveCorePaint.setColor(Color.argb(
                    Math.round(230f * alpha), Color.red(rgb), Color.green(rgb), Color.blue(rgb)));

            wavePath.reset();
            final float baseY = h * (0.60f + i * 0.05f);
            for (int step = 0; step <= WAVE_STEPS; step++) {
                final float x = (float) w * step / WAVE_STEPS;
                final float y = baseY
                        + (float) Math.sin(x / waveLen1 + t * 0.5f + i * 2f) * amp1
                        + (float) Math.sin(x / waveLen2 - t * 0.3f) * amp2;
                if (step == 0) {
                    wavePath.moveTo(x, y);
                } else {
                    wavePath.lineTo(x, y);
                }
            }
            canvas.drawPath(wavePath, waveGlowPaint);
            canvas.drawPath(wavePath, waveCorePaint);
        }
    }

    private void drawParticles(@NonNull final Canvas canvas,
                               final int w,
                               final int h,
                               final float t,
                               final float alpha) {
        final float minDim = Math.min(w, h);
        final float baseUnit = Math.max(0.8f, minDim * 0.0028f);
        final float swayAmp = w * 0.035f;
        final float baseRiseSpeed = h * 0.012f;
        final float stepRiseSpeed = h * 0.0045f;

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            final float x = ((i * 137f) % w)
                    + (float) Math.sin(t * 0.4f + i) * swayAmp;
            final float travel = ((i * 251f) + t * (baseRiseSpeed + (i % 7) * stepRiseSpeed)) % h;
            final float y = h - travel;
            final float particleAlpha = (0.20f + (i % 5) * 0.10f) * alpha;
            final float radius = (1f + (i % 4)) * baseUnit;

            particlePaint.setColor(Color.argb(
                    Math.round(255f * particleAlpha), 140, 150, 230));
            canvas.drawCircle(x, y, radius, particlePaint);
        }
    }
}
