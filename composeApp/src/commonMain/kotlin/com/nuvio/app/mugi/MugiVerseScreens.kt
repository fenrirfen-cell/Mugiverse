package com.nuvio.app.mugi

import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.parchment_banner
import nuvio.composeapp.generated.resources.parchment_ribbon
import nuvio.composeapp.generated.resources.sailing_ship_small
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nuvio.app.voyage.ropeFrame
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** UI-only adapter to the existing playback history; IDs and callbacks must be real. */
data class ResumeUi(val id:String,val title:String,val subtitle:String,val remaining:String,val progress:Float)

@Composable
fun MugiResumeRail(art:MugiArt,mode:MugiMode,entries:List<ResumeUi>,
                   thumbnail:@Composable (ResumeUi)->Unit,onResume:(String)->Unit,onMenu:(String)->Unit,
                   title:String="Continue Watching", onSeeAll:(() -> Unit)? = null) {
    if(entries.isEmpty()) return
    if (MugiGlassCards.on()) { MugiGlassResume(title, entries, thumbnail, onResume, onMenu, onSeeAll); return }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Cards keep their size (16:9 thumbnail + text); wider screens show more of them instead of
        // stretching. Phone / Fold cover: one full card and a peek of the next.
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
        val minCard = 300.dp * fontScale
        val avail = maxWidth - 24.dp
        val cardWidth = if (MugiAppStyle.modern) {
            val fit = ((avail + 12.dp) / (minCard + 12.dp)).toInt()
            // a phone: one big card and a good look at the next one
            if (fit <= 1) minOf(avail * 0.78f, 340.dp).coerceAtLeast(minOf(avail, 260.dp))
            else minOf(360.dp * fontScale, (avail - 12.dp * (fit - 1)) / fit)
        } else if (maxWidth < 600.dp) maxWidth - 24.dp else minOf(420.dp, maxWidth * .47f)
        Column {
            Row(Modifier.fillMaxWidth().padding(start = if (MugiAppStyle.modern) 16.dp else 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                MugiParchmentTab(title)
                Spacer(Modifier.weight(1f))
                if (onSeeAll != null) {
                    Text("See all ›", color = if (MugiAppStyle.modern) mode.accent else MugiPalette.Gold, fontFamily = if (MugiAppStyle.modern) null else MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        modifier = Modifier.clickable(onClickLabel = "See all to continue", onClick = onSeeAll).padding(horizontal = 12.dp, vertical = 10.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(entries, key = { it.id }) { item ->
                    MugiRopeResumeCard(item, mode, Modifier.width(cardWidth), thumbnail = { thumbnail(item) }, onResume = { onResume(item.id) }, onMenu = { onMenu(item.id) })
                }
            }
        }
    }
}

/**
 * A section heading (Spotlight, Continue Watching, Airing Now…): a dark walnut plaque with a thin
 * antique-gold border, gently rounded corners and cream-gold serif letters, as wide as its words.
 * (Kept under its old name so every heading uses it; [curved] is ignored.)
 */
@Composable
fun MugiParchmentTab(title: String, modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") curved: Boolean = false) {
    MugiWoodPlaque(title, modifier)
}

@Composable
fun MugiWoodPlaque(title: String, modifier: Modifier = Modifier) {
    if (MugiAppStyle.modern) {
        // Modern: a plain bold heading
        // (a long add-on name was cut off in the middle of a letter: a little smaller, and "…" when it still doesn't fit)
        Text(
            title, color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = if (title.length > 26) 17.sp else 20.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = modifier,
        )
        return
    }
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF4B2D18), Color(0xFF2E1A0D), Color(0xFF3B2212))))
            // faint lighter streak across the wood, like grain catching the light
            .background(Brush.horizontalGradient(0f to Color.Transparent, 0.35f to Color(0x14FFE2B0), 0.6f to Color.Transparent, 1f to Color(0x0FFFE2B0)))
            .border(1.2.dp, Brush.verticalGradient(listOf(Color(0xFFE9C878), Color(0xFF9C7433), Color(0xFFD2AE62))), shape)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title, color = Color(0xFFF3DDA0), fontFamily = MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            maxLines = 1, softWrap = false,
        )
    }
}

/** One Continue Watching card in a rope frame: picture, title, episode, progress with a little ship, time left and Play. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MugiRopeResumeCard(item: ResumeUi, mode: MugiMode, modifier: Modifier = Modifier, thumbnail: @Composable () -> Unit, onResume: () -> Unit, onMenu: () -> Unit) {
    if (MugiAppStyle.modern) {
        // Modern (owner, Dec 27: the 96 dp strip was too skinny): the picture on top with Play and the time left, then the
        // progress line, the title and the episode
        val accent = mode.accent
        // adaptive glass: the card's own (already cached) artwork, blurred and darkened behind crisp
        // text. Blur is a no-op before Android 12: the dark tint keeps it readable there too.
        // (shared Liquid Glass: same tint, reflection and rim as Continue Reading)
        Box(
            modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF15181D)),
        ) {
        Box(Modifier.matchParentSize().blur(28.dp)) { thumbnail() }
        Box(Modifier.matchParentSize().background(if (mugiBlurSupported) MugiGlass.Tint else MugiGlass.TintNoBlur))
        Box(
            Modifier.matchParentSize()
                // frosted material: the shared soft top light (same token as Continue Reading)
                .background(MugiGlass.FrostSheen)
                .border(1.dp, MugiGlass.Edge, RoundedCornerShape(18.dp)),
        )
        Column(Modifier.fillMaxWidth().combinedClickable(onClickLabel = "Resume ${item.title}", onClick = onResume, onLongClick = onMenu)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                thumbnail()
                Box(
                    Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color(0x73000000)).border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp)) }
                if (item.remaining.isNotBlank()) Text(
                    item.remaining, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            val v = item.progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
            Box(Modifier.fillMaxWidth().height(5.dp).background(MugiModern.Border)) {
                Box(Modifier.fillMaxWidth(v).fillMaxHeight().background(accent))
            }
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 13.dp)) {
                Text(item.title, color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // always there, so cards without an episode are as tall as the others
                Text(item.subtitle.ifBlank { " " }, color = MugiModern.Muted, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        }
        return
    }
    val accent = if (mode == MugiMode.ANI_DRAMA) Color(0xFF9B5CFF) else Color(0xFFE0262E)
    Box(
        modifier
            .height(128.dp)
            .ropeFrame(16.dp)
            .padding(7.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF00D1A22), Color(0xF0081218))).let { if (mode == MugiMode.ANI_DRAMA) Brush.verticalGradient(listOf(Color(0xF0221236), Color(0xF0150B24))) else it })
            .combinedClickable(onClickLabel = "Resume ${item.title}", onClick = onResume, onLongClick = onMenu),
    ) {
        Row(Modifier.fillMaxSize().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.fillMaxHeight().aspectRatio(16f / 10f).clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF8A6526))), RoundedCornerShape(8.dp)),
            ) { thumbnail() }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = Color(0xFFF7EBD2), fontFamily = MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (item.subtitle.isNotBlank()) Text(item.subtitle, color = Color(0xFFD9CDB4), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Play in a gold ring
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(Color(0xFF111A20))
                            .border(2.dp, Brush.verticalGradient(listOf(Color(0xFFF6DA92), Color(0xFFB0812F))), CircleShape)
                            .clickable(onClickLabel = "Play ${item.title}", onClick = onResume),
                        contentAlignment = Alignment.Center,
                    ) { Text("▶", color = Color(0xFFF2D592), fontSize = 15.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MugiShipProgress(item.progress, accent, Modifier.weight(1f))
                    if (item.remaining.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(item.remaining, color = Color(0xFFF1E4C8), fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Progress line in the mode's colour with the little sailing ship at the real position. */
@Composable
fun MugiShipProgress(progress: Float, accent: Color, modifier: Modifier = Modifier) {
    val v = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    BoxWithConstraints(modifier.height(26.dp)) {
        val ship = 26.dp
        Box(
            Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp).fillMaxWidth().height(6.dp).clip(CircleShape)
                .background(Color(0xFF3A4048)),
        ) {
            Box(Modifier.fillMaxWidth(v).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.85f), accent))))
        }
        Image(
            org.jetbrains.compose.resources.painterResource(Res.drawable.sailing_ship_small),
            null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.align(Alignment.BottomStart).offset(x = ((maxWidth - ship) * v)).size(ship),
        )
    }
}

/** One selector only. Pass typed, mode-specific data from the existing VM to these slots. */
@Composable
fun MugiWatchHome(art:MugiArt,kind:WatchKind,onKindChange:(WatchKind)->Unit,
                  headerActions:@Composable RowScope.()->Unit,
                  hero:@Composable (WatchKind)->Unit,
                  resume:@Composable (WatchKind)->Unit,
                  topTen:@Composable (WatchKind)->Unit,
                  catalogs:LazyListScope.(WatchKind)->Unit) {
    LazyColumn(Modifier.fillMaxSize().background(MugiPalette.Navy),contentPadding=PaddingValues(bottom=96.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { MugiHeader(MugiMode.WATCH,art,actions=headerActions) }
        item { WatchKindSelector(kind,onKindChange,Modifier.padding(horizontal=16.dp)) }
        item { hero(kind) }
        item { resume(kind) }
        item { topTen(kind) }
        catalogs(kind)
        // Keep provider-specific rails, ordering settings, ratings and existing See All callbacks.
    }
}

/** Keep the original search/discover repository, requests and all existing provider/genre choices. */
@Composable
fun MugiWatchSearch(art:MugiArt,kind:WatchKind,onKindChange:(WatchKind)->Unit,query:String,onQueryChange:(String)->Unit,
                    headerActions:@Composable RowScope.()->Unit,
                    onBack:()->Unit,
                    dropdowns:@Composable (WatchKind)->Unit,
                    results:@Composable (WatchKind,String)->Unit) {
    Column(Modifier.fillMaxSize().background(MugiPalette.Navy).padding(bottom=86.dp)) {
        MugiHeader(MugiMode.WATCH,art,actions=headerActions)
        Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("‹",color=MugiPalette.Ivory,fontSize=30.sp,modifier=Modifier.size(44.dp).clickable(onClick=onBack).wrapContentSize())
            Text("Search",color=MugiPalette.Ivory,fontSize=27.sp,fontFamily=MugiPlayfair)
        }
        OutlinedTextField(value=query,onValueChange=onQueryChange,singleLine=true,
            modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp),placeholder={Text(if(kind==WatchKind.MOVIES) "Search movies..." else "Search TV shows...")})
        ParchmentLabel("Discover",art.parchment,Modifier.padding(start=16.dp,top=16.dp).width(116.dp).height(34.dp))
        WatchKindSelector(kind,onKindChange,Modifier.padding(horizontal=16.dp,vertical=7.dp))
        dropdowns(kind) // Popular and All Genres; remove only redundant Movies/TV type dropdown.
        Box(Modifier.weight(1f).fillMaxWidth()) { results(kind,query) }
    }
}

enum class AniCategory(val label:String){ANIME("Anime"),K_DRAMA("K-Drama"),C_DRAMA("C-Drama"),J_DRAMA("J-Drama")}

@Composable
fun AniCategories(art:MugiArt,value:AniCategory,onChange:(AniCategory)->Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        AniCategory.values().forEach { category ->
            Box(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(7.dp)).clickable { onChange(category) },contentAlignment=Alignment.Center) {
                if(category==value){Box(Modifier.matchParentSize().background(Color(0xFF552081)).border(1.dp,MugiPalette.Gold,RoundedCornerShape(7.dp)))
                    Text(category.label,color=MugiPalette.Ivory,fontSize=12.sp,maxLines=1,fontFamily=MugiPlayfair)
                }else ParchmentLabel(category.label,art.parchment,Modifier.matchParentSize(),12)
            }
        }
    }
}

/** Existing filter component must retain Airing, Trending, Popular, Top 100, Seasons,
 * Genres, Upcoming, Calendar, Dub/Sub/Both and original behavior for each category. */
@Composable
fun MugiAniDramaHome(art:MugiArt,category:AniCategory,onCategoryChange:(AniCategory)->Unit,
                     headerActions:@Composable RowScope.()->Unit,existingFilters:@Composable (AniCategory)->Unit,
                     existingCatalogs:@Composable (AniCategory)->Unit) {
    Column(Modifier.fillMaxSize().background(MugiPalette.PurpleNavy).padding(bottom=86.dp)) {
        MugiHeader(MugiMode.ANI_DRAMA,art,actions=headerActions)
        AniCategories(art,category,onCategoryChange)
        existingFilters(category)
        Box(Modifier.fillMaxWidth().weight(1f)) { existingCatalogs(category) }
    }
}

/** Item slots should reuse the app's existing 3D book tile and its tap/open animation. */
@Composable
fun <T> MugiReadLibrary(art:MugiArt,books:List<T>,headerActions:@Composable RowScope.()->Unit,
                        resumeContent:@Composable RowScope.()->Unit,
                        existingCategorySelector:@Composable ()->Unit,
                        bookTile:@Composable (T)->Unit,addBookTile:@Composable ()->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MugiPalette.Wood)) {
        val columns=(maxWidth/94.dp).toInt().coerceIn(2,7)
        val rows=books.chunked(columns)
        LazyColumn(contentPadding=PaddingValues(bottom=96.dp)) {
            item {
                Box(Modifier.fillMaxWidth()) {
                    Image(art.libraryCabin,null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
                    Column {
                        MugiHeader(MugiMode.READ,art,actions=headerActions)
                        CaptainReadingPanel(art,Modifier.padding(12.dp),content=resumeContent)
                    }
                }
            }
            item { existingCategorySelector() }
            items(rows.size) { index ->
                val group=rows[index]
                CaptainShelfRow(art) {
                    group.forEach{book -> Box(Modifier.weight(1f).fillMaxHeight(),contentAlignment=Alignment.BottomCenter){bookTile(book)}}
                    repeat(columns-group.size){Spacer(Modifier.weight(1f))}
                }
            }
            item { CaptainShelfRow(art) { Box(Modifier.weight(1f),contentAlignment=Alignment.BottomCenter){addBookTile()};repeat(columns-1){Spacer(Modifier.weight(1f))} } }
        }
    }
}
