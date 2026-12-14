package at.noodlefun.checklist.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.data.ListKeys

private val MODES = listOf(
    "tag" to "Mitarbeiter + Gratis\n员工+赠饮",
    "eingang" to "Wareneingang\n进货",
    "bestand" to "Monatsende\n月末库存",
)

@Composable
fun GetraenkeScreen(vm: AppViewModel) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val drinks = lists[ListKeys.DRINKS].orEmpty().filter { it.active }
    val d = vm.draft(Forms.GETRAENKE)
    val mode = d["mode"].ifEmpty { "tag" }
    var showSign by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val def = Forms.getraenke

    FormScreen(def.de, def.zh, onBack = vm::back) {
        ChoiceButtons(MODES, mode, { d["mode"] = it }, neutral = true)
        Text(
            when (mode) {
                "tag" -> "Nur Mitarbeiterverbrauch (Eigenverbrauch) und Gratisgetränke – keine Verkäufe. Täglich nur die Flaschenanzahl eintragen. · 只填员工自用和赠送的饮料（不含销售），每天只填瓶数。"
                "eingang" -> "Gelieferte Flaschen eintragen. · 填写本次到货的瓶数。"
                else -> "Am Monatsende Lagerbestand zählen und mit den Kassenverkäufen abgleichen. · 月底清点库存并与收银销量核对。"
            },
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = { vm.go(Route.ListEdit(ListKeys.DRINKS)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Getränkeliste bearbeiten (hinzufügen/löschen) · 编辑饮料列表（增删）") }
        if (drinks.isEmpty()) Text("Keine Getränke angelegt (Einstellungen). · 请先在设置中添加饮料。")
        SectionCard {
            for (dr in drinks) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(dr.name, modifier = Modifier.weight(1f))
                    NumberInput(
                        label = "Anzahl",
                        value = d["d.${dr.id}"],
                        onChange = { d["d.${dr.id}"] = it },
                        modifier = Modifier.width(120.dp),
                        integer = true,
                    )
                }
            }
        }
        SubmitSection(error) {
            val any = drinks.any { d["d.${it.id}"].isNotBlank() }
            error = if (any) null else "Bitte mindestens eine Anzahl eintragen. · 请至少填写一个数量。"
            if (any) showSign = true
        }
    }

    if (showSign) {
        SignatureDialog(
            initialName = vm.lastName,
            nameHistory = vm.recentNames(),
            onDismiss = { showSign = false },
            onConfirm = { name, bmp ->
                showSign = false
                val values = LinkedHashMap(d.values())
                values["mode"] = mode
                vm.submit(Forms.GETRAENKE, values, name, bmp)
                vm.back()
            },
        )
    }
}
