package com.winatra.urmix.home

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.transition.Fade
import androidx.transition.TransitionManager

/**
 * Lightweight, accessibility-aware motion helpers for the URMIX Home screen.
 * Automatically becomes a no-op when system animations are disabled.
 */
object UrmixMotion {

    private val decelerate = DecelerateInterpolator()
    private val overshoot = OvershootInterpolator(1.3f)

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
                        .setInterpolator(overshoot)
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
        return ObjectAnimator.ofFloat(auraView, View.ALPHA, 0.78f, 1f).apply {
            duration = 5200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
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
