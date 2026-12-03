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
    val Card = androidx.compose.ui.graphics.Color(0xFF102630)
    val Gold = androidx.compose.ui.graphics.Color(0xFFD9B56E)
    val Text = androidx.compose.ui.graphics.Color(0xFFF4E5C7)
    val Secondary = androidx.compose.ui.graphics.Color(0xFFA9AAA5)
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
        // Profile hub: who's using the app, switch/manage, then App Settings
        item(key = "mugi-profile-card") { MugiProfileCard(onSwitchProfileClick) }
        item(key = "mugi-captains-log") { com.nuvio.app.voyage.CaptainsLogCard() }
        if (onWatchPartyClick != null) {
            item(key = "mugi-watch-party") {
                MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                    MugiSettingsRow(
                        title = stringResource(Res.string.party_title),
                        subtitle = "Watch together with friends",
                        icon = Icons.Rounded.Groups,
                        iconTint = MugiSettingsColors.WatchRed,
                        onClick = onWatchPartyClick,
                        dividerBeforeText = true,
                    )
                }
            }
        }
        item(key = "mugi-app-settings-heading") {
            Text(
                "App Settings",
                color = MugiSettingsColors.Gold,
                fontSize = 18.sp,
                fontFamily = com.nuvio.app.mugi.MugiPlayfair,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp),
            )
        }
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
                                MugiLookRow(isTablet = isTablet)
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
        Text(
            group?.title ?: "Profile",
            color = MugiSettingsColors.Gold,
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


/** Profile hub header: avatar, name and Switch / manage profiles (when profiles are available). */
@Composable
private fun MugiProfileCard(onSwitchProfileClick: (() -> Unit)?) {
    val state by com.nuvio.app.features.profiles.ProfileRepository.state.collectAsStateWithLifecycle()
    val profile = state.activeProfile
    val name = profile?.name?.takeIf { it.isNotBlank() } ?: "You"
    val color = profile?.let { com.nuvio.app.features.profiles.parseHexColor(it.avatarColorHex) } ?: MugiSettingsColors.Gold
    MugiCard(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(52.dp).clip(CircleShape).background(color.copy(alpha = 0.85f)).border(1.5.dp, MugiSettingsColors.Gold, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), color = androidx.compose.ui.graphics.Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(name, color = MugiSettingsColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    if (state.profiles.size > 1) "${state.profiles.size} profiles on this device" else "Your profile",
                    color = MugiSettingsColors.Secondary, fontSize = 13.sp, maxLines = 1,
                )
            }
            if (onSwitchProfileClick != null) {
                Text(
                    "Switch",
                    color = MugiSettingsColors.Gold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, MugiSettingsColors.Gold.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                        .clickable(onClickLabel = "Switch or manage profiles", onClick = onSwitchProfileClick)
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
    SettingsSwitchRow(
        title = "Modern style",
        description = if (look == com.nuvio.app.mugi.MugiLook.MODERN) "Smooth gold hat and matte compass" else "Off: Voyage (woven straw hat and brass compass)",
        checked = look == com.nuvio.app.mugi.MugiLook.MODERN,
        isTablet = isTablet,
        onCheckedChange = { on -> com.nuvio.app.mugi.MugiLookChoice.set(if (on) com.nuvio.app.mugi.MugiLook.MODERN else com.nuvio.app.mugi.MugiLook.VOYAGE) },
    )
}
