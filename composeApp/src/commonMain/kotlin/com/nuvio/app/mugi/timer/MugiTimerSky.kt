package com.nuvio.app.mugi.timer

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The colours of one time of day (owner-approved: morning, day, sunset, night). */
data class SkyLook(
    val sky: List<Color>, val hills: List<Color>, val ground: Color,
    /** The line, sun and lit things. */
    val light: Color,
    val button: List<Color>, val onButton: Color,
    /** Glass behind text: always dark enough for white words. */
    val glass: Color,
    val stars: Float, val clouds: Float,
)

object MugiTimerSky {
    val stops = listOf(0f, 0.38f, 0.62f, 0.78f)
    val Morning = SkyLook(
        listOf(Color(0xFF4A5FB8), Color(0xFFB777B0), Color(0xFFFF9F8C), Color(0xFFFFD9A0)), listOf(Color(0xFFC97F9E), Color(0xFF8C5688), Color(0xFF54386E)), Color(0xFF2A2148),
        Color(0xFFFFD66B), listOf(Color(0xFFFFB58A), Color(0xFFFFE0A0)), Color(0xFF4A2038), Color(0x9E2A1E50), 0f, 0.35f,
    )
    val Day = SkyLook(
        listOf(Color(0xFF1767B8), Color(0xFF3490DA), Color(0xFF7FC1EC), Color(0xFFBFE6FA)), listOf(Color(0xFF5FA6B8), Color(0xFF2F8573), Color(0xFF1C6353)), Color(0xFF0F4238),
        Color(0xFFFFD34D), listOf(Color(0xFFFFD34D), Color(0xFFFFEBA0)), Color(0xFF3A2A00), Color(0x9E08305C), 0f, 0.85f,
    )
    val Sunset = SkyLook(
        listOf(Color(0xFF3B2A7E), Color(0xFFA03F86), Color(0xFFF2695C), Color(0xFFFFB45E)), listOf(Color(0xFFA3436F), Color(0xFF6A2C62), Color(0xFF3E1D4C)), Color(0xFF1E0F30),
        Color(0xFFFF9F43), listOf(Color(0xFFFF9F5A), Color(0xFFFFD08A)), Color(0xFF45162E), Color(0x9E28103C), 0f, 0.22f,
    )
    val Night = SkyLook(
        listOf(Color(0xFF0B0830), Color(0xFF3A2280), Color(0xFFA2549F), Color(0xFFFF9E86)), listOf(Color(0xFF6B3A8E), Color(0xFF41246C), Color(0xFF231347)), Color(0xFF0C0722),
        Color(0xFFFFDDA4), listOf(Color(0xFFFFC98A), Color(0xFFFFE9B8)), Color(0xFF3A1B4A), Color(0x9E0E0828), 1f, 0f,
    )

    fun isNight(hour: Float) = hour >= 20f || hour < 5f

    /** The sky at [hour]: each one fades into the next over the 40 minutes around its start. */
    fun at(hour: Float): SkyLook {
        val h = ((hour % 24) + 24) % 24
        val turns = listOf(5f to (Night to Morning), 9f to (Morning to Day), 17f to (Day to Sunset), 20f to (Sunset to Night))
        turns.forEach { (t, p) -> if (h > t - 1 / 3f && h < t + 1 / 3f) return mix(p.first, p.second, (h - t + 1 / 3f) * 1.5f) }
        return when { h < 5 || h >= 20 -> Night; h < 9 -> Morning; h < 17 -> Day; else -> Sunset }
    }

    private fun mix(a: SkyLook, b: SkyLook, k: Float): SkyLook {
        fun l(x: List<Color>, y: List<Color>) = x.indices.map { lerp(x[it], y[it], k) }
        return SkyLook(l(a.sky, b.sky), l(a.hills, b.hills), lerp(a.ground, b.ground, k), lerp(a.light, b.light, k), l(a.button, b.button), lerp(a.onButton, b.onButton, k), lerp(a.glass, b.glass, k), a.stars + (b.stars - a.stars) * k, a.clouds + (b.clouds - a.clouds) * k)
    }

    /** Fixed little numbers (no randomness at draw time). */
    private fun spread(i: Int, salt: Int): Float { val v = sin((i * 127.1f + salt * 311.7f)) * 43758.547f; return v - kotlin.math.floor(v) }

    private fun DrawScope.hill(y: Float, tall: Float, color: Color, salt: Int) {
        val n = 5; val step = size.width / n
        val p = Path().apply {
            moveTo(0f, size.height); lineTo(0f, y)
            for (i in 0 until n) {
                val from = i * step; val up = if (i % 2 == salt % 2) -tall * (0.7f + spread(i, salt) * 0.6f) else tall * 0.45f
                cubicTo(from + step * 0.35f, y + up, from + step * 0.65f, y + up, from + step, y)
            }
            lineTo(size.width, size.height); close()
        }
        drawPath(p, color)
    }

    private fun DrawScope.pine(x: Float, foot: Float, k: Float, color: Color) {
        val p = Path().apply {
            moveTo(x, foot - 62 * k)
            listOf(15f to 26f, 20f to 46f, 24f to 66f).forEachIndexed { i, (half, down) ->
                lineTo(x + half * k, foot - 62 * k + down * k)
                if (i < 2) lineTo(x + half * 0.5f * k, foot - 62 * k + down * k)
            }
            lineTo(x - 24 * k, foot + 4 * k)
            listOf(20f to 46f, 15f to 26f).forEach { (half, down) -> lineTo(x - half * 0.6f * k, foot - 62 * k + down * k); lineTo(x - half * k, foot - 62 * k + down * k) }
            close()
        }
        drawPath(p, color)
    }

    private fun DrawScope.cloud(x: Float, y: Float, k: Float, a: Float) {
        val c = Color.White.copy(alpha = a)
        // one shape, so the see-through parts don't add up
        val p = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(x, y + 22 * k, x + 120 * k, y + 48 * k, CornerRadius(13 * k)))
        }
        listOf(Triple(42f, 24f, 22f), Triple(74f, 18f, 27f), Triple(98f, 30f, 15f)).forEach { (cx, cy, r) ->
            val o = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(x + cx * k, y + cy * k), r * k)) }
            p.op(p, o, androidx.compose.ui.graphics.PathOperation.Union)
        }
        drawPath(p, c)
    }

    @Composable
    fun Background(look: SkyLook, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val d = density
            drawRect(Brush.verticalGradient(*stops.mapIndexed { i, s -> s to look.sky[i] }.toTypedArray()))
            if (look.stars > 0f) for (i in 0 until 110) drawCircle(
                Color.White.copy(alpha = look.stars * (0.3f + 0.7f * spread(i, 1))), (0.6f + 1.2f * spread(i, 2)) * d,
                Offset(size.width * spread(i, 3), size.height * 0.62f * spread(i, 4)),
            )
            if (look.clouds > 0f) {
                cloud(size.width * 0.66f, size.height * 0.13f, d, look.clouds)
                cloud(-34 * d, size.height * 0.17f, 0.8f * d, look.clouds * 0.8f)
                cloud(size.width * 0.7f, size.height * 0.55f, 0.9f * d, look.clouds * 0.9f)
            }
            hill(size.height * 0.665f, 30 * d, look.hills[0], 0)
            hill(size.height * 0.725f, 26 * d, look.hills[1], 1)
            hill(size.height * 0.78f, 20 * d, look.hills[2], 2)
            drawRect(look.ground, Offset(0f, size.height * 0.83f), Size(size.width, size.height * 0.17f))
            val foot = size.height * 0.836f
            listOf(0.045f to 1.5f, 0.13f to 1.1f, 0.21f to 0.8f, 0.955f to 1.6f, 0.86f to 1.15f, 0.78f to 0.8f).forEach { (x, k) -> pine(size.width * x, foot, k * d, look.ground) }
        }
    }

    /** The line around the time, with the sun or the moon where it is now. [left] goes from 1 to 0. */
    fun DrawScope.dial(left: Float, look: SkyLook, night: Boolean) {
        val wide = 7 * density
        val r = size.minDimension / 2 - 40 * density
        val c = center
        drawCircle(look.glass.copy(alpha = 0.44f), r, c)
        drawCircle(Color.White.copy(alpha = 0.3f), r, c, style = Stroke(wide))
        val box = Size(r * 2, r * 2)
        drawArc(look.light, -90f, 360f * left.coerceIn(0f, 1f), false, Offset(c.x - r, c.y - r), box, style = Stroke(wide, cap = StrokeCap.Round))
        val a = (-90 + 360 * left.coerceIn(0f, 1f)) * PI.toFloat() / 180
        val at = Offset(c.x + r * cos(a), c.y + r * sin(a))
        orb(at, 21 * density, look, night)
    }

    fun DrawScope.orb(at: Offset, r: Float, look: SkyLook, night: Boolean) {
        drawCircle(Brush.radialGradient(listOf(Color(0xCCFFF0C4), Color(0x00FFE08A)), at, r * 1.9f + 1f), r * 1.9f, at)
        if (night) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFDF2), Color(0xFFF0C488)), Offset(at.x - r * 0.25f, at.y - r * 0.3f), r * 1.5f), r, at)
            listOf(Triple(-0.28f, 0.24f, 0.22f), Triple(0.32f, -0.22f, 0.14f), Triple(0.22f, 0.42f, 0.11f)).forEach { (x, y, k) -> drawCircle(Color(0x73DDA868), r * k, Offset(at.x + r * x, at.y + r * y)) }
        } else {
            for (i in 0 until 10) {
                val t = i * PI.toFloat() / 5
                drawLine(look.light, Offset(at.x + r * 1.27f * cos(t), at.y + r * 1.27f * sin(t)), Offset(at.x + r * 1.65f * cos(t), at.y + r * 1.65f * sin(t)), r * 0.2f, StrokeCap.Round)
            }
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF7C9), look.light), Offset(at.x - r * 0.2f, at.y - r * 0.3f), r * 1.5f), r, at)
        }
    }
}
