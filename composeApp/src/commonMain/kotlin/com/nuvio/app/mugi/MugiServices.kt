package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Official streaming availability (Movies / TV Shows), from TMDB's watch providers, which TMDB
 * gets from JustWatch (credit required: "Powered by JustWatch" wherever it's shown). This is only
 * where a title is officially offered; it never touches the add-ons' playback sources.
 * Your country and services are saved on this device; lists are cached (services 7 days, a
 * title's availability 1 day) and fetched only when a screen asks.
 */
object MugiServices {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    data class Provider(val id: Int, val name: String, val logo: String?)
    data class Offer(val provider: Provider, val kind: String) // Subscription, Free, With ads, Rent, Buy

    /** Saved country ("" = the phone's country) and picked services (empty = all services). */
    val country = MutableStateFlow("")
    val selected = MutableStateFlow<Set<Int>>(emptySet())
    /** Names / logos of picked services, for chips without another request. */
    val known = MutableStateFlow<Map<Int, Provider>>(emptyMap())
    private var write: ((String, String) -> Unit)? = null

    fun install(read: (String) -> String?, write: (String, String) -> Unit) {
        this.write = write
        country.value = read("country").orEmpty()
        selected.value = read("selected").orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
        known.value = read("known").orEmpty().split('\n').mapNotNull { line ->
            val p = line.split('\t'); val id = p.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            id to Provider(id, p.getOrNull(1) ?: return@mapNotNull null, p.getOrNull(2)?.ifBlank { null })
        }.toMap()
    }

    fun region(): String = country.value.ifBlank {
        runCatching { androidx.compose.ui.text.intl.Locale.current.region }.getOrNull()
            ?.uppercase()?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } } ?: "US"
    }

    fun setCountry(code: String) { country.value = code; write?.invoke("country", code) }

    fun setSelected(ids: Set<Int>, providers: Collection<Provider>) {
        selected.value = ids
        write?.invoke("selected", ids.joinToString(","))
        val k = known.value + providers.filter { it.id in ids }.associateBy { it.id }
        known.value = k
        write?.invoke("known", k.values.joinToString("\n") { "${it.id}\t${it.name}\t${it.logo.orEmpty()}" })
    }

    fun remove(id: Int) = setSelected(selected.value - id, emptyList())

    /** TMDB discover parameters for the picked services in your country ("" when none picked). */
    fun discoverParams(): String {
        val ids = selected.value
        if (ids.isEmpty()) return ""
        return "&watch_region=${region()}&with_watch_providers=${ids.joinToString("%7C")}&with_watch_monetization_types=flatrate%7Cfree%7Cads"
    }

    private suspend fun tmdb(endpoint: String, query: String, maxAgeMs: Long): String? {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return null
        return AniDramaDiskCache.text("svc|$endpoint|$query", maxAgeMs, survivesRefresh = true) {
            httpGetText("https://api.themoviedb.org/3/$endpoint?api_key=$key&language=en-US$query")
        }
    }

    private fun logo(p: String?) = p?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w154$it" }

    /** Services offered in your country (movies and TV together), most prominent first. */
    suspend fun providers(region: String = region()): List<Provider> = runCatching {
        val lists = listOf("movie", "tv").map { media ->
            json.decodeFromString<ProviderList>(tmdb("watch/providers/$media", "&watch_region=$region", 7 * AniDramaDiskCache.DAY) ?: return emptyList()).results
        }.flatten()
        lists.groupBy { it.id }.map { (_, same) ->
            val p = same.first()
            Triple(Provider(p.id, p.name, logo(p.logoPath)), same.minOf { it.priorities[region] ?: it.displayPriority }, 0)
        }.sortedBy { it.second }.map { it.first }
    }.getOrDefault(emptyList())

    /** Countries TMDB has availability for (code, English name). */
    suspend fun countries(): List<Pair<String, String>> = runCatching {
        json.decodeFromString<RegionList>(tmdb("watch/providers/regions", "", 30 * AniDramaDiskCache.DAY) ?: return emptyList())
            .results.map { it.code to it.name }.sortedBy { it.second }
    }.getOrDefault(emptyList())

    /** Where a title is officially offered in your country. Empty map entries = nothing listed. */
    suspend fun availability(type: String, tmdbId: Int, region: String = region()): List<Offer> = runCatching {
        val media = if (type == "movie") "movie" else "tv"
        val text = tmdb("$media/$tmdbId/watch/providers", "", AniDramaDiskCache.DAY) ?: return emptyList()
        val c = json.decodeFromString<TitleProviders>(text).results[region] ?: return emptyList()
        val byKind = listOf("Subscription" to c.flatrate, "Free" to c.free, "With ads" to c.ads, "Rent" to c.rent, "Buy" to c.buy)
        val seen = HashSet<Int>()
        byKind.flatMap { (kind, list) ->
            list.sortedBy { it.displayPriority }.mapNotNull { p ->
                if (!seen.add(p.id)) null else Offer(Provider(p.id, p.name, logo(p.logoPath)), kind)
            }
        }
    }.getOrDefault(emptyList())

    /** Services a title streams on right now in your country (subscription, free or with ads). */
    suspend fun streamingIds(type: String, tmdbId: Int): Set<Int> =
        availability(type, tmdbId).filter { it.kind == "Subscription" || it.kind == "Free" || it.kind == "With ads" }
            .map { it.provider.id }.toSet()

    @Serializable private data class ProviderList(val results: List<Prov> = emptyList())
    @Serializable private data class Prov(
        @SerialName("provider_id") val id: Int,
        @SerialName("provider_name") val name: String = "",
        @SerialName("logo_path") val logoPath: String? = null,
        @SerialName("display_priority") val displayPriority: Int = 999,
        @SerialName("display_priorities") val priorities: Map<String, Int> = emptyMap(),
    )
    @Serializable private data class RegionList(val results: List<Region> = emptyList())
    @Serializable private data class Region(@SerialName("iso_3166_1") val code: String, @SerialName("english_name") val name: String = "")
    @Serializable private data class TitleProviders(val results: Map<String, CountryOffers> = emptyMap())
    @Serializable private data class CountryOffers(
        val flatrate: List<Prov> = emptyList(),
        val free: List<Prov> = emptyList(),
        val ads: List<Prov> = emptyList(),
        val rent: List<Prov> = emptyList(),
        val buy: List<Prov> = emptyList(),
    )

    // ---------------------------------------------------------------- UI

    @Composable
    fun ProviderLogo(p: Provider, size: Dp) {
        Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(MugiModern.SurfaceHigh), contentAlignment = Alignment.Center) {
            if (p.logo != null) AsyncImage(model = p.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            else Text(p.name.take(1), color = MugiModern.Text, fontWeight = FontWeight.Bold)
        }
    }

    /** Removable chips for the picked services (shown only while a filter is on). */
    @Composable
    fun Chips(horizontalPadding: Dp, modifier: Modifier = Modifier) {
        val sel by selected.collectAsState()
        val names by known.collectAsState()
        if (sel.isEmpty()) return
        Row(
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = horizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sel.forEach { id ->
                val p = names[id] ?: Provider(id, "Service", null)
                val shape = RoundedCornerShape(10.dp)
                Row(
                    Modifier.height(34.dp).clip(shape).background(MugiModern.Surface).border(1.dp, MugiModern.Border, shape)
                        .clickable(role = Role.Button, onClickLabel = "Remove ${p.name}") { remove(id) }
                        .padding(start = 6.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProviderLogo(p, 22.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(p.name, color = MugiModern.Text, fontSize = 13.sp, maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Outlined.Close, contentDescription = null, tint = MugiModern.Muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    /** Streaming services sheet: country, service tiles (multi-select), All services, Clear all, Done. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun Sheet(onDismiss: () -> Unit) {
        val savedCountry by country.collectAsState()
        var region by remember { mutableStateOf(region()) }
        var pick by remember { mutableStateOf(selected.value) }
        var showAll by remember { mutableStateOf(false) }
        val list by produceState<List<Provider>?>(null, region) { value = providers(region) }
        val countryList by produceState(emptyList<Pair<String, String>>()) { value = countries() }
        var countryMenu by remember { mutableStateOf(false) }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MugiModern.Background,
            contentColor = MugiModern.Text,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Streaming services", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MugiModern.Text, modifier = Modifier.weight(1f))
                        if (pick.isNotEmpty()) Text(
                            "Clear all", color = MugiAether.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { pick = emptySet() }.padding(8.dp),
                        )
                        IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Close", tint = MugiModern.Text) }
                    }
                    // country
                    Box {
                        val shape = RoundedCornerShape(12.dp)
                        Row(
                            Modifier.fillMaxWidth().height(44.dp).clip(shape).background(MugiModern.Surface).border(1.dp, MugiModern.Border, shape)
                                .clickable(role = Role.DropdownList) { countryMenu = true }.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                countryList.firstOrNull { it.first == region }?.second ?: region,
                                color = MugiModern.Text, fontSize = 15.sp, modifier = Modifier.weight(1f),
                            )
                            MugiAether.Arrow(countryMenu)
                        }
                        DropdownMenu(
                            expanded = countryMenu, onDismissRequest = { countryMenu = false },
                            containerColor = MugiModern.SurfaceHigh, shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.heightIn(max = 360.dp),
                        ) {
                            countryList.forEach { (code, name) ->
                                Row(
                                    Modifier.widthIn(min = 220.dp).clickable { countryMenu = false; region = code; pick = emptySet() }
                                        .height(40.dp).padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(name, color = if (code == region) MugiAether.Accent else MugiModern.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    if (code == region) Icon(Icons.Rounded.Check, contentDescription = null, tint = MugiAether.Accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("All services", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    val providersNow = list
                    Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                        if (providersNow == null) {
                            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { Text("Loading…", color = MugiModern.Muted) }
                        } else if (providersNow.isEmpty()) {
                            Text("No streaming data for this country right now.", color = MugiModern.Muted, modifier = Modifier.padding(vertical = 20.dp))
                        } else BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val gap = 8.dp
                            val columns = ((maxWidth + gap) / (104.dp + gap)).toInt().coerceIn(3, 5)
                            // the most prominent services first; the rest behind "More services"
                            val firstCount = columns * 3 - 1
                            val shown: List<Provider?> = (if (showAll) providersNow else providersNow.take(firstCount)) + listOf(null)
                            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                shown.chunked(columns).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                        row.forEach { p ->
                                            if (p == null) Tile(
                                                name = if (showAll || providersNow.size <= firstCount) "All services" else "More services",
                                                logo = null, selected = pick.isEmpty() && (showAll || providersNow.size <= firstCount),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                if (!showAll && providersNow.size > firstCount) showAll = true else pick = emptySet()
                                            } else Tile(p.name, p, p.id in pick, Modifier.weight(1f)) {
                                                pick = if (p.id in pick) pick - p.id else pick + p.id
                                            }
                                        }
                                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(MugiAether.Accent)
                            .clickable(role = Role.Button) {
                                if (region != region()) setCountry(region)
                                setSelected(pick, providersNow.orEmpty())
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text("Done", color = Color(0xFF06222E), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                    Spacer(Modifier.height(8.dp))
                    Text("Powered by JustWatch", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                    if (savedCountry.isBlank()) Text(
                        "Country follows your phone until you pick one.", color = MugiModern.Muted, fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp),
                    )
                }
            }
        }
    }

    @Composable
    private fun Tile(name: String, logo: Provider?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier.height(88.dp).clip(shape)
                .background(if (selected) MugiAether.Accent.copy(alpha = 0.10f) else MugiModern.Surface)
                .border(if (selected) 1.5.dp else 1.dp, if (selected) MugiAether.Accent else MugiModern.Border, shape)
                .clickable(role = Role.Checkbox, onClick = onClick),
        ) {
            Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (logo != null) ProviderLogo(logo, 40.dp)
                else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Layers, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(name, color = MugiModern.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (selected) Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp).clip(CircleShape).background(MugiAether.Accent),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color(0xFF06222E), modifier = Modifier.size(13.dp)) }
        }
    }

    /** Details: "Official streaming availability" (never the add-ons' playback sources). */
    @Composable
    fun AvailabilityCard(metaId: String, type: String, modifier: Modifier = Modifier) {
        if (type != "movie" && type != "series") return
        val region = region()
        val offers by produceState<List<Offer>?>(null, metaId, region) {
            val id = runCatching {
                com.nuvio.app.features.tmdb.TmdbService.ensureTmdbId(metaId, if (type == "movie") "movie" else "tv")
            }.getOrNull()?.toIntOrNull()
            value = if (id == null) emptyList() else availability(type, id, region)
        }
        val list = offers
        val shape = RoundedCornerShape(16.dp)
        // fixed-height body (loading, empty or tiles): the page below never moves when it finishes
        Column(
            modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(shape)
                .background(MugiModern.Surface).border(1.dp, MugiModern.Border, shape).padding(14.dp),
        ) {
            Text("Official streaming availability", color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.CenterStart) {
                when {
                    list == null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { Box(Modifier.width(108.dp).height(96.dp).clip(RoundedCornerShape(12.dp)).background(MugiModern.Background)) }
                    }
                    list.isEmpty() -> Text("Not listed on a streaming service in $region.", color = MugiModern.Muted, fontSize = 13.sp)
                    else -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        list.forEach { o ->
                            val s = RoundedCornerShape(12.dp)
                            Column(
                                Modifier.width(108.dp).height(96.dp).clip(s).background(MugiModern.Background).border(1.dp, MugiModern.Border, s).padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ProviderLogo(o.provider, 36.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(o.provider.name, color = MugiModern.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(o.kind, color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("$region · Powered by JustWatch · Playback uses your sources, not these services", color = MugiModern.Muted, fontSize = 11.sp)
        }
    }
}
