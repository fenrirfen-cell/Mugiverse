package com.nuvio.app.mugi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.face_bear
import nuvio.composeapp.generated.resources.face_beard
import nuvio.composeapp.generated.resources.face_bob
import nuvio.composeapp.generated.resources.face_braids
import nuvio.composeapp.generated.resources.face_cat
import nuvio.composeapp.generated.resources.face_curls
import nuvio.composeapp.generated.resources.face_kid
import nuvio.composeapp.generated.resources.face_music
import nuvio.composeapp.generated.resources.face_owl
import nuvio.composeapp.generated.resources.face_scarf
import nuvio.composeapp.generated.resources.face_silver
import nuvio.composeapp.generated.resources.face_wolf
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** The drawn faces a profile can use (our own drawings). [key] is what's saved, so never rename one. */
enum class MugiFace(val key: String, val label: String, val art: DrawableResource) {
    WOLF("wolf", "Wolf captain", Res.drawable.face_wolf),
    CAT("cat", "Cat", Res.drawable.face_cat),
    BEAR("bear", "Bear", Res.drawable.face_bear),
    OWL("owl", "Owl", Res.drawable.face_owl),
    BEARD("beard", "Man with a beard", Res.drawable.face_beard),
    BOB("bob", "Woman with long hair", Res.drawable.face_bob),
    CURLS("curls", "Man with curls and glasses", Res.drawable.face_curls),
    KID("kid", "Kid with freckles", Res.drawable.face_kid),
    BRAIDS("braids", "Girl with braids", Res.drawable.face_braids),
    SCARF("scarf", "Woman with a headscarf", Res.drawable.face_scarf),
    SILVER("silver", "Woman with silver hair", Res.drawable.face_silver),
    MUSIC("music", "Blond with headphones", Res.drawable.face_music),
}

/**
 * The picture of each profile: a drawn face, or a photo of your own (owner, Dec 22). Kept on the phone for all
 * profiles together, because the picker shows everyone. A profile without one gets an animal by its place in the list.
 */
object MugiProfilePictures {
    private const val FACE = "face:"
    private const val PHOTO = "photo:"

    /** Filled in by the Android app. */
    var load: ((id: String) -> String?)? = null
    var save: ((id: String, picture: String?) -> Unit)? = null
    /** Opens the phone's own photo picker; gives back the saved picture, or nothing when you change your mind. */
    var pickPhoto: (((String) -> Unit) -> Unit)? = null

    private val changes = mutableIntStateOf(0)

    fun face(f: MugiFace) = FACE + f.key
    fun photo(path: String) = PHOTO + path
    fun faceOf(picture: String?): MugiFace? = picture?.takeIf { it.startsWith(FACE) }?.removePrefix(FACE)?.let { k -> MugiFace.entries.firstOrNull { it.key == k } }
    fun photoOf(picture: String?): String? = picture?.takeIf { it.startsWith(PHOTO) }?.removePrefix(PHOTO)?.takeIf { it.isNotBlank() }

    /** The owner starts as the wolf captain; the others get the animals in turn. */
    fun starter(place: Int): String = face(MugiFace.entries[((place % 4) + 4) % 4])

    fun of(id: String, profiles: List<MugiLocalProfiles.Profile>): String {
        changes.intValue // read, so the pictures on screen follow a change
        val saved = load?.invoke(id)
        if (faceOf(saved) != null || photoOf(saved) != null) return saved!!
        return starter(profiles.indexOfFirst { it.id == id }.coerceAtLeast(0))
    }

    fun set(id: String, picture: String?) {
        save?.invoke(id, picture)
        changes.intValue++
    }
}

/** The picture on the profile's colour, cut to the shape around it. */
@Composable
internal fun MugiProfilePicture(picture: String, colorHex: String, modifier: Modifier = Modifier) {
    val base = hexColor(colorHex)
    Box(modifier.background(Brush.verticalGradient(listOf(MugiSlant.light(base), MugiSlant.dark(base))))) {
        val photo = MugiProfilePictures.photoOf(picture)
        if (photo != null) {
            AsyncImage(model = "file://$photo", contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            val f = MugiProfilePictures.faceOf(picture) ?: MugiFace.WOLF
            Image(painterResource(f.art), null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, 0.4f), modifier = Modifier.fillMaxSize())
        }
    }
}

/** Your own photo first (when the phone has a picker), then the drawn faces. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfilePictureChoices(selected: String, colorHex: String, onPick: (String) -> Unit) {
    @Composable
    fun tile(label: String, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).border(2.5.dp, if (on) Color.White else Color.Transparent, CircleShape).padding(4.dp).clip(CircleShape)
                .clickable(role = Role.RadioButton, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label; this.selected = on },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MugiProfilePictures.pickPhoto?.let { pick ->
            val photo = MugiProfilePictures.photoOf(selected)
            tile("Your own photo", photo != null, { pick { onPick(it) } }) {
                if (photo != null) MugiProfilePicture(selected, colorHex, Modifier.fillMaxSize())
                else Box(Modifier.fillMaxSize().background(Color(0x24FFFFFF)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PhotoCamera, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }
        MugiFace.entries.forEach { f ->
            val key = MugiProfilePictures.face(f)
            tile(f.label, key == selected, { onPick(key) }) { MugiProfilePicture(key, colorHex, Modifier.fillMaxSize()) }
        }
    }
}
