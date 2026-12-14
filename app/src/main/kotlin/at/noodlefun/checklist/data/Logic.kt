package at.noodlefun.checklist.data

import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

/** Fachlogik: Sollwerte, Beschreibungen, Status, Zeitraeume. */
object Logic {

    // ---------- Temperatur ----------

    fun minOf(dev: ManagedItem): Double? = parseNum(dev.attr("min"))
    fun maxOf(dev: ManagedItem): Double? = parseNum(dev.attr("max"))

    fun isDeviation(dev: ManagedItem, v: Double): Boolean {
        val min = minOf(dev)
        val max = maxOf(dev)
        return (min != null && v < min) || (max != null && v > max)
    }

    fun sollText(dev: ManagedItem): String {
        val min = minOf(dev)
        val max = maxOf(dev)
        return when {
            min != null && max != null -> "${fmtSigned(min)} … ${fmtSigned(max)} °C"
            max != null -> "≤ ${fmtSigned(max)} °C"
            min != null -> "≥ ${fmtSigned(min)} °C"
            else -> "kein Sollwert"
        }
    }

    /** Schnellauswahl-Werte (Code, Anzeige) fuer ein Geraet, abgeleitet aus Sollbereich und Standardwert. */
    fun quickValues(dev: ManagedItem): List<Pair<String, String>> {
        val min = minOf(dev)
        val max = maxOf(dev)
        val out = LinkedHashSet<Double>()
        when {
            min != null && max != null -> {
                var v = Math.ceil(min)
                while (v <= max + 1e-9 && out.size < 6) {
                    out.add(v)
                    v += 1.0
                }
            }
            max != null -> for (k in 3 downTo 0) out.add(Math.floor(max) - k)
            min != null -> for (k in 0..3) out.add(Math.ceil(min) + k)
        }
        parseNum(dev.attr("default"))?.let { out.add(it) }
        return out.sorted().map { fmtNum(it) to fmtSigned(it) }
    }

    // ---------- Texte ----------

    fun yesNo(code: String): String = when (code) {
        "ja" -> "Ja"
        "nein" -> "Nein"
        else -> "–"
    }

    fun acceptText(code: String): String = when (code) {
        "angenommen" -> "Angenommen"
        "teilweise" -> "Teilweise angenommen"
        "abgelehnt" -> "Zurückgewiesen"
        else -> "–"
    }

    fun modeText(code: String): String = when (code) {
        "tag" -> "Tagesverbrauch (nur Mitarbeiter + Gratisgetränke)"
        "eingang" -> "Wareneingang"
        "bestand" -> "Monatsendbestand"
        else -> code
    }

    fun befundText(code: String): String = when (code) {
        "ok" -> "In Ordnung"
        "auffaellig" -> "AUFFÄLLIG"
        else -> "–"
    }

    fun statusText(code: String): String = when (code) {
        "erledigt" -> "Erledigt"
        "offen" -> "Weitere Kontrolle erforderlich"
        else -> "–"
    }

    /** Minuten zwischen zwei Uhrzeiten "HH:mm" (ueber Mitternacht moeglich) oder null. */
    fun durationMinutes(von: String, bis: String): Int? {
        fun parse(t: String): Int? {
            val p = t.split(":")
            if (p.size != 2) return null
            val h = p[0].toIntOrNull() ?: return null
            val m = p[1].toIntOrNull() ?: return null
            return h * 60 + m
        }
        val a = parse(von) ?: return null
        val b = parse(bis) ?: return null
        var d = b - a
        if (d < 0) d += 24 * 60
        return d
    }

    /** ISO-Datum (yyyy-MM-dd) als dd.MM.yyyy; bei Fehler der Originaltext. */
    fun isoDate(s: String): String = try { fmtDate(LocalDate.parse(s)) } catch (e: Exception) { s }

    fun nameOf(items: List<ManagedItem>, id: String): String = items.firstOrNull { it.id == id }?.name ?: id

    // ---------- Beschreibung eines Eintrags (Verlauf) ----------

    fun describe(e: Entry, lists: Map<String, List<ManagedItem>>): List<String> {
        val v = e.values
        val out = ArrayList<String>()
        when (e.formId) {
            Forms.KUEHL -> {
                val devices = lists[ListKeys.DEVICES].orEmpty()
                val ids = (devices.map { it.id } + v.keys.filter { it.startsWith("t.") }.map { it.removePrefix("t.") })
                    .distinct().filter { v.containsKey("t.$it") }
                for (id in ids) {
                    val name = v["n.$id"] ?: nameOf(devices, id)
                    val soll = v["s.$id"]?.let { " (Soll $it)" } ?: ""
                    val flag = if (v["x.$id"] == "1") "  ⚠ Abweichung" else ""
                    out.add("$name: ${v["t.$id"].orEmpty()} °C$soll$flag")
                }
                v["note"]?.let { out.add("Abweichung / Maßnahme: $it") }
            }
            Forms.WARE -> {
                out.add("Lieferant: ${v["supplier"].orEmpty()}")
                val n = v["lines"]?.toIntOrNull() ?: 0
                for (i in 0 until n) {
                    out.add(
                        "${v["l$i.ware"].orEmpty()}, ${v["l$i.menge"].orEmpty()} · " +
                            "Verpackung ${yesNo(v["l$i.pack"].orEmpty())} · " +
                            "Frische ${yesNo(v["l$i.fresh"].orEmpty())} · " +
                            "Kennzeichnung ${yesNo(v["l$i.label"].orEmpty())} · " +
                            "Temp ${v["l$i.temp"]?.takeIf { it.isNotBlank() } ?: "–"} · " +
                            acceptText(v["l$i.accept"].orEmpty()),
                    )
                    v["l$i.note"]?.let { out.add("   Abweichung / Maßnahme: $it") }
                }
            }
            Forms.REINIGUNG -> {
                val tasks = lists[ListKeys.CLEANING].orEmpty()
                val done = tasks.filter { v["c.${it.id}"] == "1" }.map { it.name }
                out.add("Erledigt (${done.size}):")
                done.forEach { out.add("• $it") }
                v["note"]?.let { out.add("Bemerkung: $it") }
            }
            Forms.GETRAENKE -> {
                out.add(modeText(v["mode"].orEmpty()))
                val drinks = lists[ListKeys.DRINKS].orEmpty()
                for (d in drinks) v["d.${d.id}"]?.let { out.add("${d.name}: $it") }
            }
            Forms.SCHAEDLINGE -> {
                for (p in Forms.pestPoints) {
                    val b = v["p.${p.id}"] ?: continue
                    val m = v["pm.${p.id}"]?.takeIf { it.isNotBlank() }?.let { " – Maßnahme: $it" } ?: ""
                    out.add("${p.id} ${p.position} (${p.device}): ${befundText(b)}$m")
                }
                v["note"]?.let { out.add("Weitere Feststellungen: $it") }
            }
            Forms.NOTLICHT -> {
                val lights = lists[ListKeys.LIGHTS].orEmpty()
                val ids = (lights.map { it.id } + v.keys.filter { it.startsWith("s.") }.map { it.removePrefix("s.") })
                    .distinct().filter { v.containsKey("s.$it") }
                for (id in ids) {
                    val name = v["n.$id"] ?: nameOf(lights, id)
                    val bad = listOf("s", "a", "b").any { v["$it.$id"] == "nein" }
                    out.add(
                        "$name: Sicht ${yesNo(v["s.$id"].orEmpty())} · Anzeige ${yesNo(v["a.$id"].orEmpty())} · " +
                            "Batteriebetrieb ${yesNo(v["b.$id"].orEmpty())}" + if (bad) "  ⚠ Mangel" else "",
                    )
                }
                v["note"]?.let { out.add("Mangel / Maßnahme: $it") }
            }
            Forms.NOTLICHT_JAHR -> {
                val lights = lists[ListKeys.LIGHTS].orEmpty()
                out.add("Prüfdatum: ${isoDate(v["datum"].orEmpty())}")
                out.add("Durchgeführt von: " + (v["firma"] ?: "Eigenprüfung (Betrieb)"))
                if (v.containsKey("von")) {
                    out.add("Stromkreis abgeschaltet von ${v["von"]} bis ${v["bis"].orEmpty()} Uhr (${v["dauer"].orEmpty()} Minuten)")
                }
                v["geladen"]?.let { out.add("Vorher ≥ 24 h am Netz geladen: ${yesNo(it)}") }
                val ids = v.keys.filter { it.startsWith("k.") }.map { it.removePrefix("k.") }
                for (id in ids) {
                    out.add("${v["n.$id"] ?: nameOf(lights, id)}: brennt am Ende ${yesNo(v["k.$id"].orEmpty())}")
                }
                out.add("Mindestleuchtdauer 1 h erreicht: ${yesNo(v["kapazitaet"].orEmpty())}")
                out.add("Ergebnis: " + if (v["ergebnis"] == "maengel") "Mängel festgestellt" else "ohne Mängel")
                v["mangel"]?.let { out.add("Mängel / Maßnahmen: $it") }
                v["bem"]?.let { out.add("Bemerkung: $it") }
                v["befundnr"]?.let { out.add("Prüfbefund-Nr.: $it") }
                out.add("Nächste Prüfung bis: ${isoDate(v["faellig"].orEmpty())}")
            }
            Forms.MASSNAHME -> {
                val p = Forms.pest(v["point"].orEmpty())
                out.add("Kontrollpunkt: ${p?.let { "${it.id} ${it.position} (${it.device}, ${it.target})" } ?: "–"}")
                out.add("Feststellung: ${v["befund"].orEmpty()}")
                out.add("Sofortmaßnahme: ${v["sofort"].orEmpty()}")
                v["weitere"]?.let { out.add("Weitere Maßnahmen: $it") }
                v["nachkontrolle"]?.let { out.add("Nachkontrolle am: $it") }
                out.add("Status: ${statusText(v["status"].orEmpty())}")
            }
        }
        return out
    }

    /** true, wenn der Eintrag eine Abweichung/Auffaelligkeit enthaelt. */
    fun hasIssue(e: Entry, lists: Map<String, List<ManagedItem>>): Boolean {
        val v = e.values
        return when (e.formId) {
            Forms.KUEHL -> v.containsKey("note")
            Forms.WARE -> v.keys.any { it.endsWith(".note") }
            Forms.SCHAEDLINGE -> v.values.any { it == "auffaellig" }
            Forms.MASSNAHME -> true
            Forms.NOTLICHT -> v.containsKey("note") || v.any { (k, x) -> x == "nein" && (k.startsWith("s.") || k.startsWith("a.") || k.startsWith("b.")) }
            Forms.NOTLICHT_JAHR -> v["kapazitaet"] == "nein" || v["ergebnis"] == "maengel"
            else -> false
        }
    }

    // ---------- Status auf der Startseite ----------

    data class Status(val text: String, val ok: Boolean)

    fun today(): LocalDate = LocalDate.now(Tz.vienna)

    private fun sameWeek(a: LocalDate, b: LocalDate): Boolean {
        val wf = WeekFields.ISO
        return a.get(wf.weekBasedYear()) == b.get(wf.weekBasedYear()) &&
            a.get(wf.weekOfWeekBasedYear()) == b.get(wf.weekOfWeekBasedYear())
    }

    private fun sameMonth(a: LocalDate, b: LocalDate): Boolean = a.year == b.year && a.month == b.month

    fun lastDone(entries: List<Entry>, taskId: String): Long? =
        entries.filter { it.formId == Forms.REINIGUNG && it.values["c.$taskId"] == "1" }
            .maxOfOrNull { it.timeMillis }

    /** Beschriftung "erledigt ..." fuer eine Reinigungsaufgabe oder null. */
    fun cleaningDoneLabel(freq: String, last: Long?, today: LocalDate = today()): String? {
        if (last == null) return null
        val d = last.toLocalDate()
        return when {
            freq == "täglich" && d == today -> "heute erledigt ✓ (${fmtTime(last)})"
            freq == "wöchentlich" && sameWeek(d, today) -> "diese Woche erledigt ✓ (${fmtDate(last)})"
            freq.startsWith("monatlich") && sameMonth(d, today) -> "diesen Monat erledigt ✓ (${fmtDate(last)})"
            else -> "zuletzt: ${fmtDate(last)}"
        }
    }

    /** Faelligkeit der jaehrlichen Batterie-Kapazitaetspruefung (Pruefdatum + 1 Jahr). */
    fun annualLightStatus(entries: List<Entry>, today: LocalDate = today()): Status {
        val last = entries.filter { it.formId == Forms.NOTLICHT_JAHR }
            .mapNotNull { e -> try { LocalDate.parse(e.values["datum"].orEmpty()) } catch (x: Exception) { null } }
            .maxByOrNull { it.toEpochDay() }
        if (last == null) return Status("Jahresprüfung (Batterie): noch nicht erfasst", false)
        val due = last.plusYears(1)
        val days = ChronoUnit.DAYS.between(today, due)
        return when {
            days < 0 -> Status("Jahresprüfung überfällig seit ${fmtDate(due)}", false)
            days <= 30 -> Status("Jahresprüfung fällig bis ${fmtDate(due)}", false)
            else -> Status("Jahresprüfung OK, nächste bis ${fmtDate(due)}", true)
        }
    }

    fun statusFor(formId: String, entries: List<Entry>, lists: Map<String, List<ManagedItem>>): Status {
        val today = today()
        val mine = entries.filter { it.formId == formId }
        return when (formId) {
            Forms.KUEHL -> {
                val t = mine.filter { it.timeMillis.toLocalDate() == today }
                if (t.isEmpty()) Status("Heute noch nicht erfasst", false)
                else Status("Heute erfasst ✓ (${fmtTime(t.last().timeMillis)})", true)
            }
            Forms.GETRAENKE -> {
                val t = mine.filter { it.timeMillis.toLocalDate() == today && it.values["mode"] == "tag" }
                if (t.isEmpty()) Status("Heute kein Tagesverbrauch erfasst", false)
                else Status("Heute erfasst ✓ (${fmtTime(t.last().timeMillis)})", true)
            }
            Forms.REINIGUNG -> {
                val daily = lists[ListKeys.CLEANING].orEmpty().filter { it.active && it.attr("freq") == "täglich" }
                val doneToday = mine.filter { it.timeMillis.toLocalDate() == today }
                    .flatMap { e -> e.values.filter { it.key.startsWith("c.") && it.value == "1" }.keys }
                    .map { it.removePrefix("c.") }.toSet()
                val n = daily.count { it.id in doneToday }
                Status("Tägliche Aufgaben heute: $n/${daily.size}", daily.isNotEmpty() && n == daily.size)
            }
            Forms.NOTLICHT -> {
                val t = mine.filter { sameMonth(it.timeMillis.toLocalDate(), today) }
                val monthText = if (t.isEmpty()) "Diesen Monat noch offen"
                else "Diesen Monat erledigt ✓ (${fmtDate(t.last().timeMillis)})"
                val annual = annualLightStatus(entries, today)
                Status(monthText + "\n" + annual.text, t.isNotEmpty() && annual.ok)
            }
            Forms.SCHAEDLINGE -> {
                val t = mine.filter { sameMonth(it.timeMillis.toLocalDate(), today) }
                if (t.isEmpty()) Status("Diesen Monat noch offen", false)
                else Status("Diesen Monat erledigt ✓ (${fmtDate(t.last().timeMillis)})", true)
            }
            else -> {
                if (mine.isEmpty()) Status("Noch keine Einträge", true)
                else Status("Zuletzt: ${fmtDateTime(mine.last().timeMillis)}", true)
            }
        }
    }
}

enum class Period(val de: String, val zh: String) {
    THIS_MONTH("Dieser Monat", "本月"),
    LAST_MONTH("Letzter Monat", "上个月"),
    LAST_3("Letzte 3 Monate", "最近3个月"),
    THIS_YEAR("Dieses Jahr", "今年"),
    ALL("Alles", "全部"),
    CUSTOM("Eigener Zeitraum", "自选日期"),
}

/** Aufgeloester Zeitraum: Start (inkl.), Ende (exkl.), Anzeigetext, Dateikennung. */
data class DateRange(val from: Long, val to: Long, val label: String, val tag: String)

object Periods {
    private fun ms(d: LocalDate): Long = d.atStartOfDay(Tz.vienna).toInstant().toEpochMilli()

    /** Start (inklusive) und Ende (exklusive) in Millisekunden. */
    fun range(p: Period, today: LocalDate = Logic.today()): Pair<Long, Long> {
        val first = today.withDayOfMonth(1)
        return when (p) {
            Period.THIS_MONTH -> ms(first) to ms(first.plusMonths(1))
            Period.LAST_MONTH -> ms(first.minusMonths(1)) to ms(first)
            Period.LAST_3 -> ms(first.minusMonths(2)) to ms(first.plusMonths(1))
            Period.THIS_YEAR -> ms(today.withDayOfYear(1)) to ms(today.withDayOfYear(1).plusYears(1))
            Period.ALL, Period.CUSTOM -> 0L to Long.MAX_VALUE
        }
    }

    fun label(p: Period, today: LocalDate = Logic.today()): String {
        val first = today.withDayOfMonth(1)
        return when (p) {
            Period.THIS_MONTH -> monthName(first)
            Period.LAST_MONTH -> monthName(first.minusMonths(1))
            Period.LAST_3 -> "${fmtDate(first.minusMonths(2))} – ${fmtDate(first.plusMonths(1).minusDays(1))}"
            Period.THIS_YEAR -> "Jahr ${today.year}"
            Period.ALL -> "Gesamter Zeitraum"
            Period.CUSTOM -> "frei wählbar"
        }
    }

    fun fileTag(p: Period, today: LocalDate = Logic.today()): String {
        val first = today.withDayOfMonth(1)
        return when (p) {
            Period.THIS_MONTH -> "%04d-%02d".format(first.year, first.monthValue)
            Period.LAST_MONTH -> first.minusMonths(1).let { "%04d-%02d".format(it.year, it.monthValue) }
            Period.LAST_3 -> "letzte-3-Monate"
            Period.THIS_YEAR -> "Jahr-${today.year}"
            Period.ALL -> "alles"
            Period.CUSTOM -> "frei"
        }
    }

    fun resolve(p: Period, today: LocalDate = Logic.today()): DateRange {
        val (from, to) = range(p, today)
        return DateRange(from, to, label(p, today), fileTag(p, today))
    }

    fun custom(fromDate: LocalDate, toDate: LocalDate): DateRange =
        DateRange(
            ms(fromDate), ms(toDate.plusDays(1)),
            "${fmtDate(fromDate)} – ${fmtDate(toDate)}", "${fromDate}_${toDate}",
        )

    fun month(ym: java.time.YearMonth): DateRange {
        val first = ym.atDay(1)
        return DateRange(ms(first), ms(first.plusMonths(1)), monthName(first), "%04d-%02d".format(ym.year, ym.monthValue))
    }

    private fun monthName(d: LocalDate): String =
        d.month.getDisplayName(TextStyle.FULL, Locale.GERMAN) + " " + d.year
}
