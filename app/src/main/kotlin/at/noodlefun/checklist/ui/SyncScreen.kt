package at.noodlefun.checklist.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import at.noodlefun.checklist.data.fmtDateTime

@Composable
fun SyncScreen(vm: AppViewModel) {
    var url by remember { mutableStateOf(vm.store.syncUrl) }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(Build.MODEL ?: "Gerät") }
    var confirmUnpair by remember { mutableStateOf(false) }

    FormScreen("Synchronisierung", "同步（网页后台）", onBack = vm::back) {
        Text(
            "Verbindet dieses Gerät mit dem Backend: Einträge, Listen und Monats-PDFs werden abgeglichen, damit man auch von zu Hause darauf zugreifen kann. " +
                "Ohne Internet funktioniert die App weiter; der Abgleich holt alles nach. · " +
                "把本设备与网页后台连接：记录、列表和月度PDF会自动同步。没有网络时app照常使用，联网后自动补同步。",
            style = MaterialTheme.typography.bodySmall,
        )

        if (!vm.paired) {
            Text("Gerät koppeln · 配对设备", fontWeight = FontWeight.SemiBold)
            Text(
                "Im Backend (Web) unter „Geräte“ einen Kopplungscode erzeugen und hier eingeben. · 在网页后台“设备”页生成配对码，然后在这里输入。",
                style = MaterialTheme.typography.bodySmall,
            )
            TextInput("Server-Adresse (https://…) · 服务器地址", url, { url = it })
            TextInput("Kopplungscode · 配对码", code, { code = it.uppercase() })
            TextInput("Name dieses Geräts · 本设备名称", name, { name = it })
            Button(
                onClick = { vm.pairDevice(url, code, name) },
                enabled = !vm.syncBusy && url.isNotBlank() && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (vm.syncBusy) "Bitte warten … · 请稍候…" else "Koppeln · 配对") }
        } else {
            Text("Gekoppelt mit · 已连接: ${vm.store.syncUrl}", fontWeight = FontWeight.SemiBold)
            val last = vm.store.lastSyncAt
            if (last > 0L) Text("Letzter Abgleich · 上次同步: ${fmtDateTime(last)}", style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { vm.syncNowManual() },
                enabled = !vm.syncBusy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (vm.syncBusy) "Synchronisiere … · 同步中…" else "Jetzt synchronisieren · 立即同步") }
            OutlinedButton(onClick = { confirmUnpair = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Trennen · 断开连接")
            }
        }

        if (vm.syncStatus.isNotBlank()) {
            val isError = vm.syncStatus.startsWith("Fehler")
            Text(
                vm.syncStatus,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text("Verbindung trennen? · 断开连接？") },
            text = {
                Text(
                    "Die Daten bleiben auf diesem Gerät und im Backend erhalten, werden aber nicht mehr abgeglichen. · " +
                        "本机和后台的数据都会保留，但不再同步。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.unpair()
                    confirmUnpair = false
                }) { Text("Trennen · 断开", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmUnpair = false }) { Text("Abbrechen · 取消") } },
        )
    }
}
