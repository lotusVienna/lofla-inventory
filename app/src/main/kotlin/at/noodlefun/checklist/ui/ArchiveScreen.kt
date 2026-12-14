package at.noodlefun.checklist.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.noodlefun.checklist.data.fmtDateTime
import at.noodlefun.checklist.pdf.Archive
import at.noodlefun.checklist.pdf.Reports
import java.io.File

@Composable
fun ArchiveScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val tick = vm.archiveTick
    val auto = remember(tick) { Archive.listAuto(context) }
    val manual = remember(tick) { Archive.listManual(context) }
    var toDelete by remember { mutableStateOf<File?>(null) }

    FormScreen("PDF-Archiv", "PDF归档", onBack = vm::back) {
        Text("Monatsberichte (automatisch) · 月度报告（自动生成）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Werden nach Monatsende automatisch erstellt (beim nächsten Öffnen der App). Am Handy können sie nicht gelöscht werden. · 每月结束后自动生成（下次打开app时），在手机上不能删除。",
            style = MaterialTheme.typography.bodySmall,
        )
        if (auto.isEmpty()) Text("Noch keine Monatsberichte. · 暂无月度报告。")
        for (f in auto) PdfRow(context, Reports.archiveTitle(f), f, null)

        Text("Manuell erstellte PDFs · 手动生成的PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Jederzeit löschbar. · 可随时删除。", style = MaterialTheme.typography.bodySmall)
        if (manual.isEmpty()) Text("Keine PDFs vorhanden. · 暂无PDF。")
        for (f in manual) PdfRow(context, f.name.removeSuffix(".pdf"), f) { toDelete = f }
    }

    val del = toDelete
    if (del != null) {
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("PDF löschen? · 删除这个PDF？") },
            text = { Text(del.name) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteManualPdf(del)
                    toDelete = null
                }) { Text("Löschen · 删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Abbrechen · 取消") } },
        )
    }
}

@Composable
private fun PdfRow(context: Context, title: String, file: File, onDelete: (() -> Unit)?) {
    SectionCard {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(
            "${fmtDateTime(file.lastModified())} · ${file.length() / 1024} KB",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { openPdf(context, file) }) { Text("Öffnen") }
            OutlinedButton(onClick = { sharePdf(context, file) }) { Text("Teilen") }
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
            }
        }
        Text("打开 / 分享" + if (onDelete != null) " / 删除" else "", style = MaterialTheme.typography.labelSmall)
    }
}
