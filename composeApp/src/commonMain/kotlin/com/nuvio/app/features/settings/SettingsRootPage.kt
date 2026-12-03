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
    PrivacySafety("Privacy & Safety", "Family controls and content filters", Icons.Outlined.Shield, MugiSettingsSection.Personal),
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
    private val modern get() = com.nuvio.app.mugi.MugiLookChoice.isModern()
    // Modern: graphite; Voyage: ocean navy (palette.json). Gold only for decorative things.
    val Card get() = if (modern) androidx.compose.ui.graphics.Color(0xFF191D23) else androidx.compose.ui.graphics.Color(0xFF0C2639)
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
) {
    item(key = "mugi-settings-title") {
        MugiSettingsTitle(group, onSearchClick)
    }
    if (group == null) {
        item(key = "mugi-profile-card") { MugiProfileCard(onSwitchProfileClick) }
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
                when (group) {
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
                            // One choice, two looks: Modern or Pirate
                            if (com.nuvio.app.mugi.MugiStyle.isAvailable) {
                                MugiLookRow(isTablet = isTablet)
                                SettingsGroupDivider(isTablet = isTablet)
                            }
                            SettingsPageRow(SettingsPage.Appearance, Res.string.settings_appearance_description, isTablet, onPageClick)
                            SettingsGroupDivider(isTablet = isTablet)
                            SettingsPageRow(SettingsPage.Layout, Res.string.compose_settings_root_layout_description, isTablet, onPageClick)
                        }
                        if (com.nuvio.app.mugi.MugiStyle.isAvailable) MugiAccentPicker()
                        // animation, haptics, sound and decorations
                        com.nuvio.app.voyage.AppearanceSettingsEntry()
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
}

@Composable
private fun MugiSettingsTitle(group: MugiSettingsGroup?, onSearchClick: (() -> Unit)?) {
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
        Text(
            group?.title ?: "Settings",
            color = MugiSettingsColors.Text,
            fontSize = if (group == null) 28.sp else 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (onSearchClick != null) {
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
            .clip(shape)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(MugiSettingsColors.Card.copy(alpha = 0.96f), MugiSettingsColors.Card.copy(alpha = 0.86f)),
                ),
            )
            .border(1.dp, MugiSettingsColors.Accent.copy(alpha = 0.12f), shape),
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
                Modifier.size(52.dp).clip(CircleShape).background(color.copy(alpha = 0.9f)),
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
                Text(
                    "Switch",
                    color = MugiSettingsColors.Accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.5.dp, MugiSettingsColors.Accent, RoundedCornerShape(24.dp))
                        .clickable(onClickLabel = "Switch or manage profiles", onClick = onSwitch)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}


/** MugiVerse style: Modern (smooth gold hat, matte compass) or Voyage (woven hat, antique brass). */
@Composable
private fun MugiLookRow(isTablet: Boolean) {
    val look by com.nuvio.app.mugi.MugiLookChoice.current
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Look", color = MugiSettingsColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(
            if (look == com.nuvio.app.mugi.MugiLook.MODERN) "Modern: black screens, plain headings, dark bar" else "Pirate: navy sea, gold lettering, woven hat and brass compass",
            color = MugiSettingsColors.Secondary,
            fontSize = 13.sp,
        )
        androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            listOf(com.nuvio.app.mugi.MugiLook.MODERN to "Modern", com.nuvio.app.mugi.MugiLook.VOYAGE to "Pirate").forEach { (value, label) ->
                val selected = look == value
                Text(
                    label,
                    color = if (selected) androidx.compose.ui.graphics.Color(0xFF101114) else MugiSettingsColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (selected) MugiSettingsColors.Accent else androidx.compose.ui.graphics.Color.Transparent)
                        .border(1.5.dp, MugiSettingsColors.Accent, RoundedCornerShape(24.dp))
                        .clickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClickLabel = "Use the $label look") {
                            com.nuvio.app.mugi.MugiLookChoice.set(value)
                        }
                        .padding(vertical = 13.dp),
                )
            }
        }
    }
}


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
                            color = if (chosen) androidx.compose.ui.graphics.Color(0xFF0D0F12) else MugiSettingsColors.Text,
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
