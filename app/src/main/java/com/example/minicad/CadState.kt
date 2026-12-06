package com.example.minicad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Snap(val p: Offset, val kind: Kind) {
    enum class Kind { Free, Grid, Point }
}

/** Görünüm (zoom/pan), aktif araç, yakalama ayarları ve fare/klavye eylemleri. */
class CadState(val doc: CadDocument) {
    var tool by mutableStateOf(Tool.Line)
    var scale by mutableFloatStateOf(2f)          // piksel / mm
    var origin by mutableStateOf(Offset.Zero)      // dünya (0,0) noktasının ekran konumu
    var cursor by mutableStateOf<Offset?>(null)    // ekran koordinatı
    var pending by mutableStateOf<List<Offset>>(emptyList())
    var selected by mutableStateOf<Int?>(null)
    var gridSnap by mutableStateOf(true)
    var objectSnap by mutableStateOf(true)
    var ortho by mutableStateOf(false)
    var canvasSize by mutableStateOf(IntSize.Zero)

    private val baseGrid = 10f
    private val snapRadiusPx = 12f
    private var initialized = false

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

    // ---- Yakalama ----------------------------------------------------------

    fun currentSnap(): Snap? {
        val c = cursor ?: return null
        if (objectSnap) {
            var best: Offset? = null
            var bestDist = snapRadiusPx
            val candidates = doc.shapes.flatMap { it.snapPoints() } + pending
            for (p in candidates) {
                val d = (toScreen(p) - c).getDistance()
                if (d < bestDist) { bestDist = d; best = p }
            }
            if (best != null) return Snap(best, Snap.Kind.Point)
        }
        var w = toWorld(c)
        var kind = Snap.Kind.Free
        if (gridSnap) {
            val g = gridSpacing()
            w = Offset((w.x / g).roundToInt() * g, (w.y / g).roundToInt() * g)
            kind = Snap.Kind.Grid
        }
        val last = pending.lastOrNull()
        if (ortho && last != null && tool != Tool.Circle && tool != Tool.Rect) {
            w = if (abs(w.x - last.x) >= abs(w.y - last.y)) Offset(w.x, last.y) else Offset(last.x, w.y)
        }
        return Snap(w, kind)
    }

    fun previewShape(): Shape? {
        val sp = currentSnap()?.p ?: return null
        val a = pending.firstOrNull() ?: return null
        return when (tool) {
            Tool.Line -> Shape.Line(a, sp)
            Tool.Rect -> Shape.Rect(a, sp)
            Tool.Circle -> Shape.Circle(a, (sp - a).getDistance())
            Tool.Poly -> Shape.Poly(pending + sp)
            Tool.Select -> null
        }
    }

    // ---- Eylemler ----------------------------------------------------------

    @JvmName("changeTool")
    fun setTool(t: Tool) {
        tool = t
        pending = emptyList()
        if (t != Tool.Select) selected = null
    }

    fun click() {
        val c = cursor ?: return
        if (tool == Tool.Select) {
            selected = pick(c)
            return
        }
        val p = currentSnap()?.p ?: return
        if (tool == Tool.Poly) {
            pending = pending + p
            return
        }
        if (pending.isEmpty()) {
            pending = listOf(p)
            return
        }
        val a = pending[0]
        when (tool) {
            Tool.Line -> if (a != p) doc.add(Shape.Line(a, p))
            Tool.Rect -> if (a.x != p.x && a.y != p.y) doc.add(Shape.Rect(a, p))
            Tool.Circle -> {
                val r = (p - a).getDistance()
                if (r > 0f) doc.add(Shape.Circle(a, r))
            }
            else -> Unit
        }
        // Çizgi aracı zincir halinde devam eder (Esc / sağ tık ile biter).
        pending = if (tool == Tool.Line && a != p) listOf(p) else emptyList()
    }

    /** Sağ tık / Enter: polyline'ı bitirir, aksi halde bekleyen işlemi iptal eder. */
    fun finish() {
        if (tool == Tool.Poly && pending.size >= 2) doc.add(Shape.Poly(pending))
        pending = emptyList()
    }

    fun cancel() {
        pending = emptyList()
        selected = null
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
            val d = s.distanceTo(w)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    // ---- Görünüm -----------------------------------------------------------

    fun zoomAt(pos: Offset, factor: Float) {
        val w = toWorld(pos)
        val ns = (scale * factor).coerceIn(0.01f, 500f)
        scale = ns
        origin = Offset(pos.x - w.x * ns, pos.y + w.y * ns)
    }

    fun zoomExtents() {
        val size = canvasSize
        if (size.width == 0 || size.height == 0) return
        val pts = doc.shapes.flatMap { it.snapPoints() }
        if (pts.isEmpty()) {
            scale = 2f
            origin = Offset(60f, size.height - 60f)
            return
        }
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val bw = max(maxX - minX, 1f)
        val bh = max(maxY - minY, 1f)
        val margin = 60f
        val s = min((size.width - 2 * margin) / bw, (size.height - 2 * margin) / bh).coerceIn(0.01f, 500f)
        scale = s
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        origin = Offset(size.width / 2f - cx * s, size.height / 2f + cy * s)
    }
}
