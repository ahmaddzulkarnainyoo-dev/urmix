package com.winatra.urmix.home

/*
 * HomeCarouselAdapter — URMIX editorial horizontal track cards (blueprint v2 §3.1/§3.3).
 *
 * Uses ListAdapter + DiffUtil for flicker-free updates and UrmixMotion for tactile
 * press feedback and subtle first-appear entrance.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.winatra.urmix.R
import com.winatra.urmix.util.DisplayMetadata
import com.winatra.urmix.util.image.CoilHelper
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

class HomeCarouselAdapter(
    private val onItemClick: (StreamInfoItem) -> Unit,
    private val rowLayout: Boolean = false
) : ListAdapter<StreamInfoItem, HomeCarouselAdapter.TrackViewHolder>(DIFF_CALLBACK) {

    private var lastAnimatedPosition = -1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrackViewHolder {
        val layout = if (rowLayout) R.layout.item_home_track_row else R.layout.item_home_track_card
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return TrackViewHolder(view, onItemClick)
    }

    override fun onBindViewHolder(holder: TrackViewHolder, position: Int) {
        holder.bind(getItem(position))
        if (position > lastAnimatedPosition) {
            UrmixMotion.animateCardEntrance(holder.itemView, position)
            lastAnimatedPosition = position
        }
    }

    override fun onViewRecycled(holder: TrackViewHolder) {
        super.onViewRecycled(holder)
        holder.onViewRecycled()
    }

    class TrackViewHolder(
        itemView: View,
        private val onItemClick: (StreamInfoItem) -> Unit
    ) : RecyclerView.ViewHolder(itemView) {

        private val thumbnail: ImageView = itemView.findViewById(R.id.track_card_thumbnail)
        private val title: com.winatra.urmix.views.NewPipeTextView =
            itemView.findViewById(R.id.track_card_title)
        private val subtitle: com.winatra.urmix.views.NewPipeTextView =
            itemView.findViewById(R.id.track_card_subtitle)
        private val videoBadge: com.winatra.urmix.views.NewPipeTextView =
            itemView.findViewById(R.id.track_card_video_badge)

        private var current: StreamInfoItem? = null

        init {
            UrmixMotion.attachSpringPress(itemView)
            itemView.setOnClickListener {
                current?.let(onItemClick)
            }
        }

        fun bind(item: StreamInfoItem) {
            current = item
            title.text = item.name
            videoBadge.visibility =
                if (item.streamType == StreamType.VIDEO_STREAM) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            val subtitle = DisplayMetadata.artistName(item.uploaderName)
                .takeIf { it.isNotEmpty() }
                ?: item.uploaderUrl?.takeIf { it.isNotEmpty() }
                ?: ""
            this.subtitle.text = subtitle
            loadArt(thumbnail, item.thumbnails)
        }

        /** Cancels pending artwork requests (FASE 5 §12.3). */
        fun onViewRecycled() {
            CoilHelper.disposeRequests(thumbnail)
        }

        private fun loadArt(target: ImageView, images: List<Image>?) {
            if (images.isNullOrEmpty()) {
                target.setImageDrawable(null)
            } else {
                CoilHelper.loadThumbnail(target, images)
            }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<StreamInfoItem>() {
            override fun areItemsTheSame(
                oldItem: StreamInfoItem,
                newItem: StreamInfoItem
            ): Boolean = oldItem.serviceId == newItem.serviceId && oldItem.url == newItem.url

            override fun areContentsTheSame(
                oldItem: StreamInfoItem,
                newItem: StreamInfoItem
            ): Boolean = oldItem.name == newItem.name &&
                oldItem.uploaderName == newItem.uploaderName &&
                oldItem.streamType == newItem.streamType &&
                oldItem.thumbnails == newItem.thumbnails
        }
    }
}
