/*
 * Created by Christian Schabesberger on 02.08.16.
 * <p>
 * Copyright (C) Christian Schabesberger 2016 <chris.schabesberger@mailbox.org>
 * DownloadActivity.java is part of NewPipe.
 * <p>
 * NewPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * <p>
 * NewPipe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with NewPipe.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.winatra.urmix;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.webkit.WebView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import com.winatra.urmix.databinding.ActivityMainBinding;
import com.winatra.urmix.databinding.DrawerHeaderBinding;
import com.winatra.urmix.databinding.DrawerLayoutBinding;
import com.winatra.urmix.databinding.InstanceSpinnerLayoutBinding;
import com.winatra.urmix.databinding.ToolbarLayoutBinding;
import com.winatra.urmix.error.ErrorUtil;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.services.peertube.PeertubeInstance;
import com.winatra.urmix.database.feed.model.FeedGroupEntity;
import com.winatra.urmix.fragments.BackPressable;
import com.winatra.urmix.fragments.MainFragment;
import com.winatra.urmix.fragments.detail.VideoDetailFragment;
import com.winatra.urmix.fragments.list.comments.CommentRepliesFragment;
import com.winatra.urmix.fragments.list.kiosk.KioskFragment;
import com.winatra.urmix.fragments.list.search.SearchFragment;
import com.winatra.urmix.local.bookmark.BookmarkFragment;
import com.winatra.urmix.local.feed.FeedDatabaseManager;
import com.winatra.urmix.local.feed.FeedFragment;
import com.winatra.urmix.local.feed.notifications.NotificationWorker;
import com.winatra.urmix.local.history.StatisticsPlaylistFragment;
import com.winatra.urmix.local.subscription.SubscriptionFragment;
import com.winatra.urmix.player.Player;
import com.winatra.urmix.player.event.OnKeyDownListener;
import com.winatra.urmix.player.helper.PlayerHolder;
import com.winatra.urmix.player.playqueue.PlayQueue;
import com.winatra.urmix.settings.migration.MigrationManager;
import com.winatra.urmix.util.Constants;
import com.winatra.urmix.util.DeviceUtils;
import com.winatra.urmix.util.KioskTranslator;
import com.winatra.urmix.util.Localization;
import com.winatra.urmix.util.NavigationHelper;
import com.winatra.urmix.util.PeertubeHelper;
import com.winatra.urmix.util.PermissionHelper;
import com.winatra.urmix.util.SerializedCache;
import com.winatra.urmix.util.ServiceHelper;
import com.winatra.urmix.util.StateSaver;
import com.winatra.urmix.util.ThemeHelper;
import com.winatra.urmix.util.external_communication.ShareUtils;
import com.winatra.urmix.views.DrawerMenuAdapter;
import com.winatra.urmix.views.FocusOverlayView;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";
    @SuppressWarnings("ConstantConditions")
    public static final boolean DEBUG = !BuildConfig.BUILD_TYPE.equals("release");

    private ActivityMainBinding mainBinding;
    private DrawerHeaderBinding drawerHeaderBinding;
    private DrawerLayoutBinding drawerLayoutBinding;
    private ToolbarLayoutBinding toolbarLayoutBinding;

    private ActionBarDrawerToggle toggle;
    private DrawerMenuAdapter drawerMenuAdapter;

    private boolean servicesShown = false;
    private boolean isHistoryEnabled = true;
    private int activeDrawerGroupId = R.id.menu_tabs_group;
    private int activeDrawerItemId = ITEM_ID_HOME;
    private final CompositeDisposable drawerDisposables = new CompositeDisposable();

    private BroadcastReceiver broadcastReceiver;

    private static final int ITEM_ID_SUBSCRIPTIONS = -1;
    private static final int ITEM_ID_FEED = -2;
    private static final int ITEM_ID_BOOKMARKS = -3;
    private static final int ITEM_ID_DOWNLOADS = -4;
    private static final int ITEM_ID_HISTORY = -5;
    private static final int ITEM_ID_HOME = -6;
    private static final int ITEM_ID_SETTINGS = 0;
    private static final int ITEM_ID_DONATION = 1;
    private static final int ITEM_ID_ABOUT = 2;

    private static final int ORDER = 0;
    public static final String KEY_IS_IN_BACKGROUND = "is_in_background";
    /** FASE 6 §6: intent extra that opens the donation sheet on launch. */
    public static final String EXTRA_SHOW_DONATION_SHEET = "show_donation_sheet";

    private SharedPreferences sharedPreferences;
    private SharedPreferences.Editor sharedPrefEditor;
    /*//////////////////////////////////////////////////////////////////////////
    // Activity's LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        if (DEBUG) {
            Log.d(TAG, "onCreate() called with: "
                    + "savedInstanceState = [" + savedInstanceState + "]");
        }

        Localization.migrateAppLanguageSettingIfNecessary(getApplicationContext());
        ThemeHelper.setDayNightMode(this);
        ThemeHelper.setTheme(this, ServiceHelper.getSelectedServiceId(this));

        // Fixes text color turning black in dark/black mode:
        // https://github.com/TeamNewPipe/NewPipe/issues/12016
        // For further reference see: https://issuetracker.google.com/issues/37124582
        if (DeviceUtils.supportsWebView()) {
            try {
                new WebView(this);
            } catch (final Throwable e) {
                if (DEBUG) {
                    Log.e(TAG, "Failed to create WebView", e);
                }
            }
        }

        super.onCreate(savedInstanceState);
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        sharedPrefEditor = sharedPreferences.edit();

        mainBinding = ActivityMainBinding.inflate(getLayoutInflater());
        drawerLayoutBinding = mainBinding.drawerLayout;
        drawerHeaderBinding = drawerLayoutBinding.drawerHeader;
        toolbarLayoutBinding = mainBinding.toolbarLayout;
        setContentView(mainBinding.getRoot());

        if (getSupportFragmentManager().getBackStackEntryCount() == 0) {
            initFragments();
        }

        setSupportActionBar(toolbarLayoutBinding.toolbar);
        try {
            setupDrawer();
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Setting up drawer", e);
        }
        if (DeviceUtils.isTv(this)) {
            FocusOverlayView.setupFocusObserver(this);
        }
        if (getSupportFragmentManager().findFragmentById(R.id.fragment_player_holder) == null) {
            final BottomSheetBehavior<FragmentContainerView> playerSheetBehavior =
                    BottomSheetBehavior.from(mainBinding.fragmentPlayerHolder);
            playerSheetBehavior.setPeekHeight(0);
            playerSheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
            mainBinding.fragmentHolder.setPadding(
                    mainBinding.fragmentHolder.getPaddingLeft(),
                    mainBinding.fragmentHolder.getPaddingTop(),
                    mainBinding.fragmentHolder.getPaddingRight(),
                    0);
        }
        openMiniPlayerUponPlayerStarted();

        if (PermissionHelper.checkPostNotificationsPermission(this,
                PermissionHelper.POST_NOTIFICATIONS_REQUEST_CODE)) {
            // Schedule worker for checking for new streams and creating corresponding notifications
            // if this is enabled by the user.
            NotificationWorker.initialize(this);
        }

        if (!DEBUG) {
            showKeepAndroidDialog();
            showApi23RequirementDialog();
        }

        MigrationManager.showUserInfoIfPresent(this);

        // FASE 6 §6/§7.3: donation sheet deep-link + non-blocking soft-update
        // banner. MainActivity is singleTask, so onNewIntent re-checks too.
        handleDonationSheetIntent(getIntent());
        maybeShowSoftUpdateBanner();
    }

    private void handleDonationSheetIntent(@Nullable final Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_SHOW_DONATION_SHEET, false)) {
            intent.removeExtra(EXTRA_SHOW_DONATION_SHEET);
            new com.winatra.urmix.donation.DonationBottomSheetDialogFragment()
                    .show(getSupportFragmentManager(),
                            com.winatra.urmix.donation.DonationBottomSheetDialogFragment.TAG);
        }
    }

    private void maybeShowSoftUpdateBanner() {
        final View root = findViewById(android.R.id.content);
        if (!(root instanceof ViewGroup)) {
            return;
        }
        final ViewGroup content = (ViewGroup) root;
        final View banner = getLayoutInflater().inflate(
                R.layout.view_soft_update_banner, content, false);
        content.addView(banner);
        final com.winatra.urmix.view.SoftUpdateBannerHelper helper =
                new com.winatra.urmix.view.SoftUpdateBannerHelper(this, banner);
        if (!helper.showIfNeeded()) {
            content.removeView(banner);
        }
    }

    @Override
    protected void onPostCreate(final Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
    }

    @Override
    protected void onStart() {
        super.onStart();
        sharedPrefEditor.putBoolean(KEY_IS_IN_BACKGROUND, false).apply();
        Log.d(TAG, "App moved to foreground");
    }

    @Override
    protected void onStop() {
        super.onStop();
        sharedPrefEditor.putBoolean(KEY_IS_IN_BACKGROUND, true).apply();
        Log.d(TAG, "App moved to background");
    }
    private void setupDrawer() throws ExtractionException {
        isHistoryEnabled = sharedPreferences.getBoolean(
                getString(R.string.enable_watch_history_key), true);

        drawerMenuAdapter = new DrawerMenuAdapter(this::drawerItemSelected);
        final GridLayoutManager gridLayoutManager = new GridLayoutManager(this, 2);
        gridLayoutManager.setSpanSizeLookup(drawerMenuAdapter.createSpanSizeLookup());
        drawerLayoutBinding.drawerRecyclerView.setLayoutManager(gridLayoutManager);
        drawerLayoutBinding.drawerRecyclerView.setAdapter(drawerMenuAdapter);
        drawerLayoutBinding.drawerRecyclerView.addItemDecoration(
                drawerMenuAdapter.createItemDecoration(this));
        drawerLayoutBinding.drawerRecyclerView.setItemAnimator(null);

        // Enforce drawer width: 312dp, max 85% of screen width
        final int maxDrawerWidth = (int) (getResources().getDisplayMetrics().widthPixels * 0.85f);
        final int desiredDrawerWidth = getResources().getDimensionPixelSize(
                R.dimen.urmix_drawer_width);
        final ViewGroup.LayoutParams navLp = drawerLayoutBinding.navigation.getLayoutParams();
        navLp.width = Math.min(desiredDrawerWidth, maxDrawerWidth);
        drawerLayoutBinding.navigation.setLayoutParams(navLp);

        drawerLayoutBinding.drawerFooterVersion.setText("v" + BuildConfig.VERSION_NAME);
        drawerLayoutBinding.drawerFooterSettings.setOnClickListener(v -> {
            mainBinding.getRoot().closeDrawers();
            NavigationHelper.openSettings(this);
        });
        drawerLayoutBinding.drawerFooterAbout.setOnClickListener(v -> {
            mainBinding.getRoot().closeDrawers();
            NavigationHelper.openAbout(this);
        });

        setupDrawerInsets();
        addDrawerMenuForCurrentService(false);
        refreshFeedBadgeCount();
        getSupportFragmentManager().addOnBackStackChangedListener(
                this::syncActiveDrawerItemFromCurrentFragment);

        mainBinding.getRoot().setScrimColor(
                ContextCompat.getColor(this, R.color.urmix_drawer_scrim));

        toggle = new ActionBarDrawerToggle(this, mainBinding.getRoot(),
                toolbarLayoutBinding.toolbar, R.string.drawer_open, R.string.drawer_close);
        toggle.syncState();
        mainBinding.getRoot().addDrawerListener(toggle);
        mainBinding.getRoot().addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            private int lastService;

            @Override
            public void onDrawerSlide(final View drawerView, final float slideOffset) {
                final float clamped = Math.max(0f, Math.min(1f, slideOffset));
                final float contentShift = clamped * 20f;
                final float contentScale = 1f - (0.012f * clamped);

                final View contentContainer = mainBinding.getRoot().getChildAt(0);
                if (contentContainer != null && contentContainer != drawerView) {
                    contentContainer.setTranslationX(contentShift);
                    contentContainer.setScaleX(contentScale);
                    contentContainer.setScaleY(contentScale);
                }
            }

            @Override
            public void onDrawerOpened(final View drawerView) {
                lastService = ServiceHelper.getSelectedServiceId(MainActivity.this);
                refreshFeedBadgeCount();
            }

            @Override
            public void onDrawerClosed(final View drawerView) {
                final View contentContainer = mainBinding.getRoot().getChildAt(0);
                if (contentContainer != null && contentContainer != drawerView) {
                    contentContainer.setTranslationX(0f);
                    contentContainer.setScaleX(1f);
                    contentContainer.setScaleY(1f);
                }

                if (servicesShown) {
                    toggleServices();
                }
                if (lastService != ServiceHelper.getSelectedServiceId(MainActivity.this)) {
                    ActivityCompat.recreate(MainActivity.this);
                }
            }
        });

        setupDrawerHeader();
    }

    private void setupDrawerInsets() {
        final int headerTopBase = drawerHeaderBinding.getRoot().getPaddingTop();
        final int footerBottomBase = drawerLayoutBinding.drawerFooter.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(drawerLayoutBinding.navigation, (v, insets) -> {
            final Insets sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            drawerHeaderBinding.getRoot().setPadding(
                    drawerHeaderBinding.getRoot().getPaddingLeft(),
                    headerTopBase + sysBars.top,
                    drawerHeaderBinding.getRoot().getPaddingRight(),
                    drawerHeaderBinding.getRoot().getPaddingBottom()
            );
            drawerLayoutBinding.drawerFooter.setPadding(
                    drawerLayoutBinding.drawerFooter.getPaddingLeft(),
                    drawerLayoutBinding.drawerFooter.getPaddingTop(),
                    drawerLayoutBinding.drawerFooter.getPaddingRight(),
                    footerBottomBase + sysBars.bottom
            );
            return insets;
        });
        ViewCompat.requestApplyInsets(drawerLayoutBinding.navigation);
    }

    /**
     * Builds the drawer menu for the current service.
     *
     * @param animateStagger whether to stagger the drawer item animations
     * @throws ExtractionException if the service didn't provide available kiosks
     */
    private void addDrawerMenuForCurrentService(final boolean animateStagger)
            throws ExtractionException {
        final List<DrawerMenuAdapter.DrawerEntry> entries = new ArrayList<>();

        // Primary navigation rows
        entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                R.id.menu_tabs_group, ITEM_ID_HOME,
                getString(R.string.tab_urmix_home), R.drawable.ic_drawer_home_outline,
                DrawerMenuAdapter.DisplayMode.ROW, null));
        entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                R.id.menu_tabs_group, ITEM_ID_FEED,
                getString(R.string.fragment_feed_title), R.drawable.ic_subscriptions,
                DrawerMenuAdapter.DisplayMode.ROW, null));

        // Library 2x2 grid section
        entries.add(new DrawerMenuAdapter.DrawerEntry.Section(
                getString(R.string.drawer_section_library), false));
        entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                R.id.menu_tabs_group, ITEM_ID_SUBSCRIPTIONS,
                getString(R.string.tab_subscriptions), R.drawable.ic_tv,
                DrawerMenuAdapter.DisplayMode.TILE, null));
        entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                R.id.menu_tabs_group, ITEM_ID_BOOKMARKS,
                getString(R.string.tab_bookmarks), R.drawable.ic_drawer_bookmark_outline,
                DrawerMenuAdapter.DisplayMode.TILE, null));
        entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                R.id.menu_tabs_group, ITEM_ID_DOWNLOADS,
                getString(R.string.downloads), R.drawable.ic_drawer_download_outline,
                DrawerMenuAdapter.DisplayMode.TILE, null));
        if (isHistoryEnabled) {
            entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                    R.id.menu_tabs_group, ITEM_ID_HISTORY,
                    getString(R.string.action_history), R.drawable.ic_history,
                    DrawerMenuAdapter.DisplayMode.TILE, null));
        }

        // Kiosks / Explore 2-column chips section
        final int currentServiceId = ServiceHelper.getSelectedServiceId(this);
        final StreamingService service = NewPipe.getService(currentServiceId);
        final Set<String> kiosks = service.getKioskList().getAvailableKiosks();
        if (!kiosks.isEmpty()) {
            entries.add(new DrawerMenuAdapter.DrawerEntry.Section(
                    getString(R.string.drawer_section_explore), false));
            final List<String> orderedKiosks = KioskTranslator.getOrderedDrawerKiosks(kiosks);
            for (int i = 0; i < orderedKiosks.size(); i++) {
                final String ks = orderedKiosks.get(i);
                entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                        R.id.menu_kiosks_group,
                        i,
                        KioskTranslator.getDrawerKioskName(ks, this),
                        KioskTranslator.getDrawerKioskIcon(ks),
                        DrawerMenuAdapter.DisplayMode.CHIP,
                        null));
            }
        }

        drawerMenuAdapter.submitEntries(entries, animateStagger);
        drawerMenuAdapter.setActiveItem(activeDrawerGroupId, activeDrawerItemId);
    }

    private void refreshFeedBadgeCount() {
        if (drawerMenuAdapter == null) {
            return;
        }
        drawerDisposables.clear();
        drawerDisposables.add(
                new FeedDatabaseManager(this)
                        .getStreams(FeedGroupEntity.GROUP_ALL_ID, false, true, false)
                        .map(List::size)
                        .defaultIfEmpty(0)
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(
                                count -> drawerMenuAdapter.setItemBadge(
                                        R.id.menu_tabs_group, ITEM_ID_FEED, count),
                                throwable -> {
                                    if (DEBUG) {
                                        Log.w(TAG, "Failed to load feed badge count", throwable);
                                    }
                                }));
    }

    private void syncActiveDrawerItemFromCurrentFragment() {
        if (drawerMenuAdapter == null) {
            return;
        }
        final Fragment current = getSupportFragmentManager().findFragmentById(R.id.fragment_holder);
        if (current instanceof MainFragment) {
            activeDrawerGroupId = R.id.menu_tabs_group;
            activeDrawerItemId = ITEM_ID_HOME;
        } else if (current instanceof FeedFragment) {
            activeDrawerGroupId = R.id.menu_tabs_group;
            activeDrawerItemId = ITEM_ID_FEED;
        } else if (current instanceof SubscriptionFragment) {
            activeDrawerGroupId = R.id.menu_tabs_group;
            activeDrawerItemId = ITEM_ID_SUBSCRIPTIONS;
        } else if (current instanceof BookmarkFragment) {
            activeDrawerGroupId = R.id.menu_tabs_group;
            activeDrawerItemId = ITEM_ID_BOOKMARKS;
        } else if (current instanceof StatisticsPlaylistFragment) {
            activeDrawerGroupId = R.id.menu_tabs_group;
            activeDrawerItemId = ITEM_ID_HISTORY;
        } else if (current instanceof KioskFragment) {
            return;
        } else {
            drawerMenuAdapter.clearActiveItem();
            return;
        }
        if (!servicesShown) {
            drawerMenuAdapter.setActiveItem(activeDrawerGroupId, activeDrawerItemId);
        }
    }

    private void drawerItemSelected(@NonNull final DrawerMenuAdapter.DrawerEntry.Item item) {
        final int groupId = item.groupId;
        if (groupId == R.id.menu_services_group) {
            changeService(item);
        } else if (groupId == R.id.menu_tabs_group) {
            activeDrawerGroupId = groupId;
            activeDrawerItemId = item.itemId;
            drawerMenuAdapter.setActiveItem(groupId, item.itemId);
            tabSelected(item.itemId);
        } else if (groupId == R.id.menu_kiosks_group) {
            activeDrawerGroupId = groupId;
            activeDrawerItemId = item.itemId;
            drawerMenuAdapter.setActiveItem(groupId, item.itemId);
            try {
                kioskSelected(item.itemId);
            } catch (final Exception e) {
                ErrorUtil.showUiErrorSnackbar(this, "Selecting drawer kiosk", e);
            }
        } else if (groupId == R.id.menu_options_about_group) {
            optionsAboutSelected(item.itemId);
        } else {
            return;
        }

        mainBinding.getRoot().closeDrawers();
    }

    private void changeService(@NonNull final DrawerMenuAdapter.DrawerEntry.Item item) {
        ServiceHelper.setSelectedServiceId(this, item.itemId);
        drawerMenuAdapter.setActiveItem(R.id.menu_services_group, item.itemId);
    }

    private void tabSelected(final int itemId) {
        switch (itemId) {
            case ITEM_ID_HOME:
                NavigationHelper.gotoMainFragment(getSupportFragmentManager());
                break;
            case ITEM_ID_SUBSCRIPTIONS:
                NavigationHelper.openSubscriptionFragment(getSupportFragmentManager());
                break;
            case ITEM_ID_FEED:
                NavigationHelper.openFeedFragment(getSupportFragmentManager());
                break;
            case ITEM_ID_BOOKMARKS:
                NavigationHelper.openBookmarksFragment(getSupportFragmentManager());
                break;
            case ITEM_ID_DOWNLOADS:
                NavigationHelper.openDownloads(this);
                break;
            case ITEM_ID_HISTORY:
                NavigationHelper.openStatisticFragment(getSupportFragmentManager());
                break;
        }
    }

    private void kioskSelected(final int itemId) throws ExtractionException {
        final StreamingService currentService = ServiceHelper.getSelectedService(this);
        final List<String> orderedKiosks = KioskTranslator.getOrderedDrawerKiosks(
                currentService.getKioskList().getAvailableKiosks());
        if (itemId >= 0 && itemId < orderedKiosks.size()) {
            NavigationHelper.openKioskFragment(getSupportFragmentManager(),
                    currentService.getServiceId(), orderedKiosks.get(itemId));
        }
    }

    private void optionsAboutSelected(final int itemId) {
        switch (itemId) {
            case ITEM_ID_SETTINGS:
                NavigationHelper.openSettings(this);
                break;
            case ITEM_ID_DONATION:
                new com.winatra.urmix.donation.DonationBottomSheetDialogFragment()
                        .show(getSupportFragmentManager(),
                                com.winatra.urmix.donation.DonationBottomSheetDialogFragment.TAG);
                break;
            case ITEM_ID_ABOUT:
                NavigationHelper.openAbout(this);
                break;
        }
    }

    private void setupDrawerHeader() {
        drawerHeaderBinding.drawerHeaderActionButton.setOnClickListener(view -> toggleServices());
    }

    private void toggleServices() {
        servicesShown = !servicesShown;

        // Smoothly rotate the dropdown arrow instead of snapping icons
        drawerHeaderBinding.drawerArrow.animate()
                .rotation(servicesShown ? 180f : 0f)
                .setDuration(220)
                .setInterpolator(new OvershootInterpolator(0.8f))
                .start();

        // Crossfade + subtle vertical slide between service list and main menu
        drawerLayoutBinding.drawerRecyclerView.animate()
                .alpha(0f)
                .translationY(servicesShown ? -12f : 12f)
                .setDuration(110)
                .withEndAction(() -> {
                    if (servicesShown) {
                        showServices();
                    } else {
                        try {
                            addDrawerMenuForCurrentService(true);
                        } catch (final Exception e) {
                            ErrorUtil.showUiErrorSnackbar(this, "Showing main page tabs", e);
                        }
                    }
                    drawerLayoutBinding.drawerRecyclerView.setTranslationY(
                            servicesShown ? 14f : -14f);
                    drawerLayoutBinding.drawerRecyclerView.animate()
                            .alpha(1f)
                            .translationY(0f)
                            .setDuration(180)
                            .start();
                })
                .start();
    }

    private void showServices() {
        final List<DrawerMenuAdapter.DrawerEntry> entries = new ArrayList<>();
        entries.add(new DrawerMenuAdapter.DrawerEntry.Section(
                getString(R.string.drawer_section_services), false));

        for (final StreamingService s : NewPipe.getServices()) {
            String title = s.getServiceInfo().getName();
            View actionView = null;

            // peertube specifics
            if (s.getServiceId() == 3) {
                title = PeertubeHelper.getCurrentInstance().getName();
                actionView = createPeertubeSpinner(s.getServiceId());
            }

            entries.add(new DrawerMenuAdapter.DrawerEntry.Item(
                    R.id.menu_services_group,
                    s.getServiceId(),
                    title,
                    ServiceHelper.getIcon(s.getServiceId()),
                    actionView));
        }

        drawerMenuAdapter.submitEntries(entries, true);
        drawerMenuAdapter.setActiveItem(
                R.id.menu_services_group, ServiceHelper.getSelectedServiceId(this));
    }

    private Spinner createPeertubeSpinner(final int serviceId) {
        final PeertubeInstance currentInstance = PeertubeHelper.getCurrentInstance();
        final Spinner spinner = InstanceSpinnerLayoutBinding.inflate(LayoutInflater.from(this))
                .getRoot();
        final List<PeertubeInstance> instances = PeertubeHelper.getInstanceList(this);
        final List<String> items = new ArrayList<>();
        int defaultSelect = 0;
        for (final PeertubeInstance instance : instances) {
            items.add(instance.getName());
            if (instance.getUrl().equals(currentInstance.getUrl())) {
                defaultSelect = items.size() - 1;
            }
        }
        final ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                R.layout.instance_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(defaultSelect, false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(final AdapterView<?> parent, final View view,
                                       final int position, final long id) {
                final PeertubeInstance newInstance = instances.get(position);
                if (newInstance.getUrl().equals(PeertubeHelper.getCurrentInstance().getUrl())) {
                    return;
                }
                PeertubeHelper.selectInstance(newInstance, getApplicationContext());
                ServiceHelper.setSelectedServiceId(MainActivity.this, serviceId);
                drawerMenuAdapter.setActiveItem(R.id.menu_services_group, serviceId);
                mainBinding.getRoot().closeDrawers();
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    getSupportFragmentManager().popBackStack(null,
                            FragmentManager.POP_BACK_STACK_INCLUSIVE);
                    ActivityCompat.recreate(MainActivity.this);
                }, 300);
            }

            @Override
            public void onNothingSelected(final AdapterView<?> parent) {

            }
        });
        return spinner;
    }

    @Override
    protected void onDestroy() {
        drawerDisposables.clear();
        super.onDestroy();
        if (!isChangingConfigurations()) {
            StateSaver.clearStateFiles();
        }
        if (broadcastReceiver != null) {
            unregisterReceiver(broadcastReceiver);
        }
    }

    @Override
    protected void onResume() {
        // Change the date format to match the selected language on resume
        Localization.initPrettyTime(Localization.resolvePrettyTime());
        super.onResume();

        // Close drawer on return, and don't show animation,
        // so it looks like the drawer isn't open when the user returns to MainActivity
        mainBinding.getRoot().closeDrawer(GravityCompat.START, false);
        try {
            final int selectedServiceId = ServiceHelper.getSelectedServiceId(this);
            final String selectedServiceName = NewPipe.getService(selectedServiceId)
                    .getServiceInfo().getName();
            drawerHeaderBinding.drawerHeaderServiceView.setText(
                    getString(R.string.drawer_source_prefix, selectedServiceName));

            drawerHeaderBinding.drawerHeaderServiceView.post(() -> drawerHeaderBinding
                    .drawerHeaderServiceView.setSelected(true));
            drawerHeaderBinding.drawerHeaderActionButton.setContentDescription(
                    getString(R.string.drawer_header_description) + selectedServiceName);
            refreshFeedBadgeCount();
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Setting up service toggle", e);
        }

        if (sharedPreferences.getBoolean(Constants.KEY_THEME_CHANGE, false)) {
            if (DEBUG) {
                Log.d(TAG, "Theme has changed, recreating activity...");
            }
            sharedPrefEditor.putBoolean(Constants.KEY_THEME_CHANGE, false).apply();
            ActivityCompat.recreate(this);
        }

        if (sharedPreferences.getBoolean(Constants.KEY_MAIN_PAGE_CHANGE, false)) {
            if (DEBUG) {
                Log.d(TAG, "main page has changed, recreating main fragment...");
            }
            sharedPrefEditor.putBoolean(Constants.KEY_MAIN_PAGE_CHANGE, false).apply();
            NavigationHelper.openMainActivity(this);
        }

        final boolean historyEnabled = sharedPreferences.getBoolean(
                getString(R.string.enable_watch_history_key), true);
        if (historyEnabled != isHistoryEnabled) {
            isHistoryEnabled = historyEnabled;
            if (!servicesShown && drawerMenuAdapter != null) {
                try {
                    addDrawerMenuForCurrentService(false);
                } catch (final Exception e) {
                    ErrorUtil.showUiErrorSnackbar(this, "Updating drawer menu", e);
                }
            }
        }
    }

    @Override
    protected void onNewIntent(final Intent intent) {
        if (DEBUG) {
            Log.d(TAG, "onNewIntent() called with: intent = [" + intent + "]");
        }
        if (intent != null) {
            // Return if launched from a launcher (e.g. Nova Launcher, Pixel Launcher ...)
            // to not destroy the already created backstack
            final String action = intent.getAction();
            if ((action != null && action.equals(Intent.ACTION_MAIN))
                    && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
                return;
            }
        }

        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        // FASE 6 §6: honour the donation-sheet deep-link on warm relaunch too.
        handleDonationSheetIntent(intent);
    }

    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent event) {
        final Fragment fragment = getSupportFragmentManager()
                .findFragmentById(R.id.fragment_player_holder);
        if (fragment instanceof OnKeyDownListener
                && !bottomSheetHiddenOrCollapsed()) {
            // Provide keyDown event to fragment which then sends this event
            // to the main player service
            return ((OnKeyDownListener) fragment).onKeyDown(keyCode)
                    || super.onKeyDown(keyCode, event);
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (DEBUG) {
            Log.d(TAG, "onBackPressed() called");
        }

        if (DeviceUtils.isTv(this)) {
            if (mainBinding.getRoot().isDrawerOpen(drawerLayoutBinding.navigation)) {
                mainBinding.getRoot().closeDrawers();
                return;
            }
        }

        // In case bottomSheet is not visible on the screen or collapsed we can assume that the user
        // interacts with a fragment inside fragment_holder so all back presses should be
        // handled by it
        if (bottomSheetHiddenOrCollapsed()) {
            final FragmentManager fm = getSupportFragmentManager();
            final Fragment fragment = fm.findFragmentById(R.id.fragment_holder);
            // If current fragment implements BackPressable (i.e. can/wanna handle back press)
            // delegate the back press to it
            if (fragment instanceof BackPressable) {
                if (((BackPressable) fragment).onBackPressed()) {
                    return;
                }
            } else if (fragment instanceof CommentRepliesFragment) {
                // expand DetailsFragment if CommentRepliesFragment was opened
                // to show the top level comments again
                // Expand DetailsFragment if CommentRepliesFragment was opened
                // and no other CommentRepliesFragments are on top of the back stack
                // to show the top level comments again.
                openDetailFragmentFromCommentReplies(fm, false);
            }

        } else {
            final Fragment fragmentPlayer = getSupportFragmentManager()
                    .findFragmentById(R.id.fragment_player_holder);
            // If current fragment implements BackPressable (i.e. can/wanna handle back press)
            // delegate the back press to it
            if (fragmentPlayer instanceof BackPressable) {
                if (!((BackPressable) fragmentPlayer).onBackPressed()) {
                    BottomSheetBehavior.from(mainBinding.fragmentPlayerHolder)
                            .setState(BottomSheetBehavior.STATE_COLLAPSED);
                }
                return;
            }
        }

        if (getSupportFragmentManager().getBackStackEntryCount() == 1) {
            finish();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onRequestPermissionsResult(final int requestCode,
                                           @NonNull final String[] permissions,
                                           @NonNull final int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        for (final int i : grantResults) {
            if (i == PackageManager.PERMISSION_DENIED) {
                return;
            }
        }
        switch (requestCode) {
            case PermissionHelper.DOWNLOADS_REQUEST_CODE:
                NavigationHelper.openDownloads(this);
                break;
            case PermissionHelper.DOWNLOAD_DIALOG_REQUEST_CODE:
                final Fragment fragment = getSupportFragmentManager()
                        .findFragmentById(R.id.fragment_player_holder);
                if (fragment instanceof VideoDetailFragment) {
                    ((VideoDetailFragment) fragment).openDownloadDialog();
                }
                break;
            case PermissionHelper.POST_NOTIFICATIONS_REQUEST_CODE:
                NotificationWorker.initialize(this);
                break;
        }
    }

    /**
     * Implement the following diagram behavior for the up button:
     * <pre>
     *              +---------------+
     *              |  Main Screen  +----+
     *              +-------+-------+    |
     *                      |            |
     *                      ▲ Up         | Search Button
     *                      |            |
     *                 +----+-----+      |
     *    +------------+  Search  |◄-----+
     *    |            +----+-----+
     *    |   Open          |
     *    |  something      ▲ Up
     *    |                 |
     *    |    +------------+-------------+
     *    |    |                          |
     *    |    |  Video    <->  Channel   |
     *    +---►|  Channel  <->  Playlist  |
     *         |  Video    <->  ....      |
     *         |                          |
     *         +--------------------------+
     * </pre>
     */
    private void onHomeButtonPressed() {
        final FragmentManager fm = getSupportFragmentManager();
        final Fragment fragment = fm.findFragmentById(R.id.fragment_holder);

        if (fragment instanceof CommentRepliesFragment) {
            // Expand DetailsFragment if CommentRepliesFragment was opened
            // and no other CommentRepliesFragments are on top of the back stack
            // to show the top level comments again.
            openDetailFragmentFromCommentReplies(fm, true);
        } else if (!NavigationHelper.tryGotoSearchFragment(fm)) {
            // If search fragment wasn't found in the backstack go to the main fragment
            NavigationHelper.gotoMainFragment(fm);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        if (DEBUG) {
            Log.d(TAG, "onCreateOptionsMenu() called with: menu = [" + menu + "]");
        }
        super.onCreateOptionsMenu(menu);

        final Fragment fragment =
                getSupportFragmentManager().findFragmentById(R.id.fragment_holder);
        if (!(fragment instanceof SearchFragment)) {
            toolbarLayoutBinding.toolbarSearchContainer.getRoot().setVisibility(View.GONE);
        }

        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(false);
        }

        updateDrawerNavigation();

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull final MenuItem item) {
        if (DEBUG) {
            Log.d(TAG, "onOptionsItemSelected() called with: item = [" + item + "]");
        }

        if (item.getItemId() == android.R.id.home) {
            onHomeButtonPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    private void initFragments() {
        if (DEBUG) {
            Log.d(TAG, "initFragments() called");
        }
        StateSaver.clearStateFiles();
        if (getIntent() != null && getIntent().hasExtra(Constants.KEY_LINK_TYPE)) {
            // When user watch a video inside popup and then tries to open the video in main player
            // while the app is closed he will see a blank fragment on place of kiosk.
            // Let's open it first
            if (getSupportFragmentManager().getBackStackEntryCount() == 0) {
                NavigationHelper.openMainFragment(getSupportFragmentManager());
            }

            handleIntent(getIntent());
        } else {
            NavigationHelper.gotoMainFragment(getSupportFragmentManager());
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private void updateDrawerNavigation() {
        if (getSupportActionBar() == null) {
            return;
        }

        final Fragment fragment = getSupportFragmentManager()
                .findFragmentById(R.id.fragment_holder);
        if (fragment instanceof MainFragment) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            if (toggle != null) {
                toggle.syncState();
                toolbarLayoutBinding.toolbar.setNavigationOnClickListener(v -> mainBinding.getRoot()
                        .open());
                mainBinding.getRoot().setDrawerLockMode(DrawerLayout.LOCK_MODE_UNDEFINED);
            }
        } else {
            mainBinding.getRoot().setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            toolbarLayoutBinding.toolbar.setNavigationOnClickListener(v -> onHomeButtonPressed());
        }
    }

    private void handleIntent(final Intent intent) {
        try {
            if (DEBUG) {
                Log.d(TAG, "handleIntent() called with: intent = [" + intent + "]");
            }

            if (intent.hasExtra(Constants.KEY_LINK_TYPE)) {
                final String url = intent.getStringExtra(Constants.KEY_URL);
                final int serviceId = intent.getIntExtra(Constants.KEY_SERVICE_ID, 0);
                String title = intent.getStringExtra(Constants.KEY_TITLE);
                if (title == null) {
                    title = "";
                }

                final StreamingService.LinkType linkType = ((StreamingService.LinkType) intent
                        .getSerializableExtra(Constants.KEY_LINK_TYPE));
                assert linkType != null;
                switch (linkType) {
                    case STREAM:
                        final String intentCacheKey = intent.getStringExtra(
                                Player.PLAY_QUEUE_KEY);
                        final PlayQueue playQueue = intentCacheKey != null
                                ? SerializedCache.getInstance()
                                .take(intentCacheKey, PlayQueue.class)
                                : null;

                        final boolean switchingPlayers = intent.getBooleanExtra(
                                VideoDetailFragment.KEY_SWITCHING_PLAYERS, false);
                        NavigationHelper.openVideoDetailFragment(
                                getApplicationContext(), getSupportFragmentManager(),
                                serviceId, url, title, playQueue, switchingPlayers);
                        break;
                    case CHANNEL:
                        NavigationHelper.openChannelFragment(getSupportFragmentManager(),
                                serviceId, url, title);
                        break;
                    case PLAYLIST:
                        NavigationHelper.openPlaylistFragment(getSupportFragmentManager(),
                                serviceId, url, title);
                        break;
                }
            } else if (intent.hasExtra(Constants.KEY_OPEN_SEARCH)) {
                String searchString = intent.getStringExtra(Constants.KEY_SEARCH_STRING);
                if (searchString == null) {
                    searchString = "";
                }
                final int serviceId = intent.getIntExtra(Constants.KEY_SERVICE_ID, 0);
                NavigationHelper.openSearchFragment(
                        getSupportFragmentManager(),
                        serviceId,
                        searchString);

            } else {
                NavigationHelper.gotoMainFragment(getSupportFragmentManager());
            }
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Handling intent", e);
        }
    }

    private void openMiniPlayerIfMissing() {
        final Fragment fragmentPlayer = getSupportFragmentManager()
                .findFragmentById(R.id.fragment_player_holder);
        if (fragmentPlayer == null) {
            // We still don't have a fragment attached to the activity. It can happen when a user
            // started popup or background players without opening a stream inside the fragment.
            // Adding it in a collapsed state (only mini player will be visible).
            NavigationHelper.showMiniPlayer(getSupportFragmentManager());
        }
    }

    private void openMiniPlayerUponPlayerStarted() {
        if (getIntent().getSerializableExtra(Constants.KEY_LINK_TYPE)
                == StreamingService.LinkType.STREAM) {
            // handleIntent() already takes care of opening video detail fragment
            // due to an intent containing a STREAM link
            return;
        }

        if (PlayerHolder.getInstance().isPlayerOpen()) {
            // if the player is already open, no need for a broadcast receiver
            openMiniPlayerIfMissing();
        } else {
            // listen for player start intent being sent around
            broadcastReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(final Context context, final Intent intent) {
                    if (Objects.equals(intent.getAction(),
                            VideoDetailFragment.ACTION_PLAYER_STARTED)
                            && PlayerHolder.getInstance().isPlayerOpen()) {
                        openMiniPlayerIfMissing();
                        // At this point the player is added 100%, we can unregister. Other actions
                        // are useless since the fragment will not be removed after that.
                        unregisterReceiver(broadcastReceiver);
                        broadcastReceiver = null;
                    }
                }
            };
            final IntentFilter intentFilter = new IntentFilter();
            intentFilter.addAction(VideoDetailFragment.ACTION_PLAYER_STARTED);
            ContextCompat.registerReceiver(this, broadcastReceiver, intentFilter,
                    ContextCompat.RECEIVER_EXPORTED);

            // If the PlayerHolder is not bound yet, but the service is running, try to bind to it.
            // Once the connection is established, the ACTION_PLAYER_STARTED will be sent.
            PlayerHolder.getInstance().tryBindIfNeeded(this);
        }
    }

    private void openDetailFragmentFromCommentReplies(
            @NonNull final FragmentManager fm,
            final boolean popBackStack
    ) {
        // obtain the name of the fragment under the replies fragment that's going to be popped
        @Nullable final String fragmentUnderEntryName;
        if (fm.getBackStackEntryCount() < 2) {
            fragmentUnderEntryName = null;
        } else {
            fragmentUnderEntryName = fm.getBackStackEntryAt(fm.getBackStackEntryCount() - 2)
                    .getName();
        }

        // the root comment is the comment for which the user opened the replies page
        @Nullable final CommentRepliesFragment repliesFragment =
                (CommentRepliesFragment) fm.findFragmentByTag(CommentRepliesFragment.TAG);
        @Nullable final CommentsInfoItem rootComment =
                repliesFragment == null ? null : repliesFragment.getCommentsInfoItem();

        // sometimes this function pops the backstack, other times it's handled by the system
        if (popBackStack) {
            fm.popBackStackImmediate();
        }

        // only expand the bottom sheet back if there are no more nested comment replies fragments
        // stacked under the one that is currently being popped
        if (CommentRepliesFragment.TAG.equals(fragmentUnderEntryName)) {
            return;
        }

        final BottomSheetBehavior<FragmentContainerView> behavior = BottomSheetBehavior
                .from(mainBinding.fragmentPlayerHolder);
        // do not return to the comment if the details fragment was closed
        if (behavior.getState() == BottomSheetBehavior.STATE_HIDDEN) {
            return;
        }

        // scroll to the root comment once the bottom sheet expansion animation is finished
        behavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override
            public void onStateChanged(@NonNull final View bottomSheet,
                                       final int newState) {
                if (newState == BottomSheetBehavior.STATE_EXPANDED) {
                    final Fragment detailFragment = fm.findFragmentById(
                            R.id.fragment_player_holder);
                    if (detailFragment instanceof VideoDetailFragment && rootComment != null) {
                        // should always be the case
                        ((VideoDetailFragment) detailFragment).scrollToComment(rootComment);
                    }
                    behavior.removeBottomSheetCallback(this);
                }
            }

            @Override
            public void onSlide(@NonNull final View bottomSheet, final float slideOffset) {
                // not needed, listener is removed once the sheet is expanded
            }
        });

        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private boolean bottomSheetHiddenOrCollapsed() {
        final BottomSheetBehavior<FrameLayout> bottomSheetBehavior =
                BottomSheetBehavior.from(mainBinding.fragmentPlayerHolder);

        final int sheetState = bottomSheetBehavior.getState();
        return sheetState == BottomSheetBehavior.STATE_HIDDEN
                || sheetState == BottomSheetBehavior.STATE_COLLAPSED;
    }

    private void showKeepAndroidDialog() {
        final var prefs = PreferenceManager.getDefaultSharedPreferences(this);
        final var lastCheckKey = getString(R.string.kao_last_checked_key);
        final var lastCheck = Instant.ofEpochMilli(prefs.getLong(lastCheckKey, 0));
        final var now = Instant.now();

        if (lastCheck.plus(30, ChronoUnit.DAYS).isBefore(now)) {
            final String detailsUrl = getKeepAndroidOpenDetailsUrl();
            final var solutionUrl = "https://github.com/woheller69/FreeDroidWarn#solutions";

            final var dialog = new AlertDialog.Builder(this)
                    .setTitle("Keep Android Open")
                    .setCancelable(false)
                    .setMessage(R.string.kao_dialog_warning)
                    .setPositiveButton(android.R.string.ok, (d, w) -> prefs.edit()
                            .putLong(lastCheckKey, now.toEpochMilli())
                            .apply())
                    .setNeutralButton(R.string.kao_solution, null)
                    .setNegativeButton(R.string.kao_dialog_more_info, null)
                    .show();

            // If we use setNeutralButton/setNegativeButton, dialog will close after pressing the
            // buttons, but we want it to close only when positive button is pressed
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                    .setOnClickListener(v -> ShareUtils.openUrlInBrowser(this, detailsUrl));
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                    .setOnClickListener(v -> ShareUtils.openUrlInBrowser(this, solutionUrl));
        }
    }

    @NonNull
    private static String getKeepAndroidOpenDetailsUrl() {
        final var supportedLanguages = List.of("fr", "de", "ca", "es", "id", "it", "pl",
                "pt", "cs", "sk", "fa", "ar", "tr", "el", "th", "ru", "uk", "ko", "zh", "ja");
        final String kaoBaseUrl = "https://keepandroidopen.org/";
        final var locale = Localization.getAppLocale();
        if (supportedLanguages.contains(locale.getLanguage())) {
            if ("zh".equals(locale.getLanguage())) {
                return kaoBaseUrl + ("TW".equals(locale.getCountry()) ? "zh-TW" : "zh-CN");
            } else {
                return kaoBaseUrl + locale.getLanguage();
            }
        } else {
            return kaoBaseUrl;
        }
    }

    private void showApi23RequirementDialog() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return; // only show dialog on the devices that will stop being supported
        }

        final var prefs = PreferenceManager.getDefaultSharedPreferences(this);
        final var shownKey = getString(R.string.api23_requirement_dialog_shown_key);
        if (prefs.getBoolean(shownKey, false)) {
            return; // dialog was already shown in the past, no need to show it again
        }

        final var dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.api23_requirement_dialog_title)
                .setCancelable(false)
                .setMessage(R.string.api23_requirement_dialog_message)
                .setPositiveButton(android.R.string.ok, (d, w) -> prefs.edit()
                        .putBoolean(shownKey, true)
                        .apply())
                .setNegativeButton(R.string.api23_requirement_dialog_blogpost, null)
                .show();

        // If we use setNegativeButton, dialog will close after pressing the button,
        // but we want it to close only when positive button is pressed
        final var blogpostUrl = "https://winatra.com/urmix/blog";
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setOnClickListener(v -> ShareUtils.openUrlInBrowser(this, blogpostUrl));
    }
}
