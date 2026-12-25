package com.winatra.urmix

/*
 * URMIX (WINATRA) — splash launcher activity.
 *
 * Shows the Obsidian Blue Hi-Fi URMIX brand mark for ~1.6 s (blueprint §2)
 * with choreographed motion, fetches the WINATRA remote config in the
 * background (§1.2), and cross-fades smoothly into MainActivity unless a
 * cached config demands a blocking forced update.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This file is part of URMIX, a fork of NewPipe (org.schabi.newpipe).
 */

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Outline
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewOutlineProvider
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.animation.PathInterpolatorCompat
import com.winatra.urmix.databinding.ActivitySplashBinding
import com.winatra.urmix.remoteconfig.RemoteConfigRepository
import com.winatra.urmix.util.external_communication.ShareUtils

class SplashActivity : AppCompatActivity() {

    /**
     * How long the splash screen is shown before the main activity is started.
     * The system splash (solid obsidian window background) seamlessly matches
     * this layout's background so there is zero ghosting or jump on launch.
     */
    private val splashDurationMs = 1600L

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var proceedRunnable: Runnable? = null

    /** Weighted deceleration curve for refined, non-bouncy motion. */
    private val luxuryEase = PathInterpolatorCompat.create(0.16f, 1.0f, 0.3f, 1.0f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyFooterInsets(binding.splashFooter)
        binding.splashInstagram.setOnClickListener {
            ShareUtils.openUrlInBrowser(this, getString(R.string.winatra_instagram_url))
        }
        clipEmblemToCircle(binding.splashEmblemContainer)
        startSplashChoreography(binding)
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)

        val splashStartedAt = SystemClock.elapsedRealtime()
        Thread({
            // Refresh completes with either the new config or the existing cache.
            RemoteConfigRepository.refresh(applicationContext)
            val remainingSplashTime =
                (splashDurationMs - (SystemClock.elapsedRealtime() - splashStartedAt))
                    .coerceAtLeast(0L)
            val runnable = Runnable { openMainActivityOrBlock() }
            proceedRunnable = runnable
            mainHandler.postDelayed(runnable, remainingSplashTime)
        }, "urmix-remote-config").start()
    }

    override fun onDestroy() {
        proceedRunnable?.let { mainHandler.removeCallbacks(it) }
        proceedRunnable = null
        super.onDestroy()
    }

    private fun applyFooterInsets(footer: View) {
        val baseBottomPadding = footer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(footer) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                baseBottomPadding + systemBars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(footer)
    }

    private fun clipEmblemToCircle(emblemContainer: View) {
        emblemContainer.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        emblemContainer.clipToOutline = true
    }

    private fun startSplashChoreography(binding: ActivitySplashBinding) {
        val density = resources.displayMetrics.density
        val wordmarkOffsetPx = 10f * density
        val shimmerSweepPx = 136f * density

        // Initial resting states for weighted entrance.
        binding.splashAura.scaleX = 0.82f
        binding.splashAura.scaleY = 0.82f
        binding.splashEmblemContainer.scaleX = 0.92f
        binding.splashEmblemContainer.scaleY = 0.92f
        binding.splashPulseRing.scaleX = 0.98f
        binding.splashPulseRing.scaleY = 0.98f
        binding.splashWordmark.translationY = wordmarkOffsetPx
        binding.splashShimmer.translationX = -shimmerSweepPx

        // 1. Atmospheric sapphire aura blooms softly behind the emblem.
        binding.splashAura.animate()
            .alpha(1.0f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setStartDelay(80L)
            .setDuration(680L)
            .setInterpolator(luxuryEase)
            .start()

        // 2. Dark-glass circular emblem settles cleanly into place.
        binding.splashEmblemContainer.animate()
            .alpha(1.0f)
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setStartDelay(140L)
            .setDuration(620L)
            .setInterpolator(luxuryEase)
            .start()

        // 3. Single delicate acoustic pulse ring expands and dissipates.
        binding.splashPulseRing.animate()
            .alpha(0.65f)
            .setStartDelay(280L)
            .setDuration(180L)
            .withEndAction {
                binding.splashPulseRing.animate()
                    .alpha(0.0f)
                    .scaleX(1.58f)
                    .scaleY(1.58f)
                    .setDuration(760L)
                    .setInterpolator(luxuryEase)
                    .start()
            }
            .start()

        // 4. Wide-tracked URMIX wordmark rises smoothly into rest position.
        binding.splashWordmark.animate()
            .alpha(1.0f)
            .translationY(0f)
            .setStartDelay(360L)
            .setDuration(560L)
            .setInterpolator(luxuryEase)
            .start()

        // 5. Single understated developer credit fades in gently at the bottom.
        binding.splashFooter.animate()
            .alpha(0.72f)
            .setStartDelay(520L)
            .setDuration(520L)
            .setInterpolator(luxuryEase)
            .start()

        // 6. One crisp specular glint sweeps across the dark-glass bezel.
        binding.splashShimmer.alpha = 1.0f
        binding.splashShimmer.animate()
            .translationX(shimmerSweepPx)
            .setStartDelay(580L)
            .setDuration(700L)
            .setInterpolator(luxuryEase)
            .withEndAction { binding.splashShimmer.alpha = 0f }
            .start()
    }

    private fun openMainActivityOrBlock() {
        if (isFinishing || isDestroyed) {
            return
        }
        if (RemoteConfigRepository.shouldBlockStartup(applicationContext)) {
            showForceUpdateDialog()
            return
        }
        startMainActivity()
    }

    private fun showForceUpdateDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.force_update_dialog_title)
            .setMessage(R.string.force_update_dialog_message)
            .setCancelable(false)
            .setPositiveButton(R.string.force_update_dialog_update) { _, _ ->
                ShareUtils.openUrlInBrowser(this, RemoteConfigRepository.getEffectiveUpdateUrl(this))
                finish()
            }
            .setNeutralButton(R.string.force_update_dialog_exit) { _, _ ->
                finish()
            }
            .show()
    }

    private fun startMainActivity() {
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptionsCompat.makeCustomAnimation(
            this,
            R.anim.splash_fade_in,
            R.anim.splash_fade_out
        )
        startActivity(intent, options.toBundle())
        finish()
    }
}
