package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings is deliberately tiny: Vibechitect runs fully on-device.
 * There is no account, no key and no network connection to configure.
 */
@Composable
fun SettingsDialog(
    pal: Palette,
    dark: Boolean,
    onTheme: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark Drafting theme", Modifier.weight(1f), color = pal.text)
                    Switch(checked = dark, onCheckedChange = onTheme)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Light Blueprint is the default. Everything runs on this " +
                        "tablet: sketching, floors, the 3D engine and export " +
                        "need no key and no internet. No camera permission, " +
                        "no photo import.",
                    fontSize = 12.5.sp, color = pal.muted
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } }
    )
}
