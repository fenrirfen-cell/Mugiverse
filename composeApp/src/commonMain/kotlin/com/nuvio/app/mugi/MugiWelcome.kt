package com.nuvio.app.mugi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
 * First install only (people updating skip it): welcome to the three modes, then "Get started"
 * sets up the owner profile on this phone (name, colour, optional PIN). No online account is
 * needed; signing in to an existing Nuvio account stays optional in Profile → Account.
 */
@Composable
fun MugiWelcome(onDone: () -> Unit) {
    val modern = MugiLookChoice.isModern()
    val accent = MugiAccent.current()
    var step by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(AvatarColors[0]) }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val text = Color(0xFFF5F7FA)
    val secondary = Color(0xFFB4BCC8)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = text, unfocusedTextColor = text,
        focusedBorderColor = accent, unfocusedBorderColor = secondary,
        focusedLabelColor = accent, unfocusedLabelColor = secondary, cursorColor = accent,
    )

    Box(
        Modifier.fillMaxSize().background(if (modern) Color(0xFF101114) else Color(0xFF2B1B13)).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(if (modern) Res.drawable.mugi_logo_modern else Res.drawable.mugi_logo),
                contentDescription = "MugiVerse",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(0.75f).widthIn(max = 380.dp).aspectRatio(995f / 246f),
            )
            Spacer(Modifier.height(28.dp))
            if (step == 0) {
                Text("Welcome aboard", color = text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Three worlds in one app. Swipe the bottom bar or tap the compass to switch.", color = secondary, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(22.dp))
                WelcomeMode(MugiMode.WATCH.compassRim, "Watch", "Movies and shows", text, secondary)
                WelcomeMode(MugiMode.ANI_DRAMA.compassRim, "Ani-Drama", "Anime and dramas", text, secondary)
                WelcomeMode(MugiMode.READ.compassRim, "Read", "Manga, manhwa and novels", text, secondary)
                Spacer(Modifier.height(26.dp))
                WelcomeButton("Get started", accent) { step = 1 }
                Spacer(Modifier.height(10.dp))
                Text(
                    "No account needed. Your profiles live on this phone. You can sign in to Nuvio later in Profile → Account.",
                    color = secondary, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
            } else {
                Text("Create your profile", color = text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("You'll be the owner: you add profiles and set family controls.", color = secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Box(Modifier.size(72.dp).clip(CircleShape).background(hexColor(color)), contentAlignment = Alignment.Center) {
                    Text(name.take(1).uppercase().ifBlank { "?" }, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(24); error = null },
                    label = { Text("Name") }, singleLine = true, colors = fieldColors, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AvatarColors.forEach { hex ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(hexColor(hex))
                                .border(3.dp, if (hex == color) Color.White else Color.Transparent, CircleShape)
                                .clickable(onClickLabel = "Colour") { color = hex },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("PIN (optional, 4–8 digits)") }, singleLine = true, colors = fieldColors,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pin.isNotEmpty()) {
                    OutlinedTextField(
                        value = again, onValueChange = { again = it.filter(Char::isDigit).take(8); error = null },
                        label = { Text("Repeat PIN") }, singleLine = true, colors = fieldColors,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.height(20.dp))
                WelcomeButton("Continue", accent) {
                    error = when {
                        name.isBlank() -> "Add a name"
                        pin.isNotEmpty() && pin.length < 4 -> "Use at least 4 digits"
                        pin.isNotEmpty() && pin != again -> "The PINs don't match"
                        else -> null
                    }
                    if (error == null) {
                        MugiLocalProfiles.finishWelcome?.invoke(name, color)
                        if (pin.isNotEmpty()) {
                            MugiLocalProfiles.list?.invoke()?.firstOrNull { it.isOwner }?.let { MugiLocalProfiles.setOwnerPin(it.id, pin) }
                        }
                        onDone()
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeMode(rim: Color, title: String, subtitle: String, text: Color, secondary: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(rim))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = secondary, fontSize = 14.sp)
        }
    }
}

@Composable
private fun WelcomeButton(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(accent)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color(0xFF101114), fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}
