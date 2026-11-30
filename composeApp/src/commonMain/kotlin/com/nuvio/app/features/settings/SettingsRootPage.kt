package com.nuvio.app.features.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal fun LazyListScope.settingsRootContent(
    isTablet: Boolean,
    onPageClick: (SettingsPage) -> Unit,
    onSwitchProfileClick: (() -> Unit)? = null,
    onWatchPartyClick: (() -> Unit)? = null,
    category: SettingsCategory? = null,
    mugi: Boolean = false,
    mugiGroup: MugiSettingsGroup? = null,
    onSearchClick: (() -> Unit)? = null,
) {
    // MugiVerse: Captain's Log, Watch Party, then four categories (each opens its own list).
    if (mugi && category == null) {
        mugiSettingsRootContent(isTablet, mugiGroup, onPageClick, onSwitchProfileClick, onWatchPartyClick, onSearchClick)
        return
    }
    // MugiVerse: Captain's Log (stats, streaks and bounties) at the very top.
    if (category == null) {
        item(key = "voyage-captains-log") {
            com.nuvio.app.voyage.CaptainsLogCard()
            com.nuvio.app.voyage.PrivacySettingsEntry()
            com.nuvio.app.voyage.AppearanceSettingsEntry()
        }
    }
    // Fenrir: all sources in one place (Stremio add-ons here, manga and novel sources on the Read side).
    // Shown at the top of every settings group (phones, folds and tablets), so it's always one tap away.
    if (com.nuvio.app.readmode.FenrirSources.openReadExtensions != null) {
        item(key = "fenrir-sources") {
            FenrirSourcesGroup(isTablet = isTablet, onPageClick = onPageClick)
        }
    }
    // Fenrir: app update notifications live under Notifications.
    SettingsCategory.entries.filter { category == null || it == category }.forEach { group ->
        item(key = group.name) {
            SettingsGroup(isTablet = isTablet) {
                when (group) {
                    SettingsCategory.You -> {
                        SettingsPageRow(
                            page = SettingsPage.Account,
                            description = Res.string.compose_settings_root_account_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                        if (onSwitchProfileClick != null) {
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsNavigationRow(
                                title = stringResource(Res.string.compose_settings_root_switch_profile_title),
                                description = stringResource(Res.string.compose_settings_root_switch_profile_description),
                                icon = Icons.Default.People,
                                isTablet = isTablet,
                                onClick = onSwitchProfileClick,
                            )
                        }
                        if (onWatchPartyClick != null) {
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsNavigationRow(
                                title = stringResource(Res.string.party_title),
                                description = stringResource(Res.string.party_settings_description),
                                icon = Icons.Rounded.Groups,
                                isTablet = isTablet,
                                onClick = onWatchPartyClick,
                            )
                        }
                    }
                    SettingsCategory.Look -> {
                        if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                            MugiStyleRow(isTablet = isTablet)
                            SettingsGroupDivider(isTablet = isTablet)
                        }
                        if (com.nuvio.app.readmode.FenrirStyle.isAvailable) {
                            FenrirStyleRow(isTablet = isTablet)
                            SettingsGroupDivider(isTablet = isTablet)
                        }
                        SettingsPageRow(
                            page = SettingsPage.Appearance,
                            description = Res.string.settings_appearance_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                        SettingsGroupDivider(isTablet = isTablet)
                        SettingsPageRow(
                            page = SettingsPage.Layout,
                            description = Res.string.compose_settings_root_layout_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                    }
                    SettingsCategory.Watch -> {
                        SettingsPageRow(
                            page = SettingsPage.ContentDiscovery,
                            description = Res.string.compose_settings_root_content_discovery_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                        SettingsGroupDivider(isTablet = isTablet)
                        SettingsPageRow(
                            page = SettingsPage.Playback,
                            description = Res.string.settings_playback_subtitle,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                    }
                    SettingsCategory.Services -> {
                        SettingsPageRow(
                            page = SettingsPage.Integrations,
                            description = Res.string.compose_settings_root_integrations_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                        SettingsGroupDivider(isTablet = isTablet)
                        SettingsPageRow(
                            page = SettingsPage.TraktAuthentication,
                            description = Res.string.compose_settings_root_tracking_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                    }
                    SettingsCategory.System -> {
                        SettingsPageRow(
                            page = SettingsPage.Notifications,
                            description = Res.string.compose_settings_root_notifications_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                        SettingsGroupDivider(isTablet = isTablet)
                        SettingsPageRow(
                            page = SettingsPage.Advanced,
                            description = Res.string.compose_settings_root_advanced_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                        SettingsGroupDivider(isTablet = isTablet)
                        SettingsPageRow(
                            page = SettingsPage.About,
                            description = Res.string.compose_settings_root_about_description,
                            isTablet = isTablet,
                            onPageClick = onPageClick,
                        )
                    }
                }
            }
        }
    }
    settingsFooterContent(isTablet = isTablet)
}

@Composable
private fun SettingsPageRow(
    page: SettingsPage,
    description: StringResource,
    isTablet: Boolean,
    onPageClick: (SettingsPage) -> Unit,
) {
    SettingsNavigationRow(
        title = stringResource(page.titleRes),
        description = stringResource(description),
        icon = page.icon,
        isTablet = isTablet,
        onClick = { onPageClick(page) },
    )
}


@Composable
private fun FenrirHowlRow(isTablet: Boolean) {
    val enabled by com.nuvio.app.readmode.FenrirHowl.enabled.collectAsStateWithLifecycle()
    SettingsSwitchRow(
        title = "Howl when the app opens",
        description = "A wolf howl when you start MugiVerse. Stays quiet when your phone is on silent or vibrate, or music is playing.",
        checked = enabled,
        isTablet = isTablet,
        onCheckedChange = { com.nuvio.app.readmode.FenrirHowl.setEnabled(it) },
    )
}

@Composable
private fun MugiStyleRow(isTablet: Boolean) {
    val enabled by com.nuvio.app.mugi.MugiStyle.enabled.collectAsStateWithLifecycle()
    SettingsSwitchRow(
        title = "MugiVerse look",
        description = "Compass bar to switch Watch, Ani-Drama and Read, the MugiVerse header and the Three Tides opening. Off: the Fenrir look.",
        checked = enabled,
        isTablet = isTablet,
        onCheckedChange = { com.nuvio.app.mugi.MugiStyle.setEnabled(it) },
    )
}

@Composable
private fun FenrirStyleRow(isTablet: Boolean) {
    val enabled by com.nuvio.app.readmode.FenrirStyle.enabled.collectAsStateWithLifecycle()
    SettingsSwitchRow(
        title = "Fenrir style",
        description = "Big Home banner, red pill tab bar and white Play buttons. Pick colors in Appearance.",
        checked = enabled,
        isTablet = isTablet,
        onCheckedChange = { com.nuvio.app.readmode.FenrirStyle.setEnabled(it) },
    )
}

/** Every installed source: Stremio add-ons, CloudStream / Aniyomi plugins, manga and novel sources. */
@Composable
private fun rememberInstalledSourceCount(): Int {
    val addons by com.nuvio.app.features.addons.AddonRepository.uiState.collectAsStateWithLifecycle()
    val sources = com.nuvio.app.readmode.FenrirSources
    val mangaCount = remember { runCatching { sources.mangaExtensionCount?.invoke() }.getOrNull() ?: 0 }
    val novelCount = remember { runCatching { sources.novelPluginCount?.invoke() }.getOrNull() ?: 0 }
    val pluginCount = com.nuvio.app.readmode.FenrirPlugins.all.sumOf { host ->
        val state by host.state.collectAsStateWithLifecycle()
        state.installed.size
    }
    return addons.addons.size + pluginCount + mangaCount + novelCount
}

@Composable
private fun FenrirSourcesGroup(isTablet: Boolean, onPageClick: (SettingsPage) -> Unit) {
    val total = rememberInstalledSourceCount()
    SettingsSection(title = "Sources", isTablet = isTablet) {
        SettingsGroup(isTablet = isTablet) {
            SettingsNavigationRow(
                title = "Sources",
                description = "Stremio · Aniyomi · CloudStream · Manga · Novel" + if (total > 0) " · $total installed" else "",
                icon = Icons.Default.Extension,
                isTablet = isTablet,
                onClick = { com.nuvio.app.readmode.FenrirSourcesHub.open() },
            )
        }
    }
}


@Composable
internal fun FenrirUpdatesGroup(isTablet: Boolean) {
    val n = com.nuvio.app.readmode.FenrirUpdateNotify
    val on by n.enabled.collectAsStateWithLifecycle()
    val hours by n.hours.collectAsStateWithLifecycle()
    val prefetch by n.prefetch.collectAsStateWithLifecycle()
    val beta by n.beta.collectAsStateWithLifecycle()
    SettingsSection(title = "App updates", isTablet = isTablet) {
        SettingsGroup(isTablet = isTablet) {
            SettingsSwitchRow(
                title = "Notify me about updates",
                description = "Checks in the background, even when the app is closed",
                checked = on,
                isTablet = isTablet,
                onCheckedChange = n::setEnabled,
            )
            SettingsGroupDivider(isTablet = isTablet)
            SettingsNavigationRow(
                title = "How often",
                description = "Every $hours hours · tap to change",
                enabled = on,
                isTablet = isTablet,
                onClick = {
                    val i = n.hourChoices.indexOf(hours)
                    n.setHours(n.hourChoices[(i + 1).mod(n.hourChoices.size)])
                },
            )
            SettingsGroupDivider(isTablet = isTablet)
            SettingsSwitchRow(
                title = "Download before notifying",
                description = if (prefetch) "On: you're told when it's ready to install" else "Off: downloads only after you tap Update",
                checked = prefetch,
                enabled = on,
                isTablet = isTablet,
                onCheckedChange = n::setPrefetch,
            )
            SettingsGroupDivider(isTablet = isTablet)
            SettingsSwitchRow(
                title = "Get beta builds",
                description = if (beta) "On: new builds come to you first, before everyone else" else "Off: only builds that were tried and released to everyone",
                checked = beta,
                isTablet = isTablet,
                onCheckedChange = n::setBeta,
            )
            SettingsGroupDivider(isTablet = isTablet)
            SettingsNavigationRow(
                title = "Allow background checks",
                description = "Only if notifications come late: battery settings",
                isTablet = isTablet,
                onClick = { n.openBatterySettings?.invoke() },
            )
        }
    }
}


// ------------------------------------------------------------------ MugiVerse settings

/** The four MugiVerse settings categories (Watch Party and Captain's Log stay outside them). */
internal enum class MugiSettingsGroup(val title: String, val subtitle: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    AccountPrivacy("Account & Privacy", "Profiles, sync and privacy", Icons.Outlined.ManageAccounts),
    AppearanceLayout("Appearance & Layout", "Themes, navigation and motion", Icons.Outlined.AutoAwesome),
    MediaSources("Media & Sources", "Playback and tracking", Icons.Outlined.VideoLibrary),
    AppNotifications("App & Notifications", "Alerts, advanced settings and about", Icons.Outlined.Notifications),
}

/** Which category is open on the MugiVerse settings screen (null = the overview). */
internal object MugiSettingsNav {
    val group = kotlinx.coroutines.flow.MutableStateFlow<MugiSettingsGroup?>(null)
}

private object MugiSettingsColors {
    private val modern get() = com.nuvio.app.mugi.MugiAppStyle.modern
    val Card get() = if (modern) com.nuvio.app.mugi.MugiModern.Surface else androidx.compose.ui.graphics.Color(0xFF102630)
    val Gold get() = if (modern) com.nuvio.app.mugi.MugiModern.Border else androidx.compose.ui.graphics.Color(0xFFD9B56E)
    val Text get() = if (modern) com.nuvio.app.mugi.MugiModern.Text else androidx.compose.ui.graphics.Color(0xFFF4E5C7)
    val Secondary get() = if (modern) com.nuvio.app.mugi.MugiModern.Muted else androidx.compose.ui.graphics.Color(0xFFA9AAA5)
    val WatchRed get() = com.nuvio.app.mugi.MugiMode.WATCH.accent
}

/** Card press: a quick 0.98 squeeze (none when motion is reduced) and a light haptic tick. */
@Composable
private fun Modifier.mugiPress(label: String, onClick: () -> Unit): Modifier {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed && !com.nuvio.app.mugi.MugiStyle.reduceMotion()) 0.98f else 1f,
        androidx.compose.animation.core.tween(120),
        label = "press",
    )
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current, onClickLabel = label) {
            com.nuvio.app.mugi.MugiMotion.tap(haptic)
            onClick()
        }
}

private fun LazyListScope.mugiSettingsRootContent(
    isTablet: Boolean,
    group: MugiSettingsGroup?,
    onPageClick: (SettingsPage) -> Unit,
    onSwitchProfileClick: (() -> Unit)?,
    onWatchPartyClick: (() -> Unit)?,
    onSearchClick: (() -> Unit)?,
) {
    item(key = "mugi-settings-title") {
        MugiSettingsTitle(group, onSearchClick)
    }
    if (group == null && com.nuvio.app.mugi.MugiAppStyle.modern) {
        // Modern: one clean list (same pages and controls as before, sorted like the reference)
        item(key = "modern-log") {
            ModernSettingsCard {
                ModernSettingsRow("Captain's Log", Icons.AutoMirrored.Rounded.MenuBook) { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.LOG) }
            }
        }
        item(key = "modern-appearance") {
            ModernSettingsHeading("Appearance")
            ModernSettingsCard {
                AppStyleInlineRow()
                ModernDivider()
                ModernSettingsRow("Appearance", Icons.Outlined.AutoAwesome) { onPageClick(SettingsPage.Appearance) }
                ModernDivider()
                ModernSettingsRow("Motion & layout", Icons.Outlined.Tune) { MugiSettingsNav.group.value = MugiSettingsGroup.AppearanceLayout }
            }
        }
        item(key = "modern-rest") {
            Spacer(Modifier.height(10.dp))
            ModernSettingsCard {
                ModernSettingsRow("Account & Profiles", Icons.Outlined.ManageAccounts) { MugiSettingsNav.group.value = MugiSettingsGroup.AccountPrivacy }
                ModernDivider()
                ModernSettingsRow("Sources & Tracking", Icons.Outlined.VideoLibrary) { MugiSettingsNav.group.value = MugiSettingsGroup.MediaSources }
                ModernDivider()
                ModernSettingsRow("Playback", Icons.Outlined.PlayCircle) { onPageClick(SettingsPage.Playback) }
                ModernDivider()
                ModernSettingsRow("Notifications", Icons.Outlined.Notifications) { MugiSettingsNav.group.value = MugiSettingsGroup.AppNotifications }
                ModernDivider()
                ModernSettingsRow("Privacy", Icons.Outlined.Shield) { MugiSettingsNav.group.value = MugiSettingsGroup.AccountPrivacy }
                ModernDivider()
                ModernSettingsRow("Advanced", Icons.Outlined.Settings) { MugiSettingsNav.group.value = MugiSettingsGroup.AppNotifications }
                ModernDivider()
                ModernSettingsRow("About", Icons.Outlined.Info) { onPageClick(SettingsPage.About) }
            }
        }
    } else if (group == null) {
        item(key = "mugi-captains-log") { com.nuvio.app.voyage.CaptainsLogCard() }
        // App Style right under the Log: Modern or Voyage, for the whole app
        item(key = "mugi-app-style") {
            MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { AppStyleRow() }
        }
        // Watch Party is no longer listed in Settings (the feature and its data stay untouched)
        item(key = "mugi-categories") {
            val sourceCount = rememberInstalledSourceCount()
            MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                MugiSettingsGroup.entries.forEachIndexed { i, g ->
                    if (i > 0) MugiDivider()
                    MugiSettingsRow(
                        title = g.title,
                        subtitle = if (g == MugiSettingsGroup.MediaSources && sourceCount > 0) "$sourceCount sources · ${g.subtitle}" else g.subtitle,
                        icon = g.icon,
                        onClick = { MugiSettingsNav.group.value = g },
                    )
                }
            }
        }
    } else {
        item(key = "mugi-group-${group.name}") {
            androidx.compose.foundation.layout.Column {
                when (group) {
                    MugiSettingsGroup.AccountPrivacy -> {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.Account, Res.string.compose_settings_root_account_description, isTablet, onPageClick)
                            if (onSwitchProfileClick != null) {
                                SettingsGroupDivider(isTablet = isTablet)
                                SettingsNavigationRow(
                                    title = stringResource(Res.string.compose_settings_root_switch_profile_title),
                                    description = stringResource(Res.string.compose_settings_root_switch_profile_description),
                                    icon = Icons.Default.People,
                                    isTablet = isTablet,
                                    onClick = onSwitchProfileClick,
                                )
                            }
                        }
                        // reading privacy and authentication (Watch, Ani-Drama and Read)
                        com.nuvio.app.voyage.PrivacySettingsEntry()
                    }
                    MugiSettingsGroup.AppearanceLayout -> {
                        SettingsGroup(isTablet = isTablet) {
                            if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                                MugiStyleRow(isTablet = isTablet)
                                SettingsGroupDivider(isTablet = isTablet)
                            }
                            if (com.nuvio.app.readmode.FenrirStyle.isAvailable) {
                                FenrirStyleRow(isTablet = isTablet)
                                SettingsGroupDivider(isTablet = isTablet)
                            }
                            SettingsPageRow(SettingsPage.Appearance, Res.string.settings_appearance_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Layout, Res.string.compose_settings_root_layout_description, isTablet, onPageClick)
                        }
                        // animation, haptics, sound and decorations
                        com.nuvio.app.voyage.AppearanceSettingsEntry()
                    }
                    MugiSettingsGroup.MediaSources -> {
                        if (com.nuvio.app.readmode.FenrirSources.openReadExtensions != null) {
                            FenrirSourcesGroup(isTablet = isTablet, onPageClick = onPageClick)
                        }
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.ContentDiscovery, Res.string.compose_settings_root_content_discovery_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Playback, Res.string.settings_playback_subtitle, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Integrations, Res.string.compose_settings_root_integrations_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.TraktAuthentication, Res.string.compose_settings_root_tracking_description, isTablet, onPageClick)
                        }
                    }
                    MugiSettingsGroup.AppNotifications -> {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.Notifications, Res.string.compose_settings_root_notifications_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Advanced, Res.string.compose_settings_root_advanced_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.About, Res.string.compose_settings_root_about_description, isTablet, onPageClick)
                        }
                    }
                }
            }
        }
    }
    settingsFooterContent(isTablet = isTablet)
}

@Composable
private fun MugiSettingsTitle(group: MugiSettingsGroup?, onSearchClick: (() -> Unit)?) {
    // Modern root: the page title and its search button are in the screen header
    if (com.nuvio.app.mugi.MugiAppStyle.modern && group == null) return
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (group != null) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Back to Settings") { MugiSettingsNav.group.value = null },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MugiSettingsColors.Gold)
            }
        }
        if (com.nuvio.app.mugi.MugiAppStyle.modern && group == null) {
            Spacer(Modifier.weight(1f))
        } else Text(
            group?.title ?: "Settings",
            color = if (com.nuvio.app.mugi.MugiAppStyle.modern) MugiSettingsColors.Text else MugiSettingsColors.Gold,
            fontSize = if (group == null) 28.sp else 22.sp,
            fontFamily = com.nuvio.app.mugi.MugiPlayfair,
            fontWeight = FontWeight.Bold,
            fontStyle = if (group == null) FontStyle.Italic else FontStyle.Normal,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (onSearchClick != null) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .border(1.dp, MugiSettingsColors.Gold.copy(alpha = 0.6f), CircleShape)
                    .background(MugiSettingsColors.Card)
                    .clickable(onClickLabel = "Search settings") {
                        MugiSettingsNav.group.value = null
                        onSearchClick()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "Search settings", tint = MugiSettingsColors.Text, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun MugiCard(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(MugiSettingsColors.Card.copy(alpha = 0.96f), MugiSettingsColors.Card.copy(alpha = 0.86f)),
                ),
            )
            .border(1.dp, MugiSettingsColors.Gold.copy(alpha = 0.55f), shape),
        content = content,
    )
}

@Composable
private fun MugiDivider() {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(MugiSettingsColors.Gold.copy(alpha = 0.28f)),
    )
}

@Composable
private fun MugiSettingsRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    iconTint: androidx.compose.ui.graphics.Color = MugiSettingsColors.Gold,
    dividerBeforeText: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .mugiPress(title, onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        if (dividerBeforeText) {
            Spacer(Modifier.width(14.dp))
            androidx.compose.foundation.layout.Box(Modifier.width(1.dp).height(32.dp).background(MugiSettingsColors.Gold.copy(alpha = 0.6f)))
        }
        Spacer(Modifier.width(16.dp))
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, color = MugiSettingsColors.Text, fontSize = 18.sp, fontFamily = com.nuvio.app.mugi.MugiPlayfair, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MugiSettingsColors.Secondary, fontSize = 13.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiSettingsColors.Gold, modifier = Modifier.size(24.dp))
    }
}


/** App Style: Modern (clean) or Voyage (pirate artwork). App-wide; only the look changes. */
@Composable
private fun AppStyleRow() {
    val style = com.nuvio.app.mugi.MugiAppStyle.style
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("App Style", style = androidx.compose.material3.MaterialTheme.typography.titleMedium, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
        Text(
            "Modern is clean and simple; Voyage is the full pirate look. Your lists, progress and sources stay the same.",
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.foundation.layout.Row(
            Modifier.padding(top = 10.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            com.nuvio.app.mugi.AppStyle.entries.forEach { s ->
                androidx.compose.material3.FilterChip(
                    selected = style == s,
                    onClick = { com.nuvio.app.mugi.MugiAppStyle.set(s) },
                    label = { Text(s.title) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}


@Composable
private fun ModernSettingsHeading(text: String) {
    Text(
        text, color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun ModernSettingsCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.Column(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
            .clip(shape).background(com.nuvio.app.mugi.MugiModern.Surface)
            .border(1.dp, com.nuvio.app.mugi.MugiModern.Border, shape),
        content = content,
    )
}

@Composable
private fun ModernDivider() {
    androidx.compose.foundation.layout.Box(Modifier.padding(start = 56.dp).fillMaxWidth().height(1.dp).background(com.nuvio.app.mugi.MugiModern.Border))
}

@Composable
private fun ModernSettingsRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClickLabel = title, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = com.nuvio.app.mugi.MugiModern.Text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(title, color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = com.nuvio.app.mugi.MugiModern.Muted)
    }
}

/** App Style with Modern | Voyage right in the row (Modern settings). */
@Composable
private fun AppStyleInlineRow() {
    val style = com.nuvio.app.mugi.MugiAppStyle.style
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Brush, contentDescription = null, tint = com.nuvio.app.mugi.MugiModern.Text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text("App Style", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Row(Modifier.clip(RoundedCornerShape(50)).border(1.dp, com.nuvio.app.mugi.MugiModern.Border, RoundedCornerShape(50))) {
            com.nuvio.app.mugi.AppStyle.entries.forEach { s ->
                val on = style == s
                Text(
                    (if (on) "✓ " else "") + s.title,
                    color = if (on) androidx.compose.ui.graphics.Color.White else com.nuvio.app.mugi.MugiModern.Text,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                        .background(if (on) com.nuvio.app.mugi.MugiMode.WATCH.accent else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(onClickLabel = s.title) { com.nuvio.app.mugi.MugiAppStyle.set(s) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}
