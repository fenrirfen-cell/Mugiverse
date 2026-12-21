package com.mugiverse.community.qr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** QR content for a friend code. Only MugiVerse understands it; it isn't a link. */
fun friendQrContent(code: String): String = "MUGIFRIEND:$code"

/** Reads a scanned QR (or pasted text) back into a friend code; null if it isn't one. */
fun friendCodeFrom(scanned: String?): String? {
    val raw = scanned?.trim()?.uppercase() ?: return null
    val body = raw.removePrefix("MUGIFRIEND:").replace(Regex("[^A-Z0-9]"), "")
    return if (body.length == 15) body.chunked(5).joinToString("-") else null
}

/** A square QR module grid (true = dark), made on the device; null if it can't be encoded. */
expect fun qrModules(text: String): List<BooleanArray>?

/**
 * Opens the scanner. The camera permission is requested by the scanner only at this moment;
 * returns a launcher to call from a button. [onResult] gets the scanned text or null.
 */
@Composable
expect fun rememberQrScanner(onResult: (String?) -> Unit): () -> Unit

@Composable
fun FriendQrCode(code: String, size: Dp = 200.dp) {
    val modules = remember(code) { qrModules(friendQrContent(code)) } ?: return
    Canvas(Modifier.size(size).semantics { contentDescription = "QR code for your friend code" }) {
        drawRect(Color.White)
        val quiet = 2
        val n = modules.size + quiet * 2
        val cell = this.size.minDimension / n
        modules.forEachIndexed { y, row ->
            row.forEachIndexed { x, dark ->
                if (dark) drawRect(Color.Black, Offset((x + quiet) * cell, (y + quiet) * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}
