package com.nuvio.app.features.settings

import com.nuvio.app.mugi.mugiGlassCover
import com.nuvio.app.mugi.mugiGlassPanel
import androidx.compose.material.icons.outlined.Explore
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.automirrored.outlined.MenuBook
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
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
    mugiHeaderInScreen: Boolean = false,
) {
    // MugiVerse: Captain's Log, Watch Party, then four categories (each opens its own list).
    if (mugi && category == null) {
        mugiSettingsRootContent(isTablet, mugiGroup, onPageClick, onSwitchProfileClick, onWatchPartyClick, onSearchClick, mugiHeaderInScreen)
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
                        // two looks only: Modern or Voyage
                        if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                            AppStyleRow()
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
                        // wide layout (tablet / Fold inner): the same Open on start, streaming services and Atlas
                        // switches as the phone's Appearance & Layout group
                        if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                            StartupInlineRow()
                            StreamingServicesRow()
                        }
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
internal enum class MugiSettingsSection(val label: String) { Personal("PERSONAL"), Media("MEDIA"), General("GENERAL") }

internal enum class MugiSettingsGroup(
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val section: MugiSettingsSection,
) {
    AccountProfiles("Account & Profiles", "Profiles, accounts and sync", Icons.Outlined.ManageAccounts, MugiSettingsSection.Personal),
    AppearanceLayout("Appearance & Layout", "Themes, navigation and motion", Icons.Outlined.AutoAwesome, MugiSettingsSection.Personal),
    PrivacySafety("Privacy & Safety", "Profiles, PINs, locks and privacy", Icons.Outlined.Shield, MugiSettingsSection.Personal),
    SourcesExtensions("Sources & Extensions", "Manage providers", Icons.Outlined.VideoLibrary, MugiSettingsSection.Media),
    PlaybackReading("Playback & Reading", "Player and reader preferences", Icons.Outlined.PlayCircle, MugiSettingsSection.Media),
    LibraryTracking("Library & Tracking", "Auto-sort, progress and trackers", Icons.Outlined.Layers, MugiSettingsSection.Media),
    Notifications("Notifications", "Alerts and reminders", Icons.Outlined.Notifications, MugiSettingsSection.General),
    Advanced("Advanced Settings", "Storage, data and troubleshooting", Icons.Outlined.Settings, MugiSettingsSection.General),
    About("About MugiVerse", "Version, credits and updates", Icons.Outlined.Info, MugiSettingsSection.General),
}

/** Which category is open on the MugiVerse settings screen (null = the overview). */
internal object MugiSettingsNav {
    val group = kotlinx.coroutines.flow.MutableStateFlow<MugiSettingsGroup?>(null)
}

private object MugiSettingsColors {
    private val modern get() = com.nuvio.app.mugi.MugiAppStyle.modern
    // Modern: graphite; Voyage: ocean navy (palette.json). Gold only for decorative things.
    val Card get() = if (modern) androidx.compose.ui.graphics.Color(0xFF1C1430) else androidx.compose.ui.graphics.Color(0xFF0C2639)
    val Gold = androidx.compose.ui.graphics.Color(0xFFD4AF70)
    val Accent get() = com.nuvio.app.mugi.MugiAccent.current()
    val Text = androidx.compose.ui.graphics.Color(0xFFF5F7FA)
    val Secondary = androidx.compose.ui.graphics.Color(0xFFB4BCC8)
    val WatchRed = androidx.compose.ui.graphics.Color(0xFFD53842)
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
    headerInScreen: Boolean,
) {
    item(key = "mugi-settings-title") {
        MugiSettingsTitle(group, onSearchClick, headerInScreen)
    }
    if (group == null) {
        item(key = "mugi-profile-card") { MugiProfileCard(onSwitchProfileClick) }
        // MugiVerse Friends (private beta builds only): right under your profile (owner-approved placement, Dec 18),
        // with what's new — the Profile tab in the dock shows a dot when this has something
        if (com.nuvio.app.friends.FriendsSwitch.supported) item(key = "mugi-friends") {
            val friendsOn by com.nuvio.app.friends.FriendsSwitch.enabled.collectAsStateWithLifecycle()
            if (!friendsOn || !com.nuvio.app.friends.FriendsBridge.available) return@item
            val badge by com.nuvio.app.friends.FriendsBridge.badge.collectAsStateWithLifecycle()
            MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                MugiSettingsRow(
                    title = "Friends",
                    subtitle = badge.summary.ifEmpty { "Private beta · chats and Watch Together" },
                    icon = Icons.Rounded.Groups,
                    onClick = { com.nuvio.app.friends.FriendsBridge.open?.invoke(com.nuvio.app.friends.FriendsEntry.Home) },
                    count = badge.total,
                )
            }
        }
        item(key = "mugi-captains-log") { com.nuvio.app.voyage.CaptainsLogCard() }
        // Kids profiles: no sources/extensions and no tracker accounts
        val kidsHidden = setOf(MugiSettingsGroup.SourcesExtensions, MugiSettingsGroup.LibraryTracking)
        val sections = MugiSettingsGroup.entries
            .filterNot { com.nuvio.app.core.storage.MugiLocalProfileGate.isKids && it in kidsHidden }
            .groupBy { it.section }
        MugiSettingsSection.entries.forEach { section ->
            item(key = "mugi-section-${section.name}") { MugiSectionLabel(section.label) }
            item(key = "mugi-groups-${section.name}") {
                val sourceCount = if (section == MugiSettingsSection.Media) rememberInstalledSourceCount() else 0
                MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    sections[section].orEmpty().forEachIndexed { i, g ->
                        if (i > 0) MugiDivider()
                        MugiSettingsRow(
                            title = g.title,
                            subtitle = if (g == MugiSettingsGroup.SourcesExtensions && sourceCount > 0) "$sourceCount installed · ${g.subtitle}" else g.subtitle,
                            icon = g.icon,
                            onClick = { MugiSettingsNav.group.value = g },
                        )
                    }
                }
            }
            // Watch Party stands on its own after Media
            if (section == MugiSettingsSection.Media && onWatchPartyClick != null) {
                item(key = "mugi-watch-party") {
                    MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        MugiSettingsRow(
                            title = stringResource(Res.string.party_title),
                            subtitle = "Watch together with friends",
                            icon = Icons.Rounded.Groups,
                            onClick = onWatchPartyClick,
                        )
                    }
                }
            }
        }
    } else {
        item(key = "mugi-group-${group.name}") {
            androidx.compose.foundation.layout.Column {
                // Modern: the group pages of design handoff p.18–21 (one header from the screen, compact rows)
                if (com.nuvio.app.mugi.MugiAppStyle.modern && MugiGroupPages.modernPage(group)) {
                    MugiModernGroupPage(group, isTablet, onPageClick, onSwitchProfileClick)
                } else when (group) {
                    MugiSettingsGroup.AccountProfiles -> {
                        SettingsGroup(isTablet = isTablet) {
                            val kids = com.nuvio.app.core.storage.MugiLocalProfileGate.isKids
                            if (!kids) SettingsPageRow(SettingsPage.Account, Res.string.compose_settings_root_account_description, isTablet, onPageClick)
                            if (onSwitchProfileClick != null) {
                                if (!kids) SettingsGroupDivider(isTablet = isTablet)
                                SettingsNavigationRow(
                                    title = stringResource(Res.string.compose_settings_root_switch_profile_title),
                                    description = stringResource(Res.string.compose_settings_root_switch_profile_description),
                                    icon = Icons.Default.People,
                                    isTablet = isTablet,
                                    onClick = onSwitchProfileClick,
                                )
                            }
                        }
                    }
                    MugiSettingsGroup.AppearanceLayout -> {
                        SettingsGroup(isTablet = isTablet) {
                            // two looks only: Modern or Voyage (the one App Style for the whole app)
                            if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                                AppStyleRow()
                                SettingsGroupDivider(isTablet = isTablet)
                            }
                            SettingsPageRow(SettingsPage.Appearance, Res.string.settings_appearance_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Layout, Res.string.compose_settings_root_layout_description, isTablet, onPageClick)
                        }
                        if (com.nuvio.app.mugi.MugiStyle.isAvailable) MugiAccentPicker()
                        // animation, haptics, sound and decorations
                        com.nuvio.app.voyage.AppearanceSettingsEntry()
                        // Open on start, streaming services and the Atlas switches (Rediscover, Media DNA,
                        // On-device AI recaps): these rows were written but never placed, so they were unreachable
                        if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                            StartupInlineRow()
                            StreamingServicesRow()
                        }
                    }
                    MugiSettingsGroup.PrivacySafety -> {
                        // Safe Browse and family controls (owner PIN), then reading privacy and authentication
                        com.nuvio.app.mugi.MugiSafeBrowseSection(
                            cardColor = MugiSettingsColors.Card,
                            textColor = MugiSettingsColors.Text,
                            secondaryColor = MugiSettingsColors.Secondary,
                            accent = MugiSettingsColors.Accent,
                        )
                        com.nuvio.app.voyage.PrivacySettingsEntry()
                    }
                    MugiSettingsGroup.SourcesExtensions -> if (!com.nuvio.app.core.storage.MugiLocalProfileGate.isKids) {
                        if (com.nuvio.app.readmode.FenrirSources.openReadExtensions != null) {
                            FenrirSourcesGroup(isTablet = isTablet, onPageClick = onPageClick)
                        }
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.ContentDiscovery, Res.string.compose_settings_root_content_discovery_description, isTablet, onPageClick)
                        }
                    }
                    MugiSettingsGroup.PlaybackReading -> {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.Playback, Res.string.settings_playback_subtitle, isTablet, onPageClick)
                        }
                    }
                    MugiSettingsGroup.LibraryTracking -> if (!com.nuvio.app.core.storage.MugiLocalProfileGate.isKids) {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.TraktAuthentication, Res.string.compose_settings_root_tracking_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Integrations, Res.string.compose_settings_root_integrations_description, isTablet, onPageClick)
                        }
                    }
                    MugiSettingsGroup.Notifications -> {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.Notifications, Res.string.compose_settings_root_notifications_description, isTablet, onPageClick)
                        }
                    }
                    MugiSettingsGroup.Advanced -> {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.Advanced, Res.string.compose_settings_root_advanced_description, isTablet, onPageClick)
                        }
                    }
                    MugiSettingsGroup.About -> {
                        SettingsGroup(isTablet = isTablet) {
                            SettingsPageRow(SettingsPage.About, Res.string.compose_settings_root_about_description, isTablet, onPageClick)
                        }
                    }
                }
            }
        }
    }
    settingsFooterContent(isTablet = isTablet)
    // MugiVerse: the footer and the last row scroll fully clear of the dock (Handoff-2 p.16 / p.19 / p.20)
    item(key = "mugi-dock-clearance") { if (com.nuvio.app.mugi.mugiOn()) Spacer(Modifier.height(mugiDockClearance())) }
}

@Composable
private fun MugiSettingsTitle(group: MugiSettingsGroup?, onSearchClick: (() -> Unit)?, headerInScreen: Boolean) {
    // Modern: the screen header shows the page title (and Back when a group is open, search only
    // on the Settings home), so no second title row is drawn here.
    if (com.nuvio.app.mugi.MugiAppStyle.modern && (group == null || headerInScreen)) return
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (group != null) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Back to Settings") { MugiSettingsNav.group.value = null },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MugiSettingsColors.Accent)
            }
        }
        if (com.nuvio.app.mugi.MugiAppStyle.modern && group == null) {
            Spacer(Modifier.weight(1f))
        } else Text(
            group?.title ?: "Settings",
            color = if (com.nuvio.app.mugi.MugiAppStyle.modern) MugiSettingsColors.Text else MugiSettingsColors.Gold,
            fontSize = if (group == null) 28.sp else 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        // Settings search only on the Settings home, not inside an open group
        if (onSearchClick != null && group == null) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MugiSettingsColors.Card)
                    .clickable(onClickLabel = "Search settings") {
                        MugiSettingsNav.group.value = null
                        onSearchClick()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "Search settings", tint = MugiSettingsColors.Accent, modifier = Modifier.size(24.dp))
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
            .then(
                // Modern: the shared smoked glass (same as Library settings); Voyage keeps its card
                if (com.nuvio.app.mugi.MugiAppStyle.modern) Modifier.mugiGlassPanel(shape)
                else Modifier.clip(shape).background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(MugiSettingsColors.Card.copy(alpha = 0.96f), MugiSettingsColors.Card.copy(alpha = 0.86f)),
                    ),
                ).border(1.dp, MugiSettingsColors.Accent.copy(alpha = 0.12f), shape),
            ),
        content = content,
    )
}

@Composable
private fun MugiDivider() {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp).height(1.dp).background(MugiSettingsColors.Text.copy(alpha = 0.08f)),
    )
}

@Composable
private fun MugiSettingsRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    iconTint: androidx.compose.ui.graphics.Color = MugiSettingsColors.Accent,
    /** A small count bubble before the chevron (0 = none). */
    count: Int = 0,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .mugiPress(title, onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, color = MugiSettingsColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MugiSettingsColors.Secondary, fontSize = 13.5.sp)
        }
        if (count > 0) {
            Box(
                Modifier.padding(end = 6.dp).heightIn(min = 22.dp).widthIn(min = 22.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp))
                    .background(com.nuvio.app.mugi.MugiFold.Cyan)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (count > 99) "99+" else count.toString(), color = androidx.compose.ui.graphics.Color(0xFF04121A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiSettingsColors.Accent, modifier = Modifier.size(24.dp))
    }
}


/** Profile hub header: avatar, name and Switch / manage profiles (when profiles are available). */
@Composable
private fun MugiProfileCard(onSwitchProfileClick: (() -> Unit)?) {
    val state by com.nuvio.app.features.profiles.ProfileRepository.state.collectAsStateWithLifecycle()
    val profile = state.activeProfile
    // MugiVerse local profiles (on this phone) take over the card when available
    val local = remember {
        val lp = com.nuvio.app.mugi.MugiLocalProfiles
        val id = lp.activeId?.invoke()
        lp.list?.invoke()?.firstOrNull { it.id == id }
    }
    val name = local?.name ?: profile?.name?.takeIf { it.isNotBlank() } ?: "You"
    val color = local?.let { com.nuvio.app.features.profiles.parseHexColor(it.colorHex) }
        ?: profile?.let { com.nuvio.app.features.profiles.parseHexColor(it.avatarColorHex) } ?: MugiSettingsColors.Gold
    val onSwitch: (() -> Unit)? = com.nuvio.app.mugi.MugiLocalProfiles.showChooser ?: onSwitchProfileClick
    MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(52.dp).clip(CircleShape).background(color.copy(alpha = 0.9f))
                    // clear glass rim on the avatar (Modern)
                    .then(if (com.nuvio.app.mugi.MugiAppStyle.modern) Modifier.mugiGlassCover(true, 26.dp) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), color = androidx.compose.ui.graphics.Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(name, color = MugiSettingsColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    if (local?.isKids == true) "Kids profile · Safe Browse on" else "Your profile",
                    color = MugiSettingsColors.Secondary, fontSize = 13.sp, maxLines = 1,
                )
            }
            if (onSwitch != null) {
                val modernBtn = com.nuvio.app.mugi.MugiAppStyle.modern
                Text(
                    if (modernBtn) "⇄  Switch" else "Switch",
                    color = if (modernBtn) MugiSettingsColors.Text else MugiSettingsColors.Accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        // Modern: smoked-glass button; Voyage: accent outline
                        .then(
                            if (modernBtn) Modifier.mugiGlassPanel(RoundedCornerShape(16.dp))
                            else Modifier.clip(RoundedCornerShape(24.dp)).border(1.5.dp, MugiSettingsColors.Accent, RoundedCornerShape(24.dp)),
                        )
                        .clickable(onClickLabel = "Switch or manage profiles", onClick = onSwitch)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}


/** Which Modern group pages use the p.18–21 layout (all of them since ROUND 10b, Privacy & Safety included). */
internal object MugiGroupPages {
    fun modernPage(@Suppress("UNUSED_PARAMETER") g: MugiSettingsGroup): Boolean = true
}

/** p.19 list rows: outline icon, title, readable secondary line, chevron; full-width dividers; no card. */
@Composable
private fun MugiListRow(title: String, subtitle: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).mugiPress(title, onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MugiSettingsColors.Text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, color = MugiSettingsColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = MugiSettingsColors.Secondary, fontSize = 13.sp, maxLines = 2)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiSettingsColors.Text, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun MugiListDivider() {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(MugiSettingsColors.Text.copy(alpha = 0.10f)))
}

/**
 * Design handoff p.18–21, Modern group pages. Same routes and values as before; only the layout changes:
 * Account & Profiles = PROFILE label + Account / Switch Profile cards (p.18); Appearance & Layout = APP STYLE tiles,
 * ACCENT COLOUR swatches, then Appearance / Layout / Appearance & Motion cards (p.18), then Open on start and Streaming
 * services (p.20 keeps them); Sources & Extensions, Playback, Library & Tracking, Notifications, Advanced, About = flat
 * rows with dividers (p.19). The screen draws the one Back/title header; the list keeps its bottom inset.
 */
@Composable
private fun MugiModernGroupPage(
    group: MugiSettingsGroup,
    isTablet: Boolean,
    onPageClick: (SettingsPage) -> Unit,
    onSwitchProfileClick: (() -> Unit)?,
) {
    val kids = com.nuvio.app.core.storage.MugiLocalProfileGate.isKids
    when (group) {
        MugiSettingsGroup.AccountProfiles -> {
            MugiSectionLabel("PROFILE")
            if (!kids) MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                MugiSettingsRow("Account", "Account and sync status", Icons.Outlined.ManageAccounts, onClick = { onPageClick(SettingsPage.Account) })
            }
            val onSwitch: (() -> Unit)? = com.nuvio.app.mugi.MugiLocalProfiles.showChooser ?: onSwitchProfileClick
            if (onSwitch != null) MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                MugiSettingsRow("Switch Profile", "Change to a different profile", Icons.Default.People, onClick = onSwitch)
            }
        }
        MugiSettingsGroup.AppearanceLayout -> {
            if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                MugiSectionLabel("APP STYLE")
                Text("Choose the look and feel of MugiVerse.", color = MugiSettingsColors.Text, fontSize = 14.sp, modifier = Modifier.padding(start = 24.dp, bottom = 4.dp))
                AppStyleRow()
                MugiAccentPicker()
            }
            MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                MugiSettingsRow("Appearance", "Themes, app icon, and language", Icons.Outlined.Brush, onClick = { onPageClick(SettingsPage.Appearance) })
            }
            MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                MugiSettingsRow("Layout", "Home, cards, details, streams, and navigation", Icons.Outlined.VideoLibrary, onClick = { onPageClick(SettingsPage.Layout) })
            }
            // Appearance & Motion (animations, haptics, sound and decoration): its own existing entry
            com.nuvio.app.voyage.AppearanceSettingsEntry()
            if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                StartupInlineRow()
                StreamingServicesRow()
            }
        }
        MugiSettingsGroup.PrivacySafety -> MugiModernPrivacy()
        MugiSettingsGroup.SourcesExtensions -> if (!kids) {
            if (com.nuvio.app.readmode.FenrirSources.openReadExtensions != null) {
                val total = rememberInstalledSourceCount()
                MugiListRow(
                    "Sources",
                    "Stremio · Aniyomi · CloudStream · Manga · Novel" + if (total > 0) " · $total installed" else "",
                    Icons.Outlined.Layers,
                ) { com.nuvio.app.readmode.FenrirSourcesHub.open() }
                MugiListDivider()
            }
            MugiListRow("Content & Discovery", "Manage addons and discovery sources", Icons.Outlined.Explore) { onPageClick(SettingsPage.ContentDiscovery) }
            MugiListDivider()
        }
        MugiSettingsGroup.PlaybackReading -> {
            val rows = listOf(
                Triple("Player interface", "Player and reader preferences", SettingsPage.PlaybackInterface),
                Triple("Audio", "Audio tracks, language, and output", SettingsPage.PlaybackAudio),
                Triple("Subtitles", "Subtitle tracks, style, and sync", SettingsPage.PlaybackSubtitles),
                Triple("Video", "Video quality, codecs, and playback", SettingsPage.PlaybackVideo),
                Triple("Buffer and cache", "Buffer size, cache storage, and cleanup", SettingsPage.PlaybackBuffer),
                Triple("P2P streaming", "Peer-to-peer streaming options", SettingsPage.PlaybackP2p),
            )
            val icons = listOf(Icons.Outlined.PlayCircle, Icons.Outlined.Tune, Icons.Outlined.Info, Icons.Outlined.VideoLibrary, Icons.Outlined.Layers, Icons.Outlined.Explore)
            rows.forEachIndexed { i, (t, d, page) ->
                MugiListRow(t, d, icons[i]) { onPageClick(page) }
                MugiListDivider()
            }
            // the rest of the existing Playback page (player choice, stream selection, up next, skip segments)
            MugiListRow("More playback settings", "Player, stream selection, up next and skipping", Icons.Outlined.Settings) { onPageClick(SettingsPage.Playback) }
            MugiListDivider()
        }
        MugiSettingsGroup.LibraryTracking -> if (!kids) {
            MugiListRow("Trackers", "Watching, reading and self-hosted trackers · Library Source · Watch Progress", Icons.Outlined.Layers) { onPageClick(SettingsPage.TraktAuthentication) }
            MugiListDivider()
            MugiListRow(stringResource(SettingsPage.Integrations.titleRes), stringResource(Res.string.compose_settings_root_integrations_description), Icons.Outlined.Tune) { onPageClick(SettingsPage.Integrations) }
            MugiListDivider()
        }
        MugiSettingsGroup.Notifications -> {
            MugiListRow(stringResource(SettingsPage.Notifications.titleRes), stringResource(Res.string.compose_settings_root_notifications_description), Icons.Outlined.Notifications) { onPageClick(SettingsPage.Notifications) }
            MugiListDivider()
        }
        MugiSettingsGroup.Advanced -> {
            // the switches (Remember Last Profile, Sentry Crash Reports) and Clear Continue Watching Cache live on the
            // existing Advanced page, which keeps their state and behaviour
            // p.19: the switches and the cache action right here (same state and behaviour as the Advanced page)
            MugiAdvancedInline(isTablet)
        }
        MugiSettingsGroup.About -> {
            MugiListRow(stringResource(SettingsPage.About.titleRes), stringResource(Res.string.compose_settings_root_about_description), Icons.Outlined.Info) { onPageClick(SettingsPage.About) }
            MugiListDivider()
        }
    }
    Spacer(Modifier.height(16.dp))
}

/**
 * Handoff-2 p.18, Privacy & Safety (Modern): Profiles & PINs (the existing section, owner PIN unchanged), then the
 * existing reading-privacy settings as list cards (Keep my reading private, Ask to unlock) and Captain's Log. The
 * switches go through ReadingPrivacy.update, so turning protection down still asks for fingerprint / PIN first.
 */
@Composable
private fun MugiModernPrivacy() {
    com.nuvio.app.mugi.MugiSafeBrowseSection(
        cardColor = MugiSettingsColors.Card,
        textColor = MugiSettingsColors.Text,
        secondaryColor = MugiSettingsColors.Secondary,
        accent = MugiSettingsColors.Accent,
    )
    androidx.compose.runtime.LaunchedEffect(Unit) { com.nuvio.app.voyage.ReadingPrivacy.ensureLoaded() }
    val privacy by com.nuvio.app.voyage.ReadingPrivacy.state.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    fun change(next: com.nuvio.app.voyage.ReadingPrivacySettings) {
        scope.launch { error = com.nuvio.app.voyage.ReadingPrivacy.update(next) }
    }
    MugiPrivacySwitch(
        "Keep my reading private",
        "Hide books from Continue, Surprise Me and Captain's Log outside Read mode.",
        Icons.AutoMirrored.Outlined.MenuBook,
        privacy.settings.keepReadingPrivate,
    ) { change(privacy.settings.copy(keepReadingPrivate = it)) }
    MugiPrivacySwitch(
        "Ask to unlock",
        "Require fingerprint, PIN or pattern before showing private reading again.",
        Icons.Outlined.Key,
        privacy.settings.requireAuthentication,
    ) { change(privacy.settings.copy(requireAuthentication = it)) }
    error?.let { Text(it, color = androidx.compose.ui.graphics.Color(0xFFF2B8A8), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
    Spacer(Modifier.height(8.dp))
    MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        MugiSettingsRow(
            "Captain's Log",
            if (privacy.canShowReading(com.nuvio.app.voyage.PrivacySurface.WATCH)) "Watching and reading" else "Watching only",
            Icons.AutoMirrored.Outlined.MenuBook,
            onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.LOG) },
        )
    }
}

@Composable
private fun MugiPrivacySwitch(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .clickable(role = androidx.compose.ui.semantics.Role.Switch, onClickLabel = title) { onChange(!checked) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MugiSettingsColors.Text, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = MugiSettingsColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = MugiSettingsColors.Secondary, fontSize = 13.sp)
            }
            androidx.compose.material3.Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = androidx.compose.material3.SwitchDefaults.colors(
                    checkedThumbColor = androidx.compose.ui.graphics.Color(0xFF1A0A33),
                    checkedTrackColor = com.nuvio.app.mugi.MugiAether.Accent,
                ),
            )
        }
    }
}

/** MugiVerse style: Modern (smooth gold hat, matte compass) or Voyage (woven hat, antique brass). */


/** PERSONAL / MEDIA / GENERAL, in the accent colour. */
@Composable
private fun MugiSectionLabel(label: String) {
    Text(
        label,
        color = MugiSettingsColors.Accent,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 24.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** Accent colour: light blue by default; pick another (dark text on light colours) or reset. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MugiAccentPicker() {
    val settings by com.nuvio.app.mugi.MugiMotion.settings.collectAsStateWithLifecycle()
    val current = com.nuvio.app.mugi.MugiAccent.of(settings)
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        // p.18: "ACCENT COLOUR" label, a row of round swatches with their names; the chosen one ringed
        MugiSectionLabel("ACCENT COLOUR")
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
        ) {
            com.nuvio.app.mugi.MugiAccent.choices.forEach { (name, hex) ->
                val chosen = settings.accentHex == hex
                val swatch = com.nuvio.app.mugi.MugiAccent.of(settings.copy(accentHex = hex))
                androidx.compose.foundation.layout.Column(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Use $name accent") { com.nuvio.app.mugi.MugiAccent.set(hex) }
                        .semantics { selected = chosen }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .then(if (chosen) Modifier.border(2.dp, MugiSettingsColors.Text, CircleShape) else Modifier)
                            .padding(if (chosen) 3.dp else 0.dp).clip(CircleShape).background(swatch),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(name, color = MugiSettingsColors.Text, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        return
    }
    MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) {
            Text("Accent colour", color = MugiSettingsColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Buttons, icons, links and section labels", color = MugiSettingsColors.Secondary, fontSize = 13.5.sp)
            androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                com.nuvio.app.mugi.MugiAccent.choices.forEach { (name, hex) ->
                    val chosen = settings.accentHex == hex
                    val swatch = com.nuvio.app.mugi.MugiAccent.of(settings.copy(accentHex = hex))
                    Row(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (chosen) swatch else MugiSettingsColors.Text.copy(alpha = 0.06f))
                            .clickable(onClickLabel = "Use $name accent") { com.nuvio.app.mugi.MugiAccent.set(hex) }
                            .semantics { selected = chosen }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.layout.Box(Modifier.size(16.dp).clip(CircleShape).background(swatch))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (chosen) "✓ $name" else name,
                            color = if (chosen) androidx.compose.ui.graphics.Color(0xFF0F0A1A) else MugiSettingsColors.Text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            if (settings.accentHex != null) {
                Text(
                    "Reset to theme default",
                    color = current,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(onClickLabel = "Reset accent colour") { com.nuvio.app.mugi.MugiAccent.set(null) }
                        .padding(horizontal = 8.dp, vertical = 14.dp),
                )
            }
        }
    }
}


/** App Style: Modern (clean) or Voyage (pirate artwork). App-wide; only the look changes. */
@Composable
private fun AppStyleRow() {
    val style = com.nuvio.app.mugi.MugiAppStyle.style
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        // Modern: heading and description first, Modern and Voyage beneath (nothing overlaps); same as the Library's
        AppStyleTiles()
        return
    }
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
                val locked = s == com.nuvio.app.mugi.AppStyle.VOYAGE && com.nuvio.app.mugi.MugiAppStyle.voyageLocked
                androidx.compose.material3.FilterChip(
                    selected = style == s,
                    enabled = !locked,
                    onClick = { com.nuvio.app.mugi.MugiAppStyle.set(s) },
                    leadingIcon = if (locked) ({ Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                    label = { Text(if (locked) "Voyage · Coming soon" else s.title) },
                    modifier = Modifier.heightIn(min = 48.dp).then(if (locked) Modifier.semantics { stateDescription = "Locked, coming soon" } else Modifier),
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
            .clip(shape).background(com.nuvio.app.mugi.MugiGlass.Smoke)
            .border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, shape),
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
                val locked = s == com.nuvio.app.mugi.AppStyle.VOYAGE && com.nuvio.app.mugi.MugiAppStyle.voyageLocked
                if (locked) {
                    // Voyage stays visible but can't be chosen until Modern is approved
                    Row(
                        Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp)
                            .semantics(mergeDescendants = true) { contentDescription = "Voyage, locked, coming soon" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = com.nuvio.app.mugi.MugiModern.Muted, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(s.title, color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Coming soon", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(com.nuvio.app.mugi.MugiGlass.Smoke)
                                .border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    return@forEach
                }
                Text(
                    (if (on) "✓ " else "") + s.title,
                    color = if (on) androidx.compose.ui.graphics.Color(0xFF1A0A33) else com.nuvio.app.mugi.MugiModern.Text,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                        .background(if (on) com.nuvio.app.mugi.MugiMode.WATCH.accent else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(onClickLabel = s.title) { com.nuvio.app.mugi.MugiAppStyle.set(s) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
    // Modern is the primary design; Voyage's redesign is in progress (its look and settings are kept)
    Text(
        if (com.nuvio.app.mugi.MugiAppStyle.voyageLocked) "Modern is the active theme while Voyage is being finished" else "Voyage redesign is under construction",
        color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 12.sp,
        modifier = Modifier.padding(start = 20.dp, top = 2.dp, bottom = 6.dp),
    )
    StartupInlineRow()
    StreamingServicesRow()
}

/** Open on start: Last used | Cinema | Library (Library opens through its own lock). */
@Composable
private fun StartupInlineRow() {
    val start = com.nuvio.app.mugi.MugiStartup.value
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        // p.20: one left inset for every label on this screen (no icon gutter), switches at one right inset
        Text("Open on start", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Row(
            Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50))
                .border(1.dp, com.nuvio.app.mugi.MugiModern.Border, RoundedCornerShape(50)),
        ) {
            com.nuvio.app.mugi.MugiStartup.Start.entries.forEach { s ->
                val on = start == s
                Text(
                    (if (on) "✓ " else "") + s.title,
                    color = if (on) androidx.compose.ui.graphics.Color(0xFF1A0A33) else com.nuvio.app.mugi.MugiModern.Text,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                        .background(if (on) com.nuvio.app.mugi.MugiAether.Accent else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(onClickLabel = "Open on start: ${s.title}") { com.nuvio.app.mugi.MugiStartup.set(s) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        Text(
            "Library opens behind its lock. The Secret Library never opens on its own.",
            color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    MugiP20Divider()
}

/** p.20: a thin divider between the settings on this screen, on the same left and right insets. */
@Composable
private fun MugiP20Divider() {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(1.dp)
            .background(com.nuvio.app.mugi.MugiModern.Text.copy(alpha = 0.10f)),
    )
}

/** Settings: your country and streaming services (the same sheet as Cinema's filter bar). */
@Composable
private fun StreamingServicesRow() {
    var open by remember { mutableStateOf(false) }
    val picked by com.nuvio.app.mugi.MugiServices.selected.collectAsState()
    val known by com.nuvio.app.mugi.MugiServices.known.collectAsState()
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Choose streaming services") { open = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text("Streaming services", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                com.nuvio.app.mugi.MugiServices.region() + " · " +
                    (if (picked.isEmpty()) "All services" else picked.mapNotNull { known[it]?.name }.joinToString(", ").ifBlank { "${picked.size} picked" }),
                color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 12.sp, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
    MugiP20Divider()
    val alerts by com.nuvio.app.features.notifications.MugiServiceAlerts.enabled.collectAsState()
    val alertScope = androidx.compose.runtime.rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Now streaming alerts") {
            if (alerts) com.nuvio.app.features.notifications.MugiServiceAlerts.setEnabled(false)
            else alertScope.launch { com.nuvio.app.features.notifications.MugiServiceAlerts.enable() }
        }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Now streaming alerts", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Alert me when a title in My List starts streaming on my services.",
                color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 12.sp,
            )
        }
        androidx.compose.material3.Switch(
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = androidx.compose.ui.graphics.Color(0xFF1A0A33),
                checkedTrackColor = com.nuvio.app.mugi.MugiAether.Accent,
            ),
            checked = alerts,
            onCheckedChange = { on ->
                if (!on) com.nuvio.app.features.notifications.MugiServiceAlerts.setEnabled(false)
                else alertScope.launch { com.nuvio.app.features.notifications.MugiServiceAlerts.enable() }
            },
        )
    }
    MugiP20Divider()
    // Atlas expansion: Rediscover shelf and Media DNA switches (their rows already use the 16 dp insets)
    com.nuvio.app.features.atlas.expansion.AtlasExpansionSettings()
    if (open) com.nuvio.app.mugi.MugiServices.Sheet(onDismiss = { open = false })
}

/** App style (Modern): heading, description, then Modern / Voyage tiles. Voyage locked with Coming soon. */
@Composable
private fun AppStyleTiles() {
    val style = com.nuvio.app.mugi.MugiAppStyle.style
    val ice = com.nuvio.app.mugi.MugiAether.Accent
    val ink = androidx.compose.ui.graphics.Color(0xFF1A0A33)
    val text = com.nuvio.app.mugi.MugiModern.Text
    val muted = com.nuvio.app.mugi.MugiModern.Muted
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
        Text("App style", color = text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp).semantics { heading() })
        Text("Choose the look and feel of MugiVerse.", color = muted, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            com.nuvio.app.mugi.AppStyle.entries.forEach { s ->
                val on = style == s
                val locked = s == com.nuvio.app.mugi.AppStyle.VOYAGE && com.nuvio.app.mugi.MugiAppStyle.voyageLocked
                val tile = RoundedCornerShape(16.dp)
                androidx.compose.foundation.layout.Box(
                    Modifier.weight(1f).heightIn(min = 96.dp)
                        .then(if (on) Modifier.clip(tile).background(ice) else Modifier.mugiGlassPanel(tile))
                        .clickable(enabled = !locked && !on, onClickLabel = s.title) { com.nuvio.app.mugi.MugiAppStyle.set(s) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (locked) "Voyage, locked, coming soon" else s.title + if (on) ", selected" else ""
                        }
                        .padding(10.dp),
                ) {
                    if (on) androidx.compose.foundation.layout.Box(
                        Modifier.align(Alignment.TopEnd).size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ink),
                        contentAlignment = Alignment.Center,
                    ) { Text("✓", color = ice, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    if (locked) Icon(Icons.Outlined.Lock, contentDescription = null, tint = muted, modifier = Modifier.align(Alignment.TopEnd).size(18.dp))
                    androidx.compose.foundation.layout.Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (s == com.nuvio.app.mugi.AppStyle.VOYAGE) Icons.Outlined.Explore else Icons.Outlined.Layers, contentDescription = null,
                            tint = if (on) ink else if (locked) muted else text, modifier = Modifier.size(28.dp),
                        )
                        Text(s.title, color = if (on) ink else if (locked) muted else text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (locked) Text("Coming soon", color = muted, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}


/** Room under the last Settings row: the dock's measured height (100 dp until it has been laid out) + 16 dp. */
@Composable
internal fun mugiDockClearance(): androidx.compose.ui.unit.Dp =
    (com.nuvio.app.mugi.MugiBarSpace.height.value.takeIf { it > 0.dp } ?: 100.dp) + 16.dp
