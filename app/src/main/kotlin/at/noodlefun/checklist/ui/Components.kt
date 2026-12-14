package at.noodlefun.checklist.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate

private val GreenOk = Color(0xFF2E7D32)

/** Rahmen fuer alle Unterseiten: Zurueck-Knopf, Titel (DE + ZH), scrollbarer Inhalt. */
@Composable
fun FormScreen(
    title: String,
    zh: String,
    onBack: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("‹ Zurück · 返回") }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (zh.isNotBlank()) Text(zh, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
fun TextInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    minLines: Int = 1,
    error: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = modifier,
        minLines = minLines,
        singleLine = minLines == 1,
        isError = error,
    )
}

@Composable
fun NumberInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    error: Boolean = false,
    integer: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            onChange(raw.filter { c -> c.isDigit() || (!integer && (c == ',' || c == '.' || c == '-')) })
        },
        label = { Text(label) },
        modifier = modifier,
        singleLine = true,
        isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal),
    )
}

/**
 * Auswahl per Knopfreihe. [bad] = Codes, die rot markiert werden; [neutral] = keine Gruen/Rot-Wertung.
 */
@Composable
fun ChoiceButtons(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    bad: Set<String> = emptySet(),
    neutral: Boolean = false,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((code, label) in options) {
            val m = Modifier.weight(1f)
            if (code == selected) {
                val color = when {
                    neutral -> MaterialTheme.colorScheme.primary
                    code in bad -> MaterialTheme.colorScheme.error
                    else -> GreenOk
                }
                Button(
                    onClick = { onSelect(code) },
                    modifier = m,
                    colors = ButtonDefaults.buttonColors(containerColor = color),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                ) { Text(label, textAlign = TextAlign.Center) }
            } else {
                OutlinedButton(
                    onClick = { onSelect(code) },
                    modifier = m,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                ) { Text(label, textAlign = TextAlign.Center) }
            }
        }
    }
}

/** Eine Zeile mit den letzten Werten, seitlich verschiebbar; Antippen uebernimmt den Wert. */
@Composable
fun HistoryChips(values: List<String>, suffix: String = "", onPick: (String) -> Unit) {
    if (values.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (v in values) {
            OutlinedButton(
                onClick = { onPick(v) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
            ) { Text(v + suffix, maxLines = 1) }
        }
    }
}

val YES_NO = listOf("ja" to "Ja · 是", "nein" to "Nein · 否")

@Composable
fun RadioList(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column {
        for ((code, label) in options) {
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(code) }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = code == selected, onClick = { onSelect(code) })
                Text(label)
            }
        }
    }
}

@Composable
fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) { content() }
    }
}

@Composable
fun SubmitSection(error: String?, onSubmit: () -> Unit) {
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
    Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth()) {
        Text("Speichern & unterschreiben · 保存并签名")
    }
}

// ---------- Unterschrift ----------

@Composable
fun SignatureDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Bitmap) -> Unit,
    nameHistory: List<String> = emptyList(),
) {
    var name by remember { mutableStateOf(initialName) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Unterschrift · 签名", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name · 姓名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                HistoryChips(nameHistory) { name = it }
                Text("Bitte hier unterschreiben · 请在此处签名", style = MaterialTheme.typography.bodySmall)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .onSizeChanged { size = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o -> current = listOf(o) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    current = current + change.position
                                },
                                onDragEnd = {
                                    if (current.size > 1) strokes.add(current)
                                    current = emptyList()
                                },
                                onDragCancel = { current = emptyList() },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        for (s in strokes + listOf(current)) {
                            if (s.size < 2) continue
                            val path = Path()
                            path.moveTo(s[0].x, s[0].y)
                            for (i in 1 until s.size) path.lineTo(s[i].x, s[i].y)
                            drawPath(
                                path,
                                Color.Black,
                                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        strokes.clear()
                        current = emptyList()
                    }) { Text("Löschen · 清除") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Abbrechen · 取消") }
                    Button(
                        enabled = name.isNotBlank() && strokes.isNotEmpty(),
                        onClick = { onConfirm(name.trim(), renderSignature(strokes.toList(), size.width, size.height)) },
                    ) { Text("OK · 确认") }
                }
            }
        }
    }
}

fun renderSignature(strokes: List<List<Offset>>, w: Int, h: Int): Bitmap {
    val width = if (w > 0) w else 600
    val height = if (h > 0) h else 200
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    for (s in strokes) {
        if (s.size < 2) continue
        val p = android.graphics.Path()
        p.moveTo(s[0].x, s[0].y)
        for (i in 1 until s.size) p.lineTo(s[i].x, s[i].y)
        canvas.drawPath(p, paint)
    }
    return bmp
}

/** Vollbild-Ansicht mit Zwei-Finger-Zoom, Verschieben und Doppeltippen. */
@Composable
fun ZoomImageDialog(resId: Int, onDismiss: () -> Unit) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { box = it }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val ns = (scale * zoom).coerceIn(1f, 6f)
                        val mx = box.width * (ns - 1f) / 2f
                        val my = box.height * (ns - 1f) / 2f
                        scale = ns
                        offset = Offset(
                            (offset.x + pan.x).coerceIn(-mx, mx),
                            (offset.y + pan.y).coerceIn(-my, my),
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    })
                },
        ) {
            Image(
                painter = painterResource(resId),
                contentDescription = "Plan",
                modifier = Modifier.fillMaxSize().graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
                contentScale = ContentScale.Fit,
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) { Text("Schließen · 关闭", color = Color.White) }
            Text(
                "Zwei Finger: zoomen · Doppeltippen: Zoom wechseln · 双指缩放，双击切换",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            )
        }
    }
}

/** Datumsauswahl (System-Dialog). */
fun pickDate(context: Context, current: LocalDate, onPick: (LocalDate) -> Unit) {
    android.app.DatePickerDialog(
        context,
        { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
        current.year, current.monthValue - 1, current.dayOfMonth,
    ).show()
}

/** Uhrzeitauswahl (System-Dialog), Ergebnis als "HH:mm". */
fun pickTime(context: Context, current: String, onPick: (String) -> Unit) {
    val now = java.time.LocalTime.now(at.noodlefun.checklist.data.Tz.vienna)
    val parts = current.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: now.hour
    val m = parts.getOrNull(1)?.toIntOrNull() ?: now.minute
    android.app.TimePickerDialog(
        context,
        { _, hh, mm -> onPick("%02d:%02d".format(hh, mm)) },
        h, m, true,
    ).show()
}
