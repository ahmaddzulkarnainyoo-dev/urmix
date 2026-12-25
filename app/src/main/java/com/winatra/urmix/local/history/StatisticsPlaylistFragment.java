package com.winatra.urmix.local.history;

import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.evernote.android.state.State;
import com.google.android.material.snackbar.Snackbar;

import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import com.winatra.urmix.R;
import com.winatra.urmix.database.LocalItem;
import com.winatra.urmix.database.stream.StreamStatisticsEntry;
import com.winatra.urmix.database.stream.model.StreamEntity;
import com.winatra.urmix.databinding.StatisticPlaylistControlBinding;
import com.winatra.urmix.error.ErrorInfo;
import com.winatra.urmix.error.UserAction;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import com.winatra.urmix.fragments.list.playlist.PlaylistControlViewHolder;
import com.winatra.urmix.info_list.dialog.InfoItemDialog;
import com.winatra.urmix.info_list.dialog.StreamDialogDefaultEntry;
import com.winatra.urmix.local.BaseLocalListFragment;
import com.winatra.urmix.player.PlayerType;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.player.playqueue.SinglePlayQueue;
import com.winatra.urmix.settings.HistorySettingsFragment;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.OnClickGesture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;

public class StatisticsPlaylistFragment
        extends BaseLocalListFragment<List<StreamStatisticsEntry>, Void>
        implements PlaylistControlViewHolder {
    private final CompositeDisposable disposables = new CompositeDisposable();
    @State
    Parcelable itemsListState;
    private StatisticSortMode sortMode = StatisticSortMode.LAST_PLAYED;
    private final List<StreamStatisticsEntry> cachedResults = new ArrayList<>();
    private String currentQuery = "";

    private StatisticPlaylistControlBinding headerBinding;
    @Nullable
    private EditText searchInput;
    @Nullable
    private ImageButton searchClearButton;
    @Nullable
    private TextView emptyTitleView;
    @Nullable
    private TextView emptySubtitleView;

    /* Used for independent events */
    private Subscription databaseSubscription;
    private HistoryRecordManager recordManager;

    private List<StreamStatisticsEntry> processResult(final List<StreamStatisticsEntry> results) {
        final List<StreamStatisticsEntry> filtered = new ArrayList<>();
        final String query = currentQuery.trim().toLowerCase(Locale.ROOT);
        for (final StreamStatisticsEntry entry : results) {
            if (query.isEmpty()) {
                filtered.add(entry);
            } else {
                final String title = entry.getStreamEntity().getTitle() != null
                        ? entry.getStreamEntity().getTitle().toLowerCase(Locale.ROOT) : "";
                final String uploader = entry.getStreamEntity().getUploader() != null
                        ? entry.getStreamEntity().getUploader().toLowerCase(Locale.ROOT) : "";
                if (title.contains(query) || uploader.contains(query)) {
                    filtered.add(entry);
                }
            }
        }
        final Comparator<StreamStatisticsEntry> comparator;
        switch (sortMode) {
            case LAST_PLAYED:
                comparator = Comparator.comparing(StreamStatisticsEntry::getLatestAccessDate);
                break;
            case MOST_PLAYED:
                comparator = Comparator.comparingLong(StreamStatisticsEntry::getWatchCount);
                break;
            default:
                return filtered;
        }
        Collections.sort(filtered, comparator.reversed());
        return filtered;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Creation
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        recordManager = new HistoryRecordManager(getContext());
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_history, container, false);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (activity != null) {
            setTitle(activity.getString(R.string.title_activity_history));
        }
    }

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        inflater.inflate(R.menu.menu_history, menu);
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Views
    ///////////////////////////////////////////////////////////////////////////

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        if (!useAsFrontPage) {
            setTitle(getString(R.string.title_activity_history));
        }
        searchInput = rootView.findViewById(R.id.history_search_input);
        searchClearButton = rootView.findViewById(R.id.history_search_clear);
        emptyTitleView = rootView.findViewById(R.id.empty_state_message);
        emptySubtitleView = rootView.findViewById(R.id.history_empty_subtitle);

        if (searchInput != null) {
            searchInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(final CharSequence s, final int start,
                                              final int count, final int after) {
                }

                @Override
                public void onTextChanged(final CharSequence s, final int start,
                                          final int before, final int count) {
                    currentQuery = s != null ? s.toString() : "";
                    if (searchClearButton != null) {
                        searchClearButton.setVisibility(
                                currentQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    applyFilterAndSort();
                }

                @Override
                public void afterTextChanged(final Editable s) {
                }
            });
        }
        if (searchClearButton != null) {
            searchClearButton.setOnClickListener(v -> {
                if (searchInput != null) {
                    searchInput.setText("");
                }
            });
        }
    }

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        headerBinding = StatisticPlaylistControlBinding.inflate(activity.getLayoutInflater(),
                itemsList, false);
        updateSortPillsUi();
        return headerBinding::getRoot;
    }

    @Override
    protected void initListeners() {
        super.initListeners();

        itemListAdapter.setSelectedListener(new OnClickGesture<>() {
            @Override
            public void selected(final LocalItem selectedItem) {
                if (selectedItem instanceof StreamStatisticsEntry) {
                    final StreamEntity item =
                            ((StreamStatisticsEntry) selectedItem).getStreamEntity();
                    NavigationHelper.openVideoDetailFragment(requireContext(), getFM(),
                            item.getServiceId(), item.getUrl(), item.getTitle(), null, false);
                }
            }

            @Override
            public void held(final LocalItem selectedItem) {
                if (selectedItem instanceof StreamStatisticsEntry) {
                    showInfoItemDialog((StreamStatisticsEntry) selectedItem);
                }
            }
        });
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == R.id.action_history_clear) {
            HistorySettingsFragment
                    .openDeleteWatchHistoryDialog(requireContext(), recordManager, disposables);
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Loading
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);
        recordManager.getStreamStatistics()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(getHistoryObserver());
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment LifeCycle - Destruction
    ///////////////////////////////////////////////////////////////////////////

    @Override
    public void onPause() {
        super.onPause();
        itemsListState = Objects.requireNonNull(itemsList.getLayoutManager()).onSaveInstanceState();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        if (itemListAdapter != null) {
            itemListAdapter.unsetSelectedListener();
        }

        headerBinding = null;
        searchInput = null;
        searchClearButton = null;
        emptyTitleView = null;
        emptySubtitleView = null;

        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }
        databaseSubscription = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        recordManager = null;
        itemsListState = null;
    }

    ///////////////////////////////////////////////////////////////////////////
    // Statistics Loader
    ///////////////////////////////////////////////////////////////////////////

    private Subscriber<List<StreamStatisticsEntry>> getHistoryObserver() {
        return new Subscriber<List<StreamStatisticsEntry>>() {
            @Override
            public void onSubscribe(final Subscription s) {
                showLoading();

                if (databaseSubscription != null) {
                    databaseSubscription.cancel();
                }
                databaseSubscription = s;
                databaseSubscription.request(1);
            }

            @Override
            public void onNext(final List<StreamStatisticsEntry> streams) {
                handleResult(streams);
                if (databaseSubscription != null) {
                    databaseSubscription.request(1);
                }
            }

            @Override
            public void onError(final Throwable exception) {
                showError(
                        new ErrorInfo(exception, UserAction.SOMETHING_ELSE, "History Statistics"));
            }

            @Override
            public void onComplete() {
            }
        };
    }

    @Override
    public void handleResult(@NonNull final List<StreamStatisticsEntry> result) {
        super.handleResult(result);
        if (itemListAdapter == null) {
            return;
        }

        cachedResults.clear();
        cachedResults.addAll(result);

        if (headerBinding != null) {
            headerBinding.historyControlBar.setVisibility(
                    result.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            initControlListeners();
        }

        applyFilterAndSort();
        hideLoading();
    }

    private void applyFilterAndSort() {
        if (itemListAdapter == null) {
            return;
        }

        itemListAdapter.clearStreamItemList();
        final List<StreamStatisticsEntry> processed = processResult(cachedResults);

        if (headerBinding != null) {
            headerBinding.historyCountBadge.setText(
                    getString(R.string.history_item_count, processed.size()));
            updateSortPillsUi();
        }

        if (processed.isEmpty()) {
            updateEmptyStateText(!cachedResults.isEmpty() && !currentQuery.trim().isEmpty());
            showEmptyState();
            return;
        }

        if (itemsList != null) {
            itemsList.setVisibility(View.VISIBLE);
        }
        if (emptyStateView != null) {
            emptyStateView.setVisibility(View.GONE);
        }

        itemListAdapter.addItems(processed);
        if (itemsListState != null && itemsList.getLayoutManager() != null) {
            itemsList.getLayoutManager().onRestoreInstanceState(itemsListState);
            itemsListState = null;
        }
    }

    private void updateEmptyStateText(final boolean isSearchEmpty) {
        if (emptyTitleView != null) {
            emptyTitleView.setText(isSearchEmpty
                    ? R.string.history_search_empty_title : R.string.history_empty_title);
        }
        if (emptySubtitleView != null) {
            emptySubtitleView.setText(isSearchEmpty
                    ? R.string.history_search_empty_subtitle : R.string.history_empty_subtitle);
        }
    }

    private void initControlListeners() {
        if (headerBinding == null || activity == null) {
            return;
        }
        headerBinding.sortRecentPill.setOnClickListener(
                v -> setSortMode(StatisticSortMode.LAST_PLAYED));
        headerBinding.sortMostPlayedPill.setOnClickListener(
                v -> setSortMode(StatisticSortMode.MOST_PLAYED));

        headerBinding.historyCtrlPlayAllButton.setOnClickListener(v ->
                NavigationHelper.playOnMainPlayer(activity, getPlayQueue()));
        headerBinding.historyCtrlPlayAllButton.setOnLongClickListener(v -> {
            NavigationHelper.enqueueOnPlayer(activity, getPlayQueue(), PlayerType.MAIN);
            return true;
        });

        headerBinding.historyCtrlPlayBgButton.setOnClickListener(v ->
                NavigationHelper.playOnBackgroundPlayer(activity, getPlayQueue(), false));
        headerBinding.historyCtrlPlayBgButton.setOnLongClickListener(v -> {
            NavigationHelper.enqueueOnPlayer(activity, getPlayQueue(), PlayerType.AUDIO);
            return true;
        });

        headerBinding.historyCtrlPlayPopupButton.setOnClickListener(v ->
                NavigationHelper.playOnPopupPlayer(activity, getPlayQueue(), false));
        headerBinding.historyCtrlPlayPopupButton.setOnLongClickListener(v -> {
            NavigationHelper.enqueueOnPlayer(activity, getPlayQueue(), PlayerType.POPUP);
            return true;
        });
    }

    ///////////////////////////////////////////////////////////////////////////
    // Fragment Error Handling
    ///////////////////////////////////////////////////////////////////////////

    @Override
    protected void resetFragment() {
        super.resetFragment();
        if (databaseSubscription != null) {
            databaseSubscription.cancel();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private void setSortMode(final StatisticSortMode mode) {
        if (sortMode == mode) {
            return;
        }
        sortMode = mode;
        updateSortPillsUi();
        applyFilterAndSort();
    }

    private void updateSortPillsUi() {
        if (headerBinding == null || getContext() == null) {
            return;
        }
        final boolean recentActive = sortMode == StatisticSortMode.LAST_PLAYED;
        headerBinding.sortRecentPill.setBackgroundResource(
                recentActive ? R.drawable.bg_home_pill_primary : R.drawable.bg_home_pill);
        headerBinding.sortRecentPill.setTextColor(ContextCompat.getColor(
                requireContext(),
                recentActive ? android.R.color.white : R.color.urmix_home_text_secondary));

        headerBinding.sortMostPlayedPill.setBackgroundResource(
                recentActive ? R.drawable.bg_home_pill : R.drawable.bg_home_pill_primary);
        headerBinding.sortMostPlayedPill.setTextColor(ContextCompat.getColor(
                requireContext(),
                recentActive ? R.color.urmix_home_text_secondary : android.R.color.white));
    }

    private PlayQueue getPlayQueueStartingAt(final StreamStatisticsEntry infoItem) {
        return getPlayQueue(Math.max(itemListAdapter.getItemsList().indexOf(infoItem), 0));
    }

    private void showInfoItemDialog(final StreamStatisticsEntry item) {
        final Context context = getContext();
        final StreamInfoItem infoItem = item.toStreamInfoItem();

        try {
            final InfoItemDialog.Builder dialogBuilder =
                    new InfoItemDialog.Builder(getActivity(), context, this, infoItem);

            // set entries in the middle; the others are added automatically
            dialogBuilder
                    .addEntry(StreamDialogDefaultEntry.DELETE)
                    .setAction(
                            StreamDialogDefaultEntry.DELETE,
                            (f, i) -> deleteEntry(
                                    Math.max(itemListAdapter.getItemsList().indexOf(item), 0)))
                    .create()
                    .show();
        } catch (final IllegalArgumentException e) {
            InfoItemDialog.Builder.reportErrorDuringInitialization(e, infoItem);
        }
    }

    private void deleteEntry(final int index) {
        final LocalItem infoItem = itemListAdapter.getItemsList().get(index);
        if (infoItem instanceof StreamStatisticsEntry) {
            final StreamStatisticsEntry entry = (StreamStatisticsEntry) infoItem;
            final Disposable onDelete = recordManager
                    .deleteStreamHistoryAndState(entry.getStreamId())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(
                            () -> {
                                if (getView() != null) {
                                    Snackbar.make(getView(), R.string.one_item_deleted,
                                            Snackbar.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(getContext(),
                                            R.string.one_item_deleted,
                                            Toast.LENGTH_SHORT).show();
                                }
                            },
                            throwable -> showSnackBarError(new ErrorInfo(throwable,
                                    UserAction.DELETE_FROM_HISTORY, "Deleting item")));

            disposables.add(onDelete);
        }
    }

    @Override
    public PlayQueue getPlayQueue() {
        return getPlayQueue(0);
    }

    private PlayQueue getPlayQueue(final int index) {
        if (itemListAdapter == null) {
            return new SinglePlayQueue(Collections.emptyList(), 0);
        }

        final List<LocalItem> infoItems = itemListAdapter.getItemsList();
        final List<StreamInfoItem> streamInfoItems = new ArrayList<>(infoItems.size());
        for (final LocalItem item : infoItems) {
            if (item instanceof StreamStatisticsEntry) {
                streamInfoItems.add(((StreamStatisticsEntry) item).toStreamInfoItem());
            }
        }
        return new SinglePlayQueue(streamInfoItems, index);
    }

    private enum StatisticSortMode {
        LAST_PLAYED,
        MOST_PLAYED,
    }
}

