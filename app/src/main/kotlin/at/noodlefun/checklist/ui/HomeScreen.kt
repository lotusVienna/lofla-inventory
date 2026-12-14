package at.noodlefun.checklist.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.R
import at.noodlefun.checklist.data.FormDef
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.data.Logic
import at.noodlefun.checklist.update.Phase
import at.noodlefun.checklist.update.UpdateUiState

private val GreenOk = Color(0xFF2E7D32)

@Composable
fun HomeScreen(vm: AppViewModel, update: UpdateUiState, onShowUpdate: () -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val showBanner = update.info != null && update.dismissed && !update.mandatory &&
        update.phase != Phase.Downloading
    val homeForms = listOf(Forms.kuehl, Forms.ware, Forms.reinigung, Forms.getraenke, Forms.schaedlinge, Forms.notlicht)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .aspectRatio(1674.72f / 863.641f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Image(
                        painter = painterResource(R.drawable.logo_full),
                        contentDescription = "NOODLE FUN",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                Text(
                    "Checklisten · 检查表",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        if (showBanner) {
            item { UpdateBanner(versionName = update.info?.versionName.orEmpty(), onClick = onShowUpdate) }
        }
        items(homeForms, key = { it.id }) { f ->
            val status = Logic.statusFor(f.id, entries, lists)
            val open: () -> Unit = {
                when (f.id) {
                    Forms.SCHAEDLINGE -> vm.go(Route.PestHub)
                    Forms.NOTLICHT -> vm.go(Route.LightHub)
                    else -> vm.go(Route.Form(f.id))
                }
            }
            FormCard(
                def = f,
                statusText = status.text,
                statusOk = status.ok,
                onOpen = open,
                onHistory = {
                    when (f.id) {
                        Forms.SCHAEDLINGE -> vm.go(Route.PestHub)
                        Forms.NOTLICHT -> vm.go(Route.LightHub)
                        else -> vm.go(Route.History(f.id))
                    }
                },
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.go(Route.Export) }, modifier = Modifier.fillMaxWidth()) {
                    Text("PDF-Export für Behörden · 导出PDF（检查用）")
                }
                OutlinedButton(onClick = { vm.go(Route.Archive) }, modifier = Modifier.fillMaxWidth()) {
                    Text("PDF-Archiv · PDF归档")
                }
                OutlinedButton(onClick = { vm.go(Route.Settings) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Einstellungen · 设置")
                }
                TextButton(onClick = { vm.go(Route.Info) }) { Text("Info & Update · 信息与更新") }
            }
        }
    }
}

@Composable
private fun FormCard(
    def: FormDef,
    statusText: String,
    statusOk: Boolean,
    onOpen: () -> Unit,
    onHistory: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(def.de, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(def.zh, style = MaterialTheme.typography.bodyMedium)
            Text(def.frequencyDe, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    statusText,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (statusOk) GreenOk else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onHistory) { Text("Verlauf · 记录") }
            }
        }
    }
}

@Composable
private fun UpdateBanner(versionName: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Neue Version $versionName verfügbar · 有新版本 $versionName",
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Button(onClick = onClick) { Text("Anzeigen · 查看") }
        }
    }
}
