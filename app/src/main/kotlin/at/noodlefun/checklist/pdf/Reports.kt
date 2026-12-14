package at.noodlefun.checklist.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import at.noodlefun.checklist.R
import at.noodlefun.checklist.data.Entry
import at.noodlefun.checklist.data.Forms
import at.noodlefun.checklist.data.ListKeys
import at.noodlefun.checklist.data.Logic
import at.noodlefun.checklist.data.ManagedItem
import at.noodlefun.checklist.data.DateRange
import at.noodlefun.checklist.data.Periods
import at.noodlefun.checklist.data.Store
import at.noodlefun.checklist.data.fmtDate
import at.noodlefun.checklist.data.fmtDateTime
import at.noodlefun.checklist.data.toLocalDate
import java.io.File
import java.time.LocalDate

/** Erstellt die PDF-Berichte fuer Behoerden (pro Formular und Zeitraum). */
object Reports {

    private val BAD = 0xFFC00000.toInt()
    private val HF = PdfBuilder.HEADER_FILL

    /** Dateiname ohne Pfad, z. B. NoodleFun_Kuehltemperaturkontrolle_2026-12.pdf */
    fun fileName(formId: String, tag: String): String =
        "NoodleFun_${slug(Forms.def(formId).de)}_$tag.pdf"

    /** Dateiname fuer manuell erstellte PDFs (mit Zeitstempel, ueberschreibt nichts). */
    fun manualFileName(formId: String, tag: String): String {
        val stamp = java.time.LocalDateTime.now(at.noodlefun.checklist.data.Tz.vienna)
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        return "NoodleFun_${slug(Forms.def(formId).de)}_${tag}_$stamp.pdf"
    }

    /** Anzeigename einer Archivdatei "2026-11_kuehl.pdf" -> "November 2026 – Kühltemperaturkontrolle". */
    fun archiveTitle(file: File): String {
        val base = file.nameWithoutExtension
        val ym = base.substringBefore('_')
        val formId = base.substringAfter('_', "")
        val form = Forms.all.firstOrNull { it.id == formId }
        val month = try {
            Periods.month(java.time.YearMonth.parse(ym)).label
        } catch (e: Exception) {
            ym
        }
        return month + " – " + (form?.de ?: formId)
    }

    /** Dateiname fuer ein gemeinsames PDF mehrerer Formulare. */
    fun combinedFileName(tag: String): String {
        val stamp = java.time.LocalDateTime.now(at.noodlefun.checklist.data.Tz.vienna)
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        return "NoodleFun_Checklisten_${tag}_$stamp.pdf"
    }

    private fun fill(context: Context, b: PdfBuilder, store: Store, formId: String, range: DateRange) {
        val entries = store.entries.value
            .filter { it.formId == formId && it.timeMillis >= range.from && it.timeMillis < range.to }
            .sortedBy { it.timeMillis }
        val lists = store.lists.value
        when (formId) {
            Forms.KUEHL -> kuehl(b, store, entries, lists)
            Forms.WARE -> ware(b, store, entries)
            Forms.REINIGUNG -> reinigung(b, store, entries, lists)
            Forms.GETRAENKE -> getraenke(b, store, entries, lists)
            Forms.SCHAEDLINGE -> schaedlinge(context, b, store, entries)
            Forms.MASSNAHME -> massnahme(b, store, entries)
            Forms.NOTLICHT -> notlicht(b, store, entries, lists)
            Forms.NOTLICHT_JAHR -> notlichtJahr(b, store, entries, lists)
        }
    }

    /** Ein PDF fuer ein Formular. */
    fun create(context: Context, store: Store, formId: String, range: DateRange, outFile: File): File =
        createMulti(context, store, listOf(formId), range, outFile)

    /** Ein PDF mit mehreren Formularen; jedes beginnt auf einer neuen Seite mit eigenem Titel. */
    fun createMulti(context: Context, store: Store, formIds: List<String>, range: DateRange, outFile: File): File {
        val first = Forms.def(formIds.first())
        val b = PdfBuilder(context, first.de, first.zh, "Zeitraum: ${range.label}")
        formIds.forEachIndexed { i, id ->
            if (i > 0) {
                val def = Forms.def(id)
                b.section(def.de, def.zh)
            }
            fill(context, b, store, id, range)
        }
        outFile.parentFile?.mkdirs()
        b.finish(outFile)
        return outFile
    }

    private fun slug(s: String): String =
        s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("Ä", "Ae")
            .replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss")
            .replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')

    private fun loadSig(store: Store, id: String): Bitmap? {
        val f = store.signatureFile(id) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 400) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(f.path, opts)
    }

    private fun nameCell(e: Entry): Cell {
        val at = e.values["_editedAt"]?.toLongOrNull()
        return if (at == null) Cell(e.signerName) else Cell(e.signerName + "\n(geändert ${fmtDateTime(at)})")
    }

    private fun editNote(e: Entry): String? {
        val at = e.values["_editedAt"]?.toLongOrNull() ?: return null
        return "Nachträglich geändert am ${fmtDateTime(at)} (ursprünglich erfasst von ${e.values["_origSigner"].orEmpty()})."
    }

    private fun empty(b: PdfBuilder) =
        b.paragraph("Keine Einträge im gewählten Zeitraum. · 所选期间没有记录。")

    // ---------- Kuehltemperatur ----------

    private fun kuehl(b: PdfBuilder, store: Store, entries: List<Entry>, lists: Map<String, List<ManagedItem>>) {
        b.paragraph("Verantwortliche Person: Shuhui Wang · Abweichungen vom Sollwert sind rot markiert. Temperaturen in °C.")
        if (entries.isEmpty()) return empty(b)
        val devices = lists[ListKeys.DEVICES].orEmpty()
        val ids = (devices.map { it.id } +
            entries.flatMap { e -> e.values.keys.filter { it.startsWith("t.") }.map { it.removePrefix("t.") } })
            .distinct()
            .filter { id -> entries.any { it.values.containsKey("t.$id") } }

        fun nameOf(id: String): String =
            entries.lastOrNull { it.values.containsKey("n.$id") }?.values?.get("n.$id") ?: Logic.nameOf(devices, id)

        fun sollOf(id: String): String =
            entries.lastOrNull { it.values.containsKey("s.$id") }?.values?.get("s.$id") ?: ""

        val cols = listOf(Col("Datum / Uhrzeit\n日期 / 时间", 9f)) +
            ids.map { Col(nameOf(it) + "\nSoll " + sollOf(it), 5.5f) } +
            listOf(Col("Name", 7f), Col("Unterschrift\n签名", 9f), Col("Abweichung / Maßnahme\n偏差 / 措施", 14f))

        val rows = entries.map { e ->
            val cells = ArrayList<Cell>()
            cells.add(Cell(fmtDateTime(e.timeMillis)))
            for (id in ids) {
                val v = e.values["t.$id"]
                val bad = e.values["x.$id"] == "1"
                cells.add(
                    if (v == null) Cell("–") else Cell(v, color = if (bad) BAD else Color.BLACK, bold = bad),
                )
            }
            cells.add(nameCell(e))
            cells.add(Cell(bitmap = loadSig(store, e.id)))
            cells.add(Cell(e.values["note"].orEmpty()))
            cells
        }
        b.table(cols, rows)
    }

    // ---------- Wareneingang ----------

    private fun ware(b: PdfBuilder, store: Store, entries: List<Entry>) {
        if (entries.isEmpty()) return empty(b)
        val cols = listOf(
            Col("Datum / Uhrzeit", 8f), Col("Lieferant\n供应商", 9f), Col("Ware\n货物", 11f), Col("Menge\n数量", 6f),
            Col("Verpackung", 5f), Col("Frische", 4.5f), Col("Kennzeichn.", 5f), Col("Temp. °C", 4.5f),
            Col("Annahme", 7f), Col("Abweichung / Maßnahme", 12f), Col("Name", 6f), Col("Unterschrift", 8f),
        )
        val rows = ArrayList<List<Cell>>()
        for (e in entries) {
            val n = e.values["lines"]?.toIntOrNull() ?: 0
            val sig = loadSig(store, e.id)
            for (i in 0 until n) {
                val v = e.values
                fun yn(key: String): Cell {
                    val code = v["l$i.$key"].orEmpty()
                    return Cell(Logic.yesNo(code), color = if (code == "nein") BAD else Color.BLACK, bold = code == "nein")
                }
                val acc = v["l$i.accept"].orEmpty()
                rows.add(
                    listOf(
                        Cell(fmtDateTime(e.timeMillis)),
                        Cell(v["supplier"].orEmpty()),
                        Cell(v["l$i.ware"].orEmpty()),
                        Cell(v["l$i.menge"].orEmpty()),
                        yn("pack"), yn("fresh"), yn("label"),
                        Cell(v["l$i.temp"] ?: "–"),
                        Cell(Logic.acceptText(acc), color = if (acc != "angenommen") BAD else Color.BLACK, bold = acc != "angenommen"),
                        Cell(v["l$i.note"].orEmpty()),
                        if (i == 0) nameCell(e) else Cell(""),
                        Cell(bitmap = if (i == 0) sig else null),
                    ),
                )
            }
        }
        b.table(cols, rows)
    }

    // ---------- Reinigung ----------

    private fun reinigung(b: PdfBuilder, store: Store, entries: List<Entry>, lists: Map<String, List<ManagedItem>>) {
        val all = lists[ListKeys.CLEANING].orEmpty()
        b.heading("Reinigungs- und Desinfektionsplan · 清洁与消毒计划")
        b.table(
            listOf(
                Col("Reinigungsobjekt\n清洁对象", 20f), Col("Häufigkeit", 9f), Col("Wie (Methode)", 30f),
                Col("Reinigungsmittel", 18f), Col("Einwirkzeit / Dosierung", 12f),
            ),
            all.filter { it.active }.map {
                val zh = it.attr("zh")
                listOf(
                    Cell(it.name + if (zh.isNotBlank()) "\n$zh" else ""),
                    Cell(it.attr("freq").ifEmpty { "noch offen" }),
                    Cell(it.attr("how")),
                    Cell(it.attr("agent")),
                    Cell(it.attr("contact")),
                )
            },
        )
        b.heading("Protokoll der durchgeführten Reinigung · 清洁执行记录")
        if (entries.isEmpty()) return empty(b)
        val rows = entries.map { e ->
            val done = all.filter { e.values["c.${it.id}"] == "1" }.joinToString(", ") { it.name }
            listOf(
                Cell(fmtDateTime(e.timeMillis)),
                Cell(done),
                Cell(e.values["note"].orEmpty()),
                nameCell(e),
                Cell(bitmap = loadSig(store, e.id)),
            )
        }
        b.table(
            listOf(
                Col("Datum / Uhrzeit", 10f), Col("Erledigte Aufgaben · 已完成项目", 50f), Col("Bemerkung", 14f),
                Col("Name", 8f), Col("Unterschrift", 10f),
            ),
            rows,
        )
    }

    // ---------- Getraenke ----------

    private fun getraenke(b: PdfBuilder, store: Store, entries: List<Entry>, lists: Map<String, List<ManagedItem>>) {
        if (entries.isEmpty()) return empty(b)
        val all = lists[ListKeys.DRINKS].orEmpty()
        val drinks = all.filter { d -> d.active || entries.any { it.values.containsKey("d.${d.id}") } }
        val cols = listOf(Col("Datum", 8f)) + drinks.map { Col(it.name, 6f) }

        // 1. Tagesverbrauch
        b.heading("Tagesverbrauch – nur Mitarbeiter und Gratisgetränke · 每日消耗（仅员工和赠饮）")
        val tag = entries.filter { it.values["mode"] == "tag" }
        if (tag.isEmpty()) {
            b.paragraph("Keine Einträge.")
        } else {
            val byDay = tag.groupBy { it.timeMillis.toLocalDate().toEpochDay() }.toSortedMap()
            val totals = LongArray(drinks.size)
            val rows = ArrayList<List<Cell>>()
            for ((day, es) in byDay) {
                val cells = ArrayList<Cell>()
                cells.add(Cell(fmtDate(LocalDate.ofEpochDay(day))))
                drinks.forEachIndexed { i, d ->
                    val sum = es.sumOf { it.values["d.${d.id}"]?.toIntOrNull() ?: 0 }
                    totals[i] += sum.toLong()
                    cells.add(Cell(if (sum == 0) "" else sum.toString()))
                }
                rows.add(cells)
            }
            rows.add(listOf(Cell("Summe", bold = true, fill = HF)) + totals.map { Cell(it.toString(), bold = true, fill = HF) })
            b.table(cols, rows)
        }

        // 2. Wareneingang
        b.heading("Wareneingang · 进货")
        val eingang = entries.filter { it.values["mode"] == "eingang" }
        if (eingang.isEmpty()) {
            b.paragraph("Keine Einträge.")
        } else {
            val rows = eingang.map { e ->
                listOf(Cell(fmtDate(e.timeMillis))) + drinks.map { Cell(e.values["d.${it.id}"].orEmpty()) }
            }
            b.table(cols, rows)
        }

        // 3. Monatsendbestand
        b.heading("Monatsendbestand · 月末库存")
        val bestand = entries.filter { it.values["mode"] == "bestand" }
        if (bestand.isEmpty()) {
            b.paragraph("Keine Einträge.")
        } else {
            val rows = bestand.map { e ->
                listOf(Cell(fmtDate(e.timeMillis))) + drinks.map { Cell(e.values["d.${it.id}"].orEmpty()) }
            }
            b.table(cols, rows)
        }

        // 4. Unterschriften
        b.heading("Erfasst von · 记录人")
        b.table(
            listOf(Col("Datum / Uhrzeit", 14f), Col("Art", 16f), Col("Name", 14f), Col("Unterschrift", 16f)),
            entries.map { e ->
                listOf(
                    Cell(fmtDateTime(e.timeMillis)),
                    Cell(Logic.modeText(e.values["mode"].orEmpty())),
                    nameCell(e),
                    Cell(bitmap = loadSig(store, e.id)),
                )
            },
        )
    }

    // ---------- Schaedlinge ----------

    private fun schaedlinge(context: Context, b: PdfBuilder, store: Store, entries: List<Entry>) {
        if (entries.isEmpty()) empty(b)
        for (e in entries) {
            b.heading("Kontrolle vom ${fmtDateTime(e.timeMillis)} – ${e.signerName}")
            val rows = Forms.pestPoints.map { p ->
                val code = e.values["p.${p.id}"].orEmpty()
                val bad = code == "auffaellig"
                listOf(
                    Cell(p.id), Cell(p.position), Cell(p.device), Cell(p.target),
                    Cell(Logic.befundText(code), color = if (bad) BAD else Color.BLACK, bold = bad),
                    Cell(e.values["pm.${p.id}"].orEmpty()),
                )
            }
            b.table(
                listOf(
                    Col("Nr.", 5f), Col("Position", 22f), Col("Gerät / Falle", 16f),
                    Col("Zielschädling", 14f), Col("Befund", 12f), Col("Feststellung / Maßnahme", 31f),
                ),
                rows,
            )
            e.values["note"]?.let { b.paragraph("Weitere Feststellungen: $it") }
            editNote(e)?.let { b.paragraph(it) }
            loadSig(store, e.id)?.let { b.image(it, 120f, 40f) }
            b.space(6f)
        }
        val plan = BitmapFactory.decodeResource(context.resources, R.drawable.pest_plan)
        if (plan != null) {
            b.newPage()
            b.heading("Schädlingsmonitoring-Plan · 点位平面图")
            b.fullWidthImage(plan)
        }
    }

    private fun massnahme(b: PdfBuilder, store: Store, entries: List<Entry>) {
        if (entries.isEmpty()) return empty(b)
        for (e in entries) {
            val v = e.values
            val p = Forms.pest(v["point"].orEmpty())
            b.heading("Maßnahme vom ${fmtDateTime(e.timeMillis)} – ${e.signerName}")
            val open = v["status"] == "offen"
            val rows = listOf(
                listOf(Cell("Kontrollpunkt", bold = true, fill = HF), Cell(p?.let { "${it.id} · ${it.position}" } ?: "–")),
                listOf(Cell("Gerät / Zielschädling", bold = true, fill = HF), Cell(p?.let { "${it.device} · ${it.target}" } ?: "–")),
                listOf(Cell("Feststellung", bold = true, fill = HF), Cell(v["befund"].orEmpty())),
                listOf(Cell("Sofortmaßnahme", bold = true, fill = HF), Cell(v["sofort"].orEmpty())),
                listOf(Cell("Weitere Maßnahmen", bold = true, fill = HF), Cell(v["weitere"].orEmpty())),
                listOf(Cell("Nachkontrolle am", bold = true, fill = HF), Cell(v["nachkontrolle"].orEmpty())),
                listOf(
                    Cell("Status", bold = true, fill = HF),
                    Cell(Logic.statusText(v["status"].orEmpty()), color = if (open) BAD else Color.BLACK, bold = open),
                ),
            )
            b.table(listOf(Col("", 25f), Col("", 75f)), rows, showHeader = false)
            editNote(e)?.let { b.paragraph(it) }
            loadSig(store, e.id)?.let { b.image(it, 120f, 40f) }
            b.space(6f)
        }
    }

    // ---------- Sicherheitsbeleuchtung ----------

    private fun notlicht(b: PdfBuilder, store: Store, entries: List<Entry>, lists: Map<String, List<ManagedItem>>) {
        b.paragraph(
            "Funktionsprüfung der Sicherheitsbeleuchtung (Ausgangsleuchten mit Einzelbatterie) durch eine unterwiesene Person, " +
                "monatlich (Betriebsanlagen-Bescheid, Auflage 3). Mängel sind rot markiert.",
        )
        if (entries.isEmpty()) return empty(b)
        val lights = lists[ListKeys.LIGHTS].orEmpty()
        val ids = (lights.map { it.id } +
            entries.flatMap { e -> e.values.keys.filter { it.startsWith("s.") }.map { it.removePrefix("s.") } })
            .distinct()
            .filter { id -> entries.any { it.values.containsKey("s.$id") } }

        fun nameOf(id: String): String =
            entries.lastOrNull { it.values.containsKey("n.$id") }?.values?.get("n.$id") ?: Logic.nameOf(lights, id)

        val cols = listOf(Col("Datum / Uhrzeit\n日期 / 时间", 10f)) +
            ids.map { Col(nameOf(it) + "\nSicht · Anzeige · Batterie", 14f) } +
            listOf(Col("Mangel / Maßnahme\n缺陷 / 措施", 20f), Col("Name", 9f), Col("Unterschrift\n签名", 10f))

        val rows = entries.map { e ->
            val cells = ArrayList<Cell>()
            cells.add(Cell(fmtDateTime(e.timeMillis)))
            for (id in ids) {
                val sv = e.values["s.$id"]
                if (sv == null) {
                    cells.add(Cell("–"))
                } else {
                    val s1 = e.values["s.$id"].orEmpty()
                    val a1 = e.values["a.$id"].orEmpty()
                    val b1 = e.values["b.$id"].orEmpty()
                    val bad = s1 == "nein" || a1 == "nein" || b1 == "nein"
                    fun t(x: String) = if (x == "ja") "OK" else if (x == "nein") "NEIN" else "–"
                    cells.add(
                        Cell(
                            "Sicht: ${t(s1)}\nAnzeige: ${t(a1)}\nBatterie: ${t(b1)}",
                            color = if (bad) BAD else Color.BLACK,
                            bold = bad,
                        ),
                    )
                }
            }
            cells.add(Cell(e.values["note"].orEmpty()))
            cells.add(nameCell(e))
            cells.add(Cell(bitmap = loadSig(store, e.id)))
            cells
        }
        b.table(cols, rows)
    }

    private fun notlichtJahr(b: PdfBuilder, store: Store, entries: List<Entry>, lists: Map<String, List<ManagedItem>>) {
        b.paragraph(
            "Jährliche Kapazitätskontrolle der Batterien der Sicherheitsbeleuchtung (Netzversorgung abgeschaltet, Beobachtung mindestens 1 Stunde; " +
                "Betriebsanlagen-Bescheid, Auflagen 2 und 3). Prüfbefunde mindestens 2 Jahre in der Betriebsanlage aufbewahren.",
        )
        if (entries.isEmpty()) return empty(b)
        val lights = lists[ListKeys.LIGHTS].orEmpty()
        val rows = entries.map { e ->
            val v = e.values
            val capBad = v["kapazitaet"] == "nein"
            val defect = v["ergebnis"] == "maengel"
            val lightLines = v.keys.filter { it.startsWith("k.") }.map { it.removePrefix("k.") }.joinToString("\n") { id ->
                "${v["n.$id"] ?: Logic.nameOf(lights, id)}: ${Logic.yesNo(v["k.$id"].orEmpty())}"
            }
            val obs = if (v.containsKey("von")) "${v["von"]} – ${v["bis"].orEmpty()} Uhr\n(${v["dauer"].orEmpty()} min)" else "–"
            listOf(
                Cell(Logic.isoDate(v["datum"].orEmpty())),
                Cell(v["firma"] ?: "Eigenprüfung (Betrieb)"),
                Cell(obs),
                Cell(lightLines.ifEmpty { "–" }),
                Cell(
                    (if (capBad) "1 h NICHT erreicht" else "1 h erreicht") + "\n" + (if (defect) "Mängel festgestellt" else "ohne Mängel"),
                    color = if (capBad || defect) BAD else Color.BLACK,
                    bold = capBad || defect,
                ),
                Cell(v["mangel"].orEmpty() + (v["bem"]?.let { (if (v.containsKey("mangel")) "\n" else "") + it } ?: "")),
                Cell(Logic.isoDate(v["faellig"].orEmpty())),
                nameCell(e),
                Cell(bitmap = loadSig(store, e.id)),
            )
        }
        b.table(
            listOf(
                Col("Prüfdatum\n检查日期", 9f), Col("Durchgeführt von\n执行人", 12f), Col("Strom aus von – bis\n断电时段", 11f),
                Col("Leuchten: brennen am Ende\n结束时仍亮", 16f), Col("Ergebnis\n结果", 12f), Col("Mängel / Bemerkung\n缺陷/备注", 16f),
                Col("Nächste Prüfung bis", 9f), Col("Erfasst von", 8f), Col("Unterschrift", 10f),
            ),
            rows,
        )
    }
}
