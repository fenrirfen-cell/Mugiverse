package com.nuvio.app.mugi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_logo
import nuvio.composeapp.generated.resources.mugi_logo_modern
import org.jetbrains.compose.resources.painterResource

/**
 * MugiVerse local profiles, as the Android app exposes them (stored on the phone by the Read side's
 * MugiProfileStore). Null functions mean profiles aren't available on this platform.
 */
object MugiLocalProfiles {
    data class Profile(val id: String, val name: String, val colorHex: String, val kind: String, val hasPin: Boolean) {
        val isOwner: Boolean get() = kind == "OWNER"
        val isKids: Boolean get() = kind == "KIDS"
    }

    var list: (() -> List<Profile>)? = null
    var activeId: (() -> String)? = null
    /** Makes [id] active and restarts the app as that profile (the chooser is skipped once). */
    var switchTo: ((String) -> Unit)? = null
    var checkPin: ((id: String, pin: String) -> Boolean)? = null
    var lockedSeconds: (() -> Long)? = null
    var setPin: ((id: String, pin: String?) -> Unit)? = null
    /** Adds a profile (Kids when [kids]) and returns its id. */
    var create: ((name: String, colorHex: String, kids: Boolean) -> String)? = null
    var rename: ((id: String, name: String, colorHex: String) -> Unit)? = null
    /** Removes a profile and its data (never the owner or the profile in use). */
    var delete: ((id: String) -> Unit)? = null
    var adultContent: ((id: String) -> Boolean)? = null
    var setAdultContent: ((id: String, on: Boolean) -> Unit)? = null
    /** Fresh install that hasn't been set up yet. */
    var needsWelcome: (() -> Boolean)? = null
    var finishWelcome: ((name: String, colorHex: String) -> Unit)? = null
    /** Owner PIN recovery: makes a new one-time code (shown once), or resets the owner PIN with one. */
    var createRecoveryCode: (() -> String)? = null
    var hasRecoveryCode: (() -> Boolean)? = null
    var recoverOwner: ((code: String, newPin: String) -> Boolean)? = null

    /** A recovery code waiting to be shown to the owner (once). */
    val pendingRecoveryCode = androidx.compose.runtime.mutableStateOf<String?>(null)

    /** Sets the owner PIN and makes a fresh recovery code to show. */
    fun setOwnerPin(ownerId: String, pin: String) {
        setPin?.invoke(ownerId, pin)
        createRecoveryCode?.invoke()?.let { pendingRecoveryCode.value = it }
    }

    /** Restarts the app as the same profile (to apply a Safe Browse change). */
    var restart: (() -> Unit)? = null
    /** Restarts the app straight to "Who's exploring?" (Profile → Switch). */
    var showChooser: (() -> Unit)? = null
    /** True once after a profile switch restart, so the chooser isn't shown twice in a row. */
    var consumeSkipChooser: (() -> Boolean)? = null

    val available: Boolean get() = list != null && switchTo != null

    fun active(): Profile? {
        val id = activeId?.invoke() ?: return null
        return list?.invoke()?.firstOrNull { it.id == id }
    }

    /** The app is running as a Kids profile. */
    val isKids: Boolean get() = com.nuvio.app.core.storage.MugiLocalProfileGate.isKids
}

internal val AvatarColors = listOf("#6FB24A", "#4F8FE8", "#E2804A", "#C462C9", "#3FB8A8", "#E0B341")

internal fun hexColor(hex: String): Color =
    runCatching { Color(("FF" + hex.removePrefix("#")).toLong(16)) }.getOrDefault(Color(0xFF6FB24A))

/**
 * "Who's exploring?" — shown after the intro on every fresh start (not when coming back from the
 * background). Picking the profile the app is already running as just continues; picking another
 * asks for its PIN (if any) and restarts as that profile, so no data from the previous profile is
 * shown. Adding a profile needs the owner's PIN (set one first if the owner has none).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MugiProfileChooser(onContinue: () -> Unit) {
    var profiles by remember { mutableStateOf(MugiLocalProfiles.list?.invoke().orEmpty()) }
    val active = remember { MugiLocalProfiles.activeId?.invoke() }
    var pinFor by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var pinPurpose by remember { mutableStateOf("open") } // open | add
    var adding by remember { mutableStateOf(false) }
    var settingOwnerPin by remember { mutableStateOf(false) }
    var afterOwnerPin by remember { mutableStateOf("add") } // add | manage
    var managing by remember { mutableStateOf(false) }
    val modern = MugiLookChoice.isModern()
    val accent = MugiAccent.current()
    val owner = profiles.firstOrNull { it.isOwner }

    fun pick(p: MugiLocalProfiles.Profile) {
        if (p.id == active) {
            // already running as this profile; still ask for its PIN when it has one
            if (p.hasPin) { pinPurpose = "open"; pinFor = p } else onContinue()
        } else if (p.hasPin) {
            pinPurpose = "open"; pinFor = p
        } else {
            MugiLocalProfiles.switchTo?.invoke(p.id)
        }
    }

    Box(
        Modifier.fillMaxSize()
            .then(if (modern) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF151922), ProfileGlassBg))) else Modifier.background(Color(0xFF2B1B13)))
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(if (modern) Res.drawable.mugi_logo_modern else Res.drawable.mugi_logo),
                contentDescription = "MugiVerse",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(0.7f).widthIn(max = 360.dp).aspectRatio(995f / 246f),
            )
            Spacer(Modifier.height(28.dp))
            Text("Who's exploring?", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                profiles.forEach { p ->
                    Column(
                        Modifier
                            .width(if (modern) 96.dp else 88.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClickLabel = "Open ${p.name}") { pick(p) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (modern) ProfileAvatar(p.name, p.colorHex, 76.dp, ring = if (p.id == active) accent else Color.Transparent)
                        else Box(
                            Modifier.size(64.dp).clip(CircleShape).background(hexColor(p.colorHex))
                                .border(2.dp, if (p.id == active) accent else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(p.name.take(1).uppercase(), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(p.name, color = Color.White, fontSize = 15.sp, maxLines = 1, textAlign = TextAlign.Center)
                        if (p.isKids) {
                            Text(
                                "KIDS",
                                color = Color(0xFF101114),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF8FD16A)).padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                        if (p.hasPin) Text("🔒", fontSize = 12.sp)
                    }
                }
                if (MugiLocalProfiles.create != null && profiles.size < 6) {
                    Column(
                        Modifier
                            .width(if (modern) 96.dp else 88.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClickLabel = "Add a profile") {
                                // adding a profile is an owner action
                                if (owner?.hasPin == true) { pinPurpose = "add"; pinFor = owner } else { afterOwnerPin = "add"; settingOwnerPin = true }
                            }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (modern) Box(Modifier.size(76.dp).profileGlass(CircleShape), contentAlignment = Alignment.Center) {
                            Text("+", color = Color.White, fontSize = 34.sp)
                        } else Box(Modifier.size(64.dp).clip(CircleShape).border(2.dp, accent, CircleShape), contentAlignment = Alignment.Center) {
                            Text("+", color = accent, fontSize = 30.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Add", color = Color.White, fontSize = 15.sp)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Choose a profile to continue", color = Color(0xFFB4BCC8), fontSize = 13.sp)
            if (MugiLocalProfiles.rename != null && owner != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    if (modern) "✎  Manage profiles" else "Manage profiles",
                    color = if (modern) Color.White else accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .then(if (modern) Modifier.padding(top = 6.dp).profileGlass(RoundedCornerShape(24.dp)) else Modifier)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button, onClickLabel = "Manage profiles") {
                            // managing profiles is an owner action
                            if (owner.hasPin) { pinPurpose = "manage"; pinFor = owner } else { afterOwnerPin = "manage"; settingOwnerPin = true }
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }

    pinFor?.let { p ->
        PinDialog(
            title = if (pinPurpose == "add") "Owner PIN" else "PIN for ${p.name}",
            onDismiss = { pinFor = null },
            canRecover = p.isOwner,
            onPin = { pin ->
                val ok = MugiLocalProfiles.checkPin?.invoke(p.id, pin) == true
                if (ok) {
                    pinFor = null
                    when {
                        pinPurpose == "add" -> adding = true
                        pinPurpose == "manage" -> managing = true
                        p.id == active -> onContinue()
                        else -> MugiLocalProfiles.switchTo?.invoke(p.id)
                    }
                }
                ok
            },
        )
    }
    MugiRecoveryCodeHost()
    if (settingOwnerPin && owner != null) {
        NewPinDialog(
            title = "Set an owner PIN first",
            message = "Only the owner can add profiles. This PIN protects your profile and its settings.",
            onDismiss = { settingOwnerPin = false },
            onSet = { pin ->
                MugiLocalProfiles.setOwnerPin(owner.id, pin)
                settingOwnerPin = false
                profiles = MugiLocalProfiles.list?.invoke().orEmpty()
                if (afterOwnerPin == "manage") managing = true else adding = true
            },
        )
    }
    if (managing) {
        MugiManageProfilesDialog(
            activeId = active,
            onChanged = { profiles = MugiLocalProfiles.list?.invoke().orEmpty() },
            onDismiss = { managing = false },
            // the owner PIN was already checked to open Manage profiles
            onAdd = if (MugiLocalProfiles.create != null) ({ adding = true }) else null,
            refresh = profiles.size,
        )
    }
    if (adding) {
        AddProfileDialog(
            profiles = profiles,
            onDismiss = { adding = false },
            onAdd = { name, color, kids, pin ->
                val id = MugiLocalProfiles.create?.invoke(name, color, kids)
                if (id != null && !pin.isNullOrBlank()) MugiLocalProfiles.setPin?.invoke(id, pin)
                profiles = MugiLocalProfiles.list?.invoke().orEmpty()
                adding = false
            },
        )
    }
}

@Composable
internal fun PinDialog(title: String, onDismiss: () -> Unit, canRecover: Boolean = false, onPin: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var recovering by remember { mutableStateOf(false) }
    if (recovering) {
        RecoverOwnerDialog(
            onDismiss = { recovering = false },
            onRecovered = { newPin ->
                recovering = false
                onPin(newPin)
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                if (canRecover && MugiLocalProfiles.hasRecoveryCode?.invoke() == true) {
                    TextButton(onClick = { recovering = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Forgot PIN?") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (!onPin(pin)) {
                    val wait = MugiLocalProfiles.lockedSeconds?.invoke() ?: 0L
                    error = if (wait > 0) "Too many tries. Wait ${wait}s." else "Wrong PIN"
                    pin = ""
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

@Composable
internal fun NewPinDialog(title: String, message: String, onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(message, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("New PIN (4–8 digits)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedTextField(
                    value = again, onValueChange = { again = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("Repeat PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    pin.length < 4 -> "Use at least 4 digits"
                    pin != again -> "The PINs don't match"
                    else -> null
                }
                if (error == null) onSet(pin)
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Set PIN") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

@Composable
private fun AddProfileDialog(
    profiles: List<MugiLocalProfiles.Profile>,
    onDismiss: () -> Unit,
    onAdd: (name: String, color: String, kids: Boolean, pin: String?) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(AvatarColors[1]) }
    var kids by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    // With Kids on the phone, every grown-up profile needs a PIN so Kids can't open it
    val kidsExist = profiles.any { it.isKids }
    val unprotected = profiles.filter { !it.isKids && !it.hasPin }.map { it.name }
    val pinRequired = !kids && kidsExist
    val kidsBlocked = kids && unprotected.isNotEmpty()
    val ok = name.isNotBlank() && !kidsBlocked && (!pinRequired || pin.length >= 4) && (pin.isEmpty() || pin.length >= 4)
    if (MugiLookChoice.isModern()) {
        ProfileGlassPage("Add profile", onBack = onDismiss) {
            ProfileAvatarHeader(name, color)
            ProfileSectionLabel("Profile name")
            ProfileNameField(name) { name = it }
            ProfileSectionLabel("Profile color")
            ProfileColorSwatches(color) { color = it }
            if (!kids) {
                ProfileSectionLabel(if (pinRequired) "PIN (needed while Kids use this phone)" else "PIN (optional)")
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(14.dp), colors = profileFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                when {
                    kidsBlocked -> "Before adding a Kids profile, give these profiles a PIN in Manage profiles so Kids can't open them: ${unprotected.joinToString()}."
                    else -> "This profile gets its own Watch and Read library, history and settings. Adult-only sources stay hidden until the owner allows them."
                },
                fontSize = 13.sp, color = if (kidsBlocked) ProfileDanger else ProfileMuted, modifier = Modifier.padding(top = 12.dp),
            )
            ProfileSpacer(20.dp)
            ProfileButton("Save", enabled = ok) { onAdd(name, color, kids, pin.ifBlank { null }?.takeIf { !kids }) }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a profile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AvatarColors.forEach { hex ->
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(hexColor(hex))
                                .border(3.dp, if (hex == color) Color.White else Color.Transparent, CircleShape)
                                .clickable(onClickLabel = "Colour") { color = hex },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Kids profiles are off for now (safety features removed)
                if (false) androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Switch, onClickLabel = "Kids profile") { kids = !kids },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Kids profile", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Safe Browse locked on", fontSize = 13.sp)
                    }
                    androidx.compose.material3.Switch(checked = kids, onCheckedChange = { kids = it })
                }
                if (!kids) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                        label = { Text(if (pinRequired) "PIN (needed while Kids use this phone)" else "PIN (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        kidsBlocked -> "Before adding a Kids profile, give these profiles a PIN in Manage profiles so Kids can't open them: ${unprotected.joinToString()}."
                        kids -> "Kids get their own library and history. Add-ons, plugins, extensions and web pages are off, and only the owner can change that."
                        else -> "This profile gets its own Watch and Read library, history and settings. Adult-only sources stay hidden until the owner allows them."
                    },
                    fontSize = 13.sp,
                    color = if (kidsBlocked) Color(0xFFFF8A80) else Color.Unspecified,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (ok) onAdd(name, color, kids, pin.ifBlank { null }?.takeIf { !kids }) }, enabled = ok, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

/** Shows a new owner recovery code once, so the owner can write it down. */
@Composable
internal fun MugiRecoveryCodeHost() {
    val code = MugiLocalProfiles.pendingRecoveryCode.value ?: return
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Write down your recovery code") },
        text = {
            Column {
                Text(
                    "If you forget the owner PIN, this code lets you set a new one. Keep it somewhere Kids can't find it. " +
                        "It's shown only now, and it works once.",
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(14.dp))
                Text(code, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { MugiLocalProfiles.pendingRecoveryCode.value = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("I've written it down")
            }
        },
    )
}

@Composable
private fun RecoverOwnerDialog(onDismiss: () -> Unit, onRecovered: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset the owner PIN") },
        text = {
            Column {
                Text("Enter the recovery code you wrote down when you set the owner PIN.", fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = code, onValueChange = { code = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(14); error = null },
                    label = { Text("Recovery code") }, singleLine = true,
                )
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("New PIN (4–8 digits)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedTextField(
                    value = again, onValueChange = { again = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("Repeat PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    pin.length < 4 -> "Use at least 4 digits"
                    pin != again -> "The PINs don't match"
                    else -> null
                }
                if (error != null) return@TextButton
                if (MugiLocalProfiles.recoverOwner?.invoke(code, pin) == true) {
                    // the old code is used up; give the owner a new one
                    MugiLocalProfiles.createRecoveryCode?.invoke()?.let { MugiLocalProfiles.pendingRecoveryCode.value = it }
                    onRecovered(pin)
                } else {
                    val wait = MugiLocalProfiles.lockedSeconds?.invoke() ?: 0L
                    error = if (wait > 0) "Too many tries. Wait ${wait}s." else "That code doesn't match"
                }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset PIN") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}
