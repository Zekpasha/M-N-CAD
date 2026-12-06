package com.example.minicad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private val CanvasBg = Color.Black
private val GridDot = Color(0xFF4A4A4A)
private val SelectColor = Color(0xFFFFA726)
private val PreviewColor = Color(0xFF4FC3F7)

@Composable
fun CadScreen(
    onExport: (String) -> Unit,
    onOpen: () -> Unit,
    openedFile: Pair<String, ByteArray>?,
    onOpenHandled: () -> Unit,
) {
    val doc = remember { CadDocument() }
    val st = remember { CadState(doc) }
    val focus = remember { FocusRequester() }
    val tm = rememberTextMeasurer(cacheSize = 1024)

    LaunchedEffect(Unit) { focus.requestFocus() }

    LaunchedEffect(openedFile) {
        val f = openedFile ?: return@LaunchedEffect
        val res = withContext(Dispatchers.Default) { runCatching { parseDxf(f.second) } }
        res.onSuccess { st.applyImport(f.first, it) }
            .onFailure { st.infoText = "Dosya açılamadı: ${it.message}" }
        onOpenHandled()
    }

    Column(Modifier.fillMaxSize().background(Hc.Bg)) {
        Ribbon(st, onExport, onOpen)
        QuickBar(st, onExport, onOpen)
        SnapBar(st)
        Row(Modifier.weight(1f).fillMaxWidth()) {
            LayerPanel(st, Modifier.width(230.dp).fillMaxHeight())
            Box(Modifier.width(1.dp).fillMaxHeight().background(Hc.Line))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .background(CanvasBg)
                        .onSizeChanged { st.onCanvasSize(it) }
                        .onKeyEvent { handleKey(st, it, onOpen, onExport) }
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
                                            if (ev.buttons.isTertiaryPressed) st.panBy(ch.positionChange())
                                            st.cursor = ch.position
                                        }
                                        PointerEventType.Press -> {
                                            focus.requestFocus()
                                            st.cursor = ch.position
                                            when {
                                                ev.buttons.isSecondaryPressed -> st.rightClick()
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
                    if (st.gridOn) drawGrid(st)
                    drawAxes(st)
                    st.doc.shapes.forEachIndexed { i, s ->
                        val layer = st.doc.layer(s.layer)
                        if (layer.visible) {
                            drawShape(st, s, if (i == st.selected) SelectColor else layer.color, tm)
                        }
                    }
                    st.previewShape()?.let { drawShape(st, it, PreviewColor, tm, 1.5f) }
                    drawCursor(st)
                }
            }
        }
        StatusBar(st)
    }

    st.infoText?.let { text ->
        AlertDialog(
            onDismissRequest = { st.infoText = null },
            title = { Text("HARECAD") },
            text = { Text(text) },
            confirmButton = { TextButton({ st.infoText = null }) { Text("Tamam") } },
        )
    }

    st.textAnchor?.let { anchor ->
        var text by remember(anchor) { mutableStateOf("") }
        var height by remember(anchor) { mutableStateOf(num(st.defaultTextHeight(), 2)) }
        var rot by remember(anchor) { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { st.textAnchor = null },
            title = { Text("Yazı ekle") },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Metin") },
                    )
                    Row {
                        OutlinedTextField(
                            value = height,
                            onValueChange = { height = it },
                            label = { Text("Yükseklik") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).padding(end = 4.dp, top = 8.dp),
                        )
                        OutlinedTextField(
                            value = rot,
                            onValueChange = { rot = it },
                            label = { Text("Açı (°)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).padding(start = 4.dp, top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton({
                    val h = height.replace(',', '.').toFloatOrNull()
                    val a = rot.replace(',', '.').toFloatOrNull() ?: 0f
                    if (text.isNotBlank() && h != null && h > 0f) st.addText(anchor, text.trim(), h, a)
                    st.textAnchor = null
                }) { Text("Ekle") }
            },
            dismissButton = { TextButton({ st.textAnchor = null }) { Text("İptal") } },
        )
    }
}

// ---- Klavye -----------------------------------------------------------------

private fun handleKey(st: CadState, e: KeyEvent, onOpen: () -> Unit, onExport: (String) -> Unit): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.isCtrlPressed) {
        return when (e.key) {
            Key.Z -> { if (e.isShiftPressed) st.redo() else st.undo(); true }
            Key.Y -> { st.redo(); true }
            Key.O -> { onOpen(); true }
            Key.S -> { onExport(st.doc.toDxf()); true }
            else -> false
        }
    }
    return when (e.key) {
        Key.V -> { st.selectTool(Tool.Select); true }
        Key.L -> { st.selectTool(Tool.Line); true }
        Key.P -> { st.selectTool(Tool.Poly); true }
        Key.A -> { st.selectTool(Tool.Area); true }
        Key.N -> { st.selectTool(Tool.Point); true }
        Key.R -> { st.selectTool(Tool.Rect); true }
        Key.C -> { st.selectTool(Tool.Circle); true }
        Key.M -> { st.selectTool(Tool.Move); true }
        Key.I -> { st.selectTool(Tool.Info); true }
        Key.X -> { st.selectTool(Tool.Xyz); true }
        Key.K -> { st.selectTool(Tool.Ruler); true }
        Key.W -> { st.selectTool(Tool.ZoomWindow); true }
        Key.T -> { st.selectTool(Tool.Text); true }
        Key.Escape -> { st.escape(); true }
        Key.Enter, Key.NumPadEnter -> { st.finish(); true }
        Key.Delete, Key.Backspace -> { st.deleteSelected(); true }
        Key.F3 -> { st.objectSnap = !st.objectSnap; true }
        Key.F8 -> { st.ortho = !st.ortho; true }
        Key.F9 -> { st.gridOn = !st.gridOn; true }
        Key.Home -> { st.zoomExtents(); true }
        else -> false
    }
}

// ---- Çizim ------------------------------------------------------------------

/** Netcad tarzı nokta ızgarası. */
private fun DrawScope.drawGrid(st: CadState) {
    val step = st.gridSpacing()
    val tl = st.toWorld(Offset(0f, 0f))
    val br = st.toWorld(Offset(size.width, size.height))
    val x0 = floor(tl.x / step).toInt()
    val x1 = ceil(br.x / step).toInt()
    val y0 = floor(br.y / step).toInt()
    val y1 = ceil(tl.y / step).toInt()
    if ((x1 - x0 + 1).toLong() * (y1 - y0 + 1) > 40_000L) return
    for (i in x0..x1) {
        for (j in y0..y1) {
            drawCircle(GridDot, 1.2f, st.toScreen(Offset(i * step, j * step)))
        }
    }
}

private fun DrawScope.drawAxes(st: CadState) {
    val o = st.toScreen(Offset.Zero)
    val len = 14f
    drawLine(Color(0xFFB71C1C), Offset(o.x - len, o.y), Offset(o.x + len, o.y), 1.5f)
    drawLine(Color(0xFF2E7D32), Offset(o.x, o.y - len), Offset(o.x, o.y + len), 1.5f)
}

private fun DrawScope.drawShape(st: CadState, s: Shape, color: Color, tm: TextMeasurer, width: Float = 2f) {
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
            if (s.closed && s.pts.size > 2) path.close()
            drawPath(path, color, style = Stroke(width))
        }
        is Shape.Point -> {
            val c = st.toScreen(s.p)
            drawCircle(color, 5f, c, style = Stroke(1.5f))
            drawCircle(color, 1.5f, c)
        }
        is Shape.Text -> {
            val sp = st.toScreen(s.pos)
            val hPx = s.height * st.scale
            val box = s.localBox()
            val reach = max(box[1] - box[0], box[3] - box[2]) * st.scale + 4f
            val visible = sp.x + reach >= 0f && sp.x - reach <= size.width &&
                sp.y + reach >= 0f && sp.y - reach <= size.height
            if (visible) {
                if (hPx < 3f) {
                    drawCircle(color, 1.5f, sp)
                } else if (hPx < 1200f) {
                    val layout = tm.measure(
                        s.text,
                        TextStyle(color = color, fontSize = (hPx / 0.72f).toSp()),
                        softWrap = false,
                    )
                    val w = layout.size.width.toFloat()
                    val hh = layout.size.height.toFloat()
                    val dx = when (s.hAlign) { 1 -> -w / 2f; 2 -> -w; else -> 0f }
                    val dy = when (s.vAlign) { 1 -> -hh; 2 -> -hh / 2f; 3 -> 0f; else -> -layout.firstBaseline }
                    rotate(-s.rotation, sp) {
                        drawText(layout, topLeft = Offset(sp.x + dx, sp.y + dy))
                    }
                }
            }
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
        Snap.Kind.Point -> snap.type?.let { drawSnapMarker(it, sp, Hc.Marker) }
        Snap.Kind.Grid -> drawCircle(Color(0xFF4FC3F7), 3f, sp)
        Snap.Kind.Free -> Unit
    }
}

// ---- Durum çubuğu -------------------------------------------------------------

@Composable
private fun StatusBar(st: CadState) {
    val snap = st.currentSnap()
    val p = snap?.p
    val first = st.pending.firstOrNull()
    val last = st.pending.lastOrNull()

    val coords = if (p != null) "X: ${num(p.x + st.doc.originX)}   Y: ${num(p.y + st.doc.originY)}" else "X: —   Y: —"
    val measure = if (p != null && first != null) when (st.tool) {
        Tool.Line, Tool.Poly, Tool.Area, Tool.Ruler, Tool.Move -> {
            val from = if (st.tool == Tool.Move) first else (last ?: first)
            val d = p - from
            val ang = Math.toDegrees(kotlin.math.atan2(d.y, d.x).toDouble()).toFloat()
            "   |   Uzunluk ${num(d.getDistance())}   Açı ${num(ang)}°"
        }
        Tool.Rect -> "   |   ${num(abs(p.x - first.x))} × ${num(abs(p.y - first.y))}"
        Tool.Circle -> "   |   Yarıçap ${num((p - first).getDistance())}"
        else -> ""
    } else ""

    val flags = buildString {
        if (st.gridOn) append("IZGARA  ")
        if (st.objectSnap) append("NESNE  ")
        if (st.ortho) append("ORTHO  ")
    }

    Row(
        Modifier
            .fillMaxWidth()
            .background(Hc.TabStrip)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "Katman: ${st.doc.layer(st.currentLayer).name}   |   $coords$measure",
            color = Hc.Ink,
            fontSize = 12.sp,
        )
        Text(
            st.hint(),
            color = Hc.Muted,
            fontSize = 12.sp,
        )
    }
}
