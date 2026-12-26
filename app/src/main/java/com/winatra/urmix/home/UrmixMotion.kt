package com.winatra.urmix.home

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.TransitionDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import androidx.transition.Fade
import androidx.transition.TransitionManager

/**
 * Lightweight, accessibility-aware motion helpers for the URMIX Home screen.
 * Automatically becomes a no-op when system animations are disabled.
 */
object UrmixMotion {

    private val decelerate = DecelerateInterpolator()

    fun animationsEnabled(): Boolean = ValueAnimator.areAnimatorsEnabled()

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpringPress(view: View, pressedScale: Float = 0.96f) {
        view.setOnTouchListener { v, event ->
            if (!animationsEnabled()) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .alpha(0.92f)
                        .setDuration(90L)
                        .setInterpolator(decelerate)
                        .start()
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(180L)
                        .setInterpolator(decelerate)
                        .start()
                }
            }
            false
        }
    }

    fun animateCardEntrance(view: View, position: Int) {
        if (!animationsEnabled()) return
        val capped = position.coerceAtMost(6)
        val density = view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = 10f * density
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(capped * 32L)
            .setDuration(240L)
            .setInterpolator(decelerate)
            .start()
    }

    fun startAmbientBreathing(auraView: View): Animator? {
        if (!animationsEnabled()) return null
        val scaleXAnim = ObjectAnimator.ofFloat(auraView, View.SCALE_X, 1f, 1.03f).apply {
            duration = 5600L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        val scaleYAnim = ObjectAnimator.ofFloat(auraView, View.SCALE_Y, 1f, 1.03f).apply {
            duration = 6400L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
        }
        return AnimatorSet().apply {
            playTogether(scaleXAnim, scaleYAnim)
            start()
        }
    }

    fun animateSectionEntrance(views: List<View>) {
        if (!animationsEnabled()) return
        val density = views.firstOrNull()?.resources?.displayMetrics?.density ?: return
        views.forEachIndexed { index, view ->
            if (view.visibility != View.VISIBLE) return@forEachIndexed
            view.alpha = 0f
            view.translationY = 12f * density
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 40L)
                .setDuration(240L)
                .setInterpolator(decelerate)
                .start()
        }
    }

    fun attachScrollParallax(scrollView: NestedScrollView, auraView: View, factor: Float = 0.25f) {
        scrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            val density = auraView.resources.displayMetrics.density
            val maxFadeDistance = 220f * density
            val progress = (scrollY / maxFadeDistance).coerceIn(0f, 1f)
            auraView.translationY = -scrollY * factor
            auraView.alpha = 1f - (progress * 0.75f)
        }
    }

    fun startEqualizerBars(bar1: View, bar2: View, bar3: View): AnimatorSet? {
        if (!animationsEnabled()) return null
        fun barAnim(target: View, minScale: Float, maxScale: Float, durationMs: Long): ObjectAnimator {
            target.post { target.pivotY = target.height.toFloat() }
            return ObjectAnimator.ofFloat(target, View.SCALE_Y, minScale, maxScale).apply {
                duration = durationMs
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
            }
        }
        return AnimatorSet().apply {
            playTogether(
                barAnim(bar1, 0.35f, 1f, 380L),
                barAnim(bar2, 0.45f, 1f, 290L),
                barAnim(bar3, 0.3f, 1f, 440L)
            )
            start()
        }
    }

    fun applyDynamicAuraTint(auraView: View, accentColor: Int) {
        val startColor = ColorUtils.setAlphaComponent(accentColor, 62)
        val centerColor = ColorUtils.setAlphaComponent(accentColor, 22)
        val radiusPx = 320f * auraView.resources.displayMetrics.density
        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = radiusPx
            setGradientCenter(0.24f, 0.08f)
            colors = intArrayOf(startColor, centerColor, Color.TRANSPARENT)
        }
        if (!animationsEnabled()) {
            auraView.background = drawable
            return
        }
        val previous = auraView.background ?: run {
            auraView.background = drawable
            return
        }
        val transition = TransitionDrawable(arrayOf(previous, drawable)).apply {
            isCrossFadeEnabled = true
        }
        auraView.background = transition
        transition.startTransition(700)
    }

    fun startShimmerPulse(container: View): Animator? {
        if (!animationsEnabled()) return null
        return ObjectAnimator.ofFloat(container, View.ALPHA, 0.45f, 0.95f).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    fun crossfadeTransition(root: ViewGroup) {
        if (!animationsEnabled()) return
        val fade = Fade().apply {
            duration = 190L
        }
        TransitionManager.beginDelayedTransition(root, fade)
    }
}
