package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * Profile security dialogs (owner PIN, enter / change / confirm PIN, recovery) in the Modern Liquid Glass look:
 * smoked glass panel with the shared edge, ice-blue accents, clear input fields. Voyage keeps the Material dialog.
 * Presentation only: every check and save stays in the caller.
 */
@Composable
internal fun MugiSecureDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String = "Cancel",
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!MugiLookChoice.isModern()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = { Column(content = content) },
            confirmButton = { TextButton(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(confirmLabel) } },
            dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(dismissLabel) } },
        )
        return
    }
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(shape).background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, shape)
                .background(MugiGlass.FrostSheen).padding(20.dp),
        ) {
            Text(title, color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.heightIn(min = 12.dp))
            content()
            Spacer(Modifier.heightIn(min = 16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).border(1.dp, MugiGlass.Edge, RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button, onClick = onDismiss).padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(dismissLabel, color = MugiModern.Text, fontSize = 15.sp) }
                // normal actions ice blue, destructive red; disabled clearly greyed out
                val fill = when {
                    !confirmEnabled -> Color(0xFF3A414B)
                    destructive -> Color(0xFFFF6B6B)
                    else -> ModernIce
                }
                Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(fill)
                        .clickable(role = Role.Button, enabled = confirmEnabled, onClick = onConfirm).padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(confirmLabel, color = if (confirmEnabled) Color(0xFF0D0F12) else Color(0xFF8B929C), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

private val ModernIce = Color(0xFF7DD3FC)

/** A PIN / code field; its own error shows under it (so a message names the field it's about). */
@Composable
internal fun MugiSecureField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String? = null,
    secret: Boolean = true,
    numeric: Boolean = true,
) {
    val modern = MugiLookChoice.isModern()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        colors = if (modern) OutlinedTextFieldDefaults.colors(
            focusedTextColor = MugiModern.Text, unfocusedTextColor = MugiModern.Text,
            focusedBorderColor = ModernIce, unfocusedBorderColor = Color(0xFF5A6370),
            focusedLabelColor = ModernIce, unfocusedLabelColor = MugiModern.Muted, cursorColor = ModernIce,
            errorBorderColor = Color(0xFFFF8A80), errorLabelColor = Color(0xFFFF8A80), errorSupportingTextColor = Color(0xFFFF8A80),
            errorTextColor = MugiModern.Text, errorCursorColor = ModernIce,
            focusedContainerColor = Color(0x14FFFFFF), unfocusedContainerColor = Color(0x0FFFFFFF), errorContainerColor = Color(0x14FFFFFF),
        ) else OutlinedTextFieldDefaults.colors(),
    )
}

/** PIN rules shared by every "new PIN" form (pure; unit-tested). 4–8 digits; both fields must match. */
internal object MugiPinRules {
    fun clean(input: String): String = input.filter(Char::isDigit).take(8)
    fun valid(pin: String): Boolean = pin.length in 4..8 && pin.all(Char::isDigit)
    fun canSet(pin: String, again: String): Boolean = valid(pin) && pin == again
    /** Message for the New PIN field, shown once something was typed. */
    fun newPinError(pin: String): String? = if (pin.isNotEmpty() && pin.length < 4) "New PIN: use 4–8 digits" else null
    /** Message for the Repeat PIN field, once it is as long as the new PIN. */
    fun repeatError(pin: String, again: String): String? =
        if (again.isNotEmpty() && again.length >= pin.length && again != pin) "Repeat PIN doesn't match the new PIN" else null
}

