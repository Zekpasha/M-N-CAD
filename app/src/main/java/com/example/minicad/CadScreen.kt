package com.example.minicad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private val BgColor = Color(0xFF1B1D21)
private val GridMinor = Color(0xFF2A2D33)
private val GridMajor = Color(0xFF3A3E46)
private val ShapeColor = Color(0xFFE8EAED)
private val SelectColor = Color(0xFFFFA726)
private val PreviewColor = Color(0xFF4FC3F7)

@Composable
fun CadScreen(onExport: (String) -> Unit) {
    val doc = remember { CadDocument() }
    val st = remember { CadState(doc) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize().background(BgColor)) {
        Toolbar(st, onExport)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { st.onCanvasSize(it) }
                    .onKeyEvent { handleKey(st, it) }
                    .focusRequester(focus)
                    .focusable()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.first()
                                when (ev.type) {
                                    PointerEventType.Scroll -> {
                                        st.cursor = ch.position
                                        st.zoomAt(ch.position, 1.15f.pow(-ch.scrollDelta.y))
                                        ch.consume()
                                    }
                                    PointerEventType.Move -> {
                                        // Orta tuş basılıyken sürükle = pan
                                        if (ev.buttons.isTertiaryPressed) st.origin += ch.positionChange()
                                        st.cursor = ch.position
                                    }
                                    PointerEventType.Press -> {
                                        focus.requestFocus()
                                        st.cursor = ch.position
                                        when {
                                            ev.buttons.isSecondaryPressed -> st.finish()
                                            ev.buttons.isPrimaryPressed || ch.type == PointerType.Touch -> st.click()
                                        }
                                    }
                                    PointerEventType.Exit -> st.cursor = null
                                    else -> Unit
                                }
                            }
                        }
                    }
            ) {
                drawGrid(st)
                st.doc.shapes.forEachIndexed { i, s ->
                    drawShape(st, s, if (i == st.selected) SelectColor else ShapeColor)
                }
                st.previewShape()?.let { drawShape(st, it, PreviewColor, 1.5f) }
                drawCursor(st)
            }
        }
        StatusBar(st)
    }
}

// ---- Klavye -----------------------------------------------------------------

private fun handleKey(st: CadState, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.isCtrlPressed) {
        return when (e.key) {
            Key.Z -> { if (e.isShiftPressed) st.redo() else st.undo(); true }
            Key.Y -> { st.redo(); true }
            else -> false
        }
    }
    return when (e.key) {
        Key.V -> { st.setTool(Tool.Select); true }
        Key.L -> { st.setTool(Tool.Line); true }
        Key.R -> { st.setTool(Tool.Rect); true }
        Key.C -> { st.setTool(Tool.Circle); true }
        Key.P -> { st.setTool(Tool.Poly); true }
        Key.Escape -> { st.cancel(); true }
        Key.Enter, Key.NumPadEnter -> { st.finish(); true }
        Key.Delete, Key.Backspace -> { st.deleteSelected(); true }
        Key.F3 -> { st.objectSnap = !st.objectSnap; true }
        Key.F8 -> { st.ortho = !st.ortho; true }
        Key.F9 -> { st.gridSnap = !st.gridSnap; true }
        Key.Home -> { st.zoomExtents(); true }
        else -> false
    }
}

// ---- Çizim ------------------------------------------------------------------

private fun DrawScope.drawGrid(st: CadState) {
    val w = size.width
    val h = size.height
    val step = st.gridSpacing()
    val tl = st.toWorld(Offset(0f, 0f))
    val br = st.toWorld(Offset(w, h))
    val x0 = floor(tl.x / step).toInt()
    val x1 = ceil(br.x / step).toInt()
    val y0 = floor(br.y / step).toInt()
    val y1 = ceil(tl.y / step).toInt()
    if (x1 - x0 > 500 || y1 - y0 > 500) return
    for (i in x0..x1) {
        val sx = st.toScreen(Offset(i * step, 0f)).x
        drawLine(if (i % 10 == 0) GridMajor else GridMinor, Offset(sx, 0f), Offset(sx, h), 1f)
    }
    for (j in y0..y1) {
        val sy = st.toScreen(Offset(0f, j * step)).y
        drawLine(if (j % 10 == 0) GridMajor else GridMinor, Offset(0f, sy), Offset(w, sy), 1f)
    }
    // Eksenler
    val o = st.toScreen(Offset.Zero)
    drawLine(Color(0xFFB71C1C), Offset(0f, o.y), Offset(w, o.y), 1.5f)
    drawLine(Color(0xFF1B5E20), Offset(o.x, 0f), Offset(o.x, h), 1.5f)
}

private fun DrawScope.drawShape(st: CadState, s: Shape, color: Color, width: Float = 2f) {
    when (s) {
        is Shape.Line -> drawLine(color, st.toScreen(s.a), st.toScreen(s.b), width)
        is Shape.Rect -> {
            val topLeft = st.toScreen(Offset(min(s.a.x, s.b.x), max(s.a.y, s.b.y)))
            val sz = Size(abs(s.b.x - s.a.x) * st.scale, abs(s.b.y - s.a.y) * st.scale)
            drawRect(color, topLeft, sz, style = Stroke(width))
        }
        is Shape.Circle -> drawCircle(color, s.r * st.scale, st.toScreen(s.c), style = Stroke(width))
        is Shape.Poly -> {
            val path = Path()
            s.pts.forEachIndexed { i, p ->
                val sp = st.toScreen(p)
                if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
            }
            drawPath(path, color, style = Stroke(width))
        }
    }
}

private fun DrawScope.drawCursor(st: CadState) {
    val c = st.cursor ?: return
    val arm = 10f
    drawLine(Color.White.copy(alpha = 0.7f), Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 1f)
    drawLine(Color.White.copy(alpha = 0.7f), Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 1f)
    val snap = st.currentSnap() ?: return
    val sp = st.toScreen(snap.p)
    when (snap.kind) {
        Snap.Kind.Point -> drawRect(
            Color(0xFF66BB6A), Offset(sp.x - 6f, sp.y - 6f), Size(12f, 12f), style = Stroke(2f),
        )
        Snap.Kind.Grid -> drawCircle(Color(0xFF4FC3F7), 3f, sp)
        Snap.Kind.Free -> Unit
    }
}

// ---- Arayüz -----------------------------------------------------------------

@Composable
private fun ToggleBtn(text: String, on: Boolean, onClick: () -> Unit) {
    if (on) FilledTonalButton(onClick) { Text(text, fontSize = 13.sp) }
    else TextButton(onClick) { Text(text, fontSize = 13.sp) }
}

@Composable
private fun Toolbar(st: CadState, onExport: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFF23262B))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Tool.entries.forEach { t ->
            ToggleBtn("${t.label} (${t.key})", st.tool == t) { st.setTool(t) }
        }
        Spacer(Modifier.width(16.dp))
        ToggleBtn("Izgara (F9)", st.gridSnap) { st.gridSnap = !st.gridSnap }
        ToggleBtn("Nesne (F3)", st.objectSnap) { st.objectSnap = !st.objectSnap }
        ToggleBtn("Ortho (F8)", st.ortho) { st.ortho = !st.ortho }
        Spacer(Modifier.width(16.dp))
        TextButton({ st.undo() }, enabled = st.doc.canUndo) { Text("Geri al", fontSize = 13.sp) }
        TextButton({ st.redo() }, enabled = st.doc.canRedo) { Text("Yinele", fontSize = 13.sp) }
        TextButton({ st.zoomExtents() }) { Text("Sığdır (Home)", fontSize = 13.sp) }
        Spacer(Modifier.width(16.dp))
        Button({ onExport(st.doc.toDxf()) }) { Text("DXF olarak kaydet", fontSize = 13.sp) }
    }
}

private fun f(v: Float): String = String.format(Locale.US, "%.2f", v)

@Composable
private fun StatusBar(st: CadState) {
    val snap = st.currentSnap()
    val a = st.pending.lastOrNull()
    val first = st.pending.firstOrNull()
    val p = snap?.p

    val coords = if (p != null) "X ${f(p.x)}  Y ${f(p.y)}" else "—"
    val info = if (p != null && first != null) when (st.tool) {
        Tool.Line, Tool.Poly -> {
            val from = a ?: first
            val d = p - from
            val ang = Math.toDegrees(atan2(d.y, d.x).toDouble()).toFloat()
            "  |  Uzunluk ${f(d.getDistance())}  Açı ${f(ang)}°"
        }
        Tool.Rect -> "  |  ${f(abs(p.x - first.x))} × ${f(abs(p.y - first.y))}"
        Tool.Circle -> "  |  Yarıçap ${f((p - first).getDistance())}"
        Tool.Select -> ""
    } else ""

    val hint = when (st.tool) {
        Tool.Select -> "Tıkla: seç · Del: sil"
        Tool.Poly -> if (st.pending.isEmpty()) "İlk noktayı tıkla" else "Nokta ekle · Enter/sağ tık: bitir · Esc: iptal"
        Tool.Line -> if (st.pending.isEmpty()) "Başlangıç noktasını tıkla" else "Sonraki nokta · Esc/sağ tık: bitir"
        else -> if (st.pending.isEmpty()) "İlk noktayı tıkla" else "İkinci noktayı tıkla · Esc: iptal"
    }

    Row(
        Modifier.fillMaxWidth().background(Color(0xFF23262B)).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("$coords$info", color = Color(0xFFCFD8DC), fontSize = 13.sp)
        Text(
            "$hint  ·  Tekerlek: zoom · Orta tuş: kaydır",
            color = Color(0xFF90A4AE),
            fontSize = 12.sp,
        )
    }
}
