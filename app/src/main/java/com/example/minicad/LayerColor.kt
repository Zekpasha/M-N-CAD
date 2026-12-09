package com.example.minicad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.max
import kotlin.math.min

private val DlgBg = Color(0xFFF0F0F0)
private val DlgInk = Color(0xFF202020)
private val DlgLine = Color(0xFF8A8A8A)
private val DlgBtn = Color(0xFFE1E1E1)

private fun to255(v: Float): Int = Math.round(v * 255f).coerceIn(0, 255)

/** Seçicinin durumu: HSV + saydamlık; sayı kutularının metinleri ayrı tutulur. */
private class PickerState(initial: Color) {
    var h by mutableStateOf(0f)      // 0..360
    var s by mutableStateOf(0f)      // 0..1
    var v by mutableStateOf(1f)      // 0..1
    var a by mutableStateOf(255)     // 0..255
    val texts = mutableStateMapOf<String, String>()

    init {
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(to255(initial.red), to255(initial.green), to255(initial.blue), hsv)
        h = hsv[0]; s = hsv[1]; v = hsv[2]
        a = to255(initial.alpha)
        refresh(emptySet())
    }

    val color: Color get() = Color.hsv(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f), a / 255f)

    private fun rgb(): IntArray {
        val c = Color.hsv(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        return intArrayOf(to255(c.red), to255(c.green), to255(c.blue))
    }

    /** Metin kutularını güncel renge göre yeniler (skip: şu an yazılmakta olan gruplar). */
    fun refresh(skip: Set<String>) {
        val c = rgb()
        val r = c[0]; val g = c[1]; val b = c[2]
        fun put(group: String, key: String, value: String) { if (group !in skip) texts[key] = value }
        put("rgb", "r", r.toString()); put("rgb", "g", g.toString()); put("rgb", "b", b.toString())
        put("a", "a", a.toString())
        put("hsb", "hh", Math.round(h).toString())
        put("hsb", "hs", Math.round(s * 100f).toString())
        put("hsb", "hb", Math.round(v * 100f).toString())
        val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
        val k = 1f - max(rf, max(gf, bf))
        val cc = if (k >= 1f) 0f else (1f - rf - k) / (1f - k)
        val mm = if (k >= 1f) 0f else (1f - gf - k) / (1f - k)
        val yy = if (k >= 1f) 0f else (1f - bf - k) / (1f - k)
        put("cmyk", "c", Math.round(cc * 100f).toString())
        put("cmyk", "m", Math.round(mm * 100f).toString())
        put("cmyk", "y", Math.round(yy * 100f).toString())
        put("cmyk", "k", Math.round(k * 100f).toString())
        put("hex", "hex", String.format("%02X%02X%02X", r, g, b))
    }

    private fun setFromRgb(r: Int, g: Int, b: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), hsv)
        if (hsv[1] > 0f && hsv[2] > 0f) h = hsv[0]   // gri / siyahta renk tonu korunur
        s = hsv[1]; v = hsv[2]
    }

    fun onSv(ns: Float, nv: Float) { s = ns.coerceIn(0f, 1f); v = nv.coerceIn(0f, 1f); refresh(emptySet()) }
    fun onHue(nh: Float) { h = nh.coerceIn(0f, 360f); refresh(emptySet()) }

    fun pickColor(c: Color) {
        setFromRgb(to255(c.red), to255(c.green), to255(c.blue))
        refresh(emptySet())
    }

    /** Bir sayı kutusu değişti. */
    fun edit(key: String, raw: String) {
        val t = raw.filter { it.isDigit() }.take(3)
        texts[key] = t
        fun n(k: String): Int? = texts[k]?.toIntOrNull()
        when (key) {
            "r", "g", "b" -> {
                val r = n("r"); val g = n("g"); val b = n("b")
                if (r != null && g != null && b != null) {
                    setFromRgb(r, g, b); refresh(setOf("rgb"))
                }
            }
            "a" -> n("a")?.let { a = it.coerceIn(0, 255); refresh(setOf("a")) }
            "hh", "hs", "hb" -> {
                val hh = n("hh"); val hs = n("hs"); val hb = n("hb")
                if (hh != null && hs != null && hb != null) {
                    h = hh.coerceIn(0, 360).toFloat()
                    s = hs.coerceIn(0, 100) / 100f
                    v = hb.coerceIn(0, 100) / 100f
                    refresh(setOf("hsb"))
                }
            }
            "c", "m", "y", "k" -> {
                val c = n("c"); val m = n("m"); val y = n("y"); val k = n("k")
                if (c != null && m != null && y != null && k != null) {
                    val kf = k.coerceIn(0, 100) / 100f
                    val r = (1f - c.coerceIn(0, 100) / 100f) * (1f - kf)
                    val g = (1f - m.coerceIn(0, 100) / 100f) * (1f - kf)
                    val b = (1f - y.coerceIn(0, 100) / 100f) * (1f - kf)
                    setFromRgb(to255(r), to255(g), to255(b)); refresh(setOf("cmyk"))
                }
            }
        }
    }

    fun editHex(raw: String) {
        val t = raw.removePrefix("#").uppercase().filter { it in "0123456789ABCDEF" }.take(6)
        texts["hex"] = t
        if (t.length == 6) {
            setFromRgb(t.substring(0, 2).toInt(16), t.substring(2, 4).toInt(16), t.substring(4, 6).toInt(16))
            refresh(setOf("hex"))
        }
    }
}

/** Basılı tutup sürüklerken konumu bildiren değiştirici. */
private fun Modifier.dragPick(onPick: (Offset, IntSize) -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        onPick(down.position, size)
        down.consume()
        do {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull()
            if (ch != null) {
                if (ch.pressed) onPick(ch.position, size)
                ch.consume()
            }
        } while (ev.changes.any { it.pressed })
    }
}

@Composable
private fun NumBox(value: String, onChange: (String) -> Unit, width: Int = 56, keyboard: KeyboardType = KeyboardType.Number) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = 13.sp, color = DlgInk),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier
            .width(width.dp)
            .background(Color.White)
            .border(1.dp, DlgLine)
            .padding(horizontal = 6.dp, vertical = 5.dp),
    )
}

@Composable
private fun FieldRow(label: String, key: String, ps: PickerState) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = DlgInk, modifier = Modifier.width(34.dp))
        NumBox(ps.texts[key] ?: "", { ps.edit(key, it) })
    }
}

@Composable
private fun SectionButton(title: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp)
            .background(if (selected) Color(0xFFCFE3F7) else DlgBtn)
            .border(1.dp, if (selected) Color(0xFF3C7FB1) else DlgLine)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, fontSize = 13.sp, color = DlgInk, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

private val PaletteColors: List<Color> by lazy {
    val l = ArrayList<Color>()
    val shades = listOf(1f to 1f, 1f to 0.75f, 0.6f to 1f, 0.35f to 1f, 1f to 0.45f)
    for ((sat, v) in shades) for (i in 0 until 7) l.add(Color.hsv(i * 51f, sat, v))
    for (i in 0 until 7) { val g = (i * 255) / 6; l.add(Color(g, g, g)) }
    l
}

@Composable
private fun RightPanel(ps: PickerState, open: String, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        SectionButton("Renk Paleti", open == "PAL") { onOpen("PAL") }
        if (open == "PAL") {
            val cur = ps.color
            PaletteColors.chunked(7).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(bottom = 3.dp)) {
                    row.forEach { c ->
                        val sel = to255(c.red) == to255(cur.red) && to255(c.green) == to255(cur.green) && to255(c.blue) == to255(cur.blue)
                        Box(
                            Modifier
                                .size(20.dp)
                                .background(c)
                                .border(if (sel) 2.dp else 1.dp, if (sel) Color.Black else DlgLine)
                                .clickable { ps.pickColor(c) },
                        )
                    }
                }
            }
        }
        SectionButton("HSB", open == "HSB") { onOpen("HSB") }
        if (open == "HSB") {
            FieldRow("H", "hh", ps); FieldRow("S", "hs", ps); FieldRow("B", "hb", ps)
        }
        SectionButton("RGB", open == "RGB") { onOpen("RGB") }
        if (open == "RGB") {
            FieldRow("R", "r", ps); FieldRow("G", "g", ps); FieldRow("B", "b", ps); FieldRow("A", "a", ps)
        }
        SectionButton("CMYK", open == "CMYK") { onOpen("CMYK") }
        if (open == "CMYK") {
            FieldRow("C", "c", ps); FieldRow("M", "m", ps); FieldRow("Y", "y", ps); FieldRow("K", "k", ps)
        }
    }
}

@Composable
private fun SvAndHue(ps: PickerState, size: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            Modifier
                .size(size.dp)
                .border(1.dp, DlgLine)
                .dragPick { pos, sz ->
                    if (sz.width > 0 && sz.height > 0) {
                        ps.onSv(pos.x / sz.width, 1f - pos.y / sz.height)
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(ps.h.coerceIn(0f, 360f), 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val c = Offset(ps.s * this.size.width, (1f - ps.v) * this.size.height)
            drawCircle(Color.White, 6.dp.toPx(), c, style = Stroke(2f))
            drawCircle(Color.Black, 7.5.dp.toPx(), c, style = Stroke(1f))
        }
        Canvas(
            Modifier
                .width(22.dp)
                .height(size.dp)
                .border(1.dp, DlgLine)
                .dragPick { pos, sz ->
                    if (sz.height > 0) ps.onHue((1f - pos.y / sz.height) * 360f)
                },
        ) {
            val hues = listOf(360f, 300f, 240f, 180f, 120f, 60f, 0f).map { Color.hsv(it, 1f, 1f) }
            drawRect(Brush.verticalGradient(hues))
            val w = this.size.width
            val y = (1f - ps.h / 360f) * this.size.height
            val t = 5.dp.toPx()
            val left = Path().apply { moveTo(0f, y - t); lineTo(t, y); lineTo(0f, y + t); close() }
            val right = Path().apply { moveTo(w, y - t); lineTo(w - t, y); lineTo(w, y + t); close() }
            drawPath(left, Color.Black)
            drawPath(right, Color.Black)
        }
    }
}

/**
 * Katman rengi seçici: renk alanı + ton çubuğu, sağda Renk Paleti / HSB / RGB / CMYK bölümleri,
 * altta yeni ve eski renk, # kodu ve Tamam.
 */
@Composable
fun LayerColorDialog(layerName: String, initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val ps = remember { PickerState(initial) }
    var open by remember { mutableStateOf("RGB") }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = DlgBg,
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth(0.96f).widthIn(max = 500.dp),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                Text("Katman rengi: $layerName", fontSize = 13.sp, color = DlgInk, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val availDp = maxWidth.value
                    if (availDp >= 440f) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SvAndHue(ps, 230)
                            Box(Modifier.weight(1f)) { RightPanel(ps, open) { open = it } }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SvAndHue(ps, min(230, (availDp - 30f).toInt().coerceAtLeast(120)))
                            RightPanel(ps, open) { open = it }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(60.dp).height(28.dp).background(ps.color).border(1.dp, DlgLine))
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.width(60.dp).height(28.dp).background(initial).border(1.dp, DlgLine))
                    Spacer(Modifier.width(10.dp))
                    Text("#", fontSize = 13.sp, color = DlgInk)
                    Spacer(Modifier.width(4.dp))
                    NumBox(ps.texts["hex"] ?: "", { ps.editHex(it) }, width = 78, keyboard = KeyboardType.Ascii)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .background(DlgBtn)
                            .border(1.dp, DlgLine)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) { Text("İptal", fontSize = 13.sp, color = DlgInk) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .background(DlgBtn)
                            .border(1.dp, Color(0xFF3C7FB1))
                            .clickable { onPick(ps.color) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("✔ Tamam", fontSize = 13.sp, color = DlgInk, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
