package at.noodlefun.checklist.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.ContextCompat
import at.noodlefun.checklist.R
import at.noodlefun.checklist.data.fmtDateTime
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class Cell(
    val text: String = "",
    val color: Int = Color.BLACK,
    val bold: Boolean = false,
    val bitmap: Bitmap? = null,
    val fill: Int? = null,
)

class Col(val header: String, val weight: Float)

/** Einfacher PDF-Aufbau (A4 quer) mit NOODLE-FUN-Kopf, Tabellen mit Seitenumbruch und Fusszeile. */
class PdfBuilder(
    private val context: Context,
    private var titleDe: String,
    private var titleZh: String,
    private val subtitle: String,
) {
    companion object {
        const val PAGE_W = 842
        const val PAGE_H = 595
        const val MARGIN = 28f
        const val CONTENT_W = PAGE_W - 2 * MARGIN
        const val BOTTOM = PAGE_H - 36f
        const val PAD = 3f
        const val SIG_H = 26f
        val RED = 0xFFAA0D0C.toInt()
        val HEADER_FILL = 0xFFF1E6E2.toInt()
    }

    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var canvas: Canvas = Canvas()
    private var pageNo = 0
    private val createdAt = fmtDateTime(System.currentTimeMillis())

    var y = 0f
        private set

    init {
        newPage()
    }

    fun newPage() {
        finishPage()
        pageNo++
        val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create()
        val p = doc.startPage(info)
        page = p
        canvas = p.canvas
        drawHeader()
    }

    private fun finishPage() {
        val p = page ?: return
        drawFooter()
        doc.finishPage(p)
        page = null
    }

    private fun textPaint(size: Float, bold: Boolean = false, color: Int = Color.BLACK): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun drawHeader() {
        val bandTop = 18f
        val bandH = 40f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RED }
        canvas.drawRoundRect(RectF(MARGIN, bandTop, MARGIN + CONTENT_W, bandTop + bandH), 8f, 8f, bg)
        try {
            val logo = ContextCompat.getDrawable(context, R.drawable.logo_full)
            if (logo != null) {
                val h = 36f
                val w = h * 1674.72f / 863.641f
                logo.setBounds(
                    (MARGIN + 6).toInt(), (bandTop + 2).toInt(),
                    (MARGIN + 6 + w).toInt(), (bandTop + 2 + h).toInt(),
                )
                logo.draw(canvas)
            }
        } catch (e: Exception) {
            // Logo ist optional; PDF wird trotzdem erstellt.
        }
        val right = textPaint(9f, false, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("Alser Straße 19/5, 1080 Wien", MARGIN + CONTENT_W - 10f, bandTop + bandH / 2f + 3f, right)

        y = bandTop + bandH + 17f
        canvas.drawText("$titleDe  ·  $titleZh", MARGIN, y, textPaint(13f, true))
        y += 13f
        canvas.drawText("$subtitle   ·   erstellt am $createdAt", MARGIN, y, textPaint(8.5f, false, 0xFF555555.toInt()))
        y += 14f
    }

    private fun drawFooter() {
        val f = textPaint(7f, false, 0xFF666666.toInt())
        canvas.drawText("NOODLE FUN · Alser Straße 19/5, 1080 Wien", MARGIN, PAGE_H - 16f, f)
        val r = textPaint(7f, false, 0xFF666666.toInt()).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("Seite $pageNo", MARGIN + CONTENT_W, PAGE_H - 16f, r)
    }

    /** Neuer Abschnitt (z. B. weiteres Formular im gemeinsamen PDF) mit eigenem Titel auf neuer Seite. */
    fun section(de: String, zh: String) {
        titleDe = de
        titleZh = zh
        newPage()
    }

    fun ensureSpace(h: Float) {
        if (y + h > BOTTOM) newPage()
    }

    fun space(h: Float) {
        y += h
    }

    fun heading(text: String, size: Float = 10.5f) {
        ensureSpace(size + 24f)
        y += 4f
        canvas.drawText(text, MARGIN, y + size, textPaint(size, true))
        y += size + 6f
    }

    fun paragraph(text: String, size: Float = 8.5f, color: Int = 0xFF333333.toInt()) {
        val tp = textPaint(size, false, color)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, CONTENT_W.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        ensureSpace(layout.height + 4f)
        canvas.save()
        canvas.translate(MARGIN, y)
        layout.draw(canvas)
        canvas.restore()
        y += layout.height + 6f
    }

    fun image(bmp: Bitmap, maxW: Float, maxH: Float) {
        val s = min(maxW / bmp.width, maxH / bmp.height)
        val w = bmp.width * s
        val h = bmp.height * s
        ensureSpace(h + 6f)
        canvas.drawBitmap(bmp, null, RectF(MARGIN, y, MARGIN + w, y + h), null)
        y += h + 6f
    }

    /** Bild so gross wie moeglich in den Rest der Seite. */
    fun fullWidthImage(bmp: Bitmap) {
        image(bmp, CONTENT_W, BOTTOM - y)
    }

    // ---------- Tabellen ----------

    private fun cellLayout(c: Cell, w: Float, fontSize: Float): StaticLayout {
        val width = max(1, (w - 2 * PAD).toInt())
        val p = textPaint(fontSize, c.bold, c.color)
        return StaticLayout.Builder.obtain(c.text, 0, c.text.length, p, width).build()
    }

    private fun rowHeight(widths: List<Float>, cells: List<Cell>, fontSize: Float): Float {
        var h = 14f
        for ((i, c) in cells.withIndex()) {
            val ch = if (c.bitmap != null) SIG_H + 2 * PAD else cellLayout(c, widths[i], fontSize).height + 2 * PAD
            h = max(h, ch)
        }
        return h
    }

    private fun drawRow(widths: List<Float>, cells: List<Cell>, fontSize: Float) {
        val h = rowHeight(widths, cells, fontSize)
        val border = Paint().apply {
            style = Paint.Style.STROKE
            color = 0xFF999999.toInt()
            strokeWidth = 0.5f
        }
        val fillPaint = Paint().apply { style = Paint.Style.FILL }
        var x = MARGIN
        for ((i, c) in cells.withIndex()) {
            val w = widths[i]
            val fill = c.fill
            if (fill != null) {
                fillPaint.color = fill
                canvas.drawRect(x, y, x + w, y + h, fillPaint)
            }
            canvas.drawRect(x, y, x + w, y + h, border)
            val bmp = c.bitmap
            if (bmp != null) {
                val s = min((w - 2 * PAD) / bmp.width, (h - 2 * PAD) / bmp.height)
                canvas.drawBitmap(
                    bmp, null,
                    RectF(x + PAD, y + PAD, x + PAD + bmp.width * s, y + PAD + bmp.height * s), null,
                )
            } else {
                val layout = cellLayout(c, w, fontSize)
                canvas.save()
                canvas.translate(x + PAD, y + PAD)
                layout.draw(canvas)
                canvas.restore()
            }
            x += w
        }
        y += h
    }

    fun table(cols: List<Col>, rows: List<List<Cell>>, fontSize: Float = 7.5f, showHeader: Boolean = true) {
        val total = cols.map { it.weight }.sum()
        val widths = cols.map { CONTENT_W * it.weight / total }
        val header = cols.map { Cell(it.header, bold = true, fill = HEADER_FILL) }

        if (showHeader) {
            ensureSpace(rowHeight(widths, header, fontSize) + 20f)
            drawRow(widths, header, fontSize)
        }
        for (r in rows) {
            val h = rowHeight(widths, r, fontSize)
            if (y + h > BOTTOM) {
                newPage()
                if (showHeader) drawRow(widths, header, fontSize)
            }
            drawRow(widths, r, fontSize)
        }
        y += 6f
    }

    fun finish(file: File) {
        finishPage()
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
    }
}
