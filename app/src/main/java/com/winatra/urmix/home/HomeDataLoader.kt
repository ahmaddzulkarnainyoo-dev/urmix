package com.winatra.urmix.home
// URMIX home data loader (blueprint v2 S3.1/S3.3) - part 1 of 4.
import android.content.Context
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import com.google.android.material.snackbar.Snackbar
import com.winatra.urmix.NewPipeDatabase
import com.winatra.urmix.R
import com.winatra.urmix.database.feed.model.FeedGroupEntity
import com.winatra.urmix.databinding.FragmentHomeBinding
import com.winatra.urmix.databinding.ItemHomeQuickPlayBinding
import com.winatra.urmix.local.feed.FeedDatabaseManager
import com.winatra.urmix.player.playqueue.SinglePlayQueue
import com.winatra.urmix.util.DisplayMetadata
import com.winatra.urmix.util.ExtractorHelper
import com.winatra.urmix.util.NavigationHelper
import com.winatra.urmix.util.image.CoilHelper
import com.winatra.urmix.util.image.ImageStrategy
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
class HomeDataLoader(
    private val fragment: HomeFragment,
    private val disposables: CompositeDisposable,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun binding(): FragmentHomeBinding?
        fun activityForPlayback(): FragmentActivity?
        fun appContext(): Context?
        fun madeForYou(): HomeCarouselAdapter
        fun trending(): HomeCarouselAdapter
        fun podcast(): HomeCarouselAdapter
        fun play(item: StreamInfoItem)
    }
    fun loadAll() {
        fragment.beginLocalSectionsLoad()
        loadQuickPlay()
        loadMadeForYou()
        if (fragment.isOnlineNow()) {
            loadTrendingAudio()
            // loadPodcasting() is temporarily disabled while the home section is hidden.
        } else {
            // FASE 5 §12.2: offline — skip the network-only sections, keep the
            // Room-backed sections visible and raise the offline banner.
            fragment.showOfflineBanner()
            showTrendingStatus(R.string.home_trending_offline, false)
            updateEmptyState()
        }
    }
    fun loadQuickPlay() {
        val appContext = callbacks.appContext() ?: return
        disposables.add(
            Observable.fromCallable {
                NewPipeDatabase.getInstance(appContext).streamHistoryDAO()
                    .history.blockingFirst()
            }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ entries ->
                    val tiles = entries.asSequence()
                        .map { it.streamEntity }
                        .filter { it.url.isNotBlank() }
                        .distinctBy { it.serviceId to it.url }
                        .take(4)
                        .map { stream ->
                            QuickPlayTile(
                                title = stream.title,
                                artworkUrl = stream.thumbnailUrl,
                                streamUrl = stream.url,
                                serviceId = stream.serviceId,
                                artist = DisplayMetadata.artistName(stream.uploader)
                            )
                        }
                        .toList()
                    renderQuickPlay(tiles)
                    fragment.markLocalSectionLoaded(true)
                    updateEmptyState()
                }, {
                    fragment.markLocalSectionLoaded(true)
                    updateEmptyState()
                })
        )
    }
    fun renderQuickPlay(tiles: List<QuickPlayTile>) {
        val binding = callbacks.binding() ?: return
        fragment.setRecentTiles(tiles)
        val grid = binding.homeQuickPlayGrid
        fragment.clearEqAnimators()
        // FASE 5 §12.3: cancel pending artwork requests of the old tiles
        // before dropping them so detached views stop doing work.
        for (i in 0 until grid.childCount) {
            CoilHelper.disposeRequests(grid.getChildAt(i).findViewById(R.id.quick_play_thumbnail))
        }
        grid.removeAllViews()
        if (tiles.isEmpty()) {
            grid.visibility = View.GONE
            binding.homeQuickPlayTitle.visibility = View.GONE
            return
        }
        grid.visibility = View.VISIBLE
        binding.homeQuickPlayTitle.visibility = View.VISIBLE
        val context = fragment.requireContext()
        val margin = (8 * context.resources.displayMetrics.density).toInt()
        val playerHolder = com.winatra.urmix.player.helper.PlayerHolder.getInstance()
        val playingUrl = playerHolder.currentStreamUrl
        val isPlayingNow = playerHolder.isPlaying
        tiles.forEachIndexed { index, tile ->
            val itemBinding =
                ItemHomeQuickPlayBinding.inflate(fragment.layoutInflater, grid, false)
            itemBinding.quickPlayTitle.text = tile.title
            itemBinding.quickPlayArtist.text = tile.artist
            itemBinding.quickPlayArtist.visibility =
                if (tile.artist.isBlank()) View.GONE else View.VISIBLE
            val isActiveTile = !playingUrl.isNullOrEmpty() && playingUrl == tile.streamUrl
            if (isActiveTile) {
                itemBinding.root.setBackgroundResource(R.drawable.bg_home_glass_tile_active)
                itemBinding.quickPlayEq.visibility = View.VISIBLE
                if (isPlayingNow) {
                    UrmixMotion.startEqualizerBars(
                        itemBinding.quickPlayEqBar1,
                        itemBinding.quickPlayEqBar2,
                        itemBinding.quickPlayEqBar3
                    )?.let(fragment::registerEqAnimator)
                }
            } else {
                itemBinding.quickPlayEq.visibility = View.GONE
            }
            val art = tile.artworkUrl
            if (art.isNullOrEmpty()) {
                itemBinding.quickPlayThumbnail.setImageDrawable(null)
            } else {
                CoilHelper.loadThumbnail(
                    itemBinding.quickPlayThumbnail,
                    ImageStrategy.dbUrlToImageList(art)
                )
            }
            itemBinding.quickPlayThumbnail.scaleType = ImageView.ScaleType.CENTER_CROP
            UrmixMotion.attachSpringPress(itemBinding.root, 0.96f)
            itemBinding.root.setOnClickListener { playQuickTile(tile) }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(margin, margin, margin, margin)
            }
            val wrapper = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = params
            }
            wrapper.addView(
                itemBinding.root,
                LinearLayout.LayoutParams(-1, -2)
            )
            grid.addView(wrapper)
            UrmixMotion.animateCardEntrance(wrapper, index)
        }
    }
    fun playQuickTile(tile: QuickPlayTile) {
        val activity = callbacks.activityForPlayback() ?: return
        val url = tile.streamUrl ?: return
        disposables.add(
            ExtractorHelper.getStreamInfo(tile.serviceId, url, false)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ info ->
                    NavigationHelper.playOnMainPlayer(activity, SinglePlayQueue(info), false)
                }, {
                    callbacks.binding()?.let { binding ->
                        Snackbar.make(
                            binding.root,
                            R.string.home_playback_error,
                            Snackbar.LENGTH_LONG
                        ).show()
                    }
                })
        )
    }
    fun loadMadeForYou() {
        val appContext = callbacks.appContext() ?: return
        val manager = FeedDatabaseManager(appContext)
        disposables.add(
            manager.getStreams(
                FeedGroupEntity.GROUP_ALL_ID,
                true,
                true,
                true
            )
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ streams ->
                    val items = streams.asSequence()
                        .map { it.stream }
                        .filter { isMusicCandidate(it.streamType, it.duration) }
                        .take(HOME_CAROUSEL_LIMIT)
                        .mapNotNull { stream ->
                            if (stream.url.isEmpty()) {
                                return@mapNotNull null
                            }
                            StreamInfoItem(
                                stream.serviceId,
                                stream.url,
                                stream.title,
                                stream.streamType
                            ).apply {
                                uploaderName = stream.uploader
                                thumbnails =
                                    ImageStrategy.dbUrlToImageList(stream.thumbnailUrl)
                            }
                        }
                        .toList()
                    callbacks.madeForYou().submitList(items)
                    callbacks.binding()?.let { binding ->
                        val visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
                        binding.homeMadeForYouHeader.visibility = visibility
                        binding.homeMadeForYouList.visibility = visibility
                    }
                    fragment.markLocalSectionLoaded(false)
                    updateEmptyState()
                }, {
                    fragment.markLocalSectionLoaded(false)
                    updateEmptyState()
                })
        )
    }
    fun loadTrendingAudio() {
        val appContext = callbacks.appContext() ?: return
        showTrendingLoading()
        disposables.add(
            Observable.fromCallable {
                val serviceId = com.winatra.urmix.util.ServiceHelper
                    .getSelectedServiceId(appContext)
                val service = org.schabi.newpipe.extractor.NewPipe.getService(serviceId)
                val kioskList = service.kioskList
                // The default kiosk can be a general/livestream feed, not a music chart.
                val kioskId = kioskList.availableKiosks
                    .firstOrNull { it == MUSIC_KIOSK_ID }
                    ?: throw IllegalStateException("Selected service has no music chart")
                val url = kioskList.getListLinkHandlerFactoryByType(kioskId)
                    .fromId(kioskId).url
                android.util.Pair(serviceId, url)
            }
                .subscribeOn(Schedulers.io())
                .flatMapSingle { pair ->
                    ExtractorHelper.getKioskInfo(pair.first, pair.second, false)
                }
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ kiosk ->
                    val items = kiosk.relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .filter { isMusicCandidate(it.streamType, it.duration) }
                        .take(HOME_CAROUSEL_LIMIT)
                    if (items.isEmpty()) {
                        showTrendingStatus(R.string.home_trending_unavailable, false)
                    } else {
                        showTrendingItems(items)
                    }
                    updateEmptyState()
                }, {
                    showTrendingStatus(R.string.home_trending_error, true)
                    updateEmptyState()
                })
        )
    }

    private fun showTrendingLoading() {
        callbacks.binding()?.let { binding ->
            binding.homeTrendingTitle.visibility = View.VISIBLE
            binding.homeTrendingList.visibility = View.GONE
            binding.homeTrendingStatusContainer.visibility = View.GONE
            binding.homeTrendingSkeleton.visibility = View.VISIBLE
            fragment.startTrendingShimmer()
            fragment.applyScopeVisibility()
        }
    }

    private fun showTrendingStatus(message: Int, canRetry: Boolean) {
        fragment.stopTrendingShimmer()
        callbacks.binding()?.let { binding ->
            UrmixMotion.crossfadeTransition(binding.homeContentRoot)
            binding.homeSwipeRefresh.isRefreshing = false
            binding.homeTrendingTitle.visibility = View.VISIBLE
            binding.homeTrendingSkeleton.visibility = View.GONE
            binding.homeTrendingList.visibility = View.GONE
            binding.homeTrendingStatus.text = fragment.getString(message)
            binding.homeTrendingStatusContainer.visibility = View.VISIBLE
            binding.homeTrendingRetry.visibility = if (canRetry) View.VISIBLE else View.GONE
            binding.homeTrendingExplore.visibility = if (canRetry) View.GONE else View.VISIBLE
            fragment.applyScopeVisibility()
        }
    }

    private fun showTrendingItems(items: List<StreamInfoItem>) {
        fragment.stopTrendingShimmer()
        callbacks.trending().submitList(items)
        callbacks.binding()?.let { binding ->
            UrmixMotion.crossfadeTransition(binding.homeContentRoot)
            binding.homeSwipeRefresh.isRefreshing = false
            binding.homeTrendingTitle.visibility = View.VISIBLE
            binding.homeTrendingSkeleton.visibility = View.GONE
            binding.homeTrendingList.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
            binding.homeTrendingStatusContainer.visibility = View.GONE
            fragment.applyScopeVisibility()
        }
    }

    private fun isMusicCandidate(streamType: StreamType, duration: Long): Boolean {
        val audio = HomeFragment.isAudioLeaning(streamType)
        val musicVideo = streamType == StreamType.VIDEO_STREAM
        return (audio || musicVideo) &&
            duration in MIN_MUSIC_DURATION_SECONDS..MAX_MUSIC_DURATION_SECONDS
    }
    /*
    fun loadPodcasting() {
        val appContext = callbacks.appContext() ?: return
        val cached = runCatching {
            com.winatra.urmix.remoteconfig.RemoteConfigRepository
                .getCachedConfig(appContext)?.podcastSources
        }.getOrNull().orEmpty()
        val sources = (
            cached + listOf(
                "https://www.youtube.com/@TED",
                "https://www.youtube.com/@lexfridman"
            )
            ).distinct().take(6)
        if (sources.isEmpty()) {
            updateEmptyState()
            return
        }
        disposables.add(
            Observable.fromIterable(sources)
                .concatMapSingle { url ->
                    resolvePodcastSource(appContext, url)
                        .subscribeOn(Schedulers.io())
                        .onErrorReturnItem(emptyList())
                }
                .toList()
                // v1.0.2: cap 10 item per carousel supaya tidak didominasi satu section.
                .map { pages -> pages.flatten().take(10) }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ items ->
                    callbacks.podcast().submitList(items)
                    val binding = callbacks.binding()
                    if (binding != null) {
                        val visible = if (items.isEmpty()) View.GONE else View.VISIBLE
                        binding.homePodcastTitle.visibility = visible
                        binding.homePodcastList.visibility = visible
                    }
                    updateEmptyState()
                }, { updateEmptyState() })
        )
    }

    // v1.0.2: fallback ketika kiosk trending kosong — pinjam 10 item pertama dari
    // section podcast (diobserve di main thread) supaya section tidak kosong.
    fun loadPodcastingChannelFallback(appContext: Context) {
        disposables.add(
            NewPipeDatabase.getInstance(appContext).streamHistoryDAO()
                .history.take(1)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ _ ->
                    loadPodcasting()
                    updateEmptyState()
                }, { updateEmptyState() })
        )
    }
     */

    fun resolvePodcastSource(
        appContext: Context,
        url: String
    ): io.reactivex.rxjava3.core.Single<List<StreamInfoItem>> {
        return io.reactivex.rxjava3.core.Single.fromCallable {
            val serviceId = runCatching {
                org.schabi.newpipe.extractor.NewPipe.getServiceByUrl(url).serviceId
            }.getOrDefault(
                com.winatra.urmix.util.ServiceHelper.getSelectedServiceId(appContext)
            )
            val service = org.schabi.newpipe.extractor.NewPipe.getService(serviceId)
            Triple(serviceId, url, service.getLinkTypeByUrl(url))
        }.flatMap { parts ->
            val serviceId = parts.first
            val sourceUrl = parts.second
            val linkType = parts.third
            when (linkType) {
                org.schabi.newpipe.extractor.StreamingService.LinkType.STREAM ->
                    ExtractorHelper.getStreamInfo(serviceId, sourceUrl, false)
                        .map { info ->
                            listOf(
                                StreamInfoItem(
                                    info.serviceId,
                                    info.originalUrl,
                                    info.name,
                                    info.streamType
                                ).apply {
                                    uploaderName = info.uploaderName
                                    thumbnails = info.thumbnails
                                }
                            )
                        }

                org.schabi.newpipe.extractor.StreamingService.LinkType.CHANNEL ->
                    ExtractorHelper.getChannelInfo(serviceId, sourceUrl, false)
                        .flatMap { info ->
                            val tab = info.tabs.firstOrNull()
                            if (tab == null) {
                                io.reactivex.rxjava3.core.Single.just(emptyList())
                            } else {
                                ExtractorHelper.getChannelTab(
                                    serviceId,
                                    tab,
                                    false
                                ).map { page ->
                                    page.relatedItems
                                        .filterIsInstance<StreamInfoItem>().take(8)
                                }
                            }
                        }

                else ->
                    ExtractorHelper.getPlaylistInfo(serviceId, sourceUrl, false)
                        .map { info ->
                            info.relatedItems
                                .filterIsInstance<StreamInfoItem>().take(8)
                        }
            }
        }
    }
    fun updateEmptyState() {
        val binding = callbacks.binding() ?: return
        binding.homeLoading.visibility = View.GONE
        binding.homeSwipeRefresh.isRefreshing = false
        val hasLocalContent = callbacks.madeForYou().itemCount > 0 ||
            binding.homeQuickPlayGrid.childCount > 0
        val hasContent = hasLocalContent ||
            (!fragment.isLocalOnly() && callbacks.trending().itemCount > 0)
        val publicStateVisible = !fragment.isLocalOnly() &&
            (
                binding.homeTrendingSkeleton.visibility == View.VISIBLE ||
                    binding.homeTrendingStatusContainer.visibility == View.VISIBLE
                )
        binding.homeEmpty.visibility =
            if (
                hasContent || publicStateVisible || !fragment.areLocalSectionsLoaded()
            ) {
                View.GONE
            } else {
                View.VISIBLE
            }
    }

    companion object {
        private const val MUSIC_KIOSK_ID = "trending_music"
        private const val HOME_CAROUSEL_LIMIT = 10
        private const val MIN_MUSIC_DURATION_SECONDS = 60L
        private const val MAX_MUSIC_DURATION_SECONDS = 15 * 60L
    }
}
