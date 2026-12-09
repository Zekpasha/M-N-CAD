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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.input.key.utf16CodePoint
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
    io: FileIo,
    openedFile: OpenedFile?,
    onOpenHandled: () -> Unit,
) {
    val ws = remember { Workspace() }
    val st = ws.active.st
    val focus = remember { FocusRequester() }
    val tm = rememberTextMeasurer(cacheSize = 1024)

    LaunchedEffect(Unit) { focus.requestFocus() }

    // Katman paneli çizimin üstünde durur; sığdırma işlemleri kapladığı genişliği hesaba katar.
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    androidx.compose.runtime.SideEffect {
        val px = if (ws.layerPanelOpen) 231f * density else 0f
        ws.projects.forEach { it.st.leftInset = px }
    }

    LaunchedEffect(openedFile) {
        val f = openedFile ?: return@LaunchedEffect
        if (f.kind == "points") {
            ws.active.st.pendingPoints = f.name to f.bytes
            ws.active.st.dialog = Dlg.PointImport
        } else {
            val isNcz = f.name.endsWith(".ncz", ignoreCase = true)
            val res = withContext(Dispatchers.Default) {
                runCatching { if (isNcz) parseNcz(f.bytes) else parseDxf(f.bytes) }
            }
            res.onSuccess { ws.openAsProject(f.name, it) }
                .onFailure { ws.active.st.infoText = "Dosya açılamadı: ${it.message}" }
        }
        onOpenHandled()
    }

    Column(Modifier.fillMaxSize().background(Hc.Bg)) {
        Ribbon(ws, io)
        QuickBar(ws, io)
        SnapBar(st)
        ProjectBar(ws)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            Box(Modifier.fillMaxSize().clipToBounds()) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .background(CanvasBg)
                        .onSizeChanged { ws.onCanvasSize(it) }
                        .onKeyEvent { handleKey(ws, it, io) }
                        .focusRequester(focus)
                        .focusable()
                        .pointerInput(st) {
                            awaitPointerEventScope {
                                // Dokunmatik: iki parmakla kaydır + sıkıştır/aç yakınlaştırma.
                                var gesture = false
                                var touchPending = false
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val touches = ev.changes.filter { it.type == PointerType.Touch }
                                    if (touches.isNotEmpty()) {
                                        val down = touches.filter { it.pressed }
                                        when (ev.type) {
                                            PointerEventType.Press -> {
                                                focus.requestFocus()
                                                if (down.size >= 2) {
                                                    gesture = true
                                                    touchPending = false
                                                    st.cancelBox()
                                                } else if (!gesture) {
                                                    val t = down.firstOrNull() ?: touches[0]
                                                    st.cursor = t.position
                                                    if (st.touchStartsBox()) st.pointerDown(false) else touchPending = true
                                                }
                                            }
                                            PointerEventType.Move -> {
                                                if (down.size >= 2) {
                                                    if (!gesture) {
                                                        gesture = true
                                                        touchPending = false
                                                        st.cancelBox()
                                                    }
                                                    val a = down[0]
                                                    val b = down[1]
                                                    val cur = (a.position + b.position) / 2f
                                                    val prev = (a.previousPosition + b.previousPosition) / 2f
                                                    val dCur = (a.position - b.position).getDistance()
                                                    val dPrev = (a.previousPosition - b.previousPosition).getDistance()
                                                    if (dPrev > 1f && dCur > 1f) st.zoomAt(prev, dCur / dPrev)
                                                    st.panBy(cur - prev)
                                                    touches.forEach { it.consume() }
                                                } else if (!gesture) {
                                                    (down.firstOrNull() ?: touches[0]).let { st.cursor = it.position }
                                                }
                                            }
                                            PointerEventType.Release -> {
                                                if (gesture) {
                                                    if (down.isEmpty()) gesture = false
                                                } else {
                                                    st.cursor = touches[0].position
                                                    if (touchPending) {
                                                        touchPending = false
                                                        st.pointerDown(false)
                                                    } else {
                                                        st.pointerUp()
                                                    }
                                                }
                                            }
                                            else -> Unit
                                        }
                                        continue
                                    }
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
                                                ev.buttons.isPrimaryPressed || ch.type == PointerType.Touch ->
                                                    st.pointerDown(st.shiftDown)
                                            }
                                        }
                                        PointerEventType.Release -> {
                                            st.cursor = ch.position
                                            st.pointerUp()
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
                    if (st.paftaShow) drawPaftaFrame(st)
                    st.doc.shapes.forEachIndexed { i, s ->
                        val layer = st.doc.layer(s.layer)
                        if (layer.visible) {
                            drawShape(
                                st, s, if (i in st.selection) SelectColor else layer.color, tm,
                                effect = layer.lineType.dash?.let { androidx.compose.ui.graphics.PathEffect.dashPathEffect(it, 0f) },
                            )
                            if (st.showAreas || st.showAreaNames) drawAreaLabel(st, s, tm)
                        }
                    }
                    st.previewShapes().forEach { drawShape(st, it, PreviewColor, tm, 1.5f) }
                    drawBox(st)
                    drawCursor(st)
                }
            }
            LayerOverlay(ws, st)
        }
        CommandBar(st)
        StatusBar(st)
    }

    Dialogs(st)
    ProjectDialogs(ws, io)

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

private fun handleKey(ws: Workspace, e: KeyEvent, io: FileIo): Boolean {
    val st = ws.active.st
    if (e.key == Key.ShiftLeft || e.key == Key.ShiftRight) {
        st.shiftDown = e.type == KeyEventType.KeyDown
        return false
    }
    if (e.type != KeyEventType.KeyDown) return false
    if (e.isCtrlPressed) {
        return when (e.key) {
            Key.Z -> { if (e.isShiftPressed) st.redo() else st.undo(); true }
            Key.Y -> { st.redo(); true }
            Key.A -> { st.selectAll(); true }
            Key.O -> { io.openDrawing(); true }
            Key.S -> { ws.save(ws.active, io); true }
            Key.N -> { ws.newProject(); true }
            Key.W -> { ws.requestClose(ws.active); true }
            Key.Tab -> { ws.next(); true }
            else -> false
        }
    }
    // Komut satırı: sayı ve koordinat yazmaya başlayınca devreye girer.
    val ch = e.utf16CodePoint.toChar()
    if (st.cmdText.isNotEmpty()) {
        when (e.key) {
            Key.Enter, Key.NumPadEnter -> { st.submitCommand(); return true }
            Key.Backspace -> { st.cmdText = st.cmdText.dropLast(1); return true }
            Key.Escape -> { st.cmdText = ""; return true }
            else -> Unit
        }
        if (ch.code >= 32 && ch.code != 127) { st.cmdText += ch; return true }
    } else if (ch.isDigit() || ch == '-' || ch == '.' || ch == '@' || ch == ',' || ch == '<') {
        st.cmdText = ch.toString()
        return true
    }
    return when (e.key) {
        Key.V -> { st.selectTool(Tool.Select); true }
        Key.L -> { st.selectTool(Tool.Line); true }
        Key.P -> { st.selectTool(Tool.Poly); true }
        Key.A -> { st.selectTool(Tool.Area); true }
        Key.N -> { st.selectTool(Tool.Point); true }
        Key.R -> { st.selectTool(Tool.Rect); true }
        Key.C -> { st.selectTool(Tool.Circle); true }
        Key.Y -> { st.selectTool(Tool.Arc); true }
        Key.M -> { st.selectTool(Tool.Move); true }
        Key.O -> { st.selectTool(Tool.Copy); true }
        Key.D -> { st.selectTool(Tool.Rotate); true }
        Key.S -> { st.selectTool(Tool.Scale); true }
        Key.B -> { st.selectTool(Tool.Parallel); true }
        Key.E -> { st.selectTool(Tool.Trim); true }
        Key.U -> { st.selectTool(Tool.Extend); true }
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

private fun DrawScope.drawShape(
    st: CadState, s: Shape, color: Color, tm: TextMeasurer, width: Float = 2f,
    effect: androidx.compose.ui.graphics.PathEffect? = null,
) {
    when (s) {
        is Shape.Line -> drawLine(color, st.toScreen(s.a), st.toScreen(s.b), width, pathEffect = effect)
        is Shape.Rect -> {
            val topLeft = st.toScreen(Offset(min(s.a.x, s.b.x), max(s.a.y, s.b.y)))
            val sz = Size(abs(s.b.x - s.a.x) * st.scale, abs(s.b.y - s.a.y) * st.scale)
            drawRect(color, topLeft, sz, style = Stroke(width, pathEffect = effect))
        }
        is Shape.Circle -> drawCircle(color, s.r * st.scale, st.toScreen(s.c), style = Stroke(width, pathEffect = effect))
        is Shape.Arc -> {
            val c = st.toScreen(s.c)
            val r = s.r * st.scale
            if (r < 20000f) {
                drawArc(
                    color, startAngle = -(s.start + s.sweep), sweepAngle = s.sweep, useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r), style = Stroke(width, pathEffect = effect),
                )
            }
        }
        is Shape.Poly -> {
            val path = Path()
            s.pts.forEachIndexed { i, p ->
                val sp = st.toScreen(p)
                if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
            }
            if (s.closed && s.pts.size > 2) path.close()
            drawPath(path, color, style = Stroke(width, pathEffect = effect))
        }
        is Shape.Point -> {
            val c = st.toScreen(s.p)
            drawCircle(color, 5f, c, style = Stroke(1.5f))
            drawCircle(color, 1.5f, c)
            val onScreen = c.x > -50f && c.y > -50f && c.x < size.width + 50f && c.y < size.height + 50f
            if (onScreen && width >= 2f) {
                if (st.showPointNo && s.no.isNotEmpty()) {
                    val l = tm.measure(s.no, TextStyle(color = color, fontSize = 11.sp), softWrap = false)
                    drawText(l, topLeft = Offset(c.x + 7f, c.y - 16f))
                }
                if (st.showPointZ && s.z != null) {
                    val l = tm.measure(num(s.z, 2), TextStyle(color = Color(0xFF9CCC65), fontSize = 10.sp), softWrap = false)
                    drawText(l, topLeft = Offset(c.x + 7f, c.y + 1f))
                }
            }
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

/** Kapalı nesnelerin alan adını (varsa) ve alan değerini merkezine yazar; ikisi bağımsız açılıp kapanır. */
private fun DrawScope.drawAreaLabel(st: CadState, s: Shape, tm: TextMeasurer) {
    val closed = (s is Shape.Poly && s.closed) || s is Shape.Rect || s is Shape.Circle
    if (!closed) return
    val lines = ArrayList<Pair<String, Color>>()
    if (st.showAreaNames && s is Shape.Poly && s.name.isNotEmpty()) lines.add(s.name to Color(0xFF80DEEA))
    if (st.showAreas) s.areaOrNull()?.let { lines.add((num(it, 2) + " m²") to Color(0xFFFFCC80)) }
    if (lines.isEmpty()) return
    val bb = s.bounds()
    val wPx = (bb[2] - bb[0]) * st.scale
    val hPx = (bb[3] - bb[1]) * st.scale
    if (wPx < 40f || hPx < 16f) return
    val c = st.toScreen(Offset((bb[0] + bb[2]) / 2f, (bb[1] + bb[3]) / 2f))
    if (c.x < -100f || c.y < -100f || c.x > size.width + 100f || c.y > size.height + 100f) return
    val layouts = lines.map { (t, col) -> tm.measure(t, TextStyle(color = col, fontSize = 10.sp), softWrap = false) }
    val total = layouts.sumOf { it.size.height }.toFloat()
    var y = c.y - total / 2f
    for (l in layouts) {
        drawText(l, topLeft = Offset(c.x - l.size.width / 2f, y))
        y += l.size.height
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

private fun DrawScope.drawBox(st: CadState) {
    val a = st.boxStart ?: return
    val b = st.cursor ?: return
    if ((b - a).getDistance() < 6f) return
    val window = b.x >= a.x
    val col = if (window) Color(0xFF42A5F5) else Color(0xFF66BB6A)
    val tl = Offset(min(a.x, b.x), min(a.y, b.y))
    val sz = Size(abs(b.x - a.x), abs(b.y - a.y))
    drawRect(col.copy(alpha = 0.12f), tl, sz)
    drawRect(col, tl, sz, style = Stroke(1f))
}

private fun DrawScope.drawPaftaFrame(st: CadState) {
    val ps = st.pafta
    val tl = st.toScreen(Offset(ps.center.x - ps.worldW / 2f, ps.center.y + ps.worldH / 2f))
    val sz = Size(ps.worldW * st.scale, ps.worldH * st.scale)
    drawRect(
        Color(0xFFFFB74D), tl, sz,
        style = Stroke(1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 6f))),
    )
}

// ---- Komut satırı -------------------------------------------------------------

@Composable
private fun CommandBar(st: CadState) {
    Row(
        Modifier.fillMaxWidth().background(Hc.Panel2).padding(horizontal = 12.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Komut:", color = Hc.Muted, fontSize = 12.sp)
        if (st.cmdText.isEmpty()) {
            Text(
                "${st.hLabel},${st.vLabel}   @d${st.hLabel},d${st.vLabel}   mesafe<açı   sayı  (yazmaya başlayın, Enter)",
                color = Hc.Disabled, fontSize = 12.sp,
            )
        } else {
            Text(st.cmdText + "▌", color = Hc.Title, fontSize = 13.sp)
        }
    }
}

// ---- Durum çubuğu -------------------------------------------------------------

@Composable
private fun StatusBar(st: CadState) {
    val snap = st.currentSnap()
    val p = snap?.p
    val first = st.pending.firstOrNull()
    val last = st.pending.lastOrNull()

    val coords = if (p != null) {
        "${st.hLabel}: ${num(p.x + st.doc.originX)}   ${st.vLabel}: ${num(p.y + st.doc.originY)}"
    } else "${st.hLabel}: —   ${st.vLabel}: —"
    val geo = if (p != null && st.doc.crs.defined) {
        val g = Geo.toGeodetic(st.doc.crs, p.x + st.doc.originX, p.y + st.doc.originY)
        "   |   φ ${num(g.first, 6)}  λ ${num(g.second, 6)}"
    } else ""
    val measure = if (p != null && first != null) when (st.tool) {
        Tool.Line, Tool.Poly, Tool.Area, Tool.Ruler, Tool.Move, Tool.Copy -> {
            val from = if (st.tool == Tool.Move || st.tool == Tool.Copy) first else (last ?: first)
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
            "Katman: ${st.doc.layer(st.currentLayer).name}   |   ${st.doc.crs.label}   |   $coords$measure$geo",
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
