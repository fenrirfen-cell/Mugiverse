package com.nuvio.app.mugi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_open_art
import nuvio.composeapp.generated.resources.mugi_open_compass
import nuvio.composeapp.generated.resources.mugi_open_icon
import nuvio.composeapp.generated.resources.mugi_open_letters
import org.jetbrains.compose.resources.imageResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Everything below is placed on a page of this size (the approved video), which is then fitted to the screen. */
private const val PageW = 540f
private const val PageH = 1170f
private const val MidX = PageW / 2
private const val MidY = PageH / 2

/** When the opening is over, in seconds. */
internal const val MugiIntroEnd = 2.43f

/** The opening's first picture is there: the phone's own start screen, which shows the same icon, may go. */
object MugiIntroReady {
    @kotlin.concurrent.Volatile
    var ready = false
}

/** A moment where everything stands still and is there, for people who turned motion off. */
private const val StillAt = 1.9f

internal fun mugiPhase(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun smooth(x: Float) = x * x * (3 - 2 * x)
private fun out(x: Float) = 1 - (1 - x).pow(3)

/** One letter of the name: where it is in the letters picture, and where it stands in the name (1211 × 393). */
private class Letter(val x: Int, val y: Int, val w: Int, val h: Int, val atX: Int, val atY: Int)

private val Name = listOf(
    Letter(4, 4, 338, 358, 18, 18), Letter(350, 4, 188, 216, 290, 60), Letter(546, 4, 176, 240, 432, 58), Letter(730, 4, 84, 198, 557, 62),
    Letter(822, 4, 349, 239, 628, 56), Letter(1179, 4, 218, 260, 874, 49), Letter(1405, 4, 162, 202, 1032, 69),
)

/** The picture as a net of points: the smoke between them drifts, he and the moon stand still. */
private class Smoke(private val art: ImageBitmap) {
    private val cols = 28
    private val rows = 18
    private val at = ArrayList<Offset>()
    private val free = ArrayList<Float>()
    private val white = ArrayList<Color>()
    private val order = ArrayList<Int>()
    private val paint = Paint().apply { shader = ImageShader(art); filterQuality = FilterQuality.Medium; isAntiAlias = false }

    init {
        for (r in 0..rows) for (c in 0..cols) {
            val x = art.width * c / cols.toFloat()
            val y = art.height * r / rows.toFloat()
            at += Offset(x, y)
            white += Color.White
            val him = exp(-(((x - 690) / 250).pow(4) + ((y - 340) / 260).pow(4)))
            val moon = 1 / (1 + exp(((hypot(x - 985, y - 265) - 205) / 24).coerceIn(-30f, 30f)))
            val edge = if (r == 0 || c == 0 || r == rows || c == cols) 0f else 1f
            free += 7f * (1 - him) * (1 - moon) * edge
        }
        for (r in 0 until rows) for (c in 0 until cols) {
            val a = r * (cols + 1) + c
            val b = a + cols + 1
            order += a; order += a + 1; order += b
            order += a + 1; order += b + 1; order += b
        }
    }

    fun draw(scope: DrawScope, t: Float) = with(scope) {
        // phones too old to bend a picture show it still
        drawImage(art)
        val from = at.mapIndexed { i, p ->
            val a = free[i]
            Offset(
                p.x + a * sin(p.y / 70 + t * 2.6f) + a * 0.6f * sin(p.x / 95 - t * 2f),
                p.y + a * 0.8f * sin(p.x / 80 + t * 2.3f),
            )
        }
        drawIntoCanvas { it.drawVertices(Vertices(VertexMode.Triangles, at, from, white, order), BlendMode.Modulate, paint) }
    }
}

/**
 * The opening, "The cut" (owner-approved video, Jan 1): the app icon as the phone's start screen leaves it, its compass
 * turning; a flash of light cuts the icon in two and the halves slide apart; behind them he stands under the moon; the
 * name lands letter by letter, the compass comes to rest, and the page rushes past into the app.
 *
 * Tap to skip. With reduced motion the finished page shows briefly. Nothing here waits for the network: [onFinished] runs
 * as soon as the motion ends.
 */
@Composable
fun MugiVerseIntro(onFinished: () -> Unit, reduceMotion: Boolean = false) {
    var time by remember { mutableFloatStateOf(if (reduceMotion) StillAt else 0f) }
    var skipped by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onFinished)
    LaunchedEffect(reduceMotion, skipped) {
        if (skipped) {
            done()
            return@LaunchedEffect
        }
        // the first picture is drawn before the phone's start screen lets go of the same icon
        withFrameNanos { }
        withFrameNanos { }
        MugiIntroReady.ready = true
        if (reduceMotion) {
            kotlinx.coroutines.delay(600)
        } else {
            // Advanced by drawn frames (short ones while the app is still starting) so a busy cold start can't skip the
            // motion; a slow phone shows fewer pictures of it, not a longer one.
            var last = -1L
            var t = time
            while (t < MugiIntroEnd) {
                withFrameNanos { now ->
                    if (last >= 0) t = (t + ((now - last) / 1_000_000_000f).coerceAtMost(if (t < 0.27f) 0.034f else 0.1f)).coerceAtMost(MugiIntroEnd)
                    last = now
                }
                time = t
            }
        }
        done()
    }

    val art = imageResource(Res.drawable.mugi_open_art)
    val icon = imageResource(Res.drawable.mugi_open_icon)
    val compass = imageResource(Res.drawable.mugi_open_compass)
    val letters = imageResource(Res.drawable.mugi_open_letters)
    val smoke = remember(art) { Smoke(art) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skipped = true }
            .semantics { contentDescription = "MugiVerse. Tap to skip." },
    ) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                val z = mugiPhase(time, 2.05f, MugiIntroEnd)
                alpha = 1f - smooth(z)
                scaleX = 1f + 0.5f * z * z
                scaleY = scaleX
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.4f)
            },
        ) {
            val t = time
            val fit = minOf(size.width / PageW, size.height / PageH)
            val halfW = size.width / 2 / fit
            val halfH = size.height / 2 / fit
            // the start screen shows the icon 190 dp wide, whatever the screen
            val iconW = 190.dp.toPx() / fit
            translate(size.width / 2 - MidX * fit, size.height / 2 - MidY * fit) {
                scale(fit, fit, Offset.Zero) {
                    val (sx, sy) = shake(t, 0.42f, 10f, 0.25f) + shake(t, 1.42f, 6f, 0.18f)
                    translate(sx, sy) { page(t, smoke, icon, compass, letters, halfW, halfH, iconW) }
                }
            }
        }
    }
}

private fun shake(t: Float, at: Float, much: Float, long: Float): Offset {
    val k = mugiPhase(t, at, at + long)
    if (t < at || k >= 1f) return Offset.Zero
    val a = much * (1 - k) * (1 - k)
    return Offset(a * sin(t * 95), a * cos(t * 80))
}

private fun DrawScope.page(
    t: Float, smoke: Smoke, icon: ImageBitmap, compass: ImageBitmap, letters: ImageBitmap, halfW: Float, halfH: Float, iconW: Float,
) {
    val apart = mugiPhase(t, 0.42f, 0.85f).pow(2.2f)
    if (t > 0.4f) scene(t - 0.3f, 0.22f * (1 - apart), smoke)
    if (apart < 1f) {
        // the cut runs up to the right: y = MidY - (x - MidX) * Slope
        val far = halfW + 60f
        val tall = halfH * 2 + far * 2
        val d = (0.877f * (halfH + Slope * halfW) * 1.14f + 30f) * apart
        listOf(-1f, 1f).forEach { side ->
            translate(side * (0.48f * d - 0.877f * d * 0.25f), side * (0.877f * d + 0.48f * d * 0.25f)) {
                val half = Path().apply {
                    moveTo(MidX - far * 2, MidY + far * 2 * Slope)
                    lineTo(MidX + far * 2, MidY - far * 2 * Slope)
                    lineTo(MidX + far * 2, MidY - far * 2 * Slope + side * tall * 2)
                    lineTo(MidX - far * 2, MidY + far * 2 * Slope + side * tall * 2)
                    close()
                }
                clipPath(half) {
                    drawPath(half, Color.Black)
                    drawImage(icon, IntOffset.Zero, IntSize(icon.width, icon.height), IntOffset((MidX - iconW / 2).roundToInt(), (MidY - iconW / 2).roundToInt()), IntSize(iconW.roundToInt(), iconW.roundToInt()), filterQuality = FilterQuality.Medium)
                    compass(compass, Offset(MidX, MidY + iconW * 0.287f), iconW * 0.686f, 200f * smooth(mugiPhase(t, 0f, 0.35f)), 1f)
                }
                if (apart > 0f) {
                    val a = Offset(MidX - far * 2, MidY + far * 2 * Slope)
                    val b = Offset(MidX + far * 2, MidY - far * 2 * Slope)
                    drawLine(Color.White.copy(alpha = 0.25f * (1 - apart)), a, b, 15f)
                    drawLine(Color.White.copy(alpha = 1 - apart), a, b, 5f)
                }
            }
        }
    }
    // the flash
    val k = mugiPhase(t, 0.27f, 0.42f)
    if (k > 0f && t < 0.5f) {
        val from = MidX - halfW - 40f
        val x = from + (halfW * 2 + 120f) * out(k)
        val gone = 1f - mugiPhase(t, 0.42f, 0.5f)
        fun on(x: Float) = Offset(x, MidY - (x - MidX) * Slope)
        drawLine(Color.White.copy(alpha = gone), on(from), on(x), 5f, StrokeCap.Round)
        drawLine(
            Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.5f * gone)), on(x - 180f), on(x)), on(x - 180f), on(x), 22f, StrokeCap.Round,
        )
    }
    name(t, letters)
    val c = mugiPhase(t, 1.2f, 1.8f)
    if (c > 0f) {
        val glow = sin(PI.toFloat() * mugiPhase(t, 1.55f, 2.1f))
        val at = Offset(MidX, CompassY)
        if (glow > 0f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.24f * glow), Color.Transparent), at, 190f), 190f, at)
        compass(compass, at, 330f * (0.5f + 0.5f * out(c)), 540f * (1 - out(c)), (c * 4).coerceAtMost(1f))
    }
}

private const val Slope = 0.55f
private const val NameY = 735f
private const val CompassY = 885f

/** He, the moon and the smoke. */
private fun DrawScope.scene(t: Float, closer: Float, smoke: Smoke) {
    val s = 0.76f * (1 + 0.035f * t + closer)
    translate(MidX - 735f * s, 95f + 330f * 0.76f - 330f * s) { scale(s, s, Offset.Zero) { smoke.draw(this, t) } }
}

/** Each letter comes down big and lands in its place. */
private fun DrawScope.name(t: Float, letters: ImageBitmap) {
    val size = 500f / 1211f
    Name.forEachIndexed { i, l ->
        val k = mugiPhase(t, 0.82f + i * 0.06f, 0.98f + i * 0.06f)
        if (k <= 0f) return@forEachIndexed
        val big = size * (1 + 1.5f * (1 - out(k)))
        val x = MidX + (l.atX + l.w / 2f - 1211f / 2) * size
        val y = NameY + (l.atY + l.h / 2f - 393f / 2) * size
        translate(x - l.w / 2f * big, y - l.h / 2f * big) {
            scale(big, big, Offset.Zero) {
                drawImage(letters, IntOffset(l.x, l.y), IntSize(l.w, l.h), IntOffset.Zero, IntSize(l.w, l.h), alpha = (k * 3).coerceAtMost(1f), filterQuality = FilterQuality.Medium)
            }
        }
    }
}

private fun DrawScope.compass(image: ImageBitmap, at: Offset, width: Float, turn: Float, alpha: Float) {
    val s = width / image.width
    translate(at.x - width / 2, at.y - image.height * s / 2) {
        scale(s, s, Offset.Zero) {
            rotate(turn, Offset(image.width / 2f, image.height / 2f)) {
                // a soft shade under it, so it reads on the bright parts of the picture
                val mid = Offset(image.width / 2f, image.height / 2f)
                drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f * alpha), Color.Transparent), mid, image.height * 0.5f), image.height * 0.5f, mid)
                drawImage(image, alpha = alpha, filterQuality = FilterQuality.Medium)
            }
        }
    }
}
