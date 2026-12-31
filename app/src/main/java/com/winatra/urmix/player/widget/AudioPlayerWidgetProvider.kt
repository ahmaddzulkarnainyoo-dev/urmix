package com.winatra.urmix.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.widget.RemoteViews
import com.winatra.urmix.MainActivity
import com.winatra.urmix.R
import com.winatra.urmix.player.PlayerService

class AudioPlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context, it, null)) }
        connect(context, ids)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> connect(
                context,
                AppWidgetManager.getInstance(context)
                    .getAppWidgetIds(ComponentName(context, javaClass)),
            )

            ACTION_CONTROL -> control(
                context,
                intent.getIntExtra(EXTRA_WIDGET_ID, -1),
                intent.getStringExtra(EXTRA_CONTROL).orEmpty(),
            )
        }
    }

    private fun connect(context: Context, ids: IntArray) {
        if (ids.isEmpty()) return
        lateinit var browser: MediaBrowserCompat
        browser = MediaBrowserCompat(
            context,
            ComponentName(context, PlayerService::class.java),
            object : MediaBrowserCompat.ConnectionCallback() {
                override fun onConnected() {
                    val controller = MediaControllerCompat(context, browser.sessionToken)
                    val manager = AppWidgetManager.getInstance(context)
                    ids.forEach { manager.updateAppWidget(it, views(context, it, controller)) }
                    browser.disconnect()
                }
            },
            Bundle(),
        ).also { it.connect() }
    }

    private fun control(context: Context, widgetId: Int, action: String) {
        val pending = goAsync()
        lateinit var browser: MediaBrowserCompat
        browser = MediaBrowserCompat(
            context,
            ComponentName(context, PlayerService::class.java),
            object : MediaBrowserCompat.ConnectionCallback() {
                override fun onConnected() {
                    try {
                        val controller = MediaControllerCompat(context, browser.sessionToken)
                        if (controller.metadata == null && action == CONTROL_PLAY) {
                            context.startActivity(
                                Intent(context, MainActivity::class.java)
                                    .addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK
                                            or Intent.FLAG_ACTIVITY_CLEAR_TOP,
                                    ),
                            )
                        } else {
                            when (action) {
                                CONTROL_PLAY -> controller.transportControls.play()
                                CONTROL_PAUSE -> controller.transportControls.pause()
                                CONTROL_PREVIOUS -> controller.transportControls.skipToPrevious()
                                CONTROL_NEXT -> controller.transportControls.skipToNext()
                            }
                        }
                    } finally {
                        browser.disconnect()
                        pending.finish()
                    }
                    refresh(context)
                }

                override fun onConnectionFailed() {
                    pending.finish()
                }

                override fun onConnectionSuspended() {
                    pending.finish()
                }
            },
            Bundle(),
        )
        browser.connect()
    }

    private fun views(context: Context, id: Int, controller: MediaControllerCompat?): RemoteViews {
        val result = RemoteViews(context.packageName, R.layout.widget_audio_player)
        val metadata = controller?.metadata
        val playing = controller?.playbackState?.state == PlaybackStateCompat.STATE_PLAYING
        result.setTextViewText(
            R.id.widget_title,
            metadata?.getString(MediaMetadataCompat.METADATA_KEY_TITLE)
                ?: context.getString(R.string.widget_nothing_playing),
        )
        result.setTextViewText(
            R.id.widget_artist,
            metadata?.getString(MediaMetadataCompat.METADATA_KEY_ARTIST)
                ?: context.getString(R.string.app_name),
        )
        metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART)?.let {
            result.setImageViewBitmap(R.id.widget_artwork, it)
        } ?: metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON)?.let {
            result.setImageViewBitmap(R.id.widget_artwork, it)
        }
        result.setImageViewResource(
            R.id.widget_play_pause,
            if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow,
        )
        result.setContentDescription(
            R.id.widget_play_pause,
            context.getString(if (playing) R.string.widget_pause else R.string.widget_play),
        )
        result.setOnClickPendingIntent(
            R.id.widget_previous,
            actionIntent(context, id, CONTROL_PREVIOUS, 1),
        )
        result.setOnClickPendingIntent(
            R.id.widget_play_pause,
            actionIntent(context, id, if (playing) CONTROL_PAUSE else CONTROL_PLAY, 2),
        )
        result.setOnClickPendingIntent(
            R.id.widget_next,
            actionIntent(context, id, CONTROL_NEXT, 3),
        )
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        result.setOnClickPendingIntent(R.id.widget_root, open)
        result.setOnClickPendingIntent(R.id.widget_title, open)
        result.setOnClickPendingIntent(R.id.widget_artist, open)
        result.setOnClickPendingIntent(R.id.widget_artwork, open)
        return result
    }

    private fun actionIntent(context: Context, id: Int, action: String, requestCode: Int) = PendingIntent.getBroadcast(
        context,
        id * 10 + requestCode,
        Intent(context, javaClass)
            .setAction(ACTION_CONTROL)
            .putExtra(EXTRA_WIDGET_ID, id)
            .putExtra(EXTRA_CONTROL, action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val ACTION_CONTROL = "com.winatra.urmix.widget.CONTROL"
        private const val ACTION_REFRESH = "com.winatra.urmix.widget.REFRESH"
        private const val EXTRA_WIDGET_ID = "widget_id"
        private const val EXTRA_CONTROL = "control"
        private const val CONTROL_PLAY = "play"
        private const val CONTROL_PAUSE = "pause"
        private const val CONTROL_PREVIOUS = "previous"
        private const val CONTROL_NEXT = "next"

        @JvmStatic
        fun refresh(context: Context) {
            context.sendBroadcast(
                Intent(context, AudioPlayerWidgetProvider::class.java)
                    .setAction(ACTION_REFRESH),
            )
        }
    }
}
