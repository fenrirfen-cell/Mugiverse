package com.nuvio.app.voyage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.File

/**
 * Lets your Wanted poster use a photo you pick with Android's photo picker (no storage permission).
 * The picture is shrunk and copied into the app, so the original can be moved or deleted.
 */
@Composable
fun VoyagePhotoHost() {
    val context = LocalContext.current.applicationContext
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        Thread {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 600 && bounds.outHeight / (sample * 2) >= 600) sample *= 2
                val bmp = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@runCatching
                val file = File(context.filesDir, "wanted_photo_${System.currentTimeMillis()}.jpg")
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                VoyagePhoto.path.value?.let { old -> runCatching { File(old).takeIf { f -> f.name.startsWith("wanted_photo_") }?.delete() } }
                VoyagePhoto.set(file.absolutePath)
            }
        }.start()
    }
    val activityContext = LocalContext.current
    DisposableEffect(launcher) {
        VoyagePhoto.request = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        VoyagePhoto.share = { image ->
            runCatching {
                val dir = File(context.cacheDir, "wanted").apply { mkdirs() }
                val file = File(dir, "my_wanted_poster.png")
                file.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activityContext.startActivity(android.content.Intent.createChooser(send, "Share poster"))
            }
        }
        onDispose { VoyagePhoto.request = null; VoyagePhoto.share = null }
    }
}
