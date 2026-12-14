package at.noodlefun.checklist.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Tz {
    val vienna: ZoneId = ZoneId.of("Europe/Vienna")
}

private val dtFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
private val dFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val tFmt = DateTimeFormatter.ofPattern("HH:mm")

fun Long.toLocalDateTime(): LocalDateTime = Instant.ofEpochMilli(this).atZone(Tz.vienna).toLocalDateTime()
fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(Tz.vienna).toLocalDate()

fun fmtDateTime(ms: Long): String = dtFmt.format(ms.toLocalDateTime())
fun fmtDate(ms: Long): String = dFmt.format(ms.toLocalDateTime())
fun fmtTime(ms: Long): String = tFmt.format(ms.toLocalDateTime())
fun fmtDate(d: LocalDate): String = dFmt.format(d)

/** Zahl aus Texteingabe (Komma oder Punkt). */
fun parseNum(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

/** 3.5 -> "3,5", 4.0 -> "4". */
fun fmtNum(d: Double): String {
    val s = if (d == Math.rint(d)) d.toLong().toString() else d.toString()
    return s.replace('.', ',')
}

/** Temperatur mit Vorzeichen: 2 -> "+2", -18 -> "-18". */
fun fmtSigned(d: Double): String = if (d > 0) "+" + fmtNum(d) else fmtNum(d)
