package com.nuvio.app.mugi

import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.rank_01
import nuvio.composeapp.generated.resources.rank_02
import nuvio.composeapp.generated.resources.rank_03
import nuvio.composeapp.generated.resources.rank_04
import nuvio.composeapp.generated.resources.rank_05
import nuvio.composeapp.generated.resources.rank_06
import nuvio.composeapp.generated.resources.rank_07
import nuvio.composeapp.generated.resources.rank_08
import nuvio.composeapp.generated.resources.rank_09
import nuvio.composeapp.generated.resources.rank_10
import nuvio.composeapp.generated.resources.watch_anchor_medallion
import nuvio.composeapp.generated.resources.watch_compass_medallion
import nuvio.composeapp.generated.resources.watch_navy_plate
import nuvio.composeapp.generated.resources.watch_ocean_map
import nuvio.composeapp.generated.resources.watch_parchment_plate
import nuvio.composeapp.generated.resources.watch_red_sailcloth
import nuvio.composeapp.generated.resources.watch_rope_divider
import org.jetbrains.compose.resources.painterResource

/** MugiVerse Watch home colours. */
object MugiWatchColors {
    val Ocean = Color(0xFF061C25)
    val Gold = Color(0xFFD6AF65)
    val BrightGold = Color(0xFFF2D592)
    val Cream = Color(0xFFF5E8D0)
    val Muted = Color(0xFFB7AE9A)
    val Ink = Color(0xFF3A2410)
    val Crimson = Color(0xFFB3202B)
    val CrimsonDark = Color(0xFF6E0E16)
}

/** True on the Watch side in the MugiVerse look (not Ani-Drama, not the Fenrir look). */
@Composable
fun mugiWatchOn(): Boolean = mugiOn() && !MugiAniMode.on.value

/** The supplied ocean map behind the Watch home; fixed to the screen, not stretched along the list. */
@Composable
fun MugiWatchBackground(modifier: Modifier = Modifier) {
    Box(modifier.background(MugiWatchColors.Ocean)) {
        if (MugiMotion.showDecorations()) {
            Image(
                painter = painterResource(Res.drawable.watch_ocean_map),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // the map stays a quiet backdrop, never competing with text and posters
                alpha = 0.6f,
                modifier = Modifier.matchParentSize(),
            )
            Box(Modifier.matchParentSize().background(Color(0x40041418)))
        }
    }
}

/** Small red sailcloth pennant for the hero's top corners (mirrored for the left one). */
@Composable
fun MugiHeroSailcloth(modifier: Modifier = Modifier, mirrored: Boolean = false) {
    if (!MugiMotion.showDecorations()) return
    Image(
        painter = painterResource(Res.drawable.watch_red_sailcloth),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(width = 54.dp, height = 43.dp)
            .then(if (mirrored) Modifier.graphicsLayer { scaleX = -1f } else Modifier),
    )
}

/** Crimson-and-gold Play button for the hero. */
@Composable
fun MugiPlayButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .height(40.dp)
            .width(160.dp)
            .clip(shape)
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(MugiWatchColors.Crimson, MugiWatchColors.CrimsonDark)))
            .border(1.5.dp, MugiWatchColors.Gold, shape)
            .clickable(onClickLabel = "Play", onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = MugiWatchColors.BrightGold,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Play", color = MugiWatchColors.Cream, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = MugiPlayfair)
    }
}

private enum class PlateStyle { PARCHMENT_COMPASS, NAVY_COMPASS, NAVY_ANCHOR }

private val providerWords = listOf(
    "netflix", "prime video", "amazon", "disney", "hulu", "hbo", "max", "apple tv", "paramount", "peacock",
    "crunchyroll", "starz", "showtime", "mubi", "discovery", "tubi", "pluto", "shudder", "crave", "now tv",
    "britbox", "acorn", "amc", "zee5", "hotstar", "viki", "funimation", "youtube", "roku", "fubo",
)

private fun plateFor(title: String, subtitle: String?): PlateStyle {
    val t = title.lowercase()
    val all = (t + " " + subtitle.orEmpty().lowercase())
    return when {
        t.startsWith("top 10") || t.startsWith("top 100") -> PlateStyle.PARCHMENT_COMPASS
        providerWords.any { word -> Regex("\\b" + Regex.escape(word) + "\\b").containsMatchIn(all) } -> PlateStyle.NAVY_ANCHOR
        else -> PlateStyle.NAVY_COMPASS
    }
}

/**
 * A Watch catalog heading: medallion (compass, or anchor for streaming services), the catalog's
 * real name on a title plate that grows with it (parchment for Top 10, navy elsewhere), a gold
 * "See all" and a short gold rope under it.
 */
@Composable
fun MugiWatchRowHeader(title: String, subtitle: String?, horizontalPadding: Dp, onSeeAll: (() -> Unit)?) {
    val style = plateFor(title, subtitle)
    val parchment = style == PlateStyle.PARCHMENT_COMPASS
    Column(Modifier.fillMaxWidth().padding(horizontal = (horizontalPadding - 4.dp).coerceAtLeast(0.dp))) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // medallion + plate take all the room up to "See all"; the plate grows with the name
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(if (style == PlateStyle.NAVY_ANCHOR) Res.drawable.watch_anchor_medallion else Res.drawable.watch_compass_medallion),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.weight(1f, fill = false).heightIn(min = 34.dp).widthIn(min = 120.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Image(
                        painter = painterResource(if (parchment) Res.drawable.watch_parchment_plate else Res.drawable.watch_navy_plate),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.matchParentSize(),
                    )
                    // long names wrap onto a second line rather than being cut off
                    Text(
                        title,
                        color = if (parchment) MugiWatchColors.Ink else MugiWatchColors.Cream,
                        fontFamily = MugiPlayfair,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 5.dp),
                    )
                }
            }
            if (onSeeAll != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "See all ›",
                    color = MugiWatchColors.Gold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "See all $title", onClick = onSeeAll)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
        if (MugiMotion.showDecorations()) {
            Image(
                painter = painterResource(Res.drawable.watch_rope_divider),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.padding(start = 30.dp, top = 2.dp).width(170.dp).height(17.dp),
            )
        }
    }
}

private val rankArt = listOf(
    Res.drawable.rank_01, Res.drawable.rank_02, Res.drawable.rank_03, Res.drawable.rank_04, Res.drawable.rank_05,
    Res.drawable.rank_06, Res.drawable.rank_07, Res.drawable.rank_08, Res.drawable.rank_09, Res.drawable.rank_10,
)

/** One Top 10 entry: the engraved gold number, partly beside the poster (gold-edged). */
@Composable
fun MugiRankPoster(rank: Int, poster: String?, title: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(if (rank == 10) 160.dp else 148.dp)
            .height(165.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Rank $rank, $title" },
    ) {
        Image(
            painter = painterResource(rankArt[(rank - 1).coerceIn(0, 9)]),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(if (rank == 10) 74.dp else 58.dp)
                .height(98.dp),
        )
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(105.dp)
                .height(158.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0B2530))
                .border(1.dp, MugiWatchColors.Gold, RoundedCornerShape(8.dp)),
        ) {
            if (!poster.isNullOrBlank()) {
                AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            }
        }
    }
}

/** The Watch Top 10 row with its parchment heading. */
@Composable
fun MugiTop10Row(
    title: String,
    subtitle: String?,
    entries: List<com.nuvio.app.readmode.FenrirTopEntry>,
    horizontalPadding: Dp,
) {
    if (entries.size < 3) return
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        MugiWatchRowHeader(title, subtitle, horizontalPadding, onSeeAll = null)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(start = (horizontalPadding - 8.dp).coerceAtLeast(0.dp), end = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            itemsIndexed(entries.take(10), key = { _, e -> e.key }) { index, e ->
                MugiRankPoster(rank = index + 1, poster = e.image, title = e.title, onClick = e.onClick)
            }
        }
    }
}
