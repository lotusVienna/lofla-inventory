package at.noodlefun.checklist.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.data.Entry
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.data.Logic
import at.noodlefun.checklist.data.fmtDateTime

@Composable
fun HistoryScreen(vm: AppViewModel, formId: String) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val def = Forms.def(formId)
    val mine = remember(entries, formId) { entries.filter { it.formId == formId }.sortedByDescending { it.timeMillis } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = vm::back) { Text("‹ Zurück · 返回") }
                Text("Verlauf · 记录", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${def.de} · ${def.zh}", style = MaterialTheme.typography.titleSmall)
                Text(
                    "${mine.size} Einträge. Einträge können bearbeitet oder gelöscht werden; Änderungen werden vermerkt. · 记录可以修改或删除；修改会被标注。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        items(mine, key = { it.id }) { e -> HistoryCard(vm, e, lists) }
    }
}

@Composable
private fun HistoryCard(vm: AppViewModel, e: Entry, lists: Map<String, List<at.noodlefun.checklist.data.ManagedItem>>) {
    var open by remember(e.id) { mutableStateOf(false) }
    var confirmDelete by remember(e.id) { mutableStateOf(false) }
    val editedAt = e.values["_editedAt"]?.toLongOrNull()
    val issue = Logic.hasIssue(e, lists)
    Card(
        modifier = Modifier.fillMaxWidth().clickable { open = !open },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(fmtDateTime(e.timeMillis), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(e.signerName, style = MaterialTheme.typography.bodySmall)
            }
            if (editedAt != null) {
                Text(
                    "Geändert am ${fmtDateTime(editedAt)} (ursprünglich erfasst von ${e.values["_origSigner"].orEmpty()}) · 已修改",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (issue) {
                Text("Abweichung / Auffälligkeit · 有偏差/异常", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            }
            if (open) {
                for (line in Logic.describe(e, lists)) Text(line, style = MaterialTheme.typography.bodySmall)
                val sig = remember(e.id) {
                    vm.store.signatureFile(e.id)?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
                }
                if (sig != null) {
                    Image(
                        bitmap = sig,
                        contentDescription = "Unterschrift",
                        modifier = Modifier.fillMaxWidth().height(80.dp).background(Color.White),
                        contentScale = ContentScale.Fit,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.beginEdit(e) }) { Text("Bearbeiten · 修改") }
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Löschen · 删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                Text("Antippen für Details · 点击查看详情", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eintrag löschen? · 删除这条记录？") },
            text = {
                Text(
                    "${fmtDateTime(e.timeMillis)} – ${e.signerName}\nDas kann nicht rückgängig gemacht werden. · 无法恢复。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteEntry(e.id)
                    confirmDelete = false
                }) { Text("Löschen · 删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen · 取消") } },
        )
    }
}
