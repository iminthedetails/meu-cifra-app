package com.meucifra.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.meucifra.app.domain.ChordTransposer

@Composable
fun ChordEditDialog(
    initialDisplayedChord: String,
    semitoneShift: Int,
    useFlats: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialDisplayedChord) { mutableStateOf(initialDisplayedChord) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar acorde") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Cifra") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (semitoneShift != 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val originalPreview = ChordTransposer.transpose(text.trim(), -semitoneShift, useFlats)
                    Text(
                        text = "Salvo no tom original como: $originalPreview",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
