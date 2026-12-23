package com.nuvio.app.mugi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Profile pictures on the phone: which one each profile uses, and the photo picker (no storage permission needed). */
object MugiProfilePhotos {
    private const val STORE = "mugi_profile_pictures"
    private fun folder(c: Context) = File(c.filesDir, "profile_photos").apply { mkdirs() }

    fun install(context: Context) {
        val app = context.applicationContext
        val store = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        MugiProfilePictures.load = { id ->
            // a photo that's gone from the phone counts as no picture
            store.getString(id, null)?.takeIf { p -> MugiProfilePictures.photoOf(p)?.let { File(it).exists() } ?: true }
        }
        MugiProfilePictures.save = { id, picture ->
            store.edit().apply { if (picture == null) remove(id) else putString(id, picture) }.commit()
            tidy(app, store.all.values.mapNotNull { MugiProfilePictures.photoOf(it as? String) }.toSet())
        }
    }

    /** Photos no profile uses any more (kept for an hour, in case one was just picked and isn't saved yet). */
    private fun tidy(c: Context, used: Set<String>) {
        val old = System.currentTimeMillis() - 3_600_000
        runCatching { folder(c).listFiles()?.filter { it.absolutePath !in used && it.lastModified() < old }?.forEach { it.delete() } }
    }

    /** A copy of about 1200 px, the right way up, so the original can be moved or deleted. */
    fun copyIn(c: Context, uri: Uri): String? = runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val k = max(info.size.width, info.size.height) / 1200f
                if (k > 1f) d.setTargetSize((info.size.width / k).roundToInt().coerceAtLeast(1), (info.size.height / k).roundToInt().coerceAtLeast(1))
            }
        } else {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
            var sample = 1
            while (max(size.outWidth, size.outHeight) / (sample * 2) >= 1200) sample *= 2
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        } ?: return@runCatching null
        val file = File(folder(c), "p_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        file.absolutePath
    }.getOrNull()
}

@Composable
fun MugiProfilePhotoHost() {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val waiting = remember { mutableStateOf<((String) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val done = waiting.value
        waiting.value = null
        if (uri == null || done == null) return@rememberLauncherForActivityResult
        scope.launch {
            val path = withContext(Dispatchers.IO) { MugiProfilePhotos.copyIn(app, uri) }
            if (path != null) done(MugiProfilePictures.photo(path)) else Toast.makeText(app, "That photo couldn't be opened. Try another one.", Toast.LENGTH_LONG).show()
        }
    }
    DisposableEffect(launcher) {
        MugiProfilePictures.pickPhoto = { done ->
            waiting.value = done
            runCatching { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        onDispose { MugiProfilePictures.pickPhoto = null }
    }
}
