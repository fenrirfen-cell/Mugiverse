package com.mugiverse.community.qr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

actual fun qrModules(text: String): List<BooleanArray>? = runCatching {
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0)
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
    List(m.height) { y -> BooleanArray(m.width) { x -> m.get(x, y) } }
}.getOrNull()

@Composable
actual fun rememberQrScanner(onResult: (String?) -> Unit): () -> Unit {
    // The scanner screen asks for the camera permission itself, only when it opens.
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result -> onResult(result.contents) }
    return {
        launcher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Scan a friend's MugiVerse code")
                .setBeepEnabled(false),
        )
    }
}
