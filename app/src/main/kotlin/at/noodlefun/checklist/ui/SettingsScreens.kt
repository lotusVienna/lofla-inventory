package at.noodlefun.checklist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.data.ListKeys
import at.noodlefun.checklist.data.Logic
import at.noodlefun.checklist.data.ManagedItem

private class EditField(
    val key: String,
    val label: String,
    val choices: List<Pair<String, String>>? = null,
    val numeric: Boolean = false,
    val multiline: Boolean = false,
)

private class ListSpec(
    val key: String,
    val de: String,
    val zh: String,
    val nameLabel: String,
    val fields: List<EditField>,
    val addLabel: String,
)

private val FREQ = listOf(
    "täglich" to "täglich · 每天",
    "wöchentlich" to "wöchentlich · 每周",
    "monatlich" to "monatlich · 每月",
    "bei Bedarf" to "bei Bedarf · 按需",
    "" to "noch offen · 待定",
)

private fun specOf(key: String): ListSpec = when (key) {
    ListKeys.DEVICES -> ListSpec(
        key, "Geräte (Kühl- und Tiefkühlgeräte)", "设备（冷藏/冷冻）", "Name · 名称",
        listOf(
            EditField("min", "Mindest-Temperatur °C (leer = keine) · 最低温度", numeric = true),
            EditField("max", "Höchst-Temperatur °C (leer = keine) · 最高温度", numeric = true),
            EditField("default", "Standardtemperatur °C (Vorschlag) · 默认温度", numeric = true),
        ),
        "+ Gerät hinzufügen · 添加设备",
    )
    ListKeys.LIGHTS -> ListSpec(
        key, "Ausgangsleuchten (Sicherheitsbeleuchtung)", "出口标志灯", "Name / Standort · 名称/位置",
        listOf(EditField("pos", "Beschreibung (optional) · 备注")),
        "+ Leuchte hinzufügen · 添加灯",
    )
    ListKeys.DRINKS -> ListSpec(key, "Getränke", "饮料", "Name · 名称", emptyList(), "+ Getränk hinzufügen · 添加饮料")
    else -> ListSpec(
        key, "Reinigungsplan", "清洁计划", "Reinigungsobjekt · 清洁对象",
        listOf(
            EditField("zh", "Chinesisch · 中文名称"),
            EditField("freq", "Häufigkeit · 频率", choices = FREQ),
            EditField("how", "Wie (Methode) · 方法", multiline = true),
            EditField("agent", "Reinigungsmittel (Produkt) · 清洁剂（产品）"),
            EditField("contact", "Einwirkzeit / Dosierung · 作用时间/用量"),
        ),
        "+ Aufgabe hinzufügen · 添加项目",
    )
}

@Composable
fun SettingsScreen(vm: AppViewModel) {
    FormScreen("Einstellungen", "设置", onBack = vm::back) {
        Text(
            "Listen verwalten. Deaktivierte Einträge bleiben im Verlauf erhalten. · 管理列表；停用的项目仍保留在历史记录中。",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = { vm.go(Route.ListEdit(ListKeys.DEVICES)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Geräte & Sollwerte · 设备与标准温度")
        }
        Button(onClick = { vm.go(Route.ListEdit(ListKeys.CLEANING)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Reinigungsplan (Methode/Mittel) · 清洁计划")
        }
        Button(onClick = { vm.go(Route.ListEdit(ListKeys.LIGHTS)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Ausgangsleuchten · 出口标志灯")
        }
        Button(onClick = { vm.go(Route.ListEdit(ListKeys.DRINKS)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Getränkeliste · 饮料列表")
        }
        Button(onClick = { vm.go(Route.Sync) }, modifier = Modifier.fillMaxWidth()) {
            Text("Synchronisierung (Backend) · 同步（网页后台）")
        }
        OutlinedButton(onClick = { vm.go(Route.Info) }, modifier = Modifier.fillMaxWidth()) {
            Text("Info & Update · 信息与更新")
        }
    }
}

@Composable
fun ListEditScreen(vm: AppViewModel, key: String) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val items = lists[key].orEmpty().filter { it.attr("deleted") != "1" }
    val spec = remember(key) { specOf(key) }
    var editing by remember { mutableStateOf<ManagedItem?>(null) }

    FormScreen(spec.de, spec.zh, onBack = vm::back) {
        Button(
            onClick = { editing = ManagedItem(vm.store.newItemId(key), "", emptyMap(), true) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(spec.addLabel) }
        for (itm in items) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            itm.name + if (itm.active) "" else "  (deaktiviert · 已停用)",
                            fontWeight = FontWeight.SemiBold,
                        )
                        val sub = when (key) {
                            ListKeys.DEVICES -> "Soll: ${Logic.sollText(itm)}"
                            ListKeys.CLEANING -> "Häufigkeit: " + itm.attr("freq").ifEmpty { "noch offen" }
                            else -> ""
                        }
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { editing = itm }) { Text("Bearbeiten · 编辑") }
                }
            }
        }
    }

    val current = editing
    if (current != null) {
        EditDialog(
            spec = spec,
            item = current,
            onDismiss = { editing = null },
            onSave = { saved ->
                vm.store.saveItem(key, saved)
                editing = null
            },
            onDelete = if (current.name.isNotEmpty()) ({
                vm.store.deleteItem(key, current.id)
                editing = null
            }) else null,
        )
    }
}

@Composable
private fun EditDialog(
    spec: ListSpec,
    item: ManagedItem,
    onDismiss: () -> Unit,
    onSave: (ManagedItem) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    var name by remember(item.id) { mutableStateOf(item.name) }
    var active by remember(item.id) { mutableStateOf(item.active) }
    val attrs = remember(item.id) { mutableStateMapOf<String, String>().apply { putAll(item.attrs) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item.name.isEmpty()) "Neu · 新增" else "Bearbeiten · 编辑") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextInput(spec.nameLabel, name, { name = it })
                for (f in spec.fields) {
                    val v = attrs[f.key].orEmpty()
                    if (f.choices != null) {
                        Text(f.label, style = MaterialTheme.typography.bodySmall)
                        RadioList(f.choices, v, { attrs[f.key] = it })
                    } else if (f.numeric) {
                        NumberInput(f.label, v, { attrs[f.key] = it })
                    } else {
                        TextInput(f.label, v, { attrs[f.key] = it }, minLines = if (f.multiline) 2 else 1)
                    }
                }
                CheckRow(checked = active, onChange = { active = it }) { Text("Aktiv · 启用") }
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Eintrag löschen · 删除此项", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onSave(ManagedItem(item.id, name.trim(), attrs.toMap(), active)) },
            ) { Text("Speichern · 保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen · 取消") } },
    )

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("„${item.name}“ löschen? · 删除“${item.name}”？") },
            text = {
                Text(
                    "Der Eintrag verschwindet aus Liste, Formularen und Plan. Bisherige Aufzeichnungen und PDFs bleiben unverändert. · " +
                        "此项将从列表、表格和计划中移除；已有的记录和PDF不受影响。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Löschen · 删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen · 取消") } },
        )
    }
}
