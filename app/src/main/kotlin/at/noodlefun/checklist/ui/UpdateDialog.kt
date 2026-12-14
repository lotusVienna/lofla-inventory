package at.noodlefun.checklist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import at.noodlefun.checklist.BuildConfig
import at.noodlefun.checklist.update.Phase
import at.noodlefun.checklist.update.UpdateUiState

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onUpdate: () -> Unit,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    val info = state.info ?: return
    val phaseShowsDialog = state.phase in setOf(
        Phase.Available, Phase.Downloading, Phase.ReadyToInstall, Phase.Error,
    )
    if (!phaseShowsDialog || (state.dismissed && !state.mandatory)) return

    val canDismiss = !state.mandatory && state.phase != Phase.Downloading

    AlertDialog(
        onDismissRequest = { if (canDismiss) onLater() },
        properties = DialogProperties(dismissOnBackPress = canDismiss, dismissOnClickOutside = canDismiss),
        title = { Text("Update verfügbar · 有可用更新") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Neue Version ${info.versionName} (installiert: ${BuildConfig.VERSION_NAME})\n" +
                        "新版本 ${info.versionName}（当前：${BuildConfig.VERSION_NAME}）",
                    fontWeight = FontWeight.SemiBold,
                )
                if (state.mandatory) {
                    Text(
                        "Dieses Update ist erforderlich. · 必须更新后才能继续使用。",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (info.notes.isNotBlank()) Text(info.notes)

                if (state.phase == Phase.Downloading) {
                    val p = state.progress
                    if (p != null) {
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                if (state.needsInstallPermission) {
                    Text(
                        "Bitte erlauben Sie in den Einstellungen „Installation unbekannter Apps“ " +
                            "für diese App und tippen Sie dann erneut auf „Jetzt aktualisieren“.\n" +
                            "请在系统设置中允许本应用“安装未知应用”，然后再次点击“立即更新”。",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (state.phase == Phase.Error && state.errorMessage != null) {
                    Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when (state.phase) {
                Phase.Downloading ->
                    Button(onClick = {}, enabled = false) { Text("Wird geladen … · 下载中…") }
                Phase.ReadyToInstall ->
                    Button(onClick = onInstall) { Text("Installieren · 安装") }
                else ->
                    Button(onClick = onUpdate) { Text("Jetzt aktualisieren · 立即更新") }
            }
        },
        dismissButton = {
            if (canDismiss) TextButton(onClick = onLater) { Text("Später · 稍后") }
        },
    )
}
