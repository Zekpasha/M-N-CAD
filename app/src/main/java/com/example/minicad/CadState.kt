package com.example.minicad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.roundToInt

data class Snap(val p: Offset, val kind: Kind, val type: SnapType? = null) {
    enum class Kind { Free, Grid, Point }
}

/** Görünüm (zoom/pan), aktif araç, yakalama ayarları ve fare/klavye eylemleri. */
class CadState(val doc: CadDocument) {
    var tool by mutableStateOf(Tool.Select)
    var scale by mutableFloatStateOf(2f)          // piksel / mm
    var origin by mutableStateOf(Offset.Zero)      // dünya (0,0) noktasının ekran konumu
    var cursor by mutableStateOf<Offset?>(null)    // ekran koordinatı
    var pending by mutableStateOf<List<Offset>>(emptyList())
    var selected by mutableStateOf<Int?>(null)
    var currentLayer by mutableIntStateOf(0)
    var gridOn by mutableStateOf(false)            // ızgarayı göster + ızgaraya yakala
    var objectSnap by mutableStateOf(true)
    var snapTypes by mutableStateOf(
        setOf(SnapType.End, SnapType.Mid, SnapType.Center, SnapType.Quadrant, SnapType.Node, SnapType.Intersection,
            SnapType.Insert),
    )
    var ortho by mutableStateOf(false)
    var canvasSize by mutableStateOf(IntSize.Zero)
    var infoText by mutableStateOf<String?>(null)  // bilgi penceresi metni
    var textAnchor by mutableStateOf<Offset?>(null) // yazı eklenecek nokta (diyalog açık)
    var lastTextHeight by mutableStateOf<Float?>(null)

    private val baseGrid = 10f
    private val snapRadiusPx = 12f
    private var initialized = false

    // ---- Dönüşümler ---------------------------------------------------------

    fun toScreen(w: Offset) = Offset(w.x * scale + origin.x, origin.y - w.y * scale)
    fun toWorld(p: Offset) = Offset((p.x - origin.x) / scale, (origin.y - p.y) / scale)

    /** Zoom'a göre ızgara aralığı (mm); ekranda ~8–80 px arasında kalır. */
    fun gridSpacing(): Float {
        var s = baseGrid
        while (s * scale < 8f) s *= 10f
        while (s * scale > 80f) s /= 10f
        return s
    }

    fun onCanvasSize(size: IntSize) {
        canvasSize = size
        if (!initialized && size.width > 0) {
            initialized = true
            origin = Offset(60f, size.height - 60f)
        }
    }

    // ---- Katman yardımcıları -----------------------------------------------

    private fun isVisible(s: Shape) = doc.layer(s.layer).visible
    private fun isPickable(s: Shape) = doc.layer(s.layer).let { it.visible && !it.locked }

    private val isDrawingTool: Boolean
        get() = when (tool) {
            Tool.Line, Tool.Poly, Tool.Area, Tool.Point, Tool.Rect, Tool.Circle, Tool.Text -> true
            else -> false
        }

    // ---- Yakalama ----------------------------------------------------------

    private fun objectSnapAt(c: Offset): Pair<Offset, SnapType>? {
        val visible = doc.shapes.filter { isVisible(it) }
        var best: Pair<Offset, SnapType>? = null
        var bestDist = snapRadiusPx
        fun consider(p: Offset, t: SnapType) {
            val d = (toScreen(p) - c).getDistance()
            if (d < bestDist) { bestDist = d; best = p to t }
        }
        for (s in visible) {
            for ((p, t) in s.snapCandidates()) if (t in snapTypes) consider(p, t)
        }
        if (SnapType.End in snapTypes) pending.forEach { consider(it, SnapType.End) }
        val cw = toWorld(c)
        val tol = snapRadiusPx / scale
        if (SnapType.Intersection in snapTypes) {
            val segs = visible
                .filter { it.distanceTo(cw) < tol }
                .flatMap { it.lineSegments() }
                .filter { distToSegment(cw, it.first, it.second) < tol }
                .take(60)
            for (i in segs.indices) {
                for (j in i + 1 until segs.size) {
                    segIntersect(segs[i].first, segs[i].second, segs[j].first, segs[j].second)
                        ?.let { consider(it, SnapType.Intersection) }
                }
            }
        }
        if (best == null && SnapType.Nearest in snapTypes) {
            for (s in visible) s.nearestPoint(cw)?.let { consider(it, SnapType.Nearest) }
        }
        return best
    }

    /** Bir yakalama türünü açıp kapatır; nesne yakalama kapalıysa onu da açar. */
    fun toggleSnap(t: SnapType) {
        if (!objectSnap) {
            objectSnap = true
            if (t !in snapTypes) snapTypes = snapTypes + t
            return
        }
        snapTypes = if (t in snapTypes) snapTypes - t else snapTypes + t
    }

    // Aynı karede birkaç kez çağrıldığı için son sonucu önbellekte tutar.
    private var snapKey: Array<Any?>? = null
    private var snapVal: Snap? = null

    fun currentSnap(): Snap? {
        val key = arrayOf<Any?>(
            cursor, scale, origin, doc.shapes, pending, snapTypes, objectSnap,
            gridOn, ortho, tool, doc.layers,
        )
        val prev = snapKey
        if (prev != null && key.indices.all { i ->
                if (i == 3 || i == 4 || i == 10) prev[i] === key[i] else prev[i] == key[i]
            }
        ) return snapVal
        val v = computeSnap()
        snapKey = key
        snapVal = v
        return v
    }

    private fun computeSnap(): Snap? {
        val c = cursor ?: return null
        if (objectSnap) {
            objectSnapAt(c)?.let { return Snap(it.first, Snap.Kind.Point, it.second) }
        }
        var w = toWorld(c)
        var kind = Snap.Kind.Free
        if (gridOn) {
            val g = gridSpacing()
            w = Offset((w.x / g).roundToInt() * g, (w.y / g).roundToInt() * g)
            kind = Snap.Kind.Grid
        }
        val last = pending.lastOrNull()
        val orthoTool = when (tool) {
            Tool.Line, Tool.Poly, Tool.Area, Tool.Move, Tool.Ruler -> true
            else -> false
        }
        if (ortho && last != null && orthoTool) {
            w = if (abs(w.x - last.x) >= abs(w.y - last.y)) Offset(w.x, last.y) else Offset(last.x, w.y)
        }
        return Snap(w, kind)
    }

    fun previewShape(): Shape? {
        val sp = currentSnap()?.p ?: return null
        val a = pending.firstOrNull() ?: return null
        return when (tool) {
            Tool.Line, Tool.Ruler -> Shape.Line(a, sp, currentLayer)
            Tool.Rect, Tool.ZoomWindow -> Shape.Rect(a, sp, currentLayer)
            Tool.Circle -> Shape.Circle(a, (sp - a).getDistance(), currentLayer)
            Tool.Poly -> Shape.Poly(pending + sp, false, currentLayer)
            Tool.Area -> Shape.Poly(pending + sp, true, currentLayer)
            Tool.Move -> {
                val sel = selected
                val shape = if (sel != null) doc.shapes.getOrNull(sel) else null
                shape?.translate(sp - a)
            }
            else -> null
        }
    }

    // ---- Eylemler ----------------------------------------------------------

    fun selectTool(t: Tool) {
        tool = t
        pending = emptyList()
        if (t != Tool.Move) selected = null
    }

    fun click() {
        val c = cursor ?: return
        when (tool) {
            Tool.Select -> { selected = pick(c); return }
            Tool.Delete -> {
                pick(c)?.let { doc.removeAt(it) }
                selected = null
                return
            }
            Tool.Info -> {
                val i = pick(c)
                selected = i
                if (i != null) {
                    val s = doc.shapes[i]
                    infoText = s.describe(doc.layer(s.layer).name, doc.originX, doc.originY)
                }
                return
            }
            else -> Unit
        }
        if (isDrawingTool && !doc.layer(currentLayer).let { it.visible && !it.locked }) {
            infoText = "Geçerli katman gizli ya da kilitli. Çizim yapmak için başka bir katman seçin."
            return
        }
        val p = currentSnap()?.p ?: return
        when (tool) {
            Tool.Xyz -> infoText = "X: ${num(p.x + doc.originX, 3)}\nY: ${num(p.y + doc.originY, 3)}"
            Tool.Point -> doc.add(Shape.Point(p, currentLayer))
            Tool.Text -> textAnchor = p
            Tool.Poly, Tool.Area -> pending = pending + p
            Tool.Move -> {
                val sel = selected
                if (sel == null) {
                    selected = pick(c)
                } else if (pending.isEmpty()) {
                    pending = listOf(p)
                } else {
                    val d = p - pending[0]
                    doc.shapes.getOrNull(sel)?.let { doc.replaceAt(sel, it.translate(d)) }
                    pending = emptyList()
                }
            }
            Tool.Line, Tool.Rect, Tool.Circle, Tool.Ruler, Tool.ZoomWindow -> twoPoint(p)
            else -> Unit
        }
    }

    private fun twoPoint(p: Offset) {
        if (pending.isEmpty()) {
            pending = listOf(p)
            return
        }
        val a = pending[0]
        when (tool) {
            Tool.Line -> if (a != p) doc.add(Shape.Line(a, p, currentLayer))
            Tool.Rect -> if (a.x != p.x && a.y != p.y) doc.add(Shape.Rect(a, p, currentLayer))
            Tool.Circle -> {
                val r = (p - a).getDistance()
                if (r > 0f) doc.add(Shape.Circle(a, r, currentLayer))
            }
            Tool.Ruler -> {
                val d = p - a
                val ang = Math.toDegrees(atan2(d.y, d.x).toDouble()).toFloat()
                infoText = "Uzaklık: ${num(d.getDistance(), 3)}\nΔX: ${num(d.x, 3)}\nΔY: ${num(d.y, 3)}\nAçı: ${num(ang)}°"
            }
            Tool.ZoomWindow -> zoomToRect(a, p)
            else -> Unit
        }
        // Çizgi aracı zincir halinde devam eder (Esc / sağ tık ile biter).
        pending = if (tool == Tool.Line && a != p) listOf(p) else emptyList()
    }

    /** Enter: polyline / alanı bitirir. */
    fun finish() {
        if (tool == Tool.Poly && pending.size >= 2) doc.add(Shape.Poly(pending, false, currentLayer))
        if (tool == Tool.Area && pending.size >= 3) doc.add(Shape.Poly(pending, true, currentLayer))
        pending = emptyList()
    }

    /** Sağ tık: çoklu doğru / alan için bitir, diğerlerinde iptal et. */
    fun rightClick() {
        if (tool == Tool.Poly || tool == Tool.Area) finish() else escape()
    }

    /** Esc: önce bekleyen işlemi iptal eder, sonra seçimi kaldırıp Seç aracına döner. */
    fun escape() {
        if (pending.isNotEmpty()) {
            pending = emptyList()
        } else {
            selected = null
            infoText = null
            tool = Tool.Select
        }
    }

    fun deleteSelected() {
        selected?.let { doc.removeAt(it) }
        selected = null
    }

    fun undo() { doc.undo(); selected = null }
    fun redo() { doc.redo(); selected = null }

    private fun pick(screen: Offset): Int? {
        val w = toWorld(screen)
        val tol = 8f / scale
        var best: Int? = null
        var bestD = tol
        doc.shapes.forEachIndexed { i, s ->
            if (isPickable(s)) {
                val d = s.distanceTo(w)
                if (d < bestD) { bestD = d; best = i }
            }
        }
        return best
    }

    fun hint(): String = when (tool) {
        Tool.Select -> "Nesne seçmek için tıklayın · Del: sil"
        Tool.Delete -> "Silinecek nesneyi tıklayın"
        Tool.Info -> "Özelliklerini görmek için nesneyi tıklayın"
        Tool.Xyz -> "Koordinatını öğrenmek için noktayı tıklayın"
        Tool.Point -> "Nokta yerini tıklayın"
        Tool.Text -> "Yazının yerini tıklayın"
        Tool.Move -> when {
            selected == null -> "Taşınacak nesneyi tıklayın"
            pending.isEmpty() -> "Taban noktasını tıklayın"
            else -> "Hedef noktayı tıklayın"
        }
        Tool.Poly -> if (pending.isEmpty()) "İlk noktayı tıklayın" else "Nokta ekleyin · Enter/sağ tık: bitir · Esc: iptal"
        Tool.Area -> if (pending.isEmpty()) "İlk köşeyi tıklayın" else "Köşe ekleyin · Enter/sağ tık: kapat · Esc: iptal"
        Tool.Line -> if (pending.isEmpty()) "Başlangıç noktasını tıklayın" else "Sonraki nokta · Esc/sağ tık: bitir"
        Tool.ZoomWindow, Tool.Ruler, Tool.Rect, Tool.Circle ->
            if (pending.isEmpty()) "İlk noktayı tıklayın" else "İkinci noktayı tıklayın · Esc: iptal"
    }

    /** Yazı yüksekliği için ekranda ~14 px yapan, yuvarlak bir varsayılan. */
    fun defaultTextHeight(): Float {
        lastTextHeight?.let { return it }
        val raw = 14f / scale
        val mag = Math.pow(10.0, floor(log10(raw.toDouble()))).toFloat()
        val n = raw / mag
        val nice = when {
            n < 1.5f -> 1f
            n < 3.5f -> 2.5f
            n < 7.5f -> 5f
            else -> 10f
        }
        return nice * mag
    }

    fun addText(anchor: Offset, text: String, height: Float, rotation: Float) {
        doc.add(Shape.Text(anchor, text, height, rotation, 0, 0, currentLayer))
        lastTextHeight = height
    }

    /** Ayrıştırılan DXF'i çizime yükler ve ekrana sığdırır. */
    fun applyImport(name: String, r: DxfImportResult) {
        doc.load(r.shapes, r.layers, r.originX, r.originY)
        currentLayer = 0
        selected = null
        pending = emptyList()
        zoomExtents()
        val sb = StringBuilder("$name\n${r.shapes.size} nesne, ${r.layers.size} katman yüklendi.")
        if (r.skipped.isNotEmpty()) {
            sb.append("\n\nDesteklenmediği için atlanan: ")
            sb.append(r.skipped.entries.joinToString(", ") { "${it.key} ×${it.value}" })
        }
        if (r.bulgeCount > 0) sb.append("\n\n${r.bulgeCount} yaylı polyline kenarı düz çizgi olarak alındı.")
        if (r.originX != 0.0 || r.originY != 0.0) {
            sb.append("\n\nBüyük koordinatlar için yerel orijin kullanılıyor. Durum çubuğu ve DXF kaydı gerçek koordinatları verir.")
        }
        infoText = sb.toString()
    }

    // ---- Görünüm -----------------------------------------------------------

    private val viewHistory = ArrayDeque<Pair<Float, Offset>>()
    private var lastViewActivity = 0L

    /** Peş peşe zoom/pan hareketlerini tek bir geçmiş kaydına indirger. */
    private fun markViewChange(force: Boolean = false) {
        val now = System.nanoTime()
        if (force || now - lastViewActivity > 500_000_000L) {
            viewHistory.addLast(scale to origin)
            if (viewHistory.size > 30) viewHistory.removeFirst()
        }
        lastViewActivity = now
    }

    fun previousView() {
        val v = viewHistory.removeLastOrNull() ?: return
        scale = v.first
        origin = v.second
    }

    fun panBy(delta: Offset) {
        markViewChange()
        origin += delta
    }

    fun zoomAt(pos: Offset, factor: Float) {
        markViewChange()
        val w = toWorld(pos)
        val ns = (scale * factor).coerceIn(0.01f, 2000f)
        scale = ns
        origin = Offset(pos.x - w.x * ns, pos.y + w.y * ns)
    }

    private fun fitBounds(minX: Float, maxX: Float, minY: Float, maxY: Float, margin: Float) {
        val size = canvasSize
        if (size.width == 0 || size.height == 0) return
        markViewChange(force = true)
        val bw = max(maxX - minX, 1f)
        val bh = max(maxY - minY, 1f)
        val s = min((size.width - 2 * margin) / bw, (size.height - 2 * margin) / bh).coerceIn(0.01f, 2000f)
        scale = s
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        origin = Offset(size.width / 2f - cx * s, size.height / 2f + cy * s)
    }

    fun zoomToRect(a: Offset, b: Offset) {
        fitBounds(min(a.x, b.x), max(a.x, b.x), min(a.y, b.y), max(a.y, b.y), 20f)
    }

    /** "Limit Bul": tüm görünür nesneleri ekrana sığdırır. */
    fun zoomExtents() {
        val size = canvasSize
        if (size.width == 0 || size.height == 0) return
        val pts = doc.shapes.filter { isVisible(it) }.flatMap { it.snapPoints() }
        if (pts.isEmpty()) {
            markViewChange(force = true)
            scale = 2f
            origin = Offset(60f, size.height - 60f)
            return
        }
        fitBounds(pts.minOf { it.x }, pts.maxOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.y }, 60f)
    }
}
