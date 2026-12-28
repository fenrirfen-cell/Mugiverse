package com.nuvio.app.mugi

import androidx.compose.ui.draw.drawWithCache
import com.nuvio.app.mugi.mugiGlassCover
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.MetaPreview

/**
 * Modern Search: "Browse by genre" cards for Movies / TV Shows. A card opens a View All sheet with
 * TMDB's most popular titles in that genre (fetched only when opened, cached). Search results and
 * the add-on Discover below are unchanged.
 */
object MugiGenreBrowse {
    private val tints = listOf(
        Color(0xFFC9A7FF), Color(0xFFA78BFA), Color(0xFFF472B6), Color(0xFFFBBF24),
        Color(0xFF34D399), Color(0xFFF87171), Color(0xFF60A5FA), Color(0xFFFB923C),
    )

    @Composable
    fun Cards(kind: WatchKind, horizontalPadding: Dp, onOpen: (MetaPreview) -> Unit) {
        var open by remember { mutableStateOf<Pair<String, Int>?>(null) }
        val genres = MugiDiscover.genres(kind)
        Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 8.dp)) {
            Text(
                if (kind == WatchKind.MOVIES) "Browse movies by genre" else "Browse TV by genre",
                color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
            Spacer(Modifier.height(10.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 10.dp
                val columns = ((maxWidth + gap) / (150.dp + gap)).toInt().coerceIn(2, 6)
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    genres.chunked(columns).forEachIndexed { r, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEachIndexed { c, g ->
                                Card(g.first, tints[(r * columns + c) % tints.size], Modifier.weight(1f)) { open = g }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        open?.let { g -> ViewAll(kind, g, onDismiss = { open = null }) { m -> open = null; onOpen(m) } }
    }

    @Composable
    private fun Card(label: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Box(
            modifier
                .height(88.dp)
                .clip(shape)
                .background(Color(0xFF101318))
                // subtle cinematic art, drawn (no images, no network): a coloured key light, two soft
                // projector beams and a dark foot so the title stays crisp; cached per size
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val glow = Brush.radialGradient(
                        listOf(tint.copy(alpha = 0.55f), tint.copy(alpha = 0.12f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.18f), radius = w * 0.75f,
                    )
                    val beam = { x0: Float, x1: Float, a: Float ->
                        androidx.compose.ui.graphics.Path().apply {
                            moveTo(w * x0, 0f); lineTo(w * (x0 + 0.08f), 0f); lineTo(w * x1, h); lineTo(w * (x1 - 0.22f), h); close()
                        } to Brush.verticalGradient(listOf(Color.White.copy(alpha = a), Color.Transparent))
                    }
                    val beams = listOf(beam(0.62f, 0.32f, 0.10f), beam(0.80f, 0.62f, 0.07f))
                    val foot = Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xD90A0C10))
                    onDrawBehind {
                        drawRect(glow)
                        beams.forEach { (path, brush) -> drawPath(path, brush) }
                        drawRect(foot)
                    }
                }
                // polished glass edge and the soft top light
                .background(MugiGlass.FrostSheen)
                .border(1.dp, MugiGlass.Edge, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            Text(label, color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ViewAll(kind: WatchKind, genre: Pair<String, Int>, onDismiss: () -> Unit, onOpen: (MetaPreview) -> Unit) {
        val items by produceState<List<MetaPreview>?>(null, kind, genre) { value = MugiDiscover.genreTitles(kind, genre.second) }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MugiGlass.Panel,
            contentColor = MugiModern.Text,
        ) {
            ToTopHost(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(genre.first, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = MugiModern.Text, modifier = Modifier.weight(1f))
                    Text("Popular · TMDB", fontSize = 12.sp, color = MugiModern.Muted)
                }
                Spacer(Modifier.height(12.dp))
                val list = items
                when {
                    list == null -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        Text("Loading…", color = MugiModern.Muted)
                    }
                    list.isEmpty() -> Text("Nothing found right now.", color = MugiModern.Muted, modifier = Modifier.padding(vertical = 24.dp))
                    else -> LazyVerticalGrid(
                        state = androidx.compose.foundation.lazy.grid.rememberLazyGridState().withToTop(),
                        columns = GridCells.Adaptive(108.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f),
                    ) {
                        items(list, key = { it.id }) { m ->
                            Column(Modifier.clickable { onOpen(m) }) {
                                Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MugiModern.Surface)) {
                                    AsyncImage(model = m.poster, contentDescription = m.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(MugiAppStyle.modern, 10.dp))
                                }
                                Text(m.name, color = MugiModern.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
            }
        }
    }
}
