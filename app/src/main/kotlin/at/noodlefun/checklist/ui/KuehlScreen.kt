package at.noodlefun.checklist.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.data.ListKeys
import at.noodlefun.checklist.data.Logic
import at.noodlefun.checklist.data.fmtTime
import at.noodlefun.checklist.data.fmtNum
import at.noodlefun.checklist.data.parseNum
import at.noodlefun.checklist.data.toLocalDate

@Composable
fun KuehlScreen(vm: AppViewModel) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val devices = lists[ListKeys.DEVICES].orEmpty().filter { it.active }
    val d = vm.draft(Forms.KUEHL)
    var showSign by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val def = Forms.kuehl

    val today = Logic.today()
    val todays = entries.filter { it.formId == Forms.KUEHL && it.timeMillis.toLocalDate() == today }

    val deviating = devices.filter { dev ->
        val num = parseNum(d["t.${dev.id}"])
        num != null && Logic.isDeviation(dev, num)
    }

    FormScreen(def.de, def.zh, onBack = vm::back) {
        Text("Verantwortliche Person: Shuhui Wang", style = MaterialTheme.typography.bodySmall)
        if (todays.isNotEmpty()) {
            Text(
                "Heute bereits erfasst: " + todays.joinToString(", ") { fmtTime(it.timeMillis) } + " Uhr",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (devices.isEmpty()) {
            Text("Keine Geräte angelegt. Bitte unter Einstellungen → Geräte hinzufügen. · 请先在设置中添加设备。")
        }
        if (devices.any { parseNum(it.attr("default")) != null }) {
            OutlinedButton(
                onClick = {
                    for (dev in devices) {
                        val def0 = parseNum(dev.attr("default"))
                        if (def0 != null && d["t.${dev.id}"].isBlank()) d["t.${dev.id}"] = fmtNum(def0)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Standardtemperaturen einsetzen · 填入默认温度") }
            Text(
                "Nur nach dem tatsächlichen Ablesen verwenden; Werte bei Abweichung bitte ändern. · 请在实际读数后再使用；如有偏差请修改。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        for (dev in devices) {
            val raw = d["t.${dev.id}"]
            val num = parseNum(raw)
            val bad = num != null && Logic.isDeviation(dev, num)
            SectionCard {
                Row {
                    Text(dev.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("Soll: ${Logic.sollText(dev)}", style = MaterialTheme.typography.bodySmall)
                }
                ChoiceButtons(Logic.quickValues(dev), raw, { d["t.${dev.id}"] = it }, neutral = true)
                NumberInput("Temperatur °C · 温度 (oder eintippen · 或手动输入)", raw, { d["t.${dev.id}"] = it }, error = bad)
                if (bad) {
                    Text(
                        "Abweichung vom Sollwert! · 超出标准值！",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        if (deviating.isNotEmpty()) {
            TextInput(
                label = "Abweichung / Maßnahme (Pflicht) · 偏差/采取的措施（必填）",
                value = d["note"],
                onChange = { d["note"] = it },
                minLines = 2,
                error = d["note"].isBlank(),
            )
        }
        SubmitSection(error) {
            error = when {
                devices.isEmpty() -> "Keine Geräte vorhanden. · 没有设备。"
                devices.any { parseNum(d["t.${it.id}"]) == null } ->
                    "Bitte für alle Geräte eine Temperatur eingeben. · 请填写所有设备的温度。"
                deviating.isNotEmpty() && d["note"].isBlank() ->
                    "Bei Abweichung ist eine Maßnahme Pflicht. · 有偏差时必须填写措施。"
                else -> null
            }
            if (error == null) showSign = true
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
                for (dev in devices) {
                    val num = parseNum(d["t.${dev.id}"]) ?: continue
                    values["n.${dev.id}"] = dev.name
                    values["s.${dev.id}"] = Logic.sollText(dev)
                    values.remove("x.${dev.id}")
                    if (Logic.isDeviation(dev, num)) values["x.${dev.id}"] = "1"
                }
                vm.submit(Forms.KUEHL, values, name, bmp)
                vm.back()
            },
        )
    }
}
