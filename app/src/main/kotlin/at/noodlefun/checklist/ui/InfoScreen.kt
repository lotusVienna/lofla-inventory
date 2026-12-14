package at.noodlefun.checklist.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.BuildConfig
import at.noodlefun.checklist.update.Phase
import at.noodlefun.checklist.update.UpdateUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InfoScreen(vm: AppViewModel, state: UpdateUiState, onCheck: () -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    FormScreen("Info · 信息", "", onBack = vm::back) {
        Text("NF Checkliste")
        Text("Alser Straße 19/5, 1080 Wien")
        HorizontalDivider()
        Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Text(statusText(state))
        val canPress = state.phase !in setOf(Phase.Checking, Phase.Downloading, Phase.NotConfigured)
        Button(onClick = onCheck, enabled = canPress) { Text("Nach Updates suchen · 检查更新") }
        HorizontalDivider()
        Text("Gespeicherte Einträge: ${entries.size} · 已保存记录：${entries.size}")
        Text(
            "Die Daten liegen auf diesem Gerät; ist es mit dem Backend gekoppelt (Einstellungen → Synchronisierung), werden sie dort ebenfalls gesichert – und beim Löschen auch dort gelöscht. · 数据保存在本机；若已连接网页后台，则同时同步备份到后台，删除时后台也会删除。",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { confirmDelete = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            enabled = entries.isNotEmpty(),
        ) { Text("Alle Einträge löschen (nur Test) · 删除全部记录（仅测试）") }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Wirklich alle Einträge löschen? · 确定删除全部记录？") },
            text = { Text("Das kann nicht rückgängig gemacht werden. Echte HACCP-Aufzeichnungen dürfen nicht gelöscht werden. · 无法恢复。真实的HACCP记录不应删除。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteAllEntries()
                    confirmDelete = false
                }) { Text("Löschen · 删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen · 取消") } },
        )
    }
}

private fun statusText(s: UpdateUiState): String = when (s.phase) {
    Phase.Idle -> "Noch nicht geprüft. · 尚未检查。"
    Phase.Checking -> "Prüfe auf Updates … · 正在检查更新…"
    Phase.UpToDate -> "Die App ist aktuell. · 已是最新版本。" + lastChecked(s.lastCheckedMillis)
    Phase.Available -> "Neue Version ${s.info?.versionName.orEmpty()} verfügbar. · 有新版本 ${s.info?.versionName.orEmpty()}。"
    Phase.Downloading -> "Update wird geladen … · 正在下载更新…"
    Phase.ReadyToInstall -> "Update bereit zur Installation. · 更新已下载，可以安装。"
    Phase.Error -> s.errorMessage ?: "Fehler · 出错"
    Phase.NotConfigured -> "Update-Server nicht konfiguriert. · 未配置更新服务器。"
}

private fun lastChecked(millis: Long): String {
    if (millis <= 0L) return ""
    val time = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(millis))
    return "\nZuletzt geprüft: $time · 上次检查：$time"
}
