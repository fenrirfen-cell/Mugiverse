package com.nuvio.app.mugi

import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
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
    if (MugiAppStyle.modern) { Box(modifier.mugiAmethystPage()); return }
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
    val shape = RoundedCornerShape(23.dp)
    Row(
        modifier
            .height(46.dp)
            .width(150.dp)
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
            tint = Color.White,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Play", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = MugiPlayfair)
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
    if (MugiGlassCards.on()) { MugiCardTitle(title, Modifier.padding(horizontal = horizontalPadding), onAll = onSeeAll); return }
    // the walnut plaque on the left, "See all ›" on its own at the right
    Row(
        Modifier.fillMaxWidth().padding(start = (horizontalPadding - 4.dp).coerceAtLeast(0.dp), end = (horizontalPadding - 8.dp).coerceAtLeast(0.dp), top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { MugiWoodPlaque(title) }
        if (onSeeAll != null) {
            Text(
                "See all ›",
                color = if (MugiAppStyle.modern) currentMugiMode().accent else MugiWatchColors.Gold,
                fontFamily = if (MugiAppStyle.modern) null else MugiPlayfair,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "See all $title", onClick = onSeeAll)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
    }
}

/** A fine gold line that fades out away from the title and ends in a small diamond beside it. */
@Composable
fun MugiOrnamentLine(modifier: Modifier, toRight: Boolean) {
    androidx.compose.foundation.Canvas(modifier.height(14.dp)) {
        val y = size.height / 2
        val gold = Color(0xFFE2B95E)
        val d = 4.5.dp.toPx()
        val near = if (toRight) d * 1.6f else size.width - d * 1.6f
        val far = if (toRight) size.width else 0f
        drawLine(
            androidx.compose.ui.graphics.Brush.horizontalGradient(
                if (toRight) listOf(gold, gold.copy(alpha = 0f)) else listOf(gold.copy(alpha = 0f), gold),
                startX = minOf(near, far), endX = maxOf(near, far),
            ),
            androidx.compose.ui.geometry.Offset(near, y), androidx.compose.ui.geometry.Offset(far, y), strokeWidth = 1.4.dp.toPx(),
        )
        val cx = if (toRight) d else size.width - d
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, y - d); lineTo(cx + d, y); lineTo(cx, y + d); lineTo(cx - d, y); close()
        }
        drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFFE6A0), Color(0xFFB0812F)), startY = y - d, endY = y + d))
    }
}

private val rankArt = listOf(
    Res.drawable.rank_01, Res.drawable.rank_02, Res.drawable.rank_03, Res.drawable.rank_04, Res.drawable.rank_05,
    Res.drawable.rank_06, Res.drawable.rank_07, Res.drawable.rank_08, Res.drawable.rank_09, Res.drawable.rank_10,
)

/** One Top 10 entry: the engraved gold number, partly beside the poster (gold-edged). */
@Composable
fun MugiRankPoster(rank: Int, poster: String?, title: String, onClick: () -> Unit) {
    if (MugiAppStyle.modern) {
        // Modern: a large accent numeral standing beside the poster (premium, still one row height)
        Box(
            Modifier.width(if (rank == 10) 150.dp else 136.dp).height(146.dp)
                .clickable(onClick = onClick).semantics { contentDescription = "Rank $rank, $title" },
        ) {
            Text(
                "$rank",
                color = MugiMode.WATCH.accent,
                fontSize = 76.sp, fontWeight = FontWeight.Black, letterSpacing = (-4).sp,
                style = androidx.compose.ui.text.TextStyle(
                    shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), androidx.compose.ui.geometry.Offset(2f, 3f), 8f),
                ),
                modifier = Modifier.align(Alignment.BottomStart).offset(x = (-2).dp, y = 14.dp),
            )
            Box(
                Modifier.align(Alignment.CenterEnd).width(100.dp).height(146.dp).clip(RoundedCornerShape(10.dp))
                    .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(10.dp)),
            ) {
                if (!poster.isNullOrBlank()) {
                    AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                }
            }
        }
        return
    }
    Box(
        modifier = Modifier
            .width(if (rank == 10) 138.dp else 126.dp)
            .height(146.dp)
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
                .width(if (rank == 10) 52.dp else 40.dp)
                .height(68.dp),
        )
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(96.dp)
                .height(142.dp)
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
    Column(Modifier.fillMaxWidth().padding(top = if (MugiGlassCards.on()) 6.dp else 14.dp)) {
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
