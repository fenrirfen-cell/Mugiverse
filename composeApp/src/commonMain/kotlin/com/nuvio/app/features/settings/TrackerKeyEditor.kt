package com.nuvio.app.features.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.tracking.TrackerKeyField
import com.nuvio.app.features.tracking.TrackerUserKeys
import com.nuvio.app.features.tracking.normalizeTrackerKey
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.tracker_key_remove
import nuvio.composeapp.generated.resources.tracker_key_save
import nuvio.composeapp.generated.resources.tracker_key_sign_out_note
import nuvio.composeapp.generated.resources.tracker_key_title
import org.jetbrains.compose.resources.stringResource

internal data class TrackerKeyInput(
    val field: TrackerKeyField,
    val label: String,
)

/**
 * Paste-your-own-key fields shown inside a tracker card. Saving or removing calls [onSave] with the
 * new values (blank = remove); the caller signs the tracker out when anything changed.
 */
@Composable
internal fun TrackerKeyEditor(
    trackerName: String,
    inputs: List<TrackerKeyInput>,
    storedKeys: TrackerUserKeys,
    hint: String,
    onSave: (Map<TrackerKeyField, String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Drafts reset whenever the stored keys change (after a save or a removal).
    val stored = inputs.associate { it.field to storedKeys[it.field] }
    // Plain remember (not saveable): secrets stay out of saved instance state.
    var drafts by remember(stored.values.joinToString("\u0000")) {
        mutableStateOf(inputs.map { storedKeys[it.field] })
    }
    val normalizedDrafts = drafts.map { normalizeTrackerKey(it) }
    val hasStoredKey = stored.values.any(String::isNotEmpty)
    val changed = inputs.indices.any { index -> normalizedDrafts[index] != stored[inputs[index].field] }
    val complete = normalizedDrafts.all(String::isNotEmpty)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = Color.Black.copy(alpha = 0.22f),
        unfocusedContainerColor = Color.Black.copy(alpha = 0.22f),
        cursorColor = Color.White,
        focusedBorderColor = Color.White.copy(alpha = 0.85f),
        unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
        focusedLabelColor = Color.White,
        unfocusedLabelColor = Color.White.copy(alpha = 0.72f),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(Res.string.tracker_key_title),
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.78f),
        )
        inputs.forEachIndexed { index, input ->
            SettingsSecretTextField(
                value = drafts.getOrElse(index) { "" },
                onValueChange = { value ->
                    drafts = drafts.toMutableList().also { list -> list[index] = value }
                },
                label = input.label,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors,
            )
        }
        Text(
            text = stringResource(Res.string.tracker_key_sign_out_note, trackerName),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.66f),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = {
                    onSave(inputs.indices.associate { index -> inputs[index].field to normalizedDrafts[index] })
                },
                enabled = changed && complete,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF171717),
                    disabledContainerColor = Color.White.copy(alpha = 0.34f),
                    disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
            ) {
                Text(stringResource(Res.string.tracker_key_save))
            }
            if (hasStoredKey) {
                OutlinedButton(
                    onClick = { onSave(inputs.associate { it.field to "" }) },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.44f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) {
                    Text(stringResource(Res.string.tracker_key_remove))
                }
            }
        }
    }
}
