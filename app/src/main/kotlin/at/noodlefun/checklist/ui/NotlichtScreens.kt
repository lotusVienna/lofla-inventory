package at.noodlefun.checklist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.data.ListKeys
import at.noodlefun.checklist.data.Logic
import at.noodlefun.checklist.data.Tz
import at.noodlefun.checklist.data.fmtDate
import java.time.LocalDate

private val GreenOk = Color(0xFF2E7D32)

@Composable
fun LightHubScreen(vm: AppViewModel) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val annual = Logic.annualLightStatus(entries)

    FormScreen("Sicherheitsbeleuchtung", "出口标志灯（应急照明）", onBack = vm::back) {
        Text(
            "Laut Betriebsanlagen-Bescheid (Auflage 3): Funktion monatlich von einer unterwiesenen Person manuell prüfen; " +
                "einmal jährlich Kapazitätskontrolle der Batterie (Eigenprüfung: Netz abschalten, mindestens 1 Stunde beobachten). " +
                "Prüfbefunde mindestens 2 Jahre in der Betriebsanlage aufbewahren.\n" +
                "批文要求：每月由受培训人员手动检查功能；每年检查一次电池容量（自检：断电后观察至少1小时）；记录在店内至少保存2年。",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            annual.text,
            color = if (annual.ok) GreenOk else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
        )
        Button(onClick = { vm.go(Route.Form(Forms.NOTLICHT)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Monatliche Funktionsprüfung · 每月功能检查")
        }
        Button(onClick = { vm.go(Route.Form(Forms.NOTLICHT_JAHR)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Jährliche Eigenprüfung (Strom aus, 1 h beobachten) · 年度自检（断电观察1小时）")
        }
        OutlinedButton(onClick = { vm.go(Route.History(Forms.NOTLICHT)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Verlauf Monatsprüfungen · 每月检查记录")
        }
        OutlinedButton(onClick = { vm.go(Route.History(Forms.NOTLICHT_JAHR)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Verlauf Jahresprüfungen · 年度检查记录")
        }
    }
}

@Composable
fun NotlichtScreen(vm: AppViewModel) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val lights = lists[ListKeys.LIGHTS].orEmpty().filter { it.active }
    val d = vm.draft(Forms.NOTLICHT)
    var showSign by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val def = Forms.notlicht

    fun lightBad(id: String): Boolean = listOf("s", "a", "b").any { d["$it.$id"] == "nein" }
    val anyBad = lights.any { lightBad(it.id) }

    FormScreen(def.de, def.zh, onBack = vm::back) {
        Text(
            "Prüfweise (Prüftaste bzw. kurze Netztrennung) laut Herstellerangabe. · 测试方法按厂家说明（测试键或短暂断电）。",
            style = MaterialTheme.typography.bodySmall,
        )
        if (lights.isEmpty()) {
            Text("Keine Leuchten angelegt (Einstellungen → Ausgangsleuchten). · 请先在设置中添加出口标志灯。")
        } else {
            OutlinedButton(
                onClick = {
                    for (li in lights) {
                        d["s.${li.id}"] = "ja"
                        d["a.${li.id}"] = "ja"
                        d["b.${li.id}"] = "ja"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Alles in Ordnung · 全部正常") }
            Text(
                "Nur nach tatsächlicher Prüfung verwenden. · 请在实际检查之后再使用。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        for (li in lights) {
            SectionCard {
                Text(li.name, fontWeight = FontWeight.SemiBold)
                val pos = li.attr("pos")
                if (pos.isNotBlank()) Text(pos, style = MaterialTheme.typography.bodySmall)
                Text("Sichtkontrolle: unbeschädigt, nicht verdeckt, Symbol gut lesbar? · 外观：未损坏、未被遮挡、图标清晰？")
                ChoiceButtons(YES_NO, d["s.${li.id}"], { d["s.${li.id}"] = it }, bad = setOf("nein"))
                Text("Betriebsanzeige (Ladekontrolle / grüne LED) leuchtet? · 运行指示灯（绿灯）亮？")
                ChoiceButtons(YES_NO, d["a.${li.id}"], { d["a.${li.id}"] = it }, bad = setOf("nein"))
                Text("Batteriebetrieb: Leuchte brennt beim Test? · 电池供电：测试时灯亮？")
                ChoiceButtons(YES_NO, d["b.${li.id}"], { d["b.${li.id}"] = it }, bad = setOf("nein"))
            }
        }
        if (anyBad) {
            TextInput(
                label = "Mangel / Maßnahme (Pflicht) · 缺陷/措施（必填）",
                value = d["note"],
                onChange = { d["note"] = it },
                minLines = 2,
                error = d["note"].isBlank(),
            )
        }
        SubmitSection(error) {
            error = when {
                lights.isEmpty() -> "Keine Leuchten vorhanden. · 没有灯。"
                lights.any { li -> listOf("s", "a", "b").any { d["$it.${li.id}"].isBlank() } } ->
                    "Bitte alle Prüfpunkte beantworten. · 请完成所有检查项。"
                anyBad && d["note"].isBlank() -> "Bei Mängeln ist eine Maßnahme Pflicht. · 有缺陷时必须填写措施。"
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
                for (li in lights) values["n.${li.id}"] = li.name
                vm.submit(Forms.NOTLICHT, values, name, bmp)
                vm.back()
            },
        )
    }
}

@Composable
fun NotlichtJahrScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val lists by vm.lists.collectAsStateWithLifecycle()
    val lights = lists[ListKeys.LIGHTS].orEmpty().filter { it.active }
    val d = vm.draft(Forms.NOTLICHT_JAHR)
    var showSign by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val def = Forms.notlichtJahr

    val date: LocalDate? = try {
        if (d["datum"].isBlank()) null else LocalDate.parse(d["datum"])
    } catch (e: Exception) {
        null
    }
    val minutes = Logic.durationMinutes(d["von"], d["bis"])
    val failed = lights.any { d["k.${it.id}"] == "nein" }
    val allAnswered = minutes != null && lights.isNotEmpty() && lights.all { d["k.${it.id}"].isNotBlank() }
    val capOk = allAnswered && (minutes ?: 0) >= 60 && !failed
    val needNote = allAnswered && !capOk

    FormScreen(def.de, def.zh, onBack = vm::back) {
        Text(
            "Eigenprüfung einmal jährlich (Bescheid Auflage 3): Netzversorgung abschalten und beobachten, ob die Leuchten mindestens 1 Stunde weiterbrennen. · " +
                "每年一次自检：断电后观察出口标志灯是否持续亮至少1小时。",
            style = MaterialTheme.typography.bodySmall,
        )
        SectionCard {
            Text("Ablauf · 步骤", fontWeight = FontWeight.SemiBold)
            Text(
                "1. Die Leuchten waren vorher mindestens 24 h am Netz (Batterien voll).\n" +
                    "2. Nur den Stromkreis der Beleuchtung abschalten – keine Kühlgeräte! Am besten nach Betriebsschluss.\n" +
                    "3. Beginn notieren und mindestens 60 Minuten beobachten.\n" +
                    "4. Am Ende prüfen: brennt jede Leuchte noch?\n" +
                    "5. Strom wieder einschalten (die Batterien laden wieder auf).\n" +
                    "1. 测试前灯已通电至少24小时。 2. 只断照明回路，不要断冰箱！最好下班后做。 " +
                    "3. 记下开始时间，观察至少60分钟。 4. 结束时检查每盏灯是否仍亮。 5. 恢复供电。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        OutlinedButton(
            onClick = { pickDate(context, date ?: LocalDate.now(Tz.vienna)) { d["datum"] = it.toString() } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Datum der Prüfung · 检查日期: " + (date?.let { fmtDate(it) } ?: "bitte wählen · 请选择")) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { pickTime(context, d["von"]) { d["von"] = it } },
                modifier = Modifier.weight(1f),
            ) { Text("Strom aus · 断电\n" + d["von"].ifEmpty { "–:–" }) }
            OutlinedButton(
                onClick = { pickTime(context, d["bis"]) { d["bis"] = it } },
                modifier = Modifier.weight(1f),
            ) { Text("Ende · 结束\n" + d["bis"].ifEmpty { "–:–" }) }
        }
        if (minutes != null) {
            val ok = minutes >= 60
            Text(
                "Dauer · 时长: ${minutes / 60} h ${"%02d".format(minutes % 60)} min " + if (ok) "✓" else "(unter 60 min · 不足60分钟)",
                color = if (ok) GreenOk else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text("Vorher mindestens 24 h am Netz geladen? · 测试前通电充电至少24小时？")
        ChoiceButtons(YES_NO, d["geladen"], { d["geladen"] = it }, bad = setOf("nein"))
        if (lights.isEmpty()) {
            Text("Keine Leuchten angelegt (Einstellungen → Ausgangsleuchten). · 请先在设置中添加出口标志灯。")
        }
        for (li in lights) {
            SectionCard {
                Text(li.name, fontWeight = FontWeight.SemiBold)
                Text("Brennt am Ende noch? · 结束时仍亮？")
                ChoiceButtons(YES_NO, d["k.${li.id}"], { d["k.${li.id}"] = it }, bad = setOf("nein"))
            }
        }
        if (allAnswered) {
            Text(
                if (capOk) "Ergebnis: Mindestleuchtdauer 1 h erreicht ✓ · 结果：达到1小时 ✓"
                else "Ergebnis: Mindestleuchtdauer NICHT nachgewiesen · 结果：未达到1小时",
                color = if (capOk) GreenOk else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (needNote) {
            TextInput(
                label = "Mängel / Maßnahmen (Pflicht) · 缺陷/措施（必填）",
                value = d["mangel"],
                onChange = { d["mangel"] = it },
                minLines = 2,
                error = d["mangel"].isBlank(),
            )
        }
        TextInput("Bemerkung (optional) · 备注（可选）", d["bem"], { d["bem"] = it })
        SubmitSection(error) {
            error = when {
                date == null -> "Bitte Datum wählen. · 请选择日期。"
                date.isAfter(Logic.today()) -> "Das Datum liegt in der Zukunft. · 日期在未来。"
                d["von"].isBlank() || d["bis"].isBlank() -> "Bitte Beginn und Ende eintragen. · 请填写开始和结束时间。"
                d["geladen"].isBlank() -> "Bitte beantworten: vorher geladen? · 请回答：测试前是否已充电。"
                lights.isEmpty() -> "Keine Leuchten vorhanden. · 没有灯。"
                lights.any { d["k.${it.id}"].isBlank() } -> "Bitte für jede Leuchte antworten. · 请为每盏灯作答。"
                (minutes ?: 0) < 60 && !failed ->
                    "Bitte mindestens 60 Minuten beobachten – oder eine ausgefallene Leuchte mit „Nein“ markieren. · 请观察至少60分钟，或把熄灭的灯标为“否”。"
                needNote && d["mangel"].isBlank() -> "Bei Mängeln ist eine Maßnahme Pflicht. · 有缺陷时必须填写措施。"
                else -> null
            }
            if (error == null) showSign = true
        }
    }

    if (showSign && date != null) {
        SignatureDialog(
            initialName = vm.lastName,
            nameHistory = vm.recentNames(),
            onDismiss = { showSign = false },
            onConfirm = { name, bmp ->
                showSign = false
                val values = LinkedHashMap(d.values())
                values["kapazitaet"] = if (capOk) "ja" else "nein"
                values["ergebnis"] = if (capOk) "ok" else "maengel"
                values["dauer"] = (minutes ?: 0).toString()
                values["faellig"] = date.plusYears(1).toString()
                for (li in lights) values["n.${li.id}"] = li.name
                vm.submit(Forms.NOTLICHT_JAHR, values, name, bmp)
                vm.back()
            },
        )
    }
}
