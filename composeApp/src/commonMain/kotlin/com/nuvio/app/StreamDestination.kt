package com.nuvio.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.debrid.toastMessage
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.p2p.P2pConsentDialog
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.player.PlayerLaunch
import com.nuvio.app.features.player.PlayerLaunchStore
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.player.SubtitleRequestExtras
import com.nuvio.app.features.player.resolveContentLanguage
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import com.nuvio.app.features.player.sanitizePlaybackResponseHeaders
import com.nuvio.app.features.servers.ServerPlayback
import com.nuvio.app.features.servers.serverPlaybackMessage
import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamLaunchStore
import com.nuvio.app.features.streams.StreamLinkCacheRepository
import com.nuvio.app.features.streams.StreamsRepository
import com.nuvio.app.features.streams.StreamsScreen
import com.nuvio.app.features.streams.shouldShowAutoPlayLoading
import com.nuvio.app.features.streams.shouldUseLandscapeAutoPlayLoading
import com.nuvio.app.features.streams.StreamsUiState
import com.nuvio.app.features.streams.YouTubeStreamResolver
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.navigation.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.getString
import androidx.compose.runtime.CompositionLocalProvider
import com.nuvio.app.features.party.PartyRepository
import com.nuvio.app.features.party.matches
import com.nuvio.app.features.party.partyMediaKey
import com.nuvio.app.features.streams.LocalSharedStream
import com.nuvio.app.features.streams.LocalStreamHighlight
import com.nuvio.app.features.streams.SharedStream

private data class PendingP2pStreamOpen(
    val stream: StreamItem,
    val resumePositionMs: Long?,
    val resumeProgressFraction: Float?,
    val forceExternal: Boolean,
    val forceInternal: Boolean,
    val isAutoPlay: Boolean,
)

@Composable
internal fun StreamDestination(
    route: StreamRoute,
    navController: NuvioNavigator,
    p2pEnabled: Boolean,
    openExternalPlayback: suspend (PlayerLaunch) -> Boolean,
    openExternalStreamUrl: (String) -> Boolean,
    onLandscapeLoadingChanged: (Boolean) -> Unit,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    val launch = remember(route.launchId) {
        StreamLaunchStore.get(route.launchId)
    }
    if (launch == null) {
        LaunchedEffect(route.launchId) {
            onBack()
        }
        return
    }
    val pauseDescription = launch.pauseDescription
    // MugiVerse Friends: joining a party picks your own source by itself, on its own screen
    val partyHook = com.nuvio.app.friends.FriendsBridge.hook
    val partyJoin = remember(route.launchId) {
        com.nuvio.app.friends.FriendsBridge.partyJoin?.takeIf {
            partyHook?.inParty?.value == true && !launch.manualSelection && it.matches(launch.parentMetaId, launch.seasonNumber, launch.episodeNumber) &&
                com.nuvio.app.assistant.AssistantPlayback.claim(launch.videoId, launch.parentMetaId, launch.seasonNumber, launch.episodeNumber)?.party == true
        }
    }
    var partyFound by remember(route.launchId) { mutableStateOf<StreamItem?>(null) }
    var partyChoice by remember(route.launchId) { mutableStateOf<com.nuvio.app.friends.PartyJoinView.Choice?>(null) }
    val streamRouteScope = rememberCoroutineScope()
    var autoPlayNavigationStarted by remember(route.launchId) { mutableStateOf(false) }
    var resolvingDebridStream by rememberSaveable(route.launchId) { mutableStateOf(false) }
    var resolvingYouTubeStream by rememberSaveable(route.launchId) { mutableStateOf(false) }
    var preparingServerStream by remember(route.launchId) { mutableStateOf(false) }
    var pendingP2pStreamOpen by remember { mutableStateOf<PendingP2pStreamOpen?>(null) }
    val shouldResolveEpisodeVideoId =
        launch.parentMetaId != null &&
            launch.seasonNumber != null &&
            launch.episodeNumber != null
    var effectiveVideoId by rememberSaveable(
        launch.videoId,
        launch.parentMetaId,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        mutableStateOf(launch.videoId)
    }
    var hasResolvedVideoId by rememberSaveable(
        launch.videoId,
        launch.parentMetaId,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        mutableStateOf(!shouldResolveEpisodeVideoId)
    }

    LaunchedEffect(
        launch.videoId,
        launch.parentMetaId,
        launch.parentMetaType,
        launch.type,
        launch.seasonNumber,
        launch.episodeNumber,
    ) {
        effectiveVideoId = launch.videoId
        if (!shouldResolveEpisodeVideoId) {
            hasResolvedVideoId = true
            return@LaunchedEffect
        }

        hasResolvedVideoId = false
        val metaType = launch.parentMetaType ?: launch.type
        val metaId = launch.parentMetaId ?: return@LaunchedEffect
        val resolvedVideoId = runCatching {
            MetaDetailsRepository.fetch(metaType, metaId)
        }.getOrNull()
            ?.videos
            ?.firstOrNull { video ->
                video.season == launch.seasonNumber &&
                    video.episode == launch.episodeNumber
            }
            ?.id
            ?.takeIf { it.isNotBlank() }

        effectiveVideoId = resolvedVideoId ?: launch.videoId
        hasResolvedVideoId = true
    }

    val playerSettings by remember {
        PlayerSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.uiState
    }.collectAsStateWithLifecycle()

    fun p2pSentinelUrl(infoHash: String, fileIdx: Int?): String =
        "torrent://$infoHash${fileIdx?.let { "?index=$it" }.orEmpty()}"

    fun resolveLaunchContentLanguage(fallbackLanguage: String? = null): String? {
        val meta = MetaDetailsRepository.peek(
            type = launch.parentMetaType ?: launch.type,
            id = launch.parentMetaId ?: effectiveVideoId,
        )
        return resolveContentLanguage(
            language = meta?.language?.takeIf { it.isNotBlank() } ?: fallbackLanguage,
            country = meta?.country,
        )
    }

    suspend fun serverResumePositionMs(stream: StreamItem): Long? {
        if (stream.serverTarget == null || launch.startFromBeginning) return null
        val saved = WatchProgressRepository.progressForVideo(
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
        )
        return ServerPlayback.newerResumePositionMs(stream.playableDirectUrl, saved?.lastUpdatedEpochMs)
    }

    fun openP2pStream(
        stream: StreamItem,
        resolvedResumePositionMs: Long?,
        resolvedResumeProgressFraction: Float?,
        replaceStreamRoute: Boolean,
    ) {
        val infoHash = stream.p2pInfoHash ?: return
        val sentinelUrl = p2pSentinelUrl(infoHash, stream.p2pFileIdx)
        if (playerSettings.streamReuseLastLinkEnabled) {
            val cacheKey = StreamLinkCacheRepository.contentKey(
                type = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId,
                season = launch.seasonNumber,
                episode = launch.episodeNumber,
            )
            StreamLinkCacheRepository.save(
                contentKey = cacheKey,
                url = "",
                streamName = stream.streamLabel,
                addonName = stream.addonName,
                addonId = stream.addonId,
                requestHeaders = emptyMap(),
                responseHeaders = emptyMap(),
                filename = stream.behaviorHints.filename,
                videoHash = stream.behaviorHints.videoHash,
                videoSize = stream.behaviorHints.videoSize,
                infoHash = infoHash,
                fileIdx = stream.p2pFileIdx,
                sources = stream.sources,
                bingeGroup = stream.behaviorHints.bingeGroup,
                contentLanguage = resolveLaunchContentLanguage(),
                addonLogo = stream.addonLogo,
                streamDescription = stream.streamSubtitle,
            )
        }
        val playerLaunch = PlayerLaunch(
            profileId = launch.profileId,
            title = launch.title,
            sourceUrl = sentinelUrl,
            sourceHeaders = emptyMap(),
            sourceResponseHeaders = emptyMap(),
            streamType = stream.streamType,
            logo = launch.logo,
            poster = launch.poster,
            background = launch.background,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
            episodeTitle = launch.episodeTitle,
            episodeThumbnail = launch.episodeThumbnail,
            streamTitle = stream.streamLabel,
            streamSubtitle = stream.streamSubtitle,
            bingeGroup = stream.behaviorHints.bingeGroup,
            pauseDescription = pauseDescription,
            providerName = stream.addonName,
            providerAddonId = stream.addonId,
            contentType = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            parentMetaType = launch.parentMetaType ?: launch.type,
            torrentInfoHash = infoHash,
            torrentFileIdx = stream.p2pFileIdx,
            torrentFilename = stream.behaviorHints.filename,
            torrentTrackers = stream.p2pTrackers,
            subtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints),
            initialPositionMs = resolvedResumePositionMs ?: 0L,
            initialProgressFraction = resolvedResumeProgressFraction,
            contentLanguage = resolveLaunchContentLanguage(),
            sourceFilename = stream.behaviorHints.filename,
            stream = stream,
        )

        autoPlayNavigationStarted = replaceStreamRoute
        val launchId = PlayerLaunchStore.put(playerLaunch)
        StreamsRepository.cancelLoading()
        navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
            if (replaceStreamRoute) {
                popUpTo<StreamRoute> { inclusive = true }
            }
        }
    }

    fun requestOrOpenP2pStream(
        stream: StreamItem,
        resolvedResumePositionMs: Long?,
        resolvedResumeProgressFraction: Float?,
        forceExternal: Boolean,
        forceInternal: Boolean,
        isAutoPlay: Boolean,
    ) {
        if (stream.p2pInfoHash == null) {
            if (isAutoPlay) StreamsRepository.skipAutoPlayStream(stream)
            return
        }
        if (!P2pSettingsRepository.isVisible) {
            if (isAutoPlay) StreamsRepository.skipAutoPlayStream(stream)
            return
        }
        if (!p2pEnabled) {
            pendingP2pStreamOpen = PendingP2pStreamOpen(
                stream = stream,
                resumePositionMs = resolvedResumePositionMs,
                resumeProgressFraction = resolvedResumeProgressFraction,
                forceExternal = forceExternal,
                forceInternal = forceInternal,
                isAutoPlay = isAutoPlay,
            )
            return
        }
        openP2pStream(
            stream = stream,
            resolvedResumePositionMs = resolvedResumePositionMs,
            resolvedResumeProgressFraction = resolvedResumeProgressFraction,
            replaceStreamRoute = isAutoPlay,
        )
    }

    var reuseHandled by rememberSaveable(launch.videoId, effectiveVideoId) { mutableStateOf(false) }
    var reuseNavigated by remember { mutableStateOf(false) }
    LaunchedEffect(effectiveVideoId, hasResolvedVideoId, playerSettings.streamReuseLastLinkEnabled, launch.manualSelection) {
        if (!hasResolvedVideoId) return@LaunchedEffect
        if (reuseHandled) return@LaunchedEffect
        reuseHandled = true
        if (launch.manualSelection || partyJoin != null) return@LaunchedEffect
        if (!playerSettings.streamReuseLastLinkEnabled) return@LaunchedEffect
        val cacheKey = StreamLinkCacheRepository.contentKey(
            type = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId,
            season = launch.seasonNumber,
            episode = launch.episodeNumber,
        )
        val maxAgeMs = playerSettings.streamReuseLastLinkCacheHours * 60L * 60L * 1000L
        val cached = StreamLinkCacheRepository.getValid(cacheKey, maxAgeMs)
        if (cached != null) com.nuvio.app.features.debrid.DebridTurns.freshen()
        val taken = cached != null && com.nuvio.app.features.debrid.DebridTurns.takenBy(
            StreamItem(name = cached.streamName, url = cached.url.ifBlank { null }, infoHash = cached.infoHash, addonName = cached.addonName, addonId = cached.addonId),
        ) != null
        // its service is playing on another device: the list opens instead, with those links greyed out
        if (cached != null && !taken) {
            if (cached.url.isBlank() && !cached.infoHash.isNullOrBlank()) {
                val cachedStream = StreamItem(
                    name = cached.streamName,
                    description = cached.streamDescription,
                    url = null,
                    infoHash = cached.infoHash,
                    fileIdx = cached.fileIdx,
                    sources = cached.sources,
                    addonName = cached.addonName,
                    addonId = cached.addonId,
                    addonLogo = cached.addonLogo,
                    behaviorHints = StreamBehaviorHints(
                        filename = cached.filename,
                        videoSize = cached.videoSize,
                        bingeGroup = cached.bingeGroup,
                    ),
                )
                requestOrOpenP2pStream(
                    stream = cachedStream,
                    resolvedResumePositionMs = launch.resumePositionMs,
                    resolvedResumeProgressFraction = launch.resumeProgressFraction,
                    forceExternal = false,
                    forceInternal = true,
                    isAutoPlay = true,
                )
                reuseNavigated = true
                return@LaunchedEffect
            }
            val playerLaunch = PlayerLaunch(
                profileId = launch.profileId,
                title = launch.title,
                sourceUrl = cached.url,
                sourceHeaders = sanitizePlaybackHeaders(cached.requestHeaders),
                sourceResponseHeaders = sanitizePlaybackResponseHeaders(cached.responseHeaders),
                externalSubtitles = emptyList(),
                streamType = cached.streamType,
                logo = launch.logo,
                poster = launch.poster,
                background = launch.background,
                seasonNumber = launch.seasonNumber,
                episodeNumber = launch.episodeNumber,
                episodeTitle = launch.episodeTitle,
                episodeThumbnail = launch.episodeThumbnail,
                streamTitle = cached.streamName,
                streamSubtitle = cached.streamDescription,
                bingeGroup = cached.bingeGroup,
                pauseDescription = pauseDescription,
                providerName = cached.addonName,
                providerAddonId = cached.addonId,
                contentType = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId ?: effectiveVideoId,
                parentMetaType = launch.parentMetaType ?: launch.type,
                initialPositionMs = launch.resumePositionMs ?: 0L,
                initialProgressFraction = launch.resumeProgressFraction,
                subtitleExtras = SubtitleRequestExtras.from(
                    StreamBehaviorHints(filename = cached.filename, videoHash = cached.videoHash, videoSize = cached.videoSize),
                ),
                contentLanguage = resolveLaunchContentLanguage(cached.contentLanguage),
                sourceFilename = cached.filename,
                stream = StreamItem(
                    name = cached.streamName,
                    description = cached.streamDescription,
                    url = cached.url,
                    infoHash = cached.infoHash,
                    fileIdx = cached.fileIdx,
                    addonName = cached.addonName,
                    addonId = cached.addonId,
                    addonLogo = cached.addonLogo,
                    streamType = cached.streamType,
                    behaviorHints = StreamBehaviorHints(
                        filename = cached.filename,
                        videoSize = cached.videoSize,
                        bingeGroup = cached.bingeGroup,
                    ),
                ),
                sourceFromLinkCache = true,
                sourceAutoSelected = true,
            )
            if (playerSettings.externalPlayerEnabled) {
                openExternalPlayback(playerLaunch)
                StreamsRepository.cancelLoading()
                StreamsRepository.setOverlayVisible(false)
                reuseNavigated = true
                return@LaunchedEffect
            }
            StreamsRepository.clear()
            reuseNavigated = true
            autoPlayNavigationStarted = true
            val launchId = PlayerLaunchStore.put(playerLaunch)
            navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
                popUpTo<StreamRoute> { inclusive = true }
            }
        }
    }

    val streamsUiState by StreamsRepository.uiState.collectAsStateWithLifecycle()
    val expectedStreamsRequestToken = StreamsRepository.requestToken(
        type = launch.type,
        videoId = effectiveVideoId,
        season = launch.seasonNumber,
        episode = launch.episodeNumber,
        manualSelection = launch.manualSelection,
    )
    val showLoadingScreen = autoPlayNavigationStarted || resolvingDebridStream || resolvingYouTubeStream || preparingServerStream || streamsUiState.shouldShowAutoPlayLoading(
        expectedRequestToken = expectedStreamsRequestToken,
        settings = playerSettings,
        manualSelection = launch.manualSelection,
    )
    val useLandscapeLoading = autoPlayNavigationStarted || partyJoin == null && streamsUiState.shouldUseLandscapeAutoPlayLoading(
        expectedRequestToken = expectedStreamsRequestToken,
        settings = playerSettings,
        manualSelection = launch.manualSelection,
    )
    SideEffect { onLandscapeLoadingChanged(useLandscapeLoading) }
    var autoPlayHandled by rememberSaveable(launch.videoId, effectiveVideoId) { mutableStateOf(false) }
    // MugiVerse: while a source is being picked automatically, let the user stop and choose
    // the source themselves, or go to the show page to pick another episode.
    val onChooseSourceInstead: (() -> Unit)? = if (!launch.manualSelection) {
        {
            autoPlayHandled = true
            StreamsRepository.consumeAutoPlay()
            StreamsRepository.cancelLoading()
            val manualLaunchId = StreamLaunchStore.put(launch.copy(manualSelection = true))
            navController.navigate(StreamRoute(launchId = manualLaunchId, title = route.title)) {
                popUpTo<StreamRoute> { inclusive = true }
            }
        }
    } else null
    val onPickEpisodeInstead: (() -> Unit)? = if (!launch.manualSelection && launch.parentMetaId != null && launch.seasonNumber != null) {
        {
            autoPlayHandled = true
            StreamsRepository.consumeAutoPlay()
            StreamsRepository.cancelLoading()
            navController.navigate(
                DetailRoute(
                    type = launch.parentMetaType ?: launch.type,
                    id = launch.parentMetaId,
                    title = launch.title,
                ),
            ) {
                popUpTo<StreamRoute> { inclusive = true }
            }
        }
    } else null
    LaunchedEffect(
        streamsUiState.autoPlayStream,
        streamsUiState.requestToken,
        expectedStreamsRequestToken,
        reuseHandled,
        launch.manualSelection,
    ) {
        if (!reuseHandled) return@LaunchedEffect
        if (launch.manualSelection) return@LaunchedEffect
        if (reuseNavigated) return@LaunchedEffect
        if (autoPlayHandled) return@LaunchedEffect
        if (streamsUiState.requestToken != expectedStreamsRequestToken) return@LaunchedEffect
        val selectedStream = streamsUiState.autoPlayStream ?: return@LaunchedEffect
        var stream = if (selectedStream.needsServerPreparation) {
            StreamsRepository.setOverlayVisible(true, getString(Res.string.player_loading_preparing))
            runCatching { ServerPlayback.prepare(selectedStream) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { error ->
                    if (!StreamsRepository.skipAutoPlayStream(selectedStream)) {
                        NuvioToastController.show(error.serverPlaybackMessage())
                    }
                    return@LaunchedEffect
                }
        } else if (DirectDebridPlaybackResolver.shouldResolveToPlayableStream(selectedStream)) {
            StreamsRepository.setOverlayVisible(true, getString(Res.string.debrid_resolving_stream))
            when (
                val resolved = DirectDebridPlaybackResolver.resolveToPlayableStream(
                    stream = selectedStream,
                    season = launch.seasonNumber,
                    episode = launch.episodeNumber,
                )
            ) {
                is DirectDebridPlayableResult.Success -> resolved.stream
                else -> {
                    val hasNextCandidate = StreamsRepository.skipAutoPlayStream(selectedStream)
                    if (!hasNextCandidate) {
                        resolved.toastMessage()?.let { NuvioToastController.show(it) }
                    }
                    if (!hasNextCandidate && resolved == DirectDebridPlayableResult.Stale) {
                        StreamsRepository.reload(
                            type = launch.type,
                            videoId = effectiveVideoId,
                            parentMetaId = launch.parentMetaId,
                            season = launch.seasonNumber,
                            episode = launch.episodeNumber,
                            manualSelection = launch.manualSelection,
                        )
                    }
                    return@LaunchedEffect
                }
            }
        } else {
            selectedStream
        }
        var sourceUrl = stream.playableDirectUrl
        if (sourceUrl == null && stream.needsLocalDebridResolve && stream.p2pInfoHash != null) {
            autoPlayHandled = true
            requestOrOpenP2pStream(
                stream = stream,
                resolvedResumePositionMs = launch.resumePositionMs,
                resolvedResumeProgressFraction = launch.resumeProgressFraction,
                forceExternal = false,
                forceInternal = true,
                isAutoPlay = true,
            )
            StreamsRepository.consumeAutoPlay()
            return@LaunchedEffect
        }
        if (sourceUrl == null) {
            StreamsRepository.skipAutoPlayStream(selectedStream)
            return@LaunchedEffect
        }
        if (partyJoin != null) {
            partyJoin.picked = stream
            partyJoin.all = streamsUiState.groups.flatMap { it.streams }
            partyJoin.mine = if (partyJoin.same) partyJoin.myBest() ?: selectedStream else selectedStream
            // your own best is picked first; only when the host has another quality, and you have that one too, you choose
            val theirs = partyJoin.theirs()
            if (theirs != null && partyJoin.differs(theirs)) {
                if (partyJoin.ask) {
                    val answer = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    val (a, b) = com.nuvio.app.friends.PartyJoin.qualityOf(selectedStream) to com.nuvio.app.friends.PartyJoin.qualityOf(theirs)
                    partyChoice = com.nuvio.app.friends.PartyJoinView.Choice(
                        mine = com.nuvio.app.friends.PartyJoin.label(a), theirs = com.nuvio.app.friends.PartyJoin.label(b),
                        sharper = PARTY_SHARP.indexOf(a) in 0 until (PARTY_SHARP.indexOf(b).takeIf { it >= 0 } ?: 99), sameCopy = partyJoin.isHostsFile(theirs), onStart = { answer.complete(it) },
                    )
                    partyJoin.same = answer.await()
                    partyChoice = null
                }
                if (partyJoin.same && !com.nuvio.app.friends.PartyJoin.same(selectedStream, theirs)) {
                    val ready = openForParty(theirs, launch.seasonNumber, launch.episodeNumber)
                    val url = ready?.playableDirectUrl
                    if (ready != null && url != null) {
                        stream = ready
                        sourceUrl = url
                        partyJoin.picked = ready
                    } else {
                        partyJoin.same = false
                        NuvioToastController.show("Couldn't open ${partyJoin.host}'s quality. Playing your best.")
                    }
                }
            }
            partyJoin.next = com.nuvio.app.friends.PartyJoin.fallbacks(if (partyJoin.same) theirs ?: selectedStream else selectedStream, streamsUiState.autoPlayCandidates)
            partyFound = stream
            kotlinx.coroutines.delay(1_500)
        }
        autoPlayHandled = true
        val serverResumeMs = serverResumePositionMs(stream)
        if (playerSettings.streamReuseLastLinkEnabled && stream.serverTarget == null) {
            val cacheKey = StreamLinkCacheRepository.contentKey(
                type = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId,
                season = launch.seasonNumber,
                episode = launch.episodeNumber,
            )
            StreamLinkCacheRepository.save(
                contentKey = cacheKey,
                url = sourceUrl,
                streamName = stream.streamLabel,
                addonName = stream.addonName,
                addonId = stream.addonId,
                requestHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
                responseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
                filename = stream.behaviorHints.filename,
                videoHash = stream.behaviorHints.videoHash,
                videoSize = stream.behaviorHints.videoSize,
                infoHash = stream.p2pInfoHash,
                fileIdx = stream.p2pFileIdx,
                bingeGroup = stream.behaviorHints.bingeGroup,
                streamType = stream.streamType,
                contentLanguage = resolveLaunchContentLanguage(),
                addonLogo = stream.addonLogo,
                streamDescription = stream.streamSubtitle,
            )
        }
        val playerLaunch = PlayerLaunch(
            profileId = launch.profileId,
            title = launch.title,
            sourceUrl = sourceUrl,
            sourceHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
            sourceResponseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
            externalSubtitles = stream.externalSubtitles,
            streamType = stream.streamType,
            logo = launch.logo,
            poster = launch.poster,
            background = launch.background,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
            episodeTitle = launch.episodeTitle,
            episodeThumbnail = launch.episodeThumbnail,
            streamTitle = stream.streamLabel,
            streamSubtitle = stream.streamSubtitle,
            bingeGroup = stream.behaviorHints.bingeGroup,
            pauseDescription = pauseDescription,
            providerName = stream.addonName,
            providerAddonId = stream.addonId,
            contentType = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            parentMetaType = launch.parentMetaType ?: launch.type,
            initialPositionMs = partyJoin?.positionMs?.invoke() ?: serverResumeMs ?: launch.resumePositionMs ?: 0L,
            initialProgressFraction = launch.resumeProgressFraction.takeIf { serverResumeMs == null && partyJoin == null },
            subtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints, sourceUrl),
            contentLanguage = resolveLaunchContentLanguage(),
            sourceFilename = stream.behaviorHints.filename,
            stream = stream,
            sourceAutoSelected = true,
        )
        // a party syncs only in the app's own player
        if (playerSettings.externalPlayerEnabled && stream.serverTarget == null && partyJoin == null) {
            openExternalPlayback(playerLaunch)
            StreamsRepository.consumeAutoPlay()
            StreamsRepository.cancelLoading()
            return@LaunchedEffect
        }
        StreamsRepository.consumeAutoPlay()
        StreamsRepository.cancelLoading()
        autoPlayNavigationStarted = true
        val launchId = PlayerLaunchStore.put(playerLaunch)
        navController.navigate(PlayerRoute(launchId = launchId, title = playerLaunch.title)) {
            popUpTo<StreamRoute> { inclusive = true }
        }
    }

    val partyArt: @Composable (Modifier) -> Unit = { m ->
        coil3.compose.AsyncImage(
            model = launch.background ?: launch.poster, contentDescription = null, modifier = m,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
    }
    val leaveParty: () -> Unit = {
        com.nuvio.app.assistant.AssistantPlayback.disarm()
        autoPlayHandled = true
        onBack()
        com.nuvio.app.friends.FriendsBridge.playerLeft(true)
    }
    val pickForParty: () -> Unit = {
        com.nuvio.app.assistant.AssistantPlayback.disarm()
        onChooseSourceInstead?.invoke()
    }
    if (!hasResolvedVideoId && partyJoin != null && partyHook != null) {
        partyHook.JoinScreen(partyJoin, com.nuvio.app.friends.PartyJoinView.Finding(0, 0f), partyArt, leaveParty, pickForParty)
        return
    }
    if (!hasResolvedVideoId) {
        if (showLoadingScreen) {
            StreamLoadingScreen(
                launch = launch,
                state = StreamsUiState(),
                showStatus = playerSettings.showPlayerLoadingStatus,
                resolvingDebridStream = false,
                onBack = onBack,
                onChooseSource = onChooseSourceInstead,
                onPickEpisode = onPickEpisodeInstead,
            )
            return
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            NuvioLoadingIndicator()
        }
        return
    }

    fun openSelectedStream(
        stream: StreamItem,
        resolvedResumePositionMs: Long?,
        resolvedResumeProgressFraction: Float?,
        forceExternal: Boolean,
        forceInternal: Boolean,
        saveForReuse: Boolean = true,
    ) {
        // Fenrir: the host's shared party link plays only in Fenrir's own player and isn't kept for later
        if (PartyRepository.isHostSharedUrl(stream.url) &&
            (forceExternal || !forceInternal || saveForReuse)
        ) {
            openSelectedStream(stream, resolvedResumePositionMs, resolvedResumeProgressFraction, forceExternal = false, forceInternal = true, saveForReuse = false)
            return
        }
        if (stream.needsServerPreparation) {
            if (preparingServerStream) return
            streamRouteScope.launch {
                preparingServerStream = true
                val prepared = runCatching { ServerPlayback.prepare(stream) }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrElse { error ->
                        preparingServerStream = false
                        NuvioToastController.show(error.serverPlaybackMessage())
                        return@launch
                    }
                val serverResumeMs = serverResumePositionMs(prepared)
                preparingServerStream = false
                openSelectedStream(
                    stream = prepared,
                    resolvedResumePositionMs = serverResumeMs ?: resolvedResumePositionMs,
                    resolvedResumeProgressFraction = resolvedResumeProgressFraction.takeIf { serverResumeMs == null },
                    forceExternal = false,
                    forceInternal = true,
                )
            }
            return
        }
        if (DirectDebridPlaybackResolver.shouldResolveToPlayableStream(stream)) {
            if (resolvingDebridStream) return
            streamRouteScope.launch {
                resolvingDebridStream = true
                val resolved = DirectDebridPlaybackResolver.resolveToPlayableStream(
                    stream = stream,
                    season = launch.seasonNumber,
                    episode = launch.episodeNumber,
                )
                resolvingDebridStream = false
                when (resolved) {
                    is DirectDebridPlayableResult.Success -> openSelectedStream(
                        stream = resolved.stream,
                        resolvedResumePositionMs = resolvedResumePositionMs,
                        resolvedResumeProgressFraction = resolvedResumeProgressFraction,
                        forceExternal = forceExternal,
                        forceInternal = forceInternal,
                    )
                    else -> {
                        resolved.toastMessage()?.let { NuvioToastController.show(it) }
                        if (resolved == DirectDebridPlayableResult.Stale) {
                            StreamsRepository.reload(
                                type = launch.type,
                                videoId = effectiveVideoId,
                                parentMetaId = launch.parentMetaId,
                                season = launch.seasonNumber,
                                episode = launch.episodeNumber,
                                manualSelection = launch.manualSelection,
                            )
                        }
                    }
                }
            }
            return
        }
        if (stream.needsLocalDebridResolve && stream.p2pInfoHash != null) {
            requestOrOpenP2pStream(
                stream = stream,
                resolvedResumePositionMs = resolvedResumePositionMs,
                resolvedResumeProgressFraction = resolvedResumeProgressFraction,
                forceExternal = forceExternal,
                forceInternal = forceInternal,
                isAutoPlay = false,
            )
            return
        }
        if (stream.youTubeIdToResolve != null) {
            if (resolvingYouTubeStream) return
            streamRouteScope.launch {
                resolvingYouTubeStream = true
                val resolved = YouTubeStreamResolver.Default.resolve(stream)
                resolvingYouTubeStream = false
                if (resolved == null) {
                    NuvioToastController.show(getString(Res.string.youtube_resolution_failed))
                    return@launch
                }
                openSelectedStream(
                    stream = resolved,
                    resolvedResumePositionMs = resolvedResumePositionMs,
                    resolvedResumeProgressFraction = resolvedResumeProgressFraction,
                    forceExternal = forceExternal,
                    forceInternal = forceInternal,
                    // The resolved URL expires after a few hours, so it isn't kept for reuse.
                    saveForReuse = false,
                )
            }
            return
        }
        if (stream.shouldOpenExternally) {
            val opened = stream.externalOpenUrl?.let { url -> openExternalStreamUrl(url) } == true
            if (opened) {
                StreamsRepository.cancelLoading()
            }
            return
        }
        val sourceUrl = stream.playableDirectUrl ?: return
        if (saveForReuse && playerSettings.streamReuseLastLinkEnabled && stream.serverTarget == null) {
            val cacheKey = StreamLinkCacheRepository.contentKey(
                type = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId,
                season = launch.seasonNumber,
                episode = launch.episodeNumber,
            )
            StreamLinkCacheRepository.save(
                contentKey = cacheKey,
                url = sourceUrl,
                streamName = stream.streamLabel,
                addonName = stream.addonName,
                addonId = stream.addonId,
                requestHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
                responseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
                filename = stream.behaviorHints.filename,
                videoHash = stream.behaviorHints.videoHash,
                videoSize = stream.behaviorHints.videoSize,
                infoHash = stream.p2pInfoHash,
                fileIdx = stream.p2pFileIdx,
                bingeGroup = stream.behaviorHints.bingeGroup,
                streamType = stream.streamType,
                contentLanguage = resolveLaunchContentLanguage(),
                addonLogo = stream.addonLogo,
                streamDescription = stream.streamSubtitle,
            )
        }
        val playerLaunch = PlayerLaunch(
            profileId = launch.profileId,
            title = launch.title,
            sourceUrl = sourceUrl,
            sourceHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
            sourceResponseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
            externalSubtitles = stream.externalSubtitles,
            streamType = stream.streamType,
            logo = launch.logo,
            poster = launch.poster,
            background = launch.background,
            seasonNumber = launch.seasonNumber,
            episodeNumber = launch.episodeNumber,
            episodeTitle = launch.episodeTitle,
            episodeThumbnail = launch.episodeThumbnail,
            streamTitle = stream.streamLabel,
            streamSubtitle = stream.streamSubtitle,
            bingeGroup = stream.behaviorHints.bingeGroup,
            pauseDescription = pauseDescription,
            providerName = stream.addonName,
            providerAddonId = stream.addonId,
            contentType = launch.type,
            videoId = effectiveVideoId,
            parentMetaId = launch.parentMetaId ?: effectiveVideoId,
            parentMetaType = launch.parentMetaType ?: launch.type,
            initialPositionMs = resolvedResumePositionMs ?: 0L,
            initialProgressFraction = resolvedResumeProgressFraction,
            subtitleExtras = SubtitleRequestExtras.from(stream.behaviorHints, sourceUrl),
            contentLanguage = resolveLaunchContentLanguage(),
            sourceFilename = stream.behaviorHints.filename,
            stream = stream,
        )

        if (!forceInternal && (forceExternal || playerSettings.externalPlayerEnabled)) {
            streamRouteScope.launch {
                openExternalPlayback(playerLaunch)
                StreamsRepository.cancelLoading()
            }
            return
        }

        val launchId = PlayerLaunchStore.put(playerLaunch)
        StreamsRepository.cancelLoading()
        navController.navigate(
            PlayerRoute(launchId = launchId, title = playerLaunch.title)
        )
    }

    LaunchedEffect(reuseNavigated) {
        if (reuseNavigated) {
            StreamsRepository.setOverlayVisible(false)
        }
    }

    val partyState by PartyRepository.state.collectAsStateWithLifecycle()
    val partyStream by PartyRepository.sharedStream.collectAsStateWithLifecycle()
    val party = partyState.party
    val contentKey = partyMediaKey(
        metaType = launch.parentMetaType ?: launch.type,
        metaId = launch.parentMetaId ?: effectiveVideoId,
        season = launch.seasonNumber,
        episode = launch.episodeNumber,
    )
    val partySource = party?.media?.takeIf { it.key == contentKey }?.source
    val partySourceLabel = stringResource(Res.string.party_source)
    val streamHighlight: (StreamItem) -> String? = remember(partySource, partySourceLabel) {
        { stream -> if (partySource?.matches(stream) == true) partySourceLabel else null }
    }
    val sharedLabel = stringResource(Res.string.party_shared_by, party?.member(party.hostMemberId)?.displayName.orEmpty())
    val isHost = party?.isHost == true
    val sharedStream = remember(partyStream, sharedLabel, isHost, contentKey) {
        partyStream
            ?.takeIf { !isHost && it.mediaKey == contentKey }
            ?.let { SharedStream(label = sharedLabel, stream = it.toStreamItem()) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalStreamHighlight provides streamHighlight,
            LocalSharedStream provides sharedStream,
        ) {
            StreamsScreen(
                showLoadingScreen = showLoadingScreen,
                type = launch.type,
                videoId = effectiveVideoId,
                parentMetaId = launch.parentMetaId ?: effectiveVideoId,
                parentMetaType = launch.parentMetaType ?: launch.type,
                title = launch.title,
                logo = launch.logo,
                poster = launch.poster,
                background = launch.background,
                seasonNumber = launch.seasonNumber,
                episodeNumber = launch.episodeNumber,
                episodeTitle = launch.episodeTitle,
                episodeThumbnail = launch.episodeThumbnail,
                resumePositionMs = launch.resumePositionMs,
                resumeProgressFraction = launch.resumeProgressFraction,
                manualSelection = launch.manualSelection,
                startFromBeginning = launch.startFromBeginning,
                onStreamSelected = { stream, resolvedResumePositionMs, resolvedResumeProgressFraction ->
                    openSelectedStream(
                        stream = stream,
                        resolvedResumePositionMs = resolvedResumePositionMs,
                        resolvedResumeProgressFraction = resolvedResumeProgressFraction,
                        forceExternal = false,
                        forceInternal = false,
                        saveForReuse = stream != sharedStream?.stream,
                    )
                },
                onStreamActionOpen = { stream, openExternally, resolvedResumePositionMs, resolvedResumeProgressFraction ->
                    openSelectedStream(
                        stream = stream,
                        resolvedResumePositionMs = resolvedResumePositionMs,
                        resolvedResumeProgressFraction = resolvedResumeProgressFraction,
                        forceExternal = openExternally,
                        forceInternal = !openExternally,
                    )
                },
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
        pendingP2pStreamOpen?.let { pending ->
            P2pConsentDialog(
                onEnableP2p = {
                    P2pSettingsRepository.setP2pEnabled(true)
                    pendingP2pStreamOpen = null
                    openP2pStream(
                        stream = pending.stream,
                        resolvedResumePositionMs = pending.resumePositionMs,
                        resolvedResumeProgressFraction = pending.resumeProgressFraction,
                        replaceStreamRoute = pending.isAutoPlay,
                    )
                },
                onDismiss = {
                    if (pending.isAutoPlay) {
                        StreamsRepository.skipAutoPlayStream(pending.stream)
                        StreamsRepository.consumeAutoPlay()
                    }
                    pendingP2pStreamOpen = null
                },
            )
        }
        val searching = streamsUiState.takeIf { it.requestToken == expectedStreamsRequestToken } ?: StreamsUiState()
        if (partyJoin != null && partyHook != null && (!autoPlayHandled || partyFound != null)) {
            val found = partyFound
            val nothing = found == null && searching.autoPlayDecided && !searching.isDirectAutoPlayFlow && !searching.showDirectAutoPlayOverlay &&
                searching.autoPlayStream == null && !resolvingDebridStream && !preparingServerStream && pendingP2pStreamOpen == null
            val choice = partyChoice
            val step = when {
                choice != null -> choice
                found != null -> com.nuvio.app.friends.PartyJoinView.Found(partyFacts(found, partyJoin.hostQuality(), partyJoin.host, sameFile = partyJoin.isHostsFile(partyJoin.picked) || partyJoin.isHostsFile(found)), partyJoin.positionMs())
                nothing -> com.nuvio.app.friends.PartyJoinView.NoMatch(
                    partyClosest(searching.groups.flatMap { it.streams }, launch.seasonNumber, launch.episodeNumber, partyJoin.hostQuality(), partyJoin.hostCopy).mapIndexed { i, s ->
                        com.nuvio.app.friends.PartyJoinView.Source(
                            name = com.nuvio.app.features.streams.mugiStreamFacts(s).resolution ?: s.streamLabel.lineSequence().first(),
                            detail = if (i == 0) "Closest to ${partyJoin.host}'s video" else partyFacts(s, null, "", withQuality = false).joinToString(", ").ifBlank { s.addonName },
                            onPick = { openSelectedStream(s, partyJoin.positionMs(), null, forceExternal = false, forceInternal = true, saveForReuse = false) },
                        )
                    },
                )
                else -> com.nuvio.app.friends.PartyJoinView.Finding(
                    found = searching.groups.sumOf { it.streams.size },
                    progress = if (searching.groups.isEmpty()) 0f else searching.groups.count { !it.isLoading } / searching.groups.size.toFloat(),
                )
            }
            partyHook.JoinScreen(partyJoin, step, partyArt, leaveParty, pickForParty)
        } else if (showLoadingScreen) {
            StreamLoadingScreen(
                launch = launch,
                state = streamsUiState.takeIf { it.requestToken == expectedStreamsRequestToken } ?: StreamsUiState(),
                showStatus = playerSettings.showPlayerLoadingStatus,
                resolvingDebridStream = resolvingDebridStream,
                resolvingYouTubeStream = resolvingYouTubeStream,
                onBack = onBack,
                preparingPlayback = preparingServerStream,
                onChooseSource = onChooseSourceInstead.takeUnless { autoPlayNavigationStarted },
                onPickEpisode = onPickEpisodeInstead.takeUnless { autoPlayNavigationStarted },
            )
        }
    }
}

private val PARTY_SHARP = listOf("2160p", "1440p", "1080p", "720p", "480p")

/** Makes one of your own sources ready to play; null when its service won't. */
private suspend fun openForParty(stream: StreamItem, season: Int?, episode: Int?): StreamItem? = when {
    stream.needsServerPreparation -> runCatching { ServerPlayback.prepare(stream) }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    DirectDebridPlaybackResolver.shouldResolveToPlayableStream(stream) ->
        (DirectDebridPlaybackResolver.resolveToPlayableStream(stream = stream, season = season, episode = episode) as? DirectDebridPlayableResult.Success)?.stream
    else -> stream
}

/** The short facts on the "Found a match" card: only what the source itself says. */
private fun partyFacts(stream: StreamItem, hostQuality: String?, host: String, withQuality: Boolean = true, sameFile: Boolean = false): List<String> {
    val facts = com.nuvio.app.features.streams.mugiStreamFacts(stream)
    val language = facts.audio?.substringBefore(" · ")?.takeIf { it.firstOrNull()?.isUpperCase() == true && it in PARTY_LANGUAGES }
    val size = stream.behaviorHints.videoSize?.takeIf { it > 0 }?.let { b ->
        val gb = b / 1_073_741_824.0
        if (gb >= 1) "${(gb * 10).toLong() / 10.0} GB" else "${b / 1_048_576} MB"
    }
    val same = hostQuality != null && com.nuvio.app.friends.partyQuality(facts.resolution) == hostQuality
    return listOfNotNull(facts.resolution.takeIf { withQuality }, if (sameFile) "Same file as $host" else if (same) "Same as $host" else null, language, size)
}

private val PARTY_LANGUAGES = setOf("English", "Multi", "Dual Audio", "Spanish", "French", "German", "Italian", "Japanese", "Korean", "Hindi")

/** Nothing could start by itself: your three closest sources, without the usual must-haves (language, size, cached). */
private fun partyClosest(streams: List<StreamItem>, season: Int?, episode: Int?, hostQuality: String?, hostCopy: () -> com.nuvio.app.friends.PartyCopyMarks?): List<StreamItem> {
    val usual = com.nuvio.app.assistant.AssistantSettings.prefs.value
    val open = usual.copy(
        language = "any", cachedOnly = false, maxSizeGb = null, skipLowQuality = false, addonHint = null,
        qualityOrder = (listOfNotNull(hostQuality) + usual.qualityOrder).distinct(),
    )
    return com.nuvio.app.assistant.AssistantStreamRanker.rank(streams, com.nuvio.app.assistant.AssistantStreamRequest(open, relaxLanguage = true, season = season, episode = episode, hostCopy = hostCopy)).take(3)
}
