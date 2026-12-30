/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.winatra.urmix.shared.app.screen.about

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winatra.urmix.shared.app.BuildConfig
import com.winatra.urmix.shared.app.Constants
import com.winatra.urmix.shared.app.platform.ShareHandler
import com.winatra.urmix.shared.app.preview.ThemePreviewProvider
import com.winatra.urmix.shared.generated.resources.Res
import com.winatra.urmix.shared.generated.resources.about_by_winatra
import com.winatra.urmix.shared.generated.resources.about_made_by_winatra
import com.winatra.urmix.shared.generated.resources.about_open_source_summary
import com.winatra.urmix.shared.generated.resources.about_section_community
import com.winatra.urmix.shared.generated.resources.about_section_leaders
import com.winatra.urmix.shared.generated.resources.about_section_open_source
import com.winatra.urmix.shared.generated.resources.about_section_team
import com.winatra.urmix.shared.generated.resources.about_source_code_and_licenses
import com.winatra.urmix.shared.generated.resources.about_support_us
import com.winatra.urmix.shared.generated.resources.about_tagline
import com.winatra.urmix.shared.generated.resources.ic_urmix_logo
import com.winatra.urmix.shared.generated.resources.social_github_title
import com.winatra.urmix.shared.generated.resources.social_instagram_title
import com.winatra.urmix.shared.generated.resources.winatra_project_leader
import com.winatra.urmix.shared.generated.resources.winatra_telegram
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val BgObsidian = Color(0xFF0A0B0F)
private val CardSurface = Color(0xFF14161D)
private val CardBorder = Color(0xFF232736)
private val RowDivider = Color(0xFF1E2230)
private val AccentBlue = Color(0xFF2563EB)
private val LinkBlue = Color(0xFF60A5FA)
private val TextPrimary = Color(0xFFF3F6FC)
private val TextSecondary = Color(0xFF9AA3B8)
private val TextMuted = Color(0xFF6E778C)

@Composable
fun AboutPage(
    onOpenLicenses: () -> Unit = {},
    shareHandler: ShareHandler = koinInject()
) {
    AboutPageContent(
        onOpenUrl = { url -> shareHandler.openUrlInBrowser(url) },
        onOpenLicenses = onOpenLicenses
    )
}

@Composable
fun AboutPageContent(
    onOpenUrl: (url: String) -> Unit = {},
    onOpenLicenses: () -> Unit = {}
) {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 8.dp,
            bottom = navBarBottom + 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item(key = "hero") {
            AboutHero(
                onGitHubClick = { onOpenUrl(Constants.URL_GITHUB) },
                onSupportClick = { onOpenUrl(Constants.URL_DONATION) }
            )
        }

        item(key = "leaders") {
            AnimatedSection(index = 0) {
                AboutSection(title = stringResource(Res.string.about_section_leaders)) {
                    WinatraTeam.projectLeaders.forEachIndexed { index, leader ->
                        if (index > 0) {
                            SectionDivider()
                        }
                        LeaderRow(
                            handle = leader.name,
                            role = stringResource(Res.string.winatra_project_leader),
                            actionLabel = stringResource(Res.string.social_instagram_title),
                            onClick = { leader.instagramUrl?.let(onOpenUrl) }
                        )
                    }
                }
            }
        }

        item(key = "team") {
            AnimatedSection(index = 1) {
                AboutSection(title = stringResource(Res.string.about_section_team)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        WinatraTeam.members.chunked(3).forEach { rowMembers ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                rowMembers.forEach { member ->
                                    Text(
                                        modifier = Modifier.weight(1f),
                                        text = member.name,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "community") {
            AnimatedSection(index = 2) {
                AboutSection(title = stringResource(Res.string.about_section_community)) {
                    CommunityRow(
                        label = stringResource(Res.string.social_instagram_title),
                        onClick = { onOpenUrl(WinatraTeam.instagramUrl) }
                    )
                    SectionDivider()
                    CommunityRow(
                        label = stringResource(Res.string.winatra_telegram),
                        onClick = { onOpenUrl(WinatraTeam.telegramUrl) }
                    )
                    SectionDivider()
                    CommunityRow(
                        label = stringResource(Res.string.social_github_title),
                        onClick = { onOpenUrl(Constants.URL_GITHUB) }
                    )
                }
            }
        }

        item(key = "open_source") {
            AnimatedSection(index = 3) {
                AboutSection(title = stringResource(Res.string.about_section_open_source)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                            text = stringResource(Res.string.about_open_source_summary),
                            color = TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Start
                        )
                        SectionDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenLicenses)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(Res.string.about_source_code_and_licenses),
                                color = LinkBlue,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "›",
                                color = LinkBlue,
                                fontSize = 18.sp
                            )
                        }
                    }
                }
            }
        }

        item(key = "footer") {
            AnimatedSection(index = 4) {
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    text = stringResource(Res.string.about_made_by_winatra),
                    color = TextMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AboutHero(
    onGitHubClick: () -> Unit,
    onSupportClick: () -> Unit
) {
    val logoAnim = remember { Animatable(0f) }
    val density = LocalDensity.current
    val slidePx = with(density) { 8.dp.toPx() }

    LaunchedEffect(Unit) {
        logoAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
        )
    }

    val versionFormatted = remember {
        val raw = BuildConfig.VERSION_NAME
        if (raw.startsWith("v", ignoreCase = true)) raw else "v$raw"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Subtle blue radial glow behind logo only
        Box(
            modifier = Modifier
                .size(168.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0x382563EB),
                            Color(0x141D4ED8),
                            Color.Transparent
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer {
                        alpha = logoAnim.value
                        translationY = slidePx * (1f - logoAnim.value)
                    },
                painter = painterResource(Res.drawable.ic_urmix_logo),
                contentDescription = BuildConfig.APP_NAME
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = BuildConfig.APP_NAME.uppercase(),
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 6.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "${stringResource(Res.string.about_by_winatra)}  •  $versionFormatted",
            color = TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(Res.string.about_tagline),
            color = Color(0xFFCBD5E1),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                onClick = onGitHubClick,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentBlue,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(Res.string.social_github_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                onClick = onSupportClick,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, CardBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CardSurface,
                    contentColor = TextPrimary
                )
            ) {
                Text(
                    text = stringResource(Res.string.about_support_us),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun AnimatedSection(
    index: Int,
    content: @Composable () -> Unit
) {
    val anim = remember { Animatable(0f) }
    val density = LocalDensity.current
    val slidePx = with(density) { 8.dp.toPx() }

    LaunchedEffect(Unit) {
        delay(index * 60L)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
        )
    }

    Box(
        modifier = Modifier.graphicsLayer {
            alpha = anim.value
            translationY = slidePx * (1f - anim.value)
        }
    ) {
        content()
    }
}

@Composable
private fun AboutSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            modifier = Modifier.padding(horizontal = 4.dp),
            text = title,
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = CardSurface,
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun LeaderRow(
    handle: String,
    role: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    val initial = handle.removePrefix("@").firstOrNull()?.uppercase() ?: "W"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(AccentBlue),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = handle,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = role,
                color = TextSecondary,
                fontSize = 12.sp
            )
        }

        Text(
            text = "$actionLabel ›",
            color = LinkBlue,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CommunityRow(
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = "›",
            color = TextMuted,
            fontSize = 18.sp
        )
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = RowDivider
    )
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun AboutPagePreview() {
    AboutPageContent()
}
