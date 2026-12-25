package com.winatra.urmix.fragments.list.playlist;

import static org.schabi.newpipe.extractor.utils.Utils.isBlank;
import static com.winatra.urmix.ktx.ViewUtils.animate;
import static com.winatra.urmix.ktx.ViewUtils.animateHideRecyclerViewAllowingScrolling;
import static com.winatra.urmix.util.ServiceHelper.getServiceById;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;

import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import com.winatra.urmix.NewPipeDatabase;
import com.winatra.urmix.R;
import com.winatra.urmix.database.playlist.model.PlaylistRemoteEntity;
import com.winatra.urmix.database.stream.model.StreamEntity;
import com.winatra.urmix.databinding.PlaylistControlBinding;
import com.winatra.urmix.databinding.PlaylistHeaderBinding;
import com.winatra.urmix.error.ErrorInfo;
import com.winatra.urmix.error.ErrorUtil;
import com.winatra.urmix.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.playlist.PlaylistInfo;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import com.winatra.urmix.fragments.list.BaseListInfoFragment;
import com.winatra.urmix.info_list.dialog.InfoItemDialog;
import com.winatra.urmix.info_list.dialog.StreamDialogDefaultEntry;
import com.winatra.urmix.local.dialog.PlaylistDialog;
import com.winatra.urmix.local.playlist.RemotePlaylistManager;
import com.winatra.urmix.player.PlayerType;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.player.playqueue.PlaylistPlayQueue;
import com.winatra.urmix.util.ExtractorHelper;
import com.winatra.urmix.util.Localization;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.PlayButtonHelper;
import com.winatra.urmix.util.external_communication.ShareUtils;
import com.winatra.urmix.util.image.CoilHelper;
import com.winatra.urmix.util.text.TextEllipsizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import coil3.util.CoilUtils;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;

public class PlaylistFragment extends BaseListInfoFragment<StreamInfoItem, PlaylistInfo>
        implements PlaylistControlViewHolder {

    private CompositeDisposable disposables;
    private Subscription bookmarkReactor;
    private AtomicBoolean isBookmarkButtonReady;

    private RemotePlaylistManager remotePlaylistManager;
    private PlaylistRemoteEntity playlistEntity;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private PlaylistHeaderBinding headerBinding;
    private PlaylistControlBinding playlistControlBinding;

    private MenuItem playlistBookmarkButton;

    private long streamCount;
    private long playlistOverallDurationSeconds;

    private final List<StreamInfoItem> allLoadedItems = new ArrayList<>();
    private String currentFilterQuery = "";
    private TextWatcher filterTextWatcher;

    public static PlaylistFragment getInstance(final int serviceId, final String url,
                                               final String name) {
        final PlaylistFragment instance = new PlaylistFragment();
        instance.setInitialData(serviceId, url, name);
        return instance;
    }

    public PlaylistFragment() {
        super(UserAction.REQUESTED_PLAYLIST);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        disposables = new CompositeDisposable();
        isBookmarkButtonReady = new AtomicBoolean(false);
        remotePlaylistManager = new RemotePlaylistManager(NewPipeDatabase
                .getInstance(requireContext()));
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_playlist, container, false);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        headerBinding = PlaylistHeaderBinding
                .inflate(activity.getLayoutInflater(), itemsList, false);
        playlistControlBinding = headerBinding.playlistControl;
        setupFilterBar();

        return headerBinding::getRoot;
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        // Is mini variant still relevant?
        // Only the remote playlist screen uses it now
        infoListAdapter.setUseMiniVariant(true);
    }

    private PlayQueue getPlayQueueStartingAt(final StreamInfoItem infoItem) {
        return getPlayQueue(Math.max(infoListAdapter.getItemsList().indexOf(infoItem), 0));
    }

    @Override
    protected void showInfoItemDialog(final StreamInfoItem item) {
        final Context context = getContext();
        try {
            final InfoItemDialog.Builder dialogBuilder =
                    new InfoItemDialog.Builder(getActivity(), context, this, item);

            dialogBuilder
                    .setAction(
                            StreamDialogDefaultEntry.START_HERE_ON_BACKGROUND,
                            (f, infoItem) -> NavigationHelper.playOnBackgroundPlayer(
                                    context, getPlayQueueStartingAt(infoItem), true))
                    .create()
                    .show();
        } catch (final IllegalArgumentException e) {
            InfoItemDialog.Builder.reportErrorDuringInitialization(e, item);
        }
    }

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        if (DEBUG) {
            Log.d(TAG, "onCreateOptionsMenu() called with: "
                    + "menu = [" + menu + "], inflater = [" + inflater + "]");
        }
        super.onCreateOptionsMenu(menu, inflater);
        inflater.inflate(R.menu.menu_playlist, menu);

        playlistBookmarkButton = menu.findItem(R.id.menu_item_bookmark);
        updateBookmarkButtons();
    }

    @Override
    public void onDestroyView() {
        // FASE 5 §12.3: cancel the header artwork request of the destroyed view.
        if (headerBinding != null) {
            if (filterTextWatcher != null) {
                headerBinding.playlistFilterInput.removeTextChangedListener(filterTextWatcher);
            }
            CoilHelper.disposeRequests(headerBinding.uploaderAvatarView);
            CoilHelper.disposeRequests(headerBinding.playlistHeroArtwork);
        }
        filterTextWatcher = null;
        headerBinding = null;
        playlistControlBinding = null;

        super.onDestroyView();
        if (isBookmarkButtonReady != null) {
            isBookmarkButtonReady.set(false);
        }

        if (disposables != null) {
            disposables.clear();
        }
        if (bookmarkReactor != null) {
            bookmarkReactor.cancel();
        }

        bookmarkReactor = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        if (disposables != null) {
            disposables.dispose();
        }

        disposables = null;
        remotePlaylistManager = null;
        playlistEntity = null;
        isBookmarkButtonReady = null;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load and handle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMorePlaylistItems(serviceId, url, currentNextPage);
    }

    @Override
    protected Single<PlaylistInfo> loadResult(final boolean forceLoad) {
        return ExtractorHelper.getPlaylistInfo(serviceId, url, forceLoad);
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        final int itemId = item.getItemId();
        if (itemId == R.id.action_settings) {
            NavigationHelper.openSettings(requireContext());
        } else if (itemId == R.id.menu_item_openInBrowser) {
            ShareUtils.openUrlInBrowser(requireContext(), url);
        } else if (itemId == R.id.menu_item_share) {
            ShareUtils.shareText(requireContext(), name, url,
                    currentInfo == null ? List.of() : currentInfo.getThumbnails());
        } else if (itemId == R.id.menu_item_bookmark) {
            onBookmarkClicked();
        } else if (itemId == R.id.menu_item_append_playlist) {
            if (currentInfo != null) {
                disposables.add(PlaylistDialog.createCorrespondingDialog(
                        getContext(),
                        getPlayQueue()
                                .getStreams()
                                .stream()
                                .map(StreamEntity::new)
                                .collect(Collectors.toList()),
                        dialog -> dialog.show(getFM(), TAG)
                ));
            }
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }


    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void showLoading() {
        super.showLoading();
        allLoadedItems.clear();
        currentFilterQuery = "";
        if (headerBinding != null) {
            headerBinding.playlistFilterInput.setText("");
            headerBinding.playlistFilterContainer.setVisibility(View.GONE);
            CoilUtils.dispose(headerBinding.uploaderAvatarView);
            CoilUtils.dispose(headerBinding.playlistHeroArtwork);
            animate(headerBinding.getRoot(), false, 200);
            animate(headerBinding.uploaderLayout, false, 200);
        }
        animateHideRecyclerViewAllowingScrolling(itemsList);
    }

    @Override
    public void handleNextItems(final ListExtractor.InfoItemsPage result) {
        super.handleNextItems(result);
        final List<StreamInfoItem> newItems = result.getItems();
        allLoadedItems.addAll(newItems);
        if (headerBinding != null) {
            headerBinding.playlistFilterContainer.setVisibility(
                    allLoadedItems.size() > 1 ? View.VISIBLE : View.GONE);
        }
        if (!currentFilterQuery.isEmpty()) {
            applyPlaylistFilter(currentFilterQuery);
        }
        setStreamCountAndOverallDuration(newItems, !result.hasNextPage());
    }

    @Override
    public void handleResult(@NonNull final PlaylistInfo result) {
        super.handleResult(result);

        allLoadedItems.clear();
        allLoadedItems.addAll(result.getRelatedItems());
        playlistOverallDurationSeconds = 0;

        animate(headerBinding.getRoot(), true, 100);
        animate(headerBinding.uploaderLayout, true, 300);

        if (!result.getThumbnails().isEmpty()) {
            CoilHelper.INSTANCE.loadThumbnail(
                    headerBinding.playlistHeroArtwork, result.getThumbnails());
        } else if (!result.getRelatedItems().isEmpty()) {
            CoilHelper.INSTANCE.loadThumbnail(
                    headerBinding.playlistHeroArtwork,
                    result.getRelatedItems().get(0).getThumbnails());
        }

        headerBinding.playlistFilterContainer.setVisibility(
                allLoadedItems.size() > 1 ? View.VISIBLE : View.GONE);
        headerBinding.uploaderLayout.setOnClickListener(null);
        // If we have an uploader put them into the UI
        if (!TextUtils.isEmpty(result.getUploaderName())) {
            headerBinding.uploaderName.setText(result.getUploaderName());
            if (!TextUtils.isEmpty(result.getUploaderUrl())) {
                headerBinding.uploaderLayout.setOnClickListener(v -> {
                    try {
                        NavigationHelper.openChannelFragment(getFM(), result.getServiceId(),
                                result.getUploaderUrl(), result.getUploaderName());
                    } catch (final Exception e) {
                        ErrorUtil.showUiErrorSnackbar(this, "Opening channel fragment", e);
                    }
                });
            }
        } else { // Otherwise say we have no uploader
            headerBinding.uploaderName.setText(R.string.playlist_no_uploader);
        }

        playlistControlBinding.getRoot().setVisibility(View.VISIBLE);

        if (result.getServiceId() == ServiceList.YouTube.getServiceId()
                && (YoutubeParsingHelper.isYoutubeMixId(result.getId())
                || YoutubeParsingHelper.isYoutubeMusicMixId(result.getId()))) {
            // this is an auto-generated playlist (e.g. Youtube mix), so a radio is shown
            final ShapeAppearanceModel model = ShapeAppearanceModel.builder()
                    .setAllCorners(CornerFamily.ROUNDED, 0f)
                    .build(); // this turns the image back into a square
            headerBinding.uploaderAvatarView.setShapeAppearanceModel(model);
            headerBinding.uploaderAvatarView.setStrokeColor(AppCompatResources
                    .getColorStateList(requireContext(), R.color.transparent_background_color));
            headerBinding.uploaderAvatarView.setImageDrawable(
                    AppCompatResources.getDrawable(requireContext(),
                    R.drawable.ic_radio)
            );
        } else {
            CoilHelper.INSTANCE.loadAvatar(headerBinding.uploaderAvatarView,
                    result.getUploaderAvatars());
        }

        streamCount = result.getStreamCount();
        setStreamCountAndOverallDuration(result.getRelatedItems(), !result.hasNextPage());

        final Description description = result.getDescription();
        if (description != null && description != Description.EMPTY_DESCRIPTION
                && !isBlank(description.getContent())) {
            final TextEllipsizer ellipsizer = new TextEllipsizer(
                    headerBinding.playlistDescription, 5, getServiceById(result.getServiceId()));
            ellipsizer.setStateChangeListener(isEllipsized ->
                headerBinding.playlistDescriptionReadMore.setText(
                        Boolean.TRUE.equals(isEllipsized) ? R.string.show_more : R.string.show_less
                ));
            ellipsizer.setOnContentChanged(canBeEllipsized -> {
                headerBinding.playlistDescriptionReadMore.setVisibility(
                        Boolean.TRUE.equals(canBeEllipsized) ? View.VISIBLE : View.GONE);
                if (Boolean.TRUE.equals(canBeEllipsized)) {
                    ellipsizer.ellipsize();
                }
            });
            ellipsizer.setContent(description);
            headerBinding.playlistDescriptionReadMore.setOnClickListener(v -> ellipsizer.toggle());
            headerBinding.playlistDescription.setOnClickListener(v -> ellipsizer.toggle());
        } else {
            headerBinding.playlistDescription.setVisibility(View.GONE);
            headerBinding.playlistDescriptionReadMore.setVisibility(View.GONE);
        }

        if (!result.getErrors().isEmpty()) {
            showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.REQUESTED_PLAYLIST,
                    result.getUrl(), result));
        }

        remotePlaylistManager.getPlaylist(result)
                .flatMap(lists -> getUpdateProcessor(lists, result), (lists, id) -> lists)
                .onBackpressureLatest()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(getPlaylistBookmarkSubscriber());

        PlayButtonHelper.initPlaylistControlClickListener(activity, playlistControlBinding, this);
        setupShuffleButton();
    }

    private void setupShuffleButton() {
        if (playlistControlBinding == null || activity == null) {
            return;
        }
        playlistControlBinding.playlistCtrlShuffleButton.setVisibility(View.VISIBLE);
        playlistControlBinding.playlistCtrlShuffleButton.setOnClickListener(v -> {
            final int count = infoListAdapter.getItemsList().size();
            if (count <= 0) {
                return;
            }
            final int startIndex = count > 1 ? new Random().nextInt(count) : 0;
            final PlayQueue queue = getPlayQueue(startIndex);
            queue.shuffle();
            NavigationHelper.playOnMainPlayer(activity, queue);
        });
        playlistControlBinding.playlistCtrlShuffleButton.setOnLongClickListener(v -> {
            final int count = infoListAdapter.getItemsList().size();
            if (count <= 0) {
                return true;
            }
            final PlayQueue queue = getPlayQueue(0);
            queue.shuffle();
            NavigationHelper.enqueueOnPlayer(activity, queue, PlayerType.MAIN);
            return true;
        });
    }

    private void setupFilterBar() {
        if (headerBinding == null) {
            return;
        }
        filterTextWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(final CharSequence s, final int start,
                                          final int count, final int after) { }

            @Override
            public void onTextChanged(final CharSequence s, final int start,
                                      final int before, final int count) {
                final String query = s == null ? "" : s.toString().trim();
                currentFilterQuery = query;
                if (headerBinding != null) {
                    headerBinding.playlistFilterClear.setVisibility(
                            query.isEmpty() ? View.GONE : View.VISIBLE);
                }
                applyPlaylistFilter(query);
            }

            @Override
            public void afterTextChanged(final Editable s) { }
        };
        headerBinding.playlistFilterInput.addTextChangedListener(filterTextWatcher);
        headerBinding.playlistFilterClear.setOnClickListener(v -> {
            if (headerBinding != null) {
                headerBinding.playlistFilterInput.setText("");
            }
        });
    }

    private void applyPlaylistFilter(@NonNull final String query) {
        if (infoListAdapter == null) {
            return;
        }
        final String lower = query.toLowerCase(Locale.ROOT);
        final List<StreamInfoItem> filtered = new ArrayList<>();
        for (final StreamInfoItem item : allLoadedItems) {
            if (lower.isEmpty()) {
                filtered.add(item);
                continue;
            }
            final String title = item.getName() != null
                    ? item.getName().toLowerCase(Locale.ROOT) : "";
            final String uploader = item.getUploaderName() != null
                    ? item.getUploaderName().toLowerCase(Locale.ROOT) : "";
            if (title.contains(lower) || uploader.contains(lower)) {
                filtered.add(item);
            }
        }
        infoListAdapter.clearStreamItemList();
        infoListAdapter.addInfoItemList(filtered);
    }

    public PlayQueue getPlayQueue() {
        return getPlayQueue(0);
    }

    private PlayQueue getPlayQueue(final int index) {
        final List<StreamInfoItem> infoItems = new ArrayList<>();
        for (final InfoItem i : infoListAdapter.getItemsList()) {
            if (i instanceof StreamInfoItem) {
                infoItems.add((StreamInfoItem) i);
            }
        }
        return new PlaylistPlayQueue(
                currentInfo.getServiceId(),
                currentInfo.getUrl(),
                currentInfo.getNextPage(),
                infoItems,
                index
        );
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private Flowable<Integer> getUpdateProcessor(
            @NonNull final List<PlaylistRemoteEntity> playlists,
            @NonNull final PlaylistInfo result) {
        final Flowable<Integer> noItemToUpdate = Flowable.just(/*noItemToUpdate=*/-1);
        if (playlists.isEmpty()) {
            return noItemToUpdate;
        }

        final PlaylistRemoteEntity playlistRemoteEntity = playlists.get(0);
        if (playlistRemoteEntity.isIdenticalTo(result)) {
            return noItemToUpdate;
        }

        return remotePlaylistManager.onUpdate(playlists.get(0).getUid(), result).toFlowable();
    }

    private Subscriber<List<PlaylistRemoteEntity>> getPlaylistBookmarkSubscriber() {
        return new Subscriber<>() {
            @Override
            public void onSubscribe(final Subscription s) {
                if (bookmarkReactor != null) {
                    bookmarkReactor.cancel();
                }
                bookmarkReactor = s;
                bookmarkReactor.request(1);
            }

            @Override
            public void onNext(final List<PlaylistRemoteEntity> playlist) {
                playlistEntity = playlist.isEmpty() ? null : playlist.get(0);

                updateBookmarkButtons();
                isBookmarkButtonReady.set(true);

                if (bookmarkReactor != null) {
                    bookmarkReactor.request(1);
                }
            }

            @Override
            public void onError(final Throwable throwable) {
                showError(new ErrorInfo(throwable, UserAction.REQUESTED_BOOKMARK,
                        "Get playlist bookmarks"));
            }

            @Override
            public void onComplete() { }
        };
    }

    @Override
    public void setTitle(final String title) {
        super.setTitle(title);
        if (headerBinding != null) {
            headerBinding.playlistTitleView.setText(title);
        }
    }

    private void onBookmarkClicked() {
        if (isBookmarkButtonReady == null || !isBookmarkButtonReady.get()
                || remotePlaylistManager == null) {
            return;
        }

        final Disposable action;

        if (currentInfo != null && playlistEntity == null) {
            action = remotePlaylistManager.onBookmark(currentInfo)
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(ignored -> { /* Do nothing */ }, throwable ->
                            showError(new ErrorInfo(throwable, UserAction.REQUESTED_BOOKMARK,
                                    "Adding playlist bookmark")));
        } else if (playlistEntity != null) {
            action = remotePlaylistManager.deletePlaylist(playlistEntity.getUid())
                    .observeOn(AndroidSchedulers.mainThread())
                    .doFinally(() -> playlistEntity = null)
                    .subscribe(ignored -> { /* Do nothing */ }, throwable ->
                            showError(new ErrorInfo(throwable, UserAction.REQUESTED_BOOKMARK,
                                    "Deleting playlist bookmark")));
        } else {
            action = Disposable.empty();
        }

        disposables.add(action);
    }

    private void updateBookmarkButtons() {
        if (playlistBookmarkButton == null || activity == null) {
            return;
        }

        final int drawable = playlistEntity == null
                ? R.drawable.ic_playlist_add : R.drawable.ic_playlist_add_check;

        final int titleRes = playlistEntity == null
                ? R.string.bookmark_playlist : R.string.unbookmark_playlist;

        playlistBookmarkButton.setIcon(drawable);
        playlistBookmarkButton.setTitle(titleRes);
    }

    private void setStreamCountAndOverallDuration(final List<StreamInfoItem> list,
                                                  final boolean isDurationComplete) {
        if (activity != null && headerBinding != null) {
            playlistOverallDurationSeconds += list.stream()
                    .mapToLong(x -> x.getDuration())
                    .sum();
            headerBinding.playlistStreamCount.setText(
                Localization.concatenateStrings(
                    Localization.localizeStreamCount(activity, streamCount),
                    Localization.getDurationString(playlistOverallDurationSeconds,
                            isDurationComplete, true))
            );
        }
    }

}
