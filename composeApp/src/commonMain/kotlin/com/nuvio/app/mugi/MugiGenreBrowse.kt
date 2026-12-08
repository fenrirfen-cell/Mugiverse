package com.nuvio.app.mugi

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
        Color(0xFF7DD3FC), Color(0xFFA78BFA), Color(0xFFF472B6), Color(0xFFFBBF24),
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
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier
                .height(64.dp)
                .clip(shape)
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.32f), MugiModern.Surface)))
                .border(1.dp, tint.copy(alpha = 0.35f), shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(label, color = MugiModern.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
