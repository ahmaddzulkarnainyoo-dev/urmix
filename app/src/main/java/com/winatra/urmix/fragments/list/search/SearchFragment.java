package com.winatra.urmix.fragments.list.search;

import static androidx.recyclerview.widget.ItemTouchHelper.Callback.makeMovementFlags;
import static org.schabi.newpipe.extractor.utils.Utils.isBlank;
import static com.winatra.urmix.ktx.ViewUtils.animate;
import static com.winatra.urmix.util.ExtractorHelper.showMetaInfoInTextView;
import static java.util.Arrays.asList;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.Html;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.CharacterStyle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.text.HtmlCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.evernote.android.state.State;

import com.winatra.urmix.R;
import com.winatra.urmix.util.UrmixMotion;
import com.winatra.urmix.databinding.FragmentSearchBinding;
import com.winatra.urmix.error.ErrorInfo;
import com.winatra.urmix.error.ErrorUtil;
import com.winatra.urmix.error.ReCaptchaActivity;
import com.winatra.urmix.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.MetaInfo;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import com.winatra.urmix.fragments.BackPressable;
import com.winatra.urmix.fragments.list.BaseListFragment;
import com.winatra.urmix.info_list.dialog.InfoItemDialog;
import com.winatra.urmix.info_list.dialog.StreamDialogDefaultEntry;
import com.winatra.urmix.ktx.AnimationType;
import com.winatra.urmix.ktx.ExceptionUtils;
import com.winatra.urmix.local.history.HistoryRecordManager;
import com.winatra.urmix.player.helper.PlayerHolder;
import com.winatra.urmix.settings.NewPipeSettings;
import com.winatra.urmix.util.Constants;
import com.winatra.urmix.util.DeviceUtils;
import com.winatra.urmix.util.ExtractorHelper;
import com.winatra.urmix.util.KeyboardUtil;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.network.NetworkStateObserver;
import com.winatra.urmix.view.OfflineBannerHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.sqlite.FinishedMissionStore;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import io.reactivex.rxjava3.subjects.PublishSubject;

public class SearchFragment extends BaseListFragment<SearchInfo, ListExtractor.InfoItemsPage<?>>
        implements BackPressable {
    /*//////////////////////////////////////////////////////////////////////////
    // Search
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * The suggestions will only be fetched from network if the query meet this threshold (>=).
     * (local ones will be fetched regardless of the length)
     */
    private static final int THRESHOLD_NETWORK_SUGGESTION = 1;

    /**
     * How much time have to pass without emitting a item (i.e. the user stop typing)
     * to fetch/show the suggestions, in milliseconds.
     */
    private static final int SUGGESTIONS_DEBOUNCE = 250; //ms
    private final PublishSubject<String> suggestionPublisher = PublishSubject.create();

    // FASE 5 §12.2: offline banner + reconnect retry for the last search.
    private NetworkStateObserver networkObserver;
    private OfflineBannerHelper offlineBanner;
    private boolean musicFilterChipsAvailable;
    private final PlayerHolder.CurrentStreamListener currentStreamListener =
            streamUrl -> {
                if (infoListAdapter != null && getView() != null) {
                    infoListAdapter.setActiveStreamUrl(streamUrl);
                }
            };

    private static final long MIN_MUSIC_STREAM_DURATION_SECONDS = 60;
    private static final long MAX_MUSIC_STREAM_DURATION_SECONDS = 15 * 60;

    @State
    int filterItemCheckedId = -1;

    @State
    protected int serviceId = Constants.NO_SERVICE_ID;

    // these three represents the current search query
    @State
    String searchString;

    /**
     * No content filter should add like contentFilter = all
     * be aware of this when implementing an extractor.
     */
    @State
    String[] contentFilter = new String[0];

    @State
    String sortFilter;

    // these represents the last search
    @State
    String lastSearchedString;

    @State
    String searchSuggestion;

    @State
    boolean isCorrectedSearch;

    @State
    MetaInfo[] metaInfo;

    @State
    boolean wasSearchFocused = false;

    @State
    HashMap<String, String> queryByFilter = new HashMap<>();

    @State
    HashMap<String, Integer> scrollPosByFilter = new HashMap<>();

    @State
    HashMap<String, Integer> scrollOffsetByFilter = new HashMap<>();

    @State
    String pendingScrollRestoreFilter = null;

    private StreamingService service;
    @Nullable
    private Page nextPage;
    private boolean showLocalSuggestions = true;
    private boolean showRemoteSuggestions = true;

    private Disposable searchDisposable;
    private Disposable suggestionDisposable;
    private final CompositeDisposable disposables = new CompositeDisposable();

    private SuggestionListAdapter suggestionListAdapter;
    private HistoryRecordManager historyRecordManager;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private FragmentSearchBinding searchBinding;

    private View searchToolbarContainer;
    private EditText searchEditText;
    private View searchClear;

    private boolean suggestionsPanelVisible = false;

    /*////////////////////////////////////////////////////////////////////////*/

    /**
     * TextWatcher to remove rich-text formatting on the search EditText when pasting content
     * from the clipboard.
     */
    private TextWatcher textWatcher;

    public static SearchFragment getInstance(final int serviceId, final String searchString) {
        final SearchFragment searchFragment = new SearchFragment();
        searchFragment.setQuery(serviceId, searchString, new String[0], "");

        if (!TextUtils.isEmpty(searchString)) {
            searchFragment.setSearchOnResume();
        }

        return searchFragment;
    }

    /**
     * Set wasLoading to true so when the fragment onResume is called, the initial search is done.
     */
    private void setSearchOnResume() {
        wasLoading.set(true);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Fragment's LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onAttach(@NonNull final Context context) {
        super.onAttach(context);

        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        showLocalSuggestions = NewPipeSettings.showLocalSearchSuggestions(activity, prefs);
        showRemoteSuggestions = NewPipeSettings.showRemoteSearchSuggestions(activity, prefs);

        suggestionListAdapter = new SuggestionListAdapter();
        historyRecordManager = new HistoryRecordManager(context);
    }

    @Override
    public View onCreateView(final LayoutInflater inflater, @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        searchBinding = FragmentSearchBinding.bind(rootView);
        super.onViewCreated(rootView, savedInstanceState);

        updateService();
        applyDefaultMusicFilter();
        setupMusicFilterChips();
        updateMusicSearchVariant();
        // Add the service name to search string hint
        // to make it more obvious which platform is being searched.
        if (service != null) {
            searchEditText.setHint(
                    getString(R.string.search_with_service_name,
                            service.getServiceInfo().getName()));
        }
        showSearchOnStart();
        initSearchListeners();
    }

    private void updateService() {
        try {
            service = NewPipe.getService(serviceId);
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Getting service for id " + serviceId, e);
        }
    }

    private void applyDefaultMusicFilter() {
        if (service == null || filterItemCheckedId != -1 || contentFilter.length != 0) {
            return;
        }

        final List<String> availableFilters =
                asList(service.getSearchQHFactory().getAvailableContentFilter());
        if (availableFilters.contains(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)) {
            contentFilter = new String[]{YoutubeSearchQueryHandlerFactory.MUSIC_SONGS};
        } else if (availableFilters.contains("tracks")) {
            contentFilter = new String[]{"tracks"};
        }
    }

    private void setupMusicFilterChips() {
        final var chipGroup = searchBinding.searchMusicFilters;
        final var container = searchBinding.searchMusicFiltersContainer;
        chipGroup.removeAllViews();
        chipGroup.setVisibility(View.GONE);
        container.setVisibility(View.GONE);
        musicFilterChipsAvailable = false;
        if (service == null) {
            return;
        }

        final List<String> availableFilters =
                asList(service.getSearchQHFactory().getAvailableContentFilter());
        final Map<String, Integer> musicFilters = new LinkedHashMap<>();
        if (availableFilters.contains(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)) {
            musicFilters.put(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, R.string.songs);
        } else if (availableFilters.contains("tracks")) {
            musicFilters.put("tracks", R.string.songs);
        }
        addAvailableMusicFilter(musicFilters, availableFilters,
                YoutubeSearchQueryHandlerFactory.VIDEOS, R.string.filter_videos);
        addAvailableMusicFilter(musicFilters, availableFilters,
                "music_albums", R.string.albums);
        addAvailableMusicFilter(musicFilters, availableFilters,
                "music_artists", R.string.artists);
        if (availableFilters.contains("users")
                && !availableFilters.contains("music_artists")) {
            musicFilters.put("users", R.string.artists);
        }
        addAvailableMusicFilter(musicFilters, availableFilters,
                "music_playlists", R.string.playlists);
        if (availableFilters.contains("playlists")
                && !availableFilters.contains("music_playlists")) {
            musicFilters.put("playlists", R.string.playlists);
        }
        if (musicFilters.isEmpty()) {
            return;
        }

        musicFilterChipsAvailable = true;
        chipGroup.setSingleSelection(true);
        chipGroup.setVisibility(View.VISIBLE);
        container.setVisibility(View.VISIBLE);
        addMusicFilterChip("", R.string.all);
        for (final Map.Entry<String, Integer> filter : musicFilters.entrySet()) {
            addMusicFilterChip(filter.getKey(), filter.getValue());
        }
        updateMusicFilterChipSelection();
    }

    private static void addAvailableMusicFilter(final Map<String, Integer> musicFilters,
                                                final List<String> availableFilters,
                                                final String filter,
                                                final int label) {
        if (availableFilters.contains(filter)) {
            musicFilters.put(filter, label);
        }
    }

    private void addMusicFilterChip(final String filter, final int label) {
        final Chip chip = (Chip) LayoutInflater.from(requireContext())
                .inflate(R.layout.chip, searchBinding.searchMusicFilters, false);
        chip.setText(label);
        chip.setCheckable(true);
        chip.setTag(filter);
        chip.setOnClickListener(view -> selectMusicFilter(filter, chip));
        searchBinding.searchMusicFilters.addView(chip);
    }

    private void selectMusicFilter(final String filter, final Chip chip) {
        final String rawFilter = contentFilter.length == 0 ? "" : contentFilter[0];
        final String currentFilter = "all".equals(rawFilter) ? "" : rawFilter;
        if (currentFilter.equals(filter)) {
            chip.setChecked(true);
            return;
        }
        saveFilterState(currentFilter);
        contentFilter = filter.isEmpty() ? new String[0] : new String[]{filter};
        filterItemCheckedId = -1;
        chip.setChecked(true);
        UrmixMotion.animateChipSelection(chip);

        final String restoredQuery = queryByFilter.get(filter);
        if (restoredQuery != null) {
            searchString = restoredQuery;
            if (searchEditText != null) {
                searchEditText.setText(restoredQuery);
                searchEditText.setSelection(restoredQuery.length());
            }
            pendingScrollRestoreFilter = filter;
        } else {
            pendingScrollRestoreFilter = null;
        }

        final boolean hasQuery = !TextUtils.isEmpty(searchString);
        updateMusicSearchVariant(!hasQuery);
        updateMusicFilterChipSelection();
        if (service != null) {
            if (filter.isEmpty()) {
                searchEditText.setHint(getString(R.string.search_with_service_name,
                        service.getServiceInfo().getName()));
            } else {
                searchEditText.setHint(getString(R.string.search_with_service_name_and_filter,
                        service.getServiceInfo().getName(), chip.getText()));
            }
        }
        if (hasQuery) {
            search(searchString, contentFilter, sortFilter);
        }
    }

    private void saveFilterState(@NonNull final String filterKey) {
        if (!TextUtils.isEmpty(searchString)) {
            queryByFilter.put(filterKey, searchString);
        }
        if (searchBinding != null
                && searchBinding.itemsList.getLayoutManager() instanceof LinearLayoutManager) {
            final LinearLayoutManager lm =
                    (LinearLayoutManager) searchBinding.itemsList.getLayoutManager();
            final int firstPos = lm.findFirstVisibleItemPosition();
            if (firstPos != RecyclerView.NO_POSITION) {
                final View firstChild = lm.findViewByPosition(firstPos);
                final int offset = firstChild != null ? firstChild.getTop() : 0;
                scrollPosByFilter.put(filterKey, firstPos);
                scrollOffsetByFilter.put(filterKey, offset);
            }
        }
    }

    private void restoreFilterScrollIfPending() {
        final String key = pendingScrollRestoreFilter;
        pendingScrollRestoreFilter = null;
        if (key == null || searchBinding == null) {
            return;
        }
        final Integer pos = scrollPosByFilter.get(key);
        final Integer offset = scrollOffsetByFilter.get(key);
        if (pos != null
                && searchBinding.itemsList.getLayoutManager() instanceof LinearLayoutManager) {
            final LinearLayoutManager lm =
                    (LinearLayoutManager) searchBinding.itemsList.getLayoutManager();
            searchBinding.itemsList.post(() -> lm.scrollToPositionWithOffset(
                    pos, offset != null ? offset : 0));
        }
    }

    private void updateMusicFilterChipSelection() {
        final String rawFilter = contentFilter.length == 0 ? "" : contentFilter[0];
        final String selectedFilter = "all".equals(rawFilter) ? "" : rawFilter;
        for (int i = 0; i < searchBinding.searchMusicFilters.getChildCount(); i++) {
            final Chip chip = (Chip) searchBinding.searchMusicFilters.getChildAt(i);
            chip.setChecked(selectedFilter.equals(chip.getTag()));
        }
    }

    private void updateMusicSearchVariant() {
        updateMusicSearchVariant(true);
    }

    private void updateMusicSearchVariant(final boolean notifyIfPopulated) {
        final boolean isMusic = isMusicSongSearch();
        infoListAdapter.setUseMusicVariant(isMusic);
        infoListAdapter.setUseTopResultHero(isMusic);
        if (notifyIfPopulated && !infoListAdapter.getItemsList().isEmpty()) {
            infoListAdapter.notifyDataSetChanged();
        }
    }

    private void refreshActiveMusicTrack() {
        infoListAdapter.setActiveStreamUrl(PlayerHolder.getInstance().getCurrentStreamUrl());
    }

    private boolean isMusicSongSearch() {
        final List<String> filters = Arrays.asList(contentFilter);
        if (!musicFilterChipsAvailable && filters.isEmpty()) {
            return true;
        }
        return filters.contains(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
                || filters.contains("tracks");
    }

    @Override
    public void onStart() {
        if (DEBUG) {
            Log.d(TAG, "onStart() called");
        }
        super.onStart();

        updateService();
    }

    @Override
    public void onPause() {
        super.onPause();

        PlayerHolder.getInstance().removeCurrentStreamListener(currentStreamListener);
        wasSearchFocused = searchEditText.hasFocus();

        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        if (suggestionDisposable != null) {
            suggestionDisposable.dispose();
        }
        disposables.clear();
        hideKeyboardSearch();
    }

    @Override
    public void onResume() {
        if (DEBUG) {
            Log.d(TAG, "onResume() called");
        }
        super.onResume();
        refreshActiveMusicTrack();
        refreshDownloadedStreamUrls();
        PlayerHolder.getInstance().addCurrentStreamListener(currentStreamListener);

        if (suggestionDisposable == null || suggestionDisposable.isDisposed()) {
            initSuggestionObserver();
        }

        if (!TextUtils.isEmpty(searchString)) {
            if (wasLoading.getAndSet(false)) {
                search(searchString, contentFilter, sortFilter);
                return;
            } else if (infoListAdapter.getItemsList().isEmpty()) {
                if (savedState == null) {
                    search(searchString, contentFilter, sortFilter);
                    return;
                } else if (!isLoading.get() && !wasSearchFocused && lastPanelError == null) {
                    infoListAdapter.clearStreamItemList();
                    showEmptyState();
                }
            }
        }

        handleSearchSuggestion();

        showMetaInfoInTextView(metaInfo == null ? null : Arrays.asList(metaInfo),
                searchBinding.searchMetaInfoTextView, searchBinding.searchMetaInfoSeparator,
                disposables);

        if (TextUtils.isEmpty(searchString) || wasSearchFocused) {
            showKeyboardSearch();
            showSuggestionsPanel();
        } else {
            hideKeyboardSearch();
            hideSuggestionsPanel();
        }
        wasSearchFocused = false;
    }

    @Override
    public void onDestroyView() {
        if (DEBUG) {
            Log.d(TAG, "onDestroyView() called");
        }
        unsetSearchListeners();

        if (networkObserver != null) {
            networkObserver.stop();
            networkObserver = null;
        }
        if (offlineBanner != null) {
            offlineBanner.dispose();
            offlineBanner = null;
        }

        searchBinding = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        if (suggestionDisposable != null) {
            suggestionDisposable.dispose();
        }
        disposables.clear();
    }

    @Override
    public void onActivityResult(final int requestCode, final int resultCode, final Intent data) {
        if (requestCode == ReCaptchaActivity.RECAPTCHA_REQUEST) {
            if (resultCode == Activity.RESULT_OK
                    && !TextUtils.isEmpty(searchString)) {
                search(searchString, contentFilter, sortFilter);
            } else {
                Log.e(TAG, "ReCaptcha failed");
            }
        } else {
            Log.e(TAG, "Request code from activity not supported [" + requestCode + "]");
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        // FASE 5 §12.2: offline banner; reconnect retries the last search.
        offlineBanner = new OfflineBannerHelper(
                rootView.findViewById(R.id.offline_banner),
                () -> search(searchString, contentFilter, sortFilter));
        offlineBanner.setOnDownloadsClick(() -> NavigationHelper.openDownloads(activity));
        networkObserver = new NetworkStateObserver(
                requireContext().getApplicationContext(),
                this::retrySearchOnReconnect);
        networkObserver.start();
        if (!networkObserver.isOnline()) {
            offlineBanner.show();
        }

        searchBinding.emptyStateRetry.setOnClickListener(v -> reloadContent());
        searchBinding.emptyStateDownloads.setOnClickListener(
                v -> NavigationHelper.openDownloads(activity));
        searchBinding.searchHistoryClearAll.setOnClickListener(v -> clearAllSearchHistory());

        searchBinding.suggestionsList.setAdapter(suggestionListAdapter);
        // animations are just strange and useless, since the suggestions keep changing too much
        searchBinding.suggestionsList.setItemAnimator(null);
        new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public int getMovementFlags(@NonNull final RecyclerView recyclerView,
                                        @NonNull final RecyclerView.ViewHolder viewHolder) {
                return getSuggestionMovementFlags(viewHolder);
            }

            @Override
            public boolean onMove(@NonNull final RecyclerView recyclerView,
                                  @NonNull final RecyclerView.ViewHolder viewHolder,
                                  @NonNull final RecyclerView.ViewHolder viewHolder1) {
                return false;
            }

            @Override
            public void onSwiped(@NonNull final RecyclerView.ViewHolder viewHolder, final int i) {
                onSuggestionItemSwiped(viewHolder);
            }
        }).attachToRecyclerView(searchBinding.suggestionsList);

        searchToolbarContainer = activity.findViewById(R.id.toolbar_search_container);
        searchEditText = searchToolbarContainer.findViewById(R.id.toolbar_search_edit_text);
        searchClear = searchToolbarContainer.findViewById(R.id.toolbar_search_clear);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // State Saving
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void writeTo(final Queue<Object> objectsToSave) {
        super.writeTo(objectsToSave);
        objectsToSave.add(nextPage);
    }

    @Override
    public void readFrom(@NonNull final Queue<Object> savedObjects) throws Exception {
        super.readFrom(savedObjects);
        nextPage = (Page) savedObjects.poll();
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle bundle) {
        searchString = searchEditText != null
                ? getSearchEditString().trim()
                : searchString;
        final String rawFilter = contentFilter.length == 0 ? "" : contentFilter[0];
        saveFilterState("all".equals(rawFilter) ? "" : rawFilter);
        super.onSaveInstanceState(bundle);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init's
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void reloadContent() {
        if (!TextUtils.isEmpty(searchString) || (searchEditText != null
                && !isSearchEditBlank())) {
            search(!TextUtils.isEmpty(searchString)
                    ? searchString
                    : getSearchEditString(), this.contentFilter, "");
        } else {
            if (searchEditText != null) {
                searchEditText.setText("");
                showKeyboardSearch();
            }
            hideErrorPanel();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);

        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null) {
            supportActionBar.setDisplayShowTitleEnabled(false);
            supportActionBar.setDisplayHomeAsUpEnabled(true);
        }

        if (service == null) {
            Log.w(TAG, "onCreateOptionsMenu() called with null service");
            updateService();
        }
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull final MenuItem item) {
        return super.onOptionsItemSelected(item);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Search
    //////////////////////////////////////////////////////////////////////////*/

    private void showSearchOnStart() {
        if (DEBUG) {
            Log.d(TAG, "showSearchOnStart() called, searchQuery → "
                    + searchString
                    + ", lastSearchedQuery → "
                    + lastSearchedString);
        }
        searchEditText.setText(searchString);

        final long animDuration = UrmixMotion.chipDuration(getContext());
        if ((TextUtils.isEmpty(searchString)
                || isSearchEditBlank()) && animDuration > 0L) {
            searchToolbarContainer.setTranslationX(100);
            searchToolbarContainer.setAlpha(0.0f);
            searchToolbarContainer.setVisibility(View.VISIBLE);
            searchToolbarContainer.animate()
                    .translationX(0)
                    .alpha(1.0f)
                    .setDuration(animDuration)
                    .setInterpolator(new DecelerateInterpolator()).start();
        } else {
            searchToolbarContainer.setTranslationX(0);
            searchToolbarContainer.setAlpha(1.0f);
            searchToolbarContainer.setVisibility(View.VISIBLE);
        }
    }

    private void initSearchListeners() {
        if (DEBUG) {
            Log.d(TAG, "initSearchListeners() called");
        }
        searchClear.setOnClickListener(v -> {
            if (DEBUG) {
                Log.d(TAG, "onClick() called with: v = [" + v + "]");
            }
            if (isSearchEditBlank()) {
                NavigationHelper.gotoMainFragment(getFM());
                return;
            }

            searchBinding.correctSuggestion.setVisibility(View.GONE);

            searchEditText.setText("");
            suggestionListAdapter.submitList(null);
            showKeyboardSearch();
        });

        TooltipCompat.setTooltipText(searchClear, getString(R.string.clear));

        searchEditText.setOnClickListener(v -> {
            if (DEBUG) {
                Log.d(TAG, "onClick() called with: v = [" + v + "]");
            }
            if ((showLocalSuggestions || showRemoteSuggestions) && !isErrorPanelVisible()) {
                showSuggestionsPanel();
            }
            if (DeviceUtils.isTv(getContext())) {
                showKeyboardSearch();
            }
        });

        searchEditText.setOnFocusChangeListener((final View v, final boolean hasFocus) -> {
            if (DEBUG) {
                Log.d(TAG, "onFocusChange() called with: "
                        + "v = [" + v + "], hasFocus = [" + hasFocus + "]");
            }
            if ((showLocalSuggestions || showRemoteSuggestions)
                    && hasFocus && !isErrorPanelVisible()) {
                showSuggestionsPanel();
            }
        });

        suggestionListAdapter.setListener(new SuggestionListAdapter.OnSuggestionItemSelected() {
            @Override
            public void onSuggestionItemSelected(final SuggestionItem item) {
                search(item.query, contentFilter, sortFilter);
                searchEditText.setText(item.query);
            }

            @Override
            public void onSuggestionItemInserted(final SuggestionItem item) {
                searchEditText.setText(item.query);
                searchEditText.setSelection(searchEditText.getText().length());
            }

            @Override
            public void onSuggestionItemLongClick(final SuggestionItem item) {
                if (item.fromHistory) {
                    showDeleteSuggestionDialog(item);
                }
            }

            @Override
            public void onSuggestionItemDeleted(final SuggestionItem item) {
                if (item.fromHistory) {
                    deleteHistoryQuery(item.query);
                }
            }
        });

        if (textWatcher != null) {
            searchEditText.removeTextChangedListener(textWatcher);
        }
        textWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(final CharSequence s, final int start,
                                          final int count, final int after) {
                // Do nothing, old text is already clean
            }

            @Override
            public void onTextChanged(final CharSequence s, final int start,
                                      final int before, final int count) {
                // Changes are handled in afterTextChanged; CharSequence cannot be changed here.
            }

            @Override
            public void afterTextChanged(final Editable s) {
                // Remove rich text formatting
                for (final CharacterStyle span : s.getSpans(0, s.length(), CharacterStyle.class)) {
                    s.removeSpan(span);
                }

                final String newText = getSearchEditString().trim();
                suggestionPublisher.onNext(newText);
            }
        };
        searchEditText.addTextChangedListener(textWatcher);
        searchEditText.setOnEditorActionListener(
                (final TextView v, final int actionId, final KeyEvent event) -> {
                    if (DEBUG) {
                        Log.d(TAG, "onEditorAction() called with: v = [" + v + "], "
                                + "actionId = [" + actionId + "], event = [" + event + "]");
                    }
                    if (actionId == EditorInfo.IME_ACTION_PREVIOUS) {
                        hideKeyboardSearch();
                        return true;
                    }
                    final boolean isImeSubmit = actionId == EditorInfo.IME_ACTION_SEARCH
                            || actionId == EditorInfo.IME_ACTION_DONE
                            || actionId == EditorInfo.IME_ACTION_GO;
                    final boolean isEnterKey = event != null
                            && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                            && event.getAction() == KeyEvent.ACTION_DOWN;
                    if (isImeSubmit || isEnterKey) {
                        final String trimmedQuery = getSearchEditString().trim();
                        searchEditText.setText(trimmedQuery);
                        searchEditText.setSelection(trimmedQuery.length());
                        search(trimmedQuery, contentFilter, sortFilter);
                        return true;
                    }
                    return false;
                });

        if (suggestionDisposable == null || suggestionDisposable.isDisposed()) {
            initSuggestionObserver();
        }
    }

    private void unsetSearchListeners() {
        if (DEBUG) {
            Log.d(TAG, "unsetSearchListeners() called");
        }
        searchClear.setOnClickListener(null);
        searchClear.setOnLongClickListener(null);
        searchEditText.setOnClickListener(null);
        searchEditText.setOnFocusChangeListener(null);
        searchEditText.setOnEditorActionListener(null);

        if (textWatcher != null) {
            searchEditText.removeTextChangedListener(textWatcher);
        }
        textWatcher = null;
    }

    private void showSuggestionsPanel() {
        if (DEBUG) {
            Log.d(TAG, "showSuggestionsPanel() called");
        }
        suggestionsPanelVisible = true;
        animate(searchBinding.suggestionsPanel, true, UrmixMotion.chipDuration(getContext()),
                AnimationType.LIGHT_SLIDE_AND_ALPHA);
    }

    private void hideSuggestionsPanel() {
        if (DEBUG) {
            Log.d(TAG, "hideSuggestionsPanel() called");
        }
        suggestionsPanelVisible = false;
        animate(searchBinding.suggestionsPanel, false, UrmixMotion.chipDuration(getContext()),
                AnimationType.LIGHT_SLIDE_AND_ALPHA);
    }

    private void showKeyboardSearch() {
        if (DEBUG) {
            Log.d(TAG, "showKeyboardSearch() called");
        }
        KeyboardUtil.showKeyboard(activity, searchEditText);
    }

    private void hideKeyboardSearch() {
        if (DEBUG) {
            Log.d(TAG, "hideKeyboardSearch() called");
        }

        KeyboardUtil.hideKeyboard(activity, searchEditText);
    }

    private void showDeleteSuggestionDialog(final SuggestionItem item) {
        if (activity == null || historyRecordManager == null || searchEditText == null) {
            return;
        }
        final String query = item.query;
        new AlertDialog.Builder(activity)
                .setTitle(query)
                .setMessage(R.string.delete_item_search_history)
                .setCancelable(true)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> deleteHistoryQuery(query))
                .show();
    }

    private void deleteHistoryQuery(@NonNull final String query) {
        if (historyRecordManager == null) {
            return;
        }
        final Disposable onDelete = historyRecordManager.deleteSearchHistory(query)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        howManyDeleted -> suggestionPublisher
                                .onNext(getSearchEditString()),
                        throwable -> showSnackBarError(new ErrorInfo(throwable,
                                UserAction.DELETE_FROM_HISTORY,
                                "Deleting item failed")));
        disposables.add(onDelete);
    }

    private void clearAllSearchHistory() {
        if (historyRecordManager == null) {
            return;
        }
        final Disposable onClear = historyRecordManager.deleteCompleteSearchHistory()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        howManyDeleted -> suggestionPublisher
                                .onNext(getSearchEditString()),
                        throwable -> showSnackBarError(new ErrorInfo(throwable,
                                UserAction.DELETE_FROM_HISTORY,
                                "Clearing search history failed")));
        disposables.add(onClear);
    }

    private void refreshDownloadedStreamUrls() {
        final Context context = getContext();
        if (context == null || infoListAdapter == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        disposables.add(Observable.fromCallable(() -> {
                    final Set<String> urls = new HashSet<>();
                    try (FinishedMissionStore store = new FinishedMissionStore(appContext)) {
                        for (final FinishedMission mission : store.loadFinishedMissions()) {
                            if (!TextUtils.isEmpty(mission.source)) {
                                urls.add(mission.source);
                            }
                        }
                    }
                    return urls;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        urls -> {
                            if (infoListAdapter != null) {
                                infoListAdapter.setDownloadedStreamUrls(urls);
                            }
                        },
                        ignored -> {
                        }));
    }

    @Override
    public boolean onBackPressed() {
        if (suggestionsPanelVisible
                && !infoListAdapter.getItemsList().isEmpty()
                && !isLoading.get()) {
            hideSuggestionsPanel();
            hideKeyboardSearch();
            searchEditText.setText(lastSearchedString);
            return true;
        }
        return false;
    }


    private Observable<List<SuggestionItem>> getLocalSuggestionsObservable(
            final String query, final int similarQueryLimit) {
        return historyRecordManager
                .getRelatedSearches(query, similarQueryLimit, 25)
                .toObservable()
                .map(searchHistoryEntries ->
                        searchHistoryEntries.stream()
                                .map(entry -> new SuggestionItem(true, entry))
                                .collect(Collectors.toList()));
    }

    private Observable<List<SuggestionItem>> getRemoteSuggestionsObservable(final String query) {
        return ExtractorHelper
                .suggestionsFor(serviceId, query)
                .toObservable()
                .map(strings -> {
                    final List<SuggestionItem> result = new ArrayList<>();
                    for (final String entry : strings) {
                        result.add(new SuggestionItem(false, entry));
                    }
                    return result;
                });
    }

    private void initSuggestionObserver() {
        if (DEBUG) {
            Log.d(TAG, "initSuggestionObserver() called");
        }
        if (suggestionDisposable != null) {
            suggestionDisposable.dispose();
        }

        suggestionDisposable = suggestionPublisher
                .debounce(SUGGESTIONS_DEBOUNCE, TimeUnit.MILLISECONDS)
                .startWithItem(searchString == null ? "" : searchString)
                .switchMap(query -> {
                    // Only show remote suggestions if they are enabled in settings and
                    // the query length is at least THRESHOLD_NETWORK_SUGGESTION
                    final boolean shallShowRemoteSuggestionsNow = showRemoteSuggestions
                            && query.length() >= THRESHOLD_NETWORK_SUGGESTION;

                    if (showLocalSuggestions && shallShowRemoteSuggestionsNow) {
                        return getLocalSuggestionsObservable(query, 3)
                                .switchMap(local -> Observable.concat(
                                        Observable.just(local),
                                        getRemoteSuggestionsObservable(query).map(remote -> {
                                            remote.removeIf(remoteItem -> local.stream().anyMatch(
                                                    localItem -> localItem.equals(remoteItem)));
                                            final List<SuggestionItem> combined =
                                                    new ArrayList<>(local);
                                            combined.addAll(remote);
                                            return combined;
                                        })))
                                .materialize();
                    } else if (showLocalSuggestions) {
                        return getLocalSuggestionsObservable(query, 25)
                                .materialize();
                    } else if (shallShowRemoteSuggestionsNow) {
                        return getRemoteSuggestionsObservable(query)
                                .materialize();
                    } else {
                        return Single.fromCallable(Collections::<SuggestionItem>emptyList)
                                .toObservable()
                                .materialize();
                    }
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        listNotification -> {
                            if (listNotification.isOnNext()) {
                                if (listNotification.getValue() != null) {
                                    handleSuggestions(listNotification.getValue());
                                }
                            } else if (listNotification.isOnError()
                                    && listNotification.getError() != null
                                    && !ExceptionUtils.isInterruptedCaused(
                                    listNotification.getError())) {
                                showSnackBarError(new ErrorInfo(listNotification.getError(),
                                        UserAction.GET_SUGGESTIONS, searchString, serviceId));
                            }
                        }, throwable -> showSnackBarError(new ErrorInfo(
                                throwable, UserAction.GET_SUGGESTIONS, searchString, serviceId)));
    }

    @Override
    protected void doInitialLoadLogic() {
        // no-op
    }

    /**
     * Perform a search.
     * @param theSearchString the trimmed search string
     * @param theContentFilter the content filter to use. FIXME: unused param
     * @param theSortFilter FIXME: unused param
     */
    private void search(@NonNull final String theSearchString,
                        final String[] theContentFilter,
                        final String theSortFilter) {
        if (DEBUG) {
            Log.d(TAG, "search() called with: query = [" + theSearchString + "]");
        }
        if (theSearchString.isEmpty()) {
            return;
        }

        // Check if theSearchString is a URL which can be opened by NewPipe directly
        // and open it if possible.
        try {
            final StreamingService streamingService = NewPipe.getServiceByUrl(theSearchString);
            showLoading();
            disposables.add(Observable
                    .fromCallable(() -> NavigationHelper.getIntentByLink(activity,
                            streamingService, theSearchString))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(intent -> {
                        getFM().popBackStackImmediate();
                        activity.startActivity(intent);
                    }, throwable -> showTextError(getString(R.string.unsupported_url))));
            return;
        } catch (final Exception ignored) {
            // Exception occurred, it's not a url
        }

        // prepare search
        lastSearchedString = this.searchString;
        this.searchString = theSearchString;
        infoListAdapter.clearStreamItemList();
        if (searchBinding != null) {
            searchBinding.itemsList.scrollToPosition(0);
        }
        hideSuggestionsPanel();
        showMetaInfoInTextView(null, searchBinding.searchMetaInfoTextView,
                searchBinding.searchMetaInfoSeparator, disposables);
        hideKeyboardSearch();

        // store search query if search history is enabled
        disposables.add(historyRecordManager.onSearched(serviceId, theSearchString)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        ignored -> {
                        },
                        throwable -> showSnackBarError(new ErrorInfo(throwable, UserAction.SEARCHED,
                                theSearchString, serviceId))
                ));

        // load search results
        suggestionPublisher.onNext(theSearchString);
        startLoading(false);
    }

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);
        disposables.clear();
        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        searchDisposable = ExtractorHelper.searchFor(serviceId,
                searchString,
                Arrays.asList(contentFilter),
                sortFilter)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doOnEvent((searchResult, throwable) -> isLoading.set(false))
                .subscribe(this::handleResult, this::onItemError);

    }

    @Override
    protected void loadMoreItems() {
        if (!Page.isValid(nextPage)) {
            return;
        }
        isLoading.set(true);
        showListFooter(true);
        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        searchDisposable = ExtractorHelper.getMoreSearchItems(
                serviceId,
                searchString,
                asList(contentFilter),
                sortFilter,
                nextPage)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doOnEvent((nextItemsResult, throwable) -> isLoading.set(false))
                .subscribe(this::handleNextItems, this::onItemError);
    }

    @Override
    protected boolean hasMoreItems() {
        return Page.isValid(nextPage);
    }

    @Override
    protected void onItemSelected(final InfoItem selectedItem) {
        super.onItemSelected(selectedItem);
        hideKeyboardSearch();
    }

    private void onItemError(final Throwable exception) {
        if (exception instanceof SearchExtractor.NothingFoundException) {
            infoListAdapter.clearStreamItemList();
            showEmptyState();
        } else if (networkObserver != null && !networkObserver.isOnline()) {
            // FASE 5 §12.2: offline — show the banner instead of the error
            // panel; the retry button re-runs the search once online again.
            hideErrorPanel();
            offlineBanner.show();
        } else {
            showError(new ErrorInfo(exception, UserAction.SEARCHED, searchString, serviceId,
                    getOpenInBrowserUrlForErrors()));
        }
    }

    /** Retries the last search after connectivity returned (FASE 5 §12.2). */
    private void retrySearchOnReconnect() {
        if (offlineBanner != null) {
            offlineBanner.hide();
        }
        if (!TextUtils.isEmpty(searchString)) {
            search(searchString, contentFilter, sortFilter);
        }
    }

    @Nullable
    private String getOpenInBrowserUrlForErrors() {
        if (TextUtils.isEmpty(searchString)) {
            return null;
        }
        try {
            return service.getSearchQHFactory().getUrl(searchString,
                    Arrays.asList(contentFilter), sortFilter);
        } catch (final NullPointerException | ParsingException ignored) {
            return null;
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private void setQuery(final int theServiceId,
                          final String theSearchString,
                          final String[] theContentFilter,
                          final String theSortFilter) {
        serviceId = theServiceId;
        searchString = theSearchString;
        contentFilter = theContentFilter;
        sortFilter = theSortFilter;
    }

    private String getSearchEditString() {
        return searchEditText.getText().toString();
    }

    private boolean isSearchEditBlank() {
        return isBlank(getSearchEditString());
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Suggestion Results
    //////////////////////////////////////////////////////////////////////////*/

    public void handleSuggestions(@NonNull final List<SuggestionItem> suggestions) {
        if (DEBUG) {
            Log.d(TAG, "handleSuggestions() called with: suggestions = [" + suggestions + "]");
        }
        if (searchBinding != null) {
            final boolean hasHistory = suggestions.stream().anyMatch(item -> item.fromHistory);
            searchBinding.searchHistoryHeaderRow.setVisibility(
                    hasHistory ? View.VISIBLE : View.GONE);
        }
        suggestionListAdapter.submitList(suggestions,
                () -> {
                    if (searchBinding != null) {
                        searchBinding.suggestionsList.scrollToPosition(0);
                    }
                });

        if (suggestionsPanelVisible && isErrorPanelVisible()) {
            hideLoading();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void showLoading() {
        super.showLoading();
        if (searchBinding != null) {
            searchBinding.loadingProgressBar.setVisibility(View.GONE);
            searchBinding.searchSkeletonInclude.getRoot().setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void hideLoading() {
        if (searchBinding != null) {
            searchBinding.searchSkeletonInclude.getRoot().setVisibility(View.GONE);
        }
        super.hideLoading();
        showListFooter(false);
    }

    @Override
    public void showEmptyState() {
        if (searchBinding != null) {
            searchBinding.searchSkeletonInclude.getRoot().setVisibility(View.GONE);
            final boolean isOffline = networkObserver != null && !networkObserver.isOnline();
            searchBinding.emptyStateDownloads.setVisibility(isOffline ? View.VISIBLE : View.GONE);
            populateEmptyStateSuggestions();
        }
        super.showEmptyState();
    }

    private void populateEmptyStateSuggestions() {
        if (searchBinding == null || getContext() == null) {
            return;
        }
        final var chipGroup = searchBinding.emptyStateSuggestions;
        chipGroup.removeAllViews();
        final List<SuggestionItem> currentSuggestions = suggestionListAdapter.getCurrentList();
        int added = 0;
        for (final SuggestionItem suggestion : currentSuggestions) {
            if (TextUtils.isEmpty(suggestion.query)
                    || suggestion.query.equalsIgnoreCase(searchString)) {
                continue;
            }
            final Chip chip = (Chip) LayoutInflater.from(requireContext())
                    .inflate(R.layout.chip, chipGroup, false);
            chip.setText(suggestion.query);
            chip.setCheckable(false);
            chip.setOnClickListener(v -> {
                if (searchEditText != null) {
                    searchEditText.setText(suggestion.query);
                    searchEditText.setSelection(suggestion.query.length());
                }
                search(suggestion.query, contentFilter, sortFilter);
            });
            chipGroup.addView(chip);
            added++;
            if (added >= 4) {
                break;
            }
        }
        chipGroup.setVisibility(added > 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void showInfoItemDialog(final StreamInfoItem item) {
        if (!isMusicSongSearch()) {
            super.showInfoItemDialog(item);
            return;
        }
        try {
            new InfoItemDialog.Builder(getActivity(), getContext(), this, item, false)
                    .addEnqueueEntriesIfNeeded()
                    .addAllEntries(
                            StreamDialogDefaultEntry.APPEND_PLAYLIST,
                            StreamDialogDefaultEntry.DOWNLOAD,
                            StreamDialogDefaultEntry.SHOW_CHANNEL_DETAILS,
                            StreamDialogDefaultEntry.SHARE
                    )
                    .addEntry(StreamDialogDefaultEntry.START_HERE_ON_BACKGROUND)
                    .addEntry(StreamDialogDefaultEntry.OPEN_IN_BROWSER)
                    .addPlayWithKodiEntryIfNeeded()
                    .create()
                    .show();
        } catch (final IllegalArgumentException e) {
            InfoItemDialog.Builder.reportErrorDuringInitialization(e, item);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Search Results
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void handleResult(@NonNull final SearchInfo result) {
        refreshActiveMusicTrack();
        final List<Throwable> exceptions = result.getErrors();
        if (!exceptions.isEmpty()
                && !(exceptions.size() == 1
                && exceptions.get(0) instanceof SearchExtractor.NothingFoundException)) {
            showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.SEARCHED,
                    searchString, serviceId, getOpenInBrowserUrlForErrors()));
        }

        searchSuggestion = result.getSearchSuggestion();
        if (searchSuggestion != null) {
            searchSuggestion = searchSuggestion.trim();
        }
        isCorrectedSearch = result.isCorrectedSearch();

        // List<MetaInfo> cannot be bundled without creating some containers
        metaInfo = result.getMetaInfo().toArray(new MetaInfo[0]);
        showMetaInfoInTextView(result.getMetaInfo(), searchBinding.searchMetaInfoTextView,
                searchBinding.searchMetaInfoSeparator, disposables);

        handleSearchSuggestion();

        lastSearchedString = searchString;
        nextPage = result.getNextPage();

        if (infoListAdapter.getItemsList().isEmpty()) {
            final List<InfoItem> filteredItems = filterSearchItems(result.getRelatedItems());
            if (!filteredItems.isEmpty()) {
                infoListAdapter.addInfoItemList(filteredItems);
            } else if (Page.isValid(nextPage)) {
                loadMoreItems();
                return;
            } else {
                infoListAdapter.clearStreamItemList();
                showEmptyState();
                return;
            }
        }

        super.handleResult(result);
        groupMusicResults();
        restoreFilterScrollIfPending();
    }

    private void handleSearchSuggestion() {
        if (TextUtils.isEmpty(searchSuggestion)) {
            searchBinding.correctSuggestion.setVisibility(View.GONE);
        } else {
            final String helperText = getString(isCorrectedSearch
                    ? R.string.search_showing_result_for
                    : R.string.did_you_mean);

            final String highlightedSearchSuggestion =
                    "<b><i>" + Html.escapeHtml(searchSuggestion) + "</i></b>";
            final String text = String.format(helperText, highlightedSearchSuggestion);
            searchBinding.correctSuggestion.setText(HtmlCompat.fromHtml(text,
                    HtmlCompat.FROM_HTML_MODE_LEGACY));

            searchBinding.correctSuggestion.setOnClickListener(v -> {
                searchBinding.correctSuggestion.setVisibility(View.GONE);
                search(searchSuggestion, contentFilter, sortFilter);
                searchEditText.setText(searchSuggestion);
            });

            searchBinding.correctSuggestion.setOnLongClickListener(v -> {
                searchEditText.setText(searchSuggestion);
                searchEditText.setSelection(searchSuggestion.length());
                showKeyboardSearch();
                return true;
            });

            searchBinding.correctSuggestion.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void handleNextItems(final ListExtractor.InfoItemsPage<?> result) {
        showListFooter(false);
        refreshActiveMusicTrack();
        infoListAdapter.addInfoItemList(filterSearchItems(result.getItems()));

        if (!result.getErrors().isEmpty()) {
            // nextPage should be non-null at this point, because it refers to the page
            // whose results are handled here, but let's check it anyway
            if (nextPage == null) {
                showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.SEARCHED,
                        "\"" + searchString + "\" → nextPage == null", serviceId,
                        getOpenInBrowserUrlForErrors()));
            } else {
                showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.SEARCHED,
                        "\"" + searchString + "\" → pageUrl: " + nextPage.getUrl() + ", "
                                + "pageIds: " + nextPage.getIds() + ", "
                                + "pageCookies: " + nextPage.getCookies(),
                        serviceId, getOpenInBrowserUrlForErrors()));
            }
        }

        // keep the reassignment of nextPage after the error handling to ensure that nextPage
        // still holds the correct value during the error handling
        nextPage = result.getNextPage();
        super.handleNextItems(result);
        groupMusicResults();
        if (infoListAdapter.getItemsList().isEmpty()) {
            if (hasMoreItems()) {
                loadMoreItems();
            } else {
                showEmptyState();
            }
        }
    }

    private List<InfoItem> filterSearchItems(final List<? extends InfoItem> items) {
        return items.stream()
                .filter(item -> {
                    if (isMusicSongSearch()
                            && (item instanceof ChannelInfoItem
                            || item instanceof PlaylistInfoItem)) {
                        return false;
                    }
                    if (isMusicSongSearch() && item instanceof StreamInfoItem) {
                        final long duration = ((StreamInfoItem) item).getDuration();
                        return duration >= MIN_MUSIC_STREAM_DURATION_SECONDS
                                && duration <= MAX_MUSIC_STREAM_DURATION_SECONDS;
                    }
                    return true;
                })
                .collect(Collectors.toList());
    }

    private void groupMusicResults() {
        if (!isMusicSongSearch()) {
            infoListAdapter.setSectionHeaders(Collections.emptyMap());
            return;
        }

        final List<InfoItem> items = infoListAdapter.getItemsList();
        if (items.size() < 2) {
            infoListAdapter.setSectionHeaders(Collections.emptyMap());
            return;
        }

        final InfoItem topResult = items.get(0);
        final Map<String, List<InfoItem>> byArtist = new LinkedHashMap<>();
        for (int i = 1; i < items.size(); i++) {
            final InfoItem item = items.get(i);
            final String artist = item instanceof StreamInfoItem
                    ? ((StreamInfoItem) item).getUploaderName() : "";
            byArtist.computeIfAbsent(artist == null ? "" : artist.trim(),
                    ignored -> new ArrayList<>()).add(item);
        }

        final List<InfoItem> grouped = new ArrayList<>(items.size());
        final Map<Integer, String> headers = new LinkedHashMap<>();
        grouped.add(topResult);
        for (final Map.Entry<String, List<InfoItem>> group : byArtist.entrySet()) {
            if (!group.getKey().isEmpty()) {
                headers.put(grouped.size(), getString(R.string.search_from_artist,
                        group.getKey()));
            }
            grouped.addAll(group.getValue());
        }
        items.clear();
        items.addAll(grouped);
        infoListAdapter.setSectionHeaders(headers);
    }

    @Override
    public void handleError() {
        super.handleError();
        hideSuggestionsPanel();
        hideKeyboardSearch();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Suggestion item touch helper
    //////////////////////////////////////////////////////////////////////////*/

    public int getSuggestionMovementFlags(@NonNull final RecyclerView.ViewHolder viewHolder) {
        final int position = viewHolder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return 0;
        }

        final SuggestionItem item = suggestionListAdapter.getCurrentList().get(position);
        return item.fromHistory ? makeMovementFlags(0,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) : 0;
    }

    public void onSuggestionItemSwiped(@NonNull final RecyclerView.ViewHolder viewHolder) {
        final int position = viewHolder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return;
        }
        final String query = suggestionListAdapter.getCurrentList().get(position).query;
        deleteHistoryQuery(query);
    }
}
