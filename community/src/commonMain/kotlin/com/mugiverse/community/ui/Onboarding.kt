package com.mugiverse.community.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { Welcome, Rules, Age, Identity, Recover }

/**
 * Sign-up: Rules (accept Terms, Guidelines, Privacy) → neutral age question → anonymous username
 * and preset avatar. Nothing is pre-filled from the app's profiles. Or recover an existing account.
 */
@Composable
internal fun Onboarding(controller: CommunityController, config: CommunityConfig, onExit: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.Welcome) }
    var birthYear by rememberSaveable { mutableStateOf("") }
    var birthMonth by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    val friends = config.privateOnly
    // owner Dec 18 (39340): a way out at the top. Back on the first step leaves Friends; later steps go back to it.
    val back: () -> Unit = { if (step == Step.Welcome) onExit() else step = Step.Welcome }
    Column(
        Modifier.fillMaxSize()
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)
            .verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = back) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back", tint = CommunityGlass.Text,
                )
            }
            Text(if (friends) "MugiVerse Friends" else "MugiVerse Community", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        when (step) {
            Step.Welcome -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    if (friends) "Chat, share what you're reading, and watch together with your friends."
                    else "Join story rooms, talk about what you're watching and reading, and watch together.",
                    color = CommunityGlass.TextMuted,
                )
                Notice(
                    if (friends) "Friends uses a separate name. Your MugiVerse profiles, library and history stay private."
                    else "Community uses a separate anonymous username. Your MugiVerse profiles, library and history stay private.",
                )
                GlassButton(if (friends) "Create your Friends name" else "Create your Community identity", Modifier.fillMaxWidth()) { step = Step.Rules }
                GlassButton("I have a recovery phrase", Modifier.fillMaxWidth()) { step = Step.Recover }
                TextButton(onClick = onExit) { Text("Not now", color = CommunityGlass.TextMuted) }
            }
            Step.Rules -> RulesStep(config, onBack = { step = Step.Welcome }) { step = Step.Age }
            Step.Age -> {
                Text("How old are you?", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Enter your birth month and year. We only use it once to check you're 18 or older; it isn't saved.",
                    color = CommunityGlass.TextMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumberField("Month (1–12)", birthMonth, 2, Modifier.weight(1f)) { birthMonth = it }
                    NumberField("Year", birthYear, 4, Modifier.weight(1f)) { birthYear = it }
                }
                val valid = birthMonth.toIntOrNull() in 1..12 && (birthYear.toIntOrNull() ?: 0) in 1900..2100
                GlassButton("Continue", Modifier.fillMaxWidth(), enabled = valid) { step = Step.Identity }
                TextButton(onClick = { step = Step.Rules }) { Text("Back", color = CommunityGlass.TextMuted) }
            }
            Step.Identity -> IdentityStep(controller, config, birthYear.toInt(), birthMonth.toInt(), onBack = { step = Step.Age })
            Step.Recover -> RecoverStep(controller, onBack = { step = Step.Welcome })
        }
    }
}

@Composable
private fun RulesStep(config: CommunityConfig, onBack: () -> Unit, onAccept: () -> Unit) {
    var agreed by rememberSaveable { mutableStateOf(false) }
    Text("Before you join", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Notice(
        "Community is for adults (18+). Be kind. No links, contact details, sources or streaming links. " +
            "Tag spoilers. No sexual content, harassment, hate, threats or illegal content. " +
            "Moderators can remove posts and restrict accounts; you can appeal.",
    )
    Text(
        "Terms ${config.versions.terms} · Community Guidelines ${config.versions.guidelines} · Privacy ${config.versions.privacy}. " +
            "Read them in full at ${config.contact.rulesUrl ?: "the MugiVerse rules page"}. " +
            "Questions or appeals: ${config.contact.email ?: "the contact listed on the rules page"}.",
        color = CommunityGlass.TextMuted,
        fontSize = 13.sp,
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { agreed = !agreed }.padding(4.dp)) {
        Checkbox(checked = agreed, onCheckedChange = { agreed = it }, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue, checkmarkColor = CommunityGlass.OnIce))
        Text("I've read and agree to the Terms, Community Guidelines and Privacy Policy.", color = CommunityGlass.Text)
    }
    GlassButton("Continue", Modifier.fillMaxWidth(), enabled = agreed, onClick = onAccept)
    TextButton(onClick = onBack) { Text("Back", color = CommunityGlass.TextMuted) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdentityStep(controller: CommunityController, config: CommunityConfig, birthYear: Int, birthMonth: Int, onBack: () -> Unit) {
    var handle by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var avatar by rememberSaveable { mutableStateOf(config.avatars.first()) }
    var availability by remember { mutableStateOf<String?>(null) }
    var available by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(handle) {
        available = false
        availability = null
        if (handle.length < 3) return@LaunchedEffect
        delay(400)
        availability = try {
            val check = controller.handleAvailable(handle)
            available = check.available
            when {
                check.available -> "Available"
                check.reason == "taken" -> "Taken"
                check.reason == "format" -> "Use 3–20 letters, numbers or _, starting with a letter"
                else -> "Not allowed"
            }
        } catch (e: CommunityException) {
            e.message
        }
    }

    Text("Create your Community identity", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Text("Choose an avatar (anonymous)", color = CommunityGlass.TextMuted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        config.avatars.forEach { id ->
            Column(
                Modifier.clip(CircleShape).clickable { avatar = id }.semantics { contentDescription = "Avatar ${id.removePrefix("avatar_")}" + if (id == avatar) ", selected" else "" },
            ) { PresetAvatar(id, 52.dp, selected = id == avatar) }
        }
    }
    OutlinedTextField(
        value = handle,
        onValueChange = { handle = it.take(20) },
        label = { Text("Your username") },
        prefix = { Text("@") },
        singleLine = true,
        supportingText = { availability?.let { Text(it, color = if (available) CommunityGlass.IceBlue else CommunityGlass.Warning) } },
        colors = glassFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
    if (config.inviteOnly) {
        OutlinedTextField(
            value = invite,
            // kept exactly as typed: the owner's first code has lowercase letters and must match exactly (owner Dec 18);
            // ordinary invite codes are matched without caring about case on the server
            onValueChange = { invite = it.trim().take(48) },
            label = { Text("Invite code") },
            supportingText = { Text("Community is invite-only during testing.") },
            singleLine = true,
            colors = glassFieldColors(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Notice("Don't use your real name, email, phone number or anything that identifies you. Your local profile stays private.", warning = true)
    error?.let { Text(it, color = CommunityGlass.Danger) }
    GlassButton(if (busy) "Creating…" else "Create profile", Modifier.fillMaxWidth(), enabled = available && !busy && (!config.inviteOnly || invite.length >= 10)) {
        busy = true
        error = null
        scope.launch {
            try {
                controller.register(handle, avatar, birthYear, birthMonth, invite.ifBlank { null })
            } catch (e: CommunityException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }
    TextButton(onClick = onBack) { Text("Back", color = CommunityGlass.TextMuted) }
}

@Composable
private fun RecoverStep(controller: CommunityController, onBack: () -> Unit) {
    var phrase by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text("Recover your account", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Text("Enter your 12-word recovery phrase. Your account moves to this phone and other phones are signed out.", color = CommunityGlass.TextMuted)
    OutlinedTextField(
        value = phrase,
        onValueChange = { phrase = it.lowercase() },
        label = { Text("Recovery phrase") },
        minLines = 3,
        colors = glassFieldColors(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
    error?.let { Text(it, color = CommunityGlass.Danger) }
    GlassButton(if (busy) "Checking…" else "Recover", Modifier.fillMaxWidth(), enabled = phrase.trim().split(Regex("\\s+")).size == 12 && !busy) {
        busy = true
        scope.launch {
            try {
                controller.recover(phrase.trim())
            } catch (e: CommunityException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }
    TextButton(onClick = onBack) { Text("Back", color = CommunityGlass.TextMuted) }
}

/** Shown once after sign-up or recovery. The phrase isn't stored anywhere on the phone. */
@Composable
internal fun RecoveryPhraseScreen(phrase: String, onSaved: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Your recovery phrase", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "Write these 12 words down and keep them somewhere safe. They're the only way to get your Community account back on a new phone. " +
                "Nobody from MugiVerse will ever ask for them.",
            color = CommunityGlass.TextMuted,
        )
        Column(Modifier.fillMaxWidth().smokedGlass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            phrase.split(" ").chunked(3).forEachIndexed { row, words ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    words.forEachIndexed { i, word ->
                        Text("${row * 3 + i + 1}. $word", color = CommunityGlass.Text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { confirmed = !confirmed }) {
            Checkbox(checked = confirmed, onCheckedChange = { confirmed = it }, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue, checkmarkColor = CommunityGlass.OnIce))
            Text("I've saved my recovery phrase", color = CommunityGlass.Text)
        }
        Spacer(Modifier.height(4.dp))
        GlassButton("Done", Modifier.fillMaxWidth(), enabled = confirmed, onClick = onSaved)
    }
}

@Composable
internal fun NumberField(label: String, value: String, maxDigits: Int, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(maxDigits)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = glassFieldColors(),
        modifier = modifier,
    )
}

@Composable
internal fun glassFieldColors() = LocalFriendsSkin.current?.let { skin ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = skin.ink, unfocusedTextColor = skin.ink, focusedBorderColor = skin.ink, unfocusedBorderColor = skin.soft,
        focusedLabelColor = skin.ink, unfocusedLabelColor = skin.soft, cursorColor = skin.ink,
        focusedPlaceholderColor = skin.soft, unfocusedPlaceholderColor = skin.soft,
    )
} ?: OutlinedTextFieldDefaults.colors(
    focusedTextColor = CommunityGlass.Text,
    unfocusedTextColor = CommunityGlass.Text,
    focusedBorderColor = CommunityGlass.IceBlue,
    unfocusedBorderColor = CommunityGlass.TextMuted,
    focusedLabelColor = CommunityGlass.IceBlue,
    unfocusedLabelColor = CommunityGlass.TextMuted,
    cursorColor = CommunityGlass.IceBlue,
)
