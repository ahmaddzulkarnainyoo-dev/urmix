package com.winatra.urmix.fragments.list.channel;

import static com.winatra.urmix.ktx.ViewUtils.animate;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.evernote.android.state.State;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.jakewharton.rxbinding4.view.RxView;

import com.winatra.urmix.R;
import com.winatra.urmix.database.subscription.NotificationMode;
import com.winatra.urmix.database.subscription.SubscriptionEntity;
import com.winatra.urmix.databinding.FragmentChannelBinding;
import com.winatra.urmix.error.ErrorInfo;
import com.winatra.urmix.error.ErrorUtil;
import com.winatra.urmix.error.UserAction;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.exceptions.ContentNotSupportedException;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import com.winatra.urmix.fragments.BaseStateFragment;
import com.winatra.urmix.fragments.detail.TabAdapter;
import com.winatra.urmix.fragments.list.playlist.PlaylistControlViewHolder;
import com.winatra.urmix.ktx.AnimationType;
import com.winatra.urmix.local.feed.notifications.NotificationHelper;
import com.winatra.urmix.local.subscription.SubscriptionManager;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.util.ChannelTabHelper;
import com.winatra.urmix.util.Constants;
import com.winatra.urmix.util.ExtractorHelper;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.StateSaver;
import com.winatra.urmix.util.external_communication.ShareUtils;
import com.winatra.urmix.util.image.CoilHelper;
import com.winatra.urmix.util.image.ImageStrategy;

import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import coil3.util.CoilUtils;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.functions.Action;
import io.reactivex.rxjava3.functions.Consumer;
import io.reactivex.rxjava3.functions.Function;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class ChannelFragment extends BaseStateFragment<ChannelInfo>
        implements StateSaver.WriteRead {

    private static final int BUTTON_DEBOUNCE_INTERVAL = 100;

    @State
    protected int serviceId = Constants.NO_SERVICE_ID;
    @State
    protected String name;
    @State
    protected String url;

    private ChannelInfo currentInfo;
    private Disposable currentWorker;
    private final CompositeDisposable disposables = new CompositeDisposable();
    private Disposable subscribeButtonMonitor;
    private SubscriptionManager subscriptionManager;
    private int lastTab;
    private boolean channelContentNotSupported = false;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private FragmentChannelBinding binding;
    private TabAdapter tabAdapter;

    private MenuItem menuRssButton;
    private MenuItem menuNotifyButton;
    private SubscriptionEntity channelSubscription;
    private MenuProvider menuProvider;
    private final Set<Fragment> playableTabs = new HashSet<>();
    private boolean searchFallbackAdded = false;

    public static ChannelFragment getInstance(final int serviceId, final String url,
                                              final String name) {
        final ChannelFragment instance = new ChannelFragment();
        instance.setInitialData(serviceId, url, name);
        return instance;
    }

    private void setInitialData(final int sid, final String u, final String title) {
        this.serviceId = sid;
        this.url = u;
        this.name = !TextUtils.isEmpty(title) ? title : "";
    }


    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onAttach(@NonNull final Context context) {
        super.onAttach(context);
        subscriptionManager = new SubscriptionManager(activity);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        binding = FragmentChannelBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        super.onViewCreated(rootView, savedInstanceState);
            menuProvider = new MenuProvider() {
                @Override
                public void onCreateMenu(@NonNull final Menu menu,
                                         @NonNull final MenuInflater inflater) {
                    inflater.inflate(R.menu.menu_channel, menu);

                    if (DEBUG) {
                        Log.d(TAG, "onCreateOptionsMenu() called with: "
                                + "menu = [" + menu + "], inflater = [" + inflater + "]");
                    }

                }

                @Override
                public void onPrepareMenu(@NonNull final Menu menu) {
                    menuRssButton = menu.findItem(R.id.menu_item_rss);
                    menuNotifyButton = menu.findItem(R.id.menu_item_notify);
                    updateRssButton();
                    updateNotifyButton(channelSubscription);
                }

                @Override
                public boolean onMenuItemSelected(@NonNull final MenuItem item) {
                    final int itemId = item.getItemId();
                    if (itemId == R.id.menu_item_notify) {
                        final boolean value = !item.isChecked();
                        item.setEnabled(false);
                        setNotify(value);
                    } else if (itemId == R.id.action_settings) {
                        NavigationHelper.openSettings(requireContext());
                    } else if (itemId == R.id.menu_item_rss) {
                        if (currentInfo != null) {
                            ShareUtils.openUrlInApp(requireContext(), currentInfo.getFeedUrl());
                        }
                    } else if (itemId == R.id.menu_item_openInBrowser) {
                        if (currentInfo != null) {
                            ShareUtils.openUrlInBrowser(requireContext(),
                                    currentInfo.getOriginalUrl());
                        }
                    } else if (itemId == R.id.menu_item_share) {
                        if (currentInfo != null) {
                            ShareUtils.shareText(requireContext(), name,
                                    currentInfo.getOriginalUrl(), currentInfo.getAvatars());
                        }
                    } else {
                        return false;
                    }
                    return true;
                }
            };
            activity.addMenuProvider(menuProvider);
    }

    @Override // called from onViewCreated in BaseFragment.onViewCreated
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        tabAdapter = new TabAdapter(getChildFragmentManager());
        binding.viewPager.setAdapter(tabAdapter);
        binding.viewPager.setOffscreenPageLimit(3);
        binding.tabLayout.setupWithViewPager(binding.viewPager);

        final String displayName = formatDisplayName(name);
        setTitle(displayName);
        binding.channelTitleView.setText(displayName);
        binding.channelSubscriberView.setVisibility(View.GONE);
        updatePlayButtonsState();
        if (!ImageStrategy.shouldLoadImages()) {
            // do not waste space for the banner if it is not going to be loaded
            binding.channelBannerImage.setImageDrawable(null);
            binding.channelBannerImage.setVisibility(View.GONE);
        }
    }

    @NonNull
    private static String formatDisplayName(@Nullable final String rawName) {
        if (TextUtils.isEmpty(rawName)) {
            return "";
        }
        return rawName.replaceFirst("(?i)\\s*-\\s*Topic$", "").trim();
    }

    @Override
    protected void initListeners() {
        super.initListeners();

        final View.OnClickListener openSubChannel = v -> {
            if (!TextUtils.isEmpty(currentInfo.getParentChannelUrl())) {
                try {
                    NavigationHelper.openChannelFragment(getFM(), currentInfo.getServiceId(),
                            currentInfo.getParentChannelUrl(),
                            currentInfo.getParentChannelName());
                } catch (final Exception e) {
                    ErrorUtil.showUiErrorSnackbar(this, "Opening channel fragment", e);
                }
            } else if (DEBUG) {
                Log.i(TAG, "Can't open parent channel because we got no channel URL");
            }
        };
        binding.subChannelAvatarView.setOnClickListener(openSubChannel);
        binding.subChannelTitleView.setOnClickListener(openSubChannel);

        binding.channelPlayButton.setOnClickListener(v -> playArtist(false));
        binding.channelShuffleButton.setOnClickListener(v -> playArtist(true));
    }

    private void playArtist(final boolean shuffle) {
        final PlayQueue queue = resolveArtistPlayQueue();
        if (queue == null || queue.isEmpty()) {
            return;
        }
        if (shuffle) {
            queue.shuffle();
        }
        NavigationHelper.playOnMainPlayer(activity, queue);
    }

    @Nullable
    private PlayQueue resolveArtistPlayQueue() {
        final int currentPos = binding.viewPager.getCurrentItem();
        if (currentPos >= 0 && currentPos < tabAdapter.getCount()) {
            final Fragment currentFrag = tabAdapter.getItem(currentPos);
            if (playableTabs.contains(currentFrag)
                    && currentFrag instanceof PlaylistControlViewHolder) {
                final PlayQueue q = ((PlaylistControlViewHolder) currentFrag).getPlayQueue();
                if (q != null && !q.isEmpty()) {
                    return q;
                }
            }
        }
        for (int i = 0; i < tabAdapter.getCount(); i++) {
            final Fragment frag = tabAdapter.getItem(i);
            if (playableTabs.contains(frag) && frag instanceof PlaylistControlViewHolder) {
                final PlayQueue q = ((PlaylistControlViewHolder) frag).getPlayQueue();
                if (q != null && !q.isEmpty()) {
                    return q;
                }
            }
        }
        return null;
    }

    private void updatePlayButtonsState() {
        if (binding == null) {
            return;
        }
        final boolean enabled = !playableTabs.isEmpty();
        binding.channelPlayButton.setEnabled(enabled);
        binding.channelShuffleButton.setEnabled(enabled);
        binding.channelPlayButton.setAlpha(enabled ? 1f : 0.5f);
        binding.channelShuffleButton.setAlpha(enabled ? 1f : 0.5f);
    }

    @Override
    public void onDestroyView() {
        // FASE 5 §12.3: cancel the header banner/avatar requests of the destroyed
        // view so a backgrounded channel screen stops fetching artwork.
        if (binding != null) {
            CoilHelper.disposeRequests(binding.channelBannerImage);
            CoilHelper.disposeRequests(binding.channelAvatarView);
            CoilHelper.disposeRequests(binding.subChannelAvatarView);
        }
        super.onDestroyView();
        if (menuProvider != null) {
            activity.removeMenuProvider(menuProvider);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (currentWorker != null) {
            currentWorker.dispose();
        }
        disposables.clear();
        binding = null;
        menuProvider = null;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Channel Subscription
    //////////////////////////////////////////////////////////////////////////*/

    private void monitorSubscription(final ChannelInfo info) {
        final Consumer<Throwable> onError = (final Throwable throwable) -> {
            animate(binding.channelSubscribeButton, false, 100);
            showSnackBarError(new ErrorInfo(throwable, UserAction.SUBSCRIPTION_GET,
                    "Get subscription status", currentInfo));
        };

        final Observable<List<SubscriptionEntity>> observable = subscriptionManager
                .subscriptionTable()
                .getSubscriptionFlowable(info.getServiceId(), info.getUrl())
                .toObservable();

        disposables.add(observable
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(getSubscribeUpdateMonitor(info), onError));

        disposables.add(observable
                .map(List::isEmpty)
                .distinctUntilChanged()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(isEmpty -> updateSubscribeButton(!isEmpty), onError));

        disposables.add(observable
                .map(List::isEmpty)
                .distinctUntilChanged()
                .skip(1) // channel has just been opened
                .filter(x -> NotificationHelper.areNewStreamsNotificationsEnabled(requireContext()))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(isEmpty -> {
                    if (!isEmpty) {
                        showNotifySnackbar();
                    }
                }, onError));
    }

    private Function<Object, Object> mapOnSubscribe(final SubscriptionEntity subscription) {
        return (@NonNull final Object o) -> {
            subscriptionManager.insertSubscription(subscription);
            return o;
        };
    }

    private Function<Object, Object> mapOnUnsubscribe(final SubscriptionEntity subscription) {
        return (@NonNull final Object o) -> {
            subscriptionManager.deleteSubscription(subscription);
            return o;
        };
    }

    private void updateSubscription(final ChannelInfo info) {
        if (DEBUG) {
            Log.d(TAG, "updateSubscription() called with: info = [" + info + "]");
        }
        final Action onComplete = () -> {
            if (DEBUG) {
                Log.d(TAG, "Updated subscription: " + info.getUrl());
            }
        };

        final Consumer<Throwable> onError = (@NonNull Throwable throwable) ->
                showSnackBarError(new ErrorInfo(throwable, UserAction.SUBSCRIPTION_UPDATE,
                        "Updating subscription for " + info.getUrl(), info));

        disposables.add(subscriptionManager.updateChannelInfo(info)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(onComplete, onError));
    }

    private Disposable monitorSubscribeButton(final Function<Object, Object> action) {
        final Consumer<Object> onNext = (@NonNull final Object o) -> {
            if (DEBUG) {
                Log.d(TAG, "Changed subscription status to this channel!");
            }
        };

        final Consumer<Throwable> onError = (@NonNull Throwable throwable) ->
                showSnackBarError(new ErrorInfo(throwable, UserAction.SUBSCRIPTION_CHANGE,
                        "Changing subscription for " + currentInfo.getUrl(), currentInfo));

        /* Emit clicks from main thread unto io thread */
        return RxView.clicks(binding.channelSubscribeButton)
                .subscribeOn(AndroidSchedulers.mainThread())
                .observeOn(Schedulers.io())
                .debounce(BUTTON_DEBOUNCE_INTERVAL, TimeUnit.MILLISECONDS) // Ignore rapid clicks
                .map(action)
                .subscribe(onNext, onError);
    }

    private Consumer<List<SubscriptionEntity>> getSubscribeUpdateMonitor(final ChannelInfo info) {
        return (final List<SubscriptionEntity> subscriptionEntities) -> {
            if (DEBUG) {
                Log.d(TAG, "subscriptionManager.subscriptionTable.doOnNext() called with: "
                        + "subscriptionEntities = [" + subscriptionEntities + "]");
            }
            if (subscribeButtonMonitor != null) {
                subscribeButtonMonitor.dispose();
            }

            if (subscriptionEntities.isEmpty()) {
                if (DEBUG) {
                    Log.d(TAG, "No subscription to this channel!");
                }
                final SubscriptionEntity channel = new SubscriptionEntity();
                channel.setServiceId(info.getServiceId());
                channel.setUrl(info.getUrl());
                channel.setName(info.getName());
                channel.setAvatarUrl(ImageStrategy.imageListToDbUrl(info.getAvatars()));
                channel.setDescription(info.getDescription());
                channel.setSubscriberCount(info.getSubscriberCount());
                channelSubscription = null;
                updateNotifyButton(null);
                subscribeButtonMonitor = monitorSubscribeButton(mapOnSubscribe(channel));
            } else {
                if (DEBUG) {
                    Log.d(TAG, "Found subscription to this channel!");
                }
                channelSubscription = subscriptionEntities.get(0);
                updateNotifyButton(channelSubscription);
                subscribeButtonMonitor =
                        monitorSubscribeButton(mapOnUnsubscribe(channelSubscription));
            }
        };
    }

    private void updateSubscribeButton(final boolean isSubscribed) {
        if (DEBUG) {
            Log.d(TAG, "updateSubscribeButton() called with: "
                    + "isSubscribed = [" + isSubscribed + "]");
        }

        if (isSubscribed) {
            binding.channelSubscribeButton.setText(R.string.subscribed_button_title);
            binding.channelSubscribeButton.setBackgroundResource(R.drawable.bg_urmix_pill_surface);
            binding.channelSubscribeButton.setTextColor(
                    ContextCompat.getColor(activity, R.color.urmix_text_muted));
        } else {
            binding.channelSubscribeButton.setText(R.string.subscribe_button_title);
            binding.channelSubscribeButton.setBackgroundResource(R.drawable.bg_urmix_pill_surface);
            binding.channelSubscribeButton.setTextColor(
                    ContextCompat.getColor(activity, R.color.urmix_accent_text));
        }

        animate(binding.channelSubscribeButton, true, 100, AnimationType.LIGHT_SCALE_AND_ALPHA);
    }

    private void updateRssButton() {
        if (menuRssButton == null || currentInfo == null) {
            return;
        }
        menuRssButton.setVisible(!TextUtils.isEmpty(currentInfo.getFeedUrl()));
    }

    private void updateNotifyButton(@Nullable final SubscriptionEntity subscription) {
        if (menuNotifyButton == null) {
            return;
        }
        if (subscription != null) {
            menuNotifyButton.setEnabled(
                    NotificationHelper.areNewStreamsNotificationsEnabled(requireContext())
            );
            menuNotifyButton.setChecked(
                    subscription.getNotificationMode() == NotificationMode.ENABLED
            );
        }

        menuNotifyButton.setVisible(subscription != null);
    }

    private void setNotify(final boolean isEnabled) {
        disposables.add(
                subscriptionManager
                        .updateNotificationMode(
                                currentInfo.getServiceId(),
                                currentInfo.getUrl(),
                                isEnabled ? NotificationMode.ENABLED : NotificationMode.DISABLED)
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe()
        );
    }

    /**
     * Show a snackbar with the option to enable notifications on new streams for this channel.
     */
    private void showNotifySnackbar() {
        Snackbar.make(binding.getRoot(), R.string.you_successfully_subscribed, Snackbar.LENGTH_LONG)
                .setAction(R.string.get_notified, v -> setNotify(true))
                .setActionTextColor(Color.YELLOW)
                .show();
    }


    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    private void updateTabs() {
        tabAdapter.clearAllItems();
        playableTabs.clear();
        searchFallbackAdded = false;
        updatePlayButtonsState();

        if (currentInfo != null && !channelContentNotSupported) {
            final Context context = requireContext();
            final SharedPreferences preferences = PreferenceManager
                    .getDefaultSharedPreferences(context);

            ListLinkHandler tracksHandler = null;
            ListLinkHandler albumsHandler = null;
            ListLinkHandler videosHandler = null;

            for (final ListLinkHandler linkHandler : currentInfo.getTabs()) {
                if (linkHandler.getContentFilters().isEmpty()) {
                    continue;
                }
                final String tab = linkHandler.getContentFilters().get(0);
                if (!ChannelTabHelper.showChannelTab(context, preferences, tab)) {
                    continue;
                }
                if (ChannelTabs.TRACKS.equals(tab) && tracksHandler == null) {
                    tracksHandler = linkHandler;
                } else if (ChannelTabs.ALBUMS.equals(tab) && albumsHandler == null) {
                    albumsHandler = linkHandler;
                } else if (ChannelTabs.VIDEOS.equals(tab) && videosHandler == null) {
                    videosHandler = linkHandler;
                }
            }

            if (tracksHandler != null) {
                addChannelTab(tracksHandler, context.getString(R.string.artist_tab_popular_songs));
            } else {
                addSearchFallbackTab();
            }
            if (albumsHandler != null) {
                addChannelTab(albumsHandler, context.getString(R.string.artist_tab_albums));
            }
            if (videosHandler != null) {
                addChannelTab(videosHandler, context.getString(R.string.artist_tab_videos));
            }
        }

        syncTabsUi();

        // Restore previously selected tab
        final TabLayout.Tab ltab = binding.tabLayout.getTabAt(lastTab);
        if (ltab != null) {
            binding.tabLayout.selectTab(ltab);
        }
    }

    private void addChannelTab(@NonNull final ListLinkHandler linkHandler,
                               @NonNull final String title) {
        final ChannelTabFragment channelTabFragment =
                ChannelTabFragment.getInstance(serviceId, linkHandler, formatDisplayName(name));
        channelTabFragment.useAsFrontPage(useAsFrontPage);
        tabAdapter.addFragment(channelTabFragment, title);
    }

    private void addSearchFallbackTab() {
        if (searchFallbackAdded || currentInfo == null) {
            return;
        }
        final String displayName = formatDisplayName(currentInfo.getName());
        if (TextUtils.isEmpty(displayName)) {
            return;
        }
        searchFallbackAdded = true;
        final ArtistSearchFallbackFragment fallbackFragment =
                ArtistSearchFallbackFragment.getInstance(serviceId, displayName, displayName);
        fallbackFragment.useAsFrontPage(useAsFrontPage);
        tabAdapter.addFragmentAt(0, fallbackFragment,
                requireContext().getString(R.string.artist_tab_search_results));
    }

    private void syncTabsUi() {
        if (binding == null) {
            return;
        }
        tabAdapter.notifyDataSetUpdate();

        for (int i = 0; i < tabAdapter.getCount(); i++) {
            final TabLayout.Tab tab = binding.tabLayout.getTabAt(i);
            if (tab != null) {
                tab.setText(tabAdapter.getItemTitle(i));
            }
        }

        if (currentInfo != null && !channelContentNotSupported) {
            final boolean hasTabs = tabAdapter.getCount() > 0;
            binding.tabLayout.setVisibility(hasTabs ? View.VISIBLE : View.GONE);
            binding.viewPager.setVisibility(hasTabs ? View.VISIBLE : View.GONE);
            binding.emptyStateView.setVisibility(hasTabs ? View.GONE : View.VISIBLE);
            binding.errorContentNotSupported.setVisibility(hasTabs ? View.GONE : View.VISIBLE);
            if (!hasTabs) {
                binding.errorContentNotSupported.setText(R.string.channel_no_content);
            }
        }
    }

    public void onTabContentLoaded(@NonNull final Fragment tabFragment,
                                   final boolean isEmpty,
                                   final boolean hasPlayableStreams) {
        if (binding == null || currentInfo == null) {
            return;
        }
        if (!isEmpty && hasPlayableStreams) {
            playableTabs.add(tabFragment);
        } else {
            playableTabs.remove(tabFragment);
        }
        updatePlayButtonsState();

        if (isEmpty) {
            final boolean wasTracksTab = tabFragment instanceof ChannelTabFragment
                    && ChannelTabs.TRACKS.equals(((ChannelTabFragment) tabFragment).getTabFilter());
            final boolean removed = tabAdapter.removeFragment(tabFragment);
            if (wasTracksTab && !searchFallbackAdded) {
                addSearchFallbackTab();
            }
            if (removed || wasTracksTab) {
                syncTabsUi();
            }
        }
    }


    /*//////////////////////////////////////////////////////////////////////////
    // State Saving
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public String generateSuffix() {
        return null;
    }

    @Override
    public void writeTo(final Queue<Object> objectsToSave) {
        objectsToSave.add(currentInfo);
        objectsToSave.add(binding == null ? 0 : binding.tabLayout.getSelectedTabPosition());
    }

    @Override
    public void readFrom(@NonNull final Queue<Object> savedObjects) {
        currentInfo = (ChannelInfo) savedObjects.poll();
        lastTab = (Integer) savedObjects.poll();
    }

    @Override
    public void onSaveInstanceState(final @NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (binding != null) {
            outState.putInt("LastTab", binding.tabLayout.getSelectedTabPosition());
        }
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        lastTab = savedInstanceState.getInt("LastTab", 0);
    }


    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected void doInitialLoadLogic() {
        if (currentInfo == null) {
            startLoading(false);
        } else {
            handleResult(currentInfo);
        }
    }

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);

        currentInfo = null;
        updateTabs();
        if (currentWorker != null) {
            currentWorker.dispose();
        }

        runWorker(forceLoad);
    }

    private void runWorker(final boolean forceLoad) {
        currentWorker = ExtractorHelper.getChannelInfo(serviceId, url, forceLoad)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    isLoading.set(false);
                    handleResult(result);
                }, throwable -> showError(new ErrorInfo(throwable, UserAction.REQUESTED_CHANNEL,
                        url == null ? "No URL" : url, serviceId, url)));
    }

    @Override
    public void showLoading() {
        super.showLoading();
        CoilUtils.dispose(binding.channelAvatarView);
        CoilUtils.dispose(binding.channelBannerImage);
        CoilUtils.dispose(binding.subChannelAvatarView);
        animate(binding.channelSubscribeButton, false, 100);
    }

    @Override
    public void handleResult(@NonNull final ChannelInfo result) {
        super.handleResult(result);
        currentInfo = result;
        setInitialData(result.getServiceId(), result.getOriginalUrl(), result.getName());

        if (ImageStrategy.shouldLoadImages() && !result.getBanners().isEmpty()) {
            binding.channelBannerImage.setVisibility(View.VISIBLE);
            CoilHelper.INSTANCE.loadBanner(binding.channelBannerImage, result.getBanners());
        } else {
            // do not waste space for the banner, if the user disabled images or there is not one
            binding.channelBannerImage.setImageDrawable(null);
            binding.channelBannerImage.setVisibility(View.GONE);
        }

        CoilHelper.INSTANCE.loadAvatar(binding.channelAvatarView, result.getAvatars());
        CoilHelper.INSTANCE.loadAvatar(binding.subChannelAvatarView,
                result.getParentChannelAvatars());

        final String displayName = formatDisplayName(result.getName());
        setTitle(displayName);
        binding.channelTitleView.setText(displayName);
        binding.channelSubscriberView.setVisibility(View.GONE);

        if (!TextUtils.isEmpty(currentInfo.getParentChannelName())) {
            binding.subChannelTitleView.setText(String.format(
                    getString(R.string.channel_created_by),
                    currentInfo.getParentChannelName())
            );
            binding.subChannelTitleView.setVisibility(View.VISIBLE);
            binding.subChannelAvatarView.setVisibility(View.VISIBLE);
        }

        updateRssButton();

        channelContentNotSupported = false;
        for (final Throwable throwable : result.getErrors()) {
            if (throwable instanceof ContentNotSupportedException) {
                channelContentNotSupported = true;
                showContentNotSupportedIfNeeded();
                break;
            }
        }

        disposables.clear();
        if (subscribeButtonMonitor != null) {
            subscribeButtonMonitor.dispose();
        }

        updateTabs();
        updateSubscription(result);
        monitorSubscription(result);
    }

    private void showContentNotSupportedIfNeeded() {
        // channelBinding might not be initialized when handleResult() is called
        // (e.g. after rotating the screen, #6696)
        if (!channelContentNotSupported || binding == null) {
            return;
        }

        binding.errorContentNotSupported.setVisibility(View.VISIBLE);
        binding.channelKaomoji.setText("(︶︹︺)");
        binding.channelKaomoji.setTextSize(TypedValue.COMPLEX_UNIT_SP, 45f);
    }
}
