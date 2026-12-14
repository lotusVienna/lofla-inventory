package at.noodlefun.checklist.pdf

import android.content.Context
import android.util.Log
import at.noodlefun.checklist.data.Periods
import at.noodlefun.checklist.data.Store
import at.noodlefun.checklist.data.Tz
import at.noodlefun.checklist.data.toLocalDate
import java.io.File
import java.time.YearMonth

/**
 * Zwei getrennte Ablagen:
 * - Monatsarchiv (automatisch): wird nach Monatsende erzeugt, in der App gibt es KEINE Loeschfunktion.
 * - Manuelle PDFs: frei gewaehlter Zeitraum, jederzeit loeschbar.
 */
object Archive {

    fun autoDir(context: Context): File = File(context.filesDir, "archive").apply { mkdirs() }

    fun manualDir(context: Context): File = File(context.filesDir, "exports").apply { mkdirs() }

    fun autoFile(context: Context, ym: YearMonth, formId: String): File =
        File(autoDir(context), "${ym}_$formId.pdf")

    fun listAuto(context: Context): List<File> =
        autoDir(context).listFiles()?.filter { it.name.endsWith(".pdf") }?.sortedByDescending { it.name }.orEmpty()

    fun listManual(context: Context): List<File> =
        manualDir(context).listFiles()?.filter { it.name.endsWith(".pdf") }?.sortedByDescending { it.lastModified() }.orEmpty()

    /**
     * Erstellt fehlende Monatsberichte aller abgeschlossenen Monate (je Formular mit Eintraegen).
     * Ein vorhandener Bericht wird nie ueberschrieben. Gibt die Anzahl neu erstellter Berichte zurueck.
     */
    fun catchUp(context: Context, store: Store): Int {
        val now = YearMonth.now(Tz.vienna)
        val pairs = store.entries.value
            .map { YearMonth.from(it.timeMillis.toLocalDate()) to it.formId }
            .distinct()
            .filter { it.first < now }
        var created = 0
        for ((ym, formId) in pairs) {
            val file = autoFile(context, ym, formId)
            if (file.exists()) continue
            try {
                Reports.create(context, store, formId, Periods.month(ym), file)
                created++
            } catch (e: Exception) {
                Log.e("Checkliste", "Monatsbericht fehlgeschlagen: $ym $formId", e)
                file.delete()
            }
        }
        return created
    }
}
