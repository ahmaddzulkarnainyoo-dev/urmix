/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.winatra.urmix.shared.app.screen.about

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import com.winatra.urmix.shared.app.composable.TopAppBar
import com.winatra.urmix.shared.app.navigation.Navigator
import com.winatra.urmix.shared.app.preview.ThemePreviewProvider
import com.winatra.urmix.shared.app.screen.about.navigation.Page
import com.winatra.urmix.shared.app.theme.currentServiceTopAppBarColors
import com.winatra.urmix.shared.generated.resources.Res
import com.winatra.urmix.shared.generated.resources.about_short_title
import com.winatra.urmix.shared.generated.resources.tab_licenses
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val AboutBackgroundColor = Color(0xFF0A0B0F)

@Composable
fun AboutScreen(navigator: Navigator = koinInject()) {
    AboutScreenContent(
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun AboutScreenContent(
    initialPage: Page = Page.ABOUT,
    onNavigateUp: () -> Unit = {},
    onPageContent: @Composable (page: Page, onOpenLicenses: () -> Unit) -> Unit = { page, openLicenses ->
        when (page) {
            Page.ABOUT -> AboutPage(onOpenLicenses = openLicenses)
            Page.LICENSE -> LicensePage()
        }
    }
) {
    var currentPage by rememberSaveable { mutableStateOf(initialPage) }
    val isAbout = currentPage == Page.ABOUT

    Scaffold(
        containerColor = if (isAbout) AboutBackgroundColor else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = stringResource(
                    if (isAbout) Res.string.about_short_title else Res.string.tab_licenses
                ),
                colors = if (isAbout) {
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = AboutBackgroundColor.copy(alpha = 0.92f),
                        navigationIconContentColor = Color.White,
                        titleContentColor = Color.White
                    )
                } else {
                    currentServiceTopAppBarColors()
                },
                onNavigateUp = {
                    if (isAbout) {
                        onNavigateUp()
                    } else {
                        currentPage = Page.ABOUT
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            Crossfade(targetState = currentPage, label = "about_page_transition") { page ->
                onPageContent(page) { currentPage = Page.LICENSE }
            }
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun AboutScreenPreview() {
    AboutScreenContent(
        onPageContent = { page, openLicenses ->
            when (page) {
                Page.ABOUT -> AboutPageContent(onOpenLicenses = openLicenses)
                Page.LICENSE -> LicensePageContent()
            }
        }
    )
}
