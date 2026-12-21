package com.nuvio.app.mugi

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_intro_hat
import nuvio.composeapp.generated.resources.mugi_intro_hat_modern
import nuvio.composeapp.generated.resources.mugi_intro_wordmark
import nuvio.composeapp.generated.resources.mugi_intro_wordmark_modern
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Approved intro palette (ANIMATION_SPEC.md): neutral champagne gold, graphite and midnight.
private val Champagne = Color(0xFFD3B475)
private val ChampagneLight = Color(0xFFF5E3B5)
private val Graphite = Color(0xFF292A2D)
private val Midnight = Color(0xFF101114)
private val VoyageBackground = Color(0xFF2B1B13)
private val ModernBackground = Color(0xFF101114)

/** Width ÷ height of the logo canvas the hat and wordmark share (both cropped identically). */
private const val LogoAspect = 995f / 246f

/** When the intro ends (the logo has moved up and handed over). */
private const val IntroEndMs = 2650f

private fun phase(t: Float, start: Float, end: Float) = ((t - start) / (end - start)).coerceIn(0f, 1f)

private val Settle = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * MugiVerse intro (Approved_Intro.gif / ANIMATION_SPEC.md):
 * the wordmark fades in (0–350 ms) under a champagne compass whose needle turns to rest (~1 s);
 * the straw hat floats straight down onto the M (300–1550 ms) and settles by ~1650 ms;
 * the compass fades (1750–2200 ms) and the finished logo moves up (2100–2650 ms) into the next
 * screen. The hat and wordmark are the supplied layers drawn at the same coordinates, so the last
 * frame is exactly the static logo. Tap to skip; with reduced motion the logo shows briefly.
 * No network and no fixed wait: [onFinished] runs as soon as the motion ends.
 */
@Composable
fun MugiVerseIntro(onFinished: () -> Unit, reduceMotion: Boolean = false) {
    var time by remember { mutableFloatStateOf(if (reduceMotion) 1650f else 0f) }
    var skipped by remember { androidx.compose.runtime.mutableStateOf(false) }
    val done by rememberUpdatedState(onFinished)
    LaunchedEffect(reduceMotion, skipped) {
        if (skipped) {
            done()
            return@LaunchedEffect
        }
        if (reduceMotion) {
            kotlinx.coroutines.delay(350)
        } else {
            // Advanced by drawn frames (at most 34 ms each) so a busy cold start can't skip the motion.
            var last = -1L
            var t = time
            while (t < IntroEndMs) {
                androidx.compose.runtime.withFrameNanos { now ->
                    if (last >= 0) t = (t + ((now - last) / 1_000_000f).coerceAtMost(34f)).coerceAtMost(IntroEndMs)
                    last = now
                }
                time = t
            }
        }
        done()
    }

    val wordmarkAlpha = phase(time, 0f, 350f)
    val needleTurn = FastOutSlowInEasing.transform(phase(time, 0f, 1000f))
    val compassAlpha = phase(time, 0f, 250f) * (1f - phase(time, 1750f, 2200f))
    val hatFall = Settle.transform(phase(time, 300f, 1550f))
    val hatAlpha = phase(time, 300f, 650f)
    val moveUp = FastOutSlowInEasing.transform(phase(time, 2100f, 2650f))

    // Modern: smooth gold hat on midnight; Voyage: woven straw hat on walnut
    val modern = MugiLookChoice.isModern()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(if (modern) ModernBackground else VoyageBackground)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skipped = true }
            .semantics { contentDescription = "MugiVerse. Tap to skip." },
        contentAlignment = Alignment.Center,
    ) {
        val unit = minOf(maxWidth, maxHeight)
        val compassSize = unit * 0.34f
        // compass sits above the logo; the logo then rises toward the top of the screen
        Canvas(
            Modifier
                .size(compassSize)
                .offset(y = -(compassSize * 0.55f))
                .graphicsLayer { alpha = compassAlpha },
        ) {
            drawIntroCompass(needleDegrees = -150f + 150f * needleTurn + 32f)
        }
        Box(
            Modifier
                .fillMaxWidth(0.82f)
                .widthIn(max = 520.dp)
                .aspectRatio(LogoAspect)
                .offset(y = compassSize * 0.45f)
                .graphicsLayer {
                    translationY = -moveUp * (maxHeight.toPx() * 0.32f + compassSize.toPx() * 0.45f)
                    alpha = 1f - phase(time, 2450f, 2650f)
                },
        ) {
            Image(
                painterResource(if (modern) Res.drawable.mugi_intro_wordmark_modern else Res.drawable.mugi_intro_wordmark),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = wordmarkAlpha },
            )
            // the hat floats straight down (no turning or stretching) and lands on the M
            Image(
                painterResource(if (modern) Res.drawable.mugi_intro_hat_modern else Res.drawable.mugi_intro_hat),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    translationY = -(1f - hatFall) * size.height * 1.6f
                    alpha = hatAlpha
                },
            )
        }
    }
}

/** Champagne-gold compass on a midnight dial with a graphite ring, precision ticks and a two-tone needle. */
private fun DrawScope.drawIntroCompass(needleDegrees: Float) {
    val r = size.minDimension / 2f
    val c = center
    drawCircle(Brush.radialGradient(listOf(Graphite, Midnight), c, r), r, c)
    drawCircle(Brush.sweepGradient(listOf(ChampagneLight, Champagne, ChampagneLight, Champagne, ChampagneLight), c), r * 0.97f, c, style = Stroke(r * 0.06f))
    drawCircle(Champagne.copy(alpha = 0.55f), r * 0.80f, c, style = Stroke(r * 0.012f))
    for (i in 0 until 72) {
        val major = i % 18 == 0
        val minor = i % 6 == 0
        val a = (i * 5f - 90f) * PI.toFloat() / 180f
        val outer = r * 0.88f
        val inner = r * (if (major) 0.74f else if (minor) 0.79f else 0.83f)
        drawLine(
            Champagne.copy(alpha = if (major) 1f else 0.7f),
            Offset(c.x + cos(a) * inner, c.y + sin(a) * inner),
            Offset(c.x + cos(a) * outer, c.y + sin(a) * outer),
            strokeWidth = r * (if (major) 0.022f else 0.010f),
            cap = StrokeCap.Round,
        )
    }
    rotate(needleDegrees, c) {
        val tip = r * 0.66f
        val half = r * 0.10f
        val north = Path().apply { moveTo(c.x, c.y - tip); lineTo(c.x + half, c.y); lineTo(c.x - half, c.y); close() }
        val south = Path().apply { moveTo(c.x, c.y + tip); lineTo(c.x + half, c.y); lineTo(c.x - half, c.y); close() }
        // faceted: each half split into a light and a dark side
        drawPath(north, ChampagneLight)
        drawPath(Path().apply { moveTo(c.x, c.y - tip); lineTo(c.x + half, c.y); lineTo(c.x, c.y); close() }, Champagne)
        drawPath(south, Graphite.copy(alpha = 0.95f))
        drawPath(Path().apply { moveTo(c.x, c.y + tip); lineTo(c.x - half, c.y); lineTo(c.x, c.y); close() }, Color(0xFF4A4B50))
    }
    drawCircle(Champagne, r * 0.07f, c)
    drawCircle(Midnight, r * 0.03f, c)
}
