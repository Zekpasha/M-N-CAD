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

/** Açık olan pencere. */
enum class Dlg { None, Crs, Convert, Pafta, PointImport, AreaName }

private sealed interface Cmd {
    class Pt(val p: Offset) : Cmd
    class Num(val v: Double) : Cmd
}

/** Görünüm (zoom/pan), aktif araç, yakalama ayarları ve fare/klavye eylemleri. */
class CadState(val doc: CadDocument) {
    var tool by mutableStateOf(Tool.Select)
    var scale by mutableFloatStateOf(2f)          // piksel / mm
    var origin by mutableStateOf(Offset.Zero)      // dünya (0,0) noktasının ekran konumu
    var cursor by mutableStateOf<Offset?>(null)    // ekran koordinatı
    var pending by mutableStateOf<List<Offset>>(emptyList())
    var selection by mutableStateOf<Set<Int>>(emptySet())
    var confirmed by mutableStateOf(false)         // düzenleme araçlarında nesne seçimi onaylandı mı
    var parTarget by mutableStateOf<Int?>(null)    // Paralel Al: seçilen nesne
    var boxStart by mutableStateOf<Offset?>(null)  // pencere seçimi başlangıcı (ekran)
    private var boxAdditive = false
    var currentLayer by mutableIntStateOf(0)
    var gridOn by mutableStateOf(false)            // ızgarayı göster + ızgaraya yakala
    var objectSnap by mutableStateOf(true)
    var snapTypes by mutableStateOf(
        setOf(SnapType.End, SnapType.Mid, SnapType.Center, SnapType.Quadrant, SnapType.Node, SnapType.Intersection,
            SnapType.Insert),
    )
    var ortho by mutableStateOf(false)
    var canvasSize by mutableStateOf(IntSize.Zero)
    /** Katman paneli çizimin üstünde durduğundan, sığdırma işlemleri bu kadar soldaki alanı hesaba katmaz (piksel). */
    var leftInset = 0f
    var infoText by mutableStateOf<String?>(null)  // bilgi penceresi metni
    var textAnchor by mutableStateOf<Offset?>(null) // yazı eklenecek nokta (diyalog açık)
    var lastTextHeight by mutableStateOf<Float?>(null)

    var shiftDown by mutableStateOf(false)
    var cmdText by mutableStateOf("")              // komut satırı
    var lastPoint by mutableStateOf<Offset?>(null) // göreli giriş için son nokta
    var trAxes by mutableStateOf(true)             // yatay eksen Y, düşey eksen X (Türk gösterimi)
    var showPointNo by mutableStateOf(true)
    var showPointZ by mutableStateOf(false)
    var showAreas by mutableStateOf(false)
    var showAreaNames by mutableStateOf(false)

    var dialog by mutableStateOf(Dlg.None)
    var pendingPoints by mutableStateOf<Pair<String, ByteArray>?>(null)
    var pafta by mutableStateOf(PaftaSettings())
    var paftaShow by mutableStateOf(false)

    val hLabel: String get() = if (trAxes) "Y" else "X"
    val vLabel: String get() = if (trAxes) "X" else "Y"

    private val baseGrid = 10f
    private val snapRadiusPx = 12f
    private var initialized = false

    val selected: Int? get() = selection.singleOrNull()

    /** Yeni proje, açık projenin yakalama ve gösterim ayarlarını devralır. */
    fun inheritSettings(o: CadState) {
        snapTypes = o.snapTypes
        objectSnap = o.objectSnap
        gridOn = o.gridOn
        ortho = o.ortho
        trAxes = o.trAxes
        showPointNo = o.showPointNo
        showPointZ = o.showPointZ
        showAreas = o.showAreas
        showAreaNames = o.showAreaNames
    }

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
            Tool.Line, Tool.Poly, Tool.Area, Tool.Point, Tool.Rect, Tool.Circle, Tool.Arc, Tool.Text -> true
            else -> false
        }

    private val isEditTool: Boolean
        get() = when (tool) {
            Tool.Move, Tool.Copy, Tool.Rotate, Tool.Scale -> true
            else -> false
        }

    /** Düzenleme aracında henüz nesne seçimi onaylanmadı. */
    fun isSelectingStage(): Boolean = isEditTool && !confirmed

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
        val last = pending.lastOrNull()
        if (SnapType.Perp in snapTypes && last != null) {
            for (s in visible) s.perpFoot(last)?.let { consider(it, SnapType.Perp) }
        }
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
            Tool.Line, Tool.Poly, Tool.Area, Tool.Move, Tool.Copy, Tool.Ruler -> true
            else -> false
        }
        if (ortho && last != null && orthoTool) {
            w = if (abs(w.x - last.x) >= abs(w.y - last.y)) Offset(w.x, last.y) else Offset(last.x, w.y)
        }
        return Snap(w, kind)
    }

    // ---- Önizleme ----------------------------------------------------------

    private fun selectedShapes(): List<Shape> = selection.sorted().mapNotNull { doc.shapes.getOrNull(it) }

    private fun angleDeg(from: Offset, to: Offset): Float = angleOf(to - from)

    fun previewShapes(): List<Shape> {
        val sp = currentSnap()?.p ?: return emptyList()
        val a = pending.firstOrNull()
        when (tool) {
            Tool.Parallel -> {
                val t = parTarget?.let { doc.shapes.getOrNull(it) } ?: return emptyList()
                val d = t.distanceTo(sp)
                return listOfNotNull(offsetShape(t, d, sp))
            }
            else -> Unit
        }
        if (a == null) return emptyList()
        return when (tool) {
            Tool.Line, Tool.Ruler -> listOf(Shape.Line(a, sp, currentLayer))
            Tool.Rect, Tool.ZoomWindow -> listOf(Shape.Rect(a, sp, currentLayer))
            Tool.Circle -> listOf(Shape.Circle(a, (sp - a).getDistance(), currentLayer))
            Tool.Poly -> listOf(Shape.Poly(pending + sp, false, currentLayer))
            Tool.Area -> listOf(Shape.Poly(pending + sp, true, currentLayer))
            Tool.Arc -> if (pending.size == 1) {
                listOf(Shape.Line(a, sp, currentLayer))
            } else {
                listOf(arcFrom3(pending[0], pending[1], sp, currentLayer) ?: Shape.Line(pending[0], sp, currentLayer))
            }
            Tool.Move, Tool.Copy -> selectedShapes().map { it.movedBy(sp - a) }
            Tool.Rotate -> if (pending.size == 1) {
                listOf(Shape.Line(a, sp, currentLayer))
            } else {
                val ang = angleDeg(a, sp) - angleDeg(a, pending[1])
                selectedShapes().map { it.rotatedBy(a, ang) }
            }
            Tool.Scale -> if (pending.size == 1) {
                listOf(Shape.Line(a, sp, currentLayer))
            } else {
                val ref = (pending[1] - a).getDistance()
                val k = if (ref > 1e-6f) (sp - a).getDistance() / ref else 1f
                if (k > 1e-6f) selectedShapes().map { it.scaledBy(a, k) } else emptyList()
            }
            else -> emptyList()
        }
    }

    // ---- Seçim ----------------------------------------------------------------

    private fun toggle(i: Int) {
        selection = if (i in selection) selection - i else selection + i
    }

    /** Sol tuş basıldı: seçim araçlarında pencere seçimi başlar, diğerlerinde tıklama işlenir. */
    fun pointerDown(additive: Boolean) {
        if (tool == Tool.Select || isSelectingStage()) {
            boxStart = cursor
            boxAdditive = additive
        } else {
            click()
        }
    }

    /** Dokunmatik: Seç aracında kutu seçimi parmak basınca başlar; diğer araçlarda tıklama parmak kalkınca yapılır. */
    fun touchStartsBox(): Boolean = tool == Tool.Select || isSelectingStage()

    fun cancelBox() { boxStart = null }

    fun pointerUp() {
        val s = boxStart ?: return
        boxStart = null
        val c = cursor ?: s
        val add = boxAdditive || isSelectingStage()
        if ((c - s).getDistance() < 6f) click(add) else boxSelect(s, c, add)
    }

    /** Soldan sağa: tamamen içindekiler; sağdan sola: kesişenler de seçilir. */
    private fun boxSelect(a: Offset, b: Offset, additive: Boolean) {
        val wa = toWorld(a)
        val wb = toWorld(b)
        val x0 = min(wa.x, wb.x)
        val x1 = max(wa.x, wb.x)
        val y0 = min(wa.y, wb.y)
        val y1 = max(wa.y, wb.y)
        val window = b.x >= a.x
        val hit = HashSet<Int>()
        doc.shapes.forEachIndexed { i, s ->
            if (!isPickable(s)) return@forEachIndexed
            val bb = s.bounds()
            val inside = bb[0] >= x0 && bb[2] <= x1 && bb[1] >= y0 && bb[3] <= y1
            val touch = bb[0] <= x1 && bb[2] >= x0 && bb[1] <= y1 && bb[3] >= y0
            if (if (window) inside else touch) hit.add(i)
        }
        selection = if (additive) selection + hit else hit
    }

    fun selectAll() {
        selection = doc.shapes.indices.filter { isPickable(doc.shapes[it]) }.toSet()
    }

    // ---- Eylemler ----------------------------------------------------------

    fun selectTool(t: Tool) {
        tool = t
        pending = emptyList()
        cmdText = ""
        parTarget = null
        boxStart = null
        when (t) {
            Tool.Select -> Unit
            Tool.Move, Tool.Copy, Tool.Rotate, Tool.Scale -> confirmed = selection.isNotEmpty()
            else -> selection = emptySet()
        }
    }

    fun click(additive: Boolean = false) {
        val c = cursor ?: return
        if (isSelectingStage()) {
            pick(c)?.let { toggle(it) }
            return
        }
        when (tool) {
            Tool.Select -> {
                val i = pick(c)
                selection = when {
                    i == null -> if (additive) selection else emptySet()
                    additive -> if (i in selection) selection - i else selection + i
                    else -> setOf(i)
                }
                return
            }
            Tool.Delete -> {
                val i = pick(c)
                if (i != null) doc.removeAll(if (i in selection) selection else setOf(i))
                selection = emptySet()
                return
            }
            Tool.Info -> {
                val i = pick(c)
                selection = if (i != null) setOf(i) else emptySet()
                if (i != null) {
                    val s = doc.shapes[i]
                    infoText = s.describe(doc.layer(s.layer).name, doc.originX, doc.originY, hLabel, vLabel)
                }
                return
            }
            Tool.Trim, Tool.Extend -> { trimOrExtend(c); return }
            Tool.Parallel -> if (parTarget == null) {
                val i = pick(c)
                if (i != null) {
                    val s = doc.shapes[i]
                    if (s is Shape.Text || s is Shape.Point) {
                        infoText = "Yazı ve nokta paralel alınamaz."
                    } else {
                        parTarget = i
                        selection = setOf(i)
                    }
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
        acceptPoint(p)
    }

    /** Fare tıklaması ya da komut satırından gelen nokta. */
    private fun acceptPoint(p: Offset) {
        if (tool != Tool.Xyz) lastPoint = p
        when (tool) {
            Tool.Xyz -> {
                val ax = p.x + doc.originX
                val ay = p.y + doc.originY
                val sb = StringBuilder("$hLabel: ${num(if (trAxes) ax else ax, 3)}\n$vLabel: ${num(ay, 3)}")
                if (doc.crs.defined) {
                    val g = Geo.toGeodetic(doc.crs, ax, ay)
                    sb.append("\n\nEnlem: ${Geo.dms(g.first, true)}\nBoylam: ${Geo.dms(g.second, false)}")
                    sb.append("\n(${doc.crs.label})")
                }
                infoText = sb.toString()
            }
            Tool.Point -> doc.add(Shape.Point(p, currentLayer))
            Tool.Text -> textAnchor = p
            Tool.Poly, Tool.Area -> pending = pending + p
            Tool.Arc -> {
                pending = pending + p
                if (pending.size == 3) {
                    arcFrom3(pending[0], pending[1], pending[2], currentLayer)?.let { doc.add(it) }
                    pending = emptyList()
                }
            }
            Tool.Move, Tool.Copy, Tool.Rotate, Tool.Scale -> editPoint(p)
            Tool.Parallel -> parallelPoint(p)
            Tool.PaftaPlace -> {
                pafta = pafta.copy(center = p)
                paftaShow = true
                selectTool(Tool.Select)
            }
            Tool.Line, Tool.Rect, Tool.Circle, Tool.Ruler, Tool.ZoomWindow -> twoPoint(p)
            else -> Unit
        }
    }

    private fun replaceSelection(f: (Shape) -> Shape, copy: Boolean) {
        val sel = selection
        if (copy) {
            doc.addAll(sel.sorted().mapNotNull { doc.shapes.getOrNull(it) }.map(f))
        } else {
            doc.commit(doc.shapes.mapIndexed { i, s -> if (i in sel) f(s) else s })
        }
    }

    private fun finishEdit(keepBase: Boolean) {
        if (keepBase) {
            pending = pending.take(1)
        } else {
            pending = emptyList()
            selection = emptySet()
            confirmed = false
        }
    }

    private fun editPoint(p: Offset) {
        if (selection.isEmpty()) return
        when (tool) {
            Tool.Move -> {
                if (pending.isEmpty()) { pending = listOf(p); return }
                val d = p - pending[0]
                replaceSelection({ it.movedBy(d) }, false)
                finishEdit(false)
            }
            Tool.Copy -> {
                if (pending.isEmpty()) { pending = listOf(p); return }
                val d = p - pending[0]
                replaceSelection({ it.movedBy(d) }, true)
                finishEdit(true)
            }
            Tool.Rotate -> {
                when (pending.size) {
                    0 -> pending = listOf(p)
                    1 -> if ((p - pending[0]).getDistance() > 1e-6f) pending = pending + p
                    else -> {
                        val a = pending[0]
                        val ang = angleDeg(a, p) - angleDeg(a, pending[1])
                        replaceSelection({ it.rotatedBy(a, ang) }, false)
                        finishEdit(false)
                    }
                }
            }
            Tool.Scale -> {
                when (pending.size) {
                    0 -> pending = listOf(p)
                    1 -> if ((p - pending[0]).getDistance() > 1e-6f) pending = pending + p
                    else -> {
                        val a = pending[0]
                        val ref = (pending[1] - a).getDistance()
                        val k = (p - a).getDistance() / ref
                        if (k > 1e-6f) replaceSelection({ it.scaledBy(a, k) }, false)
                        finishEdit(false)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun parallelPoint(p: Offset) {
        val i = parTarget ?: return
        val s = doc.shapes.getOrNull(i) ?: return
        val d = s.distanceTo(p)
        applyOffset(i, s, d, p)
    }

    private fun applyOffset(i: Int, s: Shape, d: Float, side: Offset) {
        val n = offsetShape(s, d, side)
        if (n == null) infoText = "Paralel alınamadı (mesafe geçersiz ya da şekil çok küçük)."
        else doc.add(n)
        parTarget = null
        selection = emptySet()
    }

    private fun trimOrExtend(c: Offset) {
        val i = pick(c) ?: return
        val s = doc.shapes[i]
        if (s !is Shape.Line) {
            infoText = "Kes/Uzat şimdilik yalnızca çizgilerde çalışır. Dörtgen ve çoklu doğruyu önce Parçala ile çizgilere ayırın."
            return
        }
        val others = doc.shapes.filterIndexed { j, o -> j != i && isVisible(o) }
        val tc = paramOn(s.a, s.b, toWorld(c))
        if (tool == Tool.Trim) {
            val res = trimLine(s, tc, others)
            if (res == null) {
                infoText = "Bu çizgiyi kesen başka nesne yok."
            } else {
                doc.commit(doc.shapes.filterIndexed { j, _ -> j != i } + res)
            }
        } else {
            val res = extendLine(s, tc, others)
            if (res == null) infoText = "Çizginin bu yönünde kesişecek nesne yok." else doc.replaceAt(i, res)
        }
        selection = emptySet()
    }

    /** Seçili dörtgen ve çoklu doğruları çizgilere ayırır. */
    /** Seçili kapalı alanlara (kapalı çoklu doğru) alan adı verir. */
    fun openAreaName() {
        val has = selection.any { i -> (doc.shapes.getOrNull(i) as? Shape.Poly)?.closed == true }
        if (!has) { infoText = "Önce kapalı bir alan (kapalı çoklu doğru) seçin."; return }
        dialog = Dlg.AreaName
    }

    fun setAreaName(name: String) {
        val n = name.trim()
        doc.commit(
            doc.shapes.mapIndexed { i, s ->
                if (i in selection && s is Shape.Poly && s.closed) s.copy(name = n) else s
            },
        )
    }

    fun firstAreaName(): String =
        selection.sorted().firstNotNullOfOrNull { i -> (doc.shapes.getOrNull(i) as? Shape.Poly)?.takeIf { it.closed }?.name } ?: ""

    fun explodeSelection() {
        val sel = selection
        if (sel.isEmpty()) { infoText = "Önce parçalanacak nesneleri seçin."; return }
        var count = 0
        val out = ArrayList<Shape>()
        doc.shapes.forEachIndexed { i, s ->
            val parts = if (i in sel) s.explode() else null
            if (parts != null) { out.addAll(parts); count++ } else out.add(s)
        }
        if (count == 0) { infoText = "Seçilenler parçalanamaz (yalnız dörtgen ve çoklu doğru)."; return }
        doc.commit(out)
        selection = emptySet()
        confirmed = false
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
                infoText = "Uzaklık: ${num(d.getDistance(), 3)}\nΔ$hLabel: ${num(if (trAxes) d.x else d.x, 3)}\nΔ$vLabel: ${num(d.y, 3)}\nAçı: ${num(ang)}°"
            }
            Tool.ZoomWindow -> zoomToRect(a, p)
            else -> Unit
        }
        // Çizgi aracı zincir halinde devam eder (Esc / sağ tık ile biter).
        pending = if (tool == Tool.Line && a != p) listOf(p) else emptyList()
    }

    /** Enter: seçimi onaylar, çoklu doğru / alanı bitirir. */
    fun finish() {
        if (isSelectingStage()) {
            if (selection.isNotEmpty()) confirmed = true
            return
        }
        if (tool == Tool.Poly && pending.size >= 2) doc.add(Shape.Poly(pending, false, currentLayer))
        if (tool == Tool.Area && pending.size >= 3) doc.add(Shape.Poly(pending, true, currentLayer))
        pending = emptyList()
    }

    /** Sağ tık: seçimi onayla / çoklu doğru-alan için bitir, diğerlerinde iptal et. */
    fun rightClick() {
        if (isSelectingStage() || tool == Tool.Poly || tool == Tool.Area) finish() else escape()
    }

    /** Esc: önce bekleyen işlemi iptal eder, sonra seçimi kaldırıp Seç aracına döner. */
    fun escape() {
        if (cmdText.isNotEmpty()) {
            cmdText = ""
        } else if (pending.isNotEmpty() || parTarget != null) {
            pending = emptyList()
            parTarget = null
            selection = if (tool == Tool.Parallel) emptySet() else selection
        } else {
            selection = emptySet()
            confirmed = false
            infoText = null
            tool = Tool.Select
        }
    }

    fun deleteSelected() {
        if (selection.isNotEmpty()) doc.removeAll(selection)
        selection = emptySet()
        confirmed = false
    }

    fun undo() { doc.undo(); selection = emptySet(); confirmed = false; pending = emptyList() }
    fun redo() { doc.redo(); selection = emptySet(); confirmed = false; pending = emptyList() }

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

    // ---- Komut satırı ----------------------------------------------------------

    private fun parseCommand(raw: String): Cmd? {
        val t = raw.trim().replace(" ", "")
        if (t.isEmpty()) return null
        fun d(s: String): Double? = s.toDoubleOrNull()
        val relative = t.startsWith("@")
        val body = if (relative) t.substring(1) else t
        if (body.contains('<')) {
            val parts = body.split('<')
            if (parts.size != 2) return null
            val dist = d(parts[0]) ?: return null
            val ang = d(parts[1]) ?: return null
            val base = pending.lastOrNull() ?: lastPoint ?: return null
            return Cmd.Pt(polar(base, dist.toFloat(), ang.toFloat()))
        }
        if (body.contains(',')) {
            val parts = body.split(',')
            if (parts.size != 2) return null
            val h = d(parts[0]) ?: return null
            val v = d(parts[1]) ?: return null
            if (relative) {
                val base = pending.lastOrNull() ?: lastPoint ?: return null
                return Cmd.Pt(Offset(base.x + h.toFloat(), base.y + v.toFloat()))
            }
            if (doc.shapes.isEmpty() && (abs(h) > 100000.0 || abs(v) > 100000.0)) {
                doc.setOriginIfEmpty(Math.round(h / 1000.0) * 1000.0, Math.round(v / 1000.0) * 1000.0)
            }
            return Cmd.Pt(Offset((h - doc.originX).toFloat(), (v - doc.originY).toFloat()))
        }
        if (relative) return null
        return d(body)?.let { Cmd.Num(it) }
    }

    /** Enter'a basılınca: x,y  @dx,dy  mesafe<açı  ya da yalnız sayı. */
    fun submitCommand() {
        val t = cmdText.trim()
        cmdText = ""
        if (t.isEmpty()) return
        when (val c = parseCommand(t)) {
            null -> infoText = "Anlaşılamadı: $t\n\nKoordinat: $hLabel,$vLabel   Göreli: @d$hLabel,d$vLabel   Kutupsal: mesafe<açı   Tek sayı: yarıçap / mesafe / açı / ölçek"
            is Cmd.Pt -> submitPoint(c.p)
            is Cmd.Num -> submitNumber(c.v)
        }
    }

    private fun submitPoint(p: Offset) {
        if (isSelectingStage() || tool == Tool.Select || tool == Tool.Delete || tool == Tool.Info ||
            tool == Tool.Trim || tool == Tool.Extend || (tool == Tool.Parallel && parTarget == null)
        ) {
            infoText = "Bu adımda nesne seçilmeli; nokta girilemez."
            return
        }
        if (isDrawingTool && !doc.layer(currentLayer).let { it.visible && !it.locked }) {
            infoText = "Geçerli katman gizli ya da kilitli."
            return
        }
        acceptPoint(p)
    }

    private fun submitNumber(v: Double) {
        val vf = v.toFloat()
        val sp = currentSnap()?.p ?: cursor?.let { toWorld(it) }
        when (tool) {
            Tool.Circle -> if (pending.size == 1 && vf > 0f) {
                doc.add(Shape.Circle(pending[0], vf, currentLayer))
                pending = emptyList()
            }
            Tool.Parallel -> {
                val i = parTarget
                val s = if (i != null) doc.shapes.getOrNull(i) else null
                if (i != null && s != null && sp != null && vf > 0f) applyOffset(i, s, vf, sp)
                else infoText = "Önce nesneyi seçin, sonra mesafeyi yazın; yön için fareyi taraf tarafa getirin."
            }
            Tool.Rotate -> if (confirmed && pending.isNotEmpty()) {
                val a = pending[0]
                replaceSelection({ it.rotatedBy(a, vf) }, false)
                finishEdit(false)
            }
            Tool.Scale -> if (confirmed && pending.isNotEmpty() && vf > 0f) {
                val a = pending[0]
                replaceSelection({ it.scaledBy(a, vf) }, false)
                finishEdit(false)
            }
            Tool.Line, Tool.Poly, Tool.Area, Tool.Arc, Tool.Move, Tool.Copy, Tool.Ruler -> {
                val base = pending.lastOrNull()
                if (base == null || sp == null) {
                    infoText = "Önce başlangıç noktasını belirleyin, sonra mesafeyi yazın."
                } else {
                    val dir = sp - base
                    val len = dir.getDistance()
                    if (len > 1e-6f) acceptPoint(base + dir * (vf / len))
                }
            }
            else -> infoText = "Bu araçta sayı girişi yok."
        }
    }

    fun hint(): String = when (tool) {
        Tool.Select -> "Tıklayın ya da pencere çizin (soldan sağa: içindekiler, sağdan sola: dokunanlar) · Shift: ekle · Del: sil"
        Tool.Delete -> "Silinecek nesneyi tıklayın"
        Tool.Info -> "Özelliklerini görmek için nesneyi tıklayın"
        Tool.Xyz -> "Koordinatını öğrenmek için noktayı tıklayın"
        Tool.Point -> "Nokta yerini tıklayın"
        Tool.Text -> "Yazının yerini tıklayın"
        Tool.PaftaPlace -> "Pafta çerçevesinin merkezini tıklayın"
        Tool.Move, Tool.Copy -> when {
            isSelectingStage() -> "Nesneleri seçin (tıklayın / pencere) · Enter ya da sağ tık: onayla"
            pending.isEmpty() -> "Taban noktasını tıklayın"
            else -> if (tool == Tool.Copy) "Hedef noktaları tıklayın · Esc: bitir" else "Hedef noktayı tıklayın (ya da mesafe yazın)"
        }
        Tool.Rotate -> when {
            isSelectingStage() -> "Nesneleri seçin · Enter ya da sağ tık: onayla"
            pending.isEmpty() -> "Dönme merkezini tıklayın"
            pending.size == 1 -> "Başlangıç yönünü tıklayın (ya da açı yazıp Enter)"
            else -> "Yeni yönü tıklayın"
        }
        Tool.Scale -> when {
            isSelectingStage() -> "Nesneleri seçin · Enter ya da sağ tık: onayla"
            pending.isEmpty() -> "Ölçek merkezini tıklayın"
            pending.size == 1 -> "Referans noktayı tıklayın (ya da çarpan yazıp Enter)"
            else -> "Yeni uzaklığı tıklayın"
        }
        Tool.Parallel -> if (parTarget == null) "Paralel alınacak nesneyi tıklayın" else "Tarafı tıklayın ya da mesafe yazıp Enter"
        Tool.Trim -> "Kesilecek çizgiyi, silinecek parçanın üzerinden tıklayın"
        Tool.Extend -> "Uzatılacak çizgiyi, uzatılacak ucuna yakın tıklayın"
        Tool.Poly -> if (pending.isEmpty()) "İlk noktayı tıklayın" else "Nokta ekleyin · Enter/sağ tık: bitir · Esc: iptal"
        Tool.Area -> if (pending.isEmpty()) "İlk köşeyi tıklayın" else "Köşe ekleyin · Enter/sağ tık: kapat · Esc: iptal"
        Tool.Line -> if (pending.isEmpty()) "Başlangıç noktasını tıklayın" else "Sonraki nokta · Esc/sağ tık: bitir"
        Tool.Arc -> when (pending.size) {
            0 -> "Yayın başlangıç noktasını tıklayın"
            1 -> "Yay üzerinde bir ara nokta tıklayın"
            else -> "Yayın bitiş noktasını tıklayın"
        }
        Tool.Circle -> if (pending.isEmpty()) "Merkezi tıklayın" else "Yarıçapı tıklayın ya da sayı yazıp Enter"
        Tool.ZoomWindow, Tool.Ruler, Tool.Rect ->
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

    // ---- Dosya içe aktarma ---------------------------------------------------------

    /** Ayrıştırılan DXF'i çizime yükler ve ekrana sığdırır. */
    fun applyImport(name: String, r: DxfImportResult) {
        doc.load(r.shapes, r.layers, r.originX, r.originY)
        currentLayer = 0
        selection = emptySet()
        confirmed = false
        pending = emptyList()
        zoomExtents()
        val sb = StringBuilder("$name\n${r.shapes.size} nesne, ${r.layers.size} katman yüklendi.")
        if (r.skipped.isNotEmpty()) {
            sb.append("\n\nDesteklenmediği için atlanan: ")
            sb.append(r.skipped.entries.joinToString(", ") { "${it.key} ×${it.value}" })
        }
        if (name.endsWith(".ncz", ignoreCase = true)) {
            sb.append("\n\nNCZ salt okunur içe aktarıldı (kaydederken DXF üretilir). Doğru, çoklu doğru, yazı, nokta ve katmanlar okunur; katman renkleri tahminidir.")
        }
        if (r.bulgeCount > 0) sb.append("\n\n${r.bulgeCount} yaylı polyline kenarı düz çizgi olarak alındı.")
        if (r.originX != 0.0 || r.originY != 0.0) {
            sb.append("\n\nBüyük koordinatlar için yerel orijin kullanılıyor. Durum çubuğu ve DXF kaydı gerçek koordinatları verir.")
        }
        infoText = sb.toString()
    }

    /** Nokta dosyasını "NOKTA" katmanına ekler. */
    fun importPoints(name: String, res: PointParseResult) {
        val pts = res.points
        if (pts.isEmpty()) {
            infoText = "$name\nBu sütun düzeniyle hiç nokta okunamadı. Sütun düzenini değiştirip tekrar deneyin."
            return
        }
        if (doc.shapes.isEmpty()) {
            val f = pts[0]
            if (abs(f.east) > 100000.0 || abs(f.north) > 100000.0) {
                doc.setOriginIfEmpty(Math.round(f.east / 1000.0) * 1000.0, Math.round(f.north / 1000.0) * 1000.0)
            }
        }
        val layer = doc.ensureLayer("NOKTA")
        val ox = doc.originX
        val oy = doc.originY
        val shapes = pts.mapIndexed { i, r ->
            Shape.Point(
                Offset((r.east - ox).toFloat(), (r.north - oy).toFloat()),
                layer,
                r.no.ifEmpty { (i + 1).toString() },
                r.z,
            )
        }
        doc.addAll(shapes)
        zoomExtents()
        val withZ = pts.count { it.z != null }
        infoText = "$name\n${pts.size} nokta eklendi ($withZ tanesinde kot var)." +
            (if (res.skippedLines > 0) "\n${res.skippedLines} satır okunamadı, atlandı." else "")
    }

    // ---- Koordinat sistemi ---------------------------------------------------------

    /** Çizimin koordinat sistemini bildirir (koordinatlar değişmez). */
    fun declareCrs(c: Crs) {
        doc.crs = c
    }

    /** Tüm çizimi başka bir koordinat sistemine dönüştürür (geri alınamaz). */
    fun convertDrawing(to: Crs) {
        val from = doc.crs
        if (!from.defined || !to.defined) {
            infoText = "Dönüştürmek için hem geçerli hem hedef sistem tanımlı olmalı."
            return
        }
        if (doc.shapes.isEmpty()) {
            doc.crs = to
            return
        }
        val ox = doc.originX
        val oy = doc.originY
        val b = doc.shapes.map { it.bounds() }
        val cx = (b.minOf { it[0] } + b.maxOf { it[2] }) / 2.0 + ox
        val cy = (b.minOf { it[1] } + b.maxOf { it[3] }) / 2.0 + oy
        val c2 = Geo.convert(from, to, cx, cy)
        val nox = Math.round(c2.first / 1000.0) * 1000.0
        val noy = Math.round(c2.second / 1000.0) * 1000.0
        val mapped = doc.shapes.map { s ->
            s.mapPoints { p ->
                val r = Geo.convert(from, to, p.x + ox, p.y + oy)
                Offset((r.first - nox).toFloat(), (r.second - noy).toFloat())
            }
        }
        doc.replaceAll(mapped, nox, noy, to)
        selection = emptySet()
        confirmed = false
        pending = emptyList()
        zoomExtents()
        infoText = "Çizim ${from.label} → ${to.label} sistemine dönüştürüldü.\n\n" +
            "Daire/yay yarıçapı ve yazı yüksekliği değişmedi. Datum dönüşümü (ED50 ↔ ITRF96) Türkiye için tek bir 7 parametreli " +
            "dönüşümdür; yaklaşık 2 m doğruluk verir. Tapu/kadastro işlerinde resmi (HKMO/TKGM) dönüşüm yazılımı kullanın."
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
        val inset = leftInset.coerceIn(0f, size.width / 2f)
        val availW = size.width - inset
        val s = min((availW - 2 * margin) / bw, (size.height - 2 * margin) / bh).coerceIn(0.01f, 2000f)
        scale = s
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        origin = Offset(inset + availW / 2f - cx * s, size.height / 2f + cy * s)
    }

    fun zoomToRect(a: Offset, b: Offset) {
        fitBounds(min(a.x, b.x), max(a.x, b.x), min(a.y, b.y), max(a.y, b.y), 20f)
    }

    /** "Limit Bul": tüm görünür nesneleri ekrana sığdırır. */
    fun zoomExtents() {
        val size = canvasSize
        if (size.width == 0 || size.height == 0) return
        val bs = doc.shapes.filter { isVisible(it) }.map { it.bounds() }
        if (bs.isEmpty()) {
            markViewChange(force = true)
            scale = 2f
            origin = Offset(60f, size.height - 60f)
            return
        }
        fitBounds(bs.minOf { it[0] }, bs.maxOf { it[2] }, bs.minOf { it[1] }, bs.maxOf { it[3] }, 60f)
    }
}
