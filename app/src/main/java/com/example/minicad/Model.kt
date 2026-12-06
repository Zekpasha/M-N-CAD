package com.example.minicad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Tüm koordinatlar "dünya" uzayında (mm), Y yukarı doğru. */
sealed interface Shape {
    val layer: Int

    data class Line(val a: Offset, val b: Offset, override val layer: Int = 0) : Shape
    data class Rect(val a: Offset, val b: Offset, override val layer: Int = 0) : Shape
    data class Circle(val c: Offset, val r: Float, override val layer: Int = 0) : Shape
    data class Poly(val pts: List<Offset>, val closed: Boolean = false, override val layer: Int = 0) : Shape
    data class Point(val p: Offset, override val layer: Int = 0) : Shape

    /**
     * Yazı. pos = yerleştirme noktası, rotation = derece (saat yönünün tersi).
     * hAlign: 0 sol, 1 orta, 2 sağ. vAlign: 0 taban çizgisi, 1 alt, 2 orta, 3 üst.
     */
    data class Text(
        val pos: Offset,
        val text: String,
        val height: Float,
        val rotation: Float = 0f,
        val hAlign: Int = 0,
        val vAlign: Int = 0,
        override val layer: Int = 0,
    ) : Shape
}

enum class Tool(val label: String, val key: String) {
    Select("Seç", "V"),
    Line("Çizgi", "L"),
    Poly("Çoklu Doğru", "P"),
    Area("Alan", "A"),
    Point("Nokta", "N"),
    Rect("Dörtgen", "R"),
    Circle("Daire", "C"),
    Text("Yazı", "T"),
    Move("Kaydır", "M"),
    Delete("Sil", "Del"),
    Info("Obje Özellikleri", "I"),
    Xyz("XYZ Sor", "X"),
    Ruler("Cetvel", "K"),
    ZoomWindow("Pencere Büyüt", "W"),
}

data class Layer(
    val id: Int,
    val name: String,
    val color: Color,
    val visible: Boolean = true,
    val locked: Boolean = false,
)

fun num(v: Float, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f", v)

fun num(v: Double, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f", v)

fun Shape.Rect.corners(): List<Offset> =
    listOf(Offset(a.x, a.y), Offset(b.x, a.y), Offset(b.x, b.y), Offset(a.x, b.y))

private fun Shape.Poly.segments(): List<Pair<Offset, Offset>> {
    val n = pts.size
    if (n < 2) return emptyList()
    val open = (0 until n - 1).map { pts[it] to pts[it + 1] }
    return if (closed && n > 2) open + (pts[n - 1] to pts[0]) else open
}

/** Yazının yaklaşık sınır kutusu (yerel, döndürülmemiş): x0, x1, y0, y1. */
fun Shape.Text.localBox(): FloatArray {
    val ls = text.split('\n')
    val w = (ls.maxOfOrNull { it.length } ?: 1) * height * 0.6f
    val hh = ls.size * height * 1.2f
    val x0 = when (hAlign) { 1 -> -w / 2f; 2 -> -w; else -> 0f }
    val y0 = when (vAlign) { 1 -> 0f; 2 -> -hh / 2f; 3 -> -hh; else -> -0.25f * height }
    return floatArrayOf(x0, x0 + w, y0, y0 + hh)
}

/** Bir noktanın yazı kutusuna uzaklığı (kutunun içindeyse 0). */
fun Shape.Text.boxDistance(p: Offset): Float {
    val b = localBox()
    val a = Math.toRadians(rotation.toDouble())
    val dx = p.x - pos.x
    val dy = p.y - pos.y
    val lx = (dx * cos(a) + dy * sin(a)).toFloat()
    val ly = (-dx * sin(a) + dy * cos(a)).toFloat()
    val ex = maxOf(b[0] - lx, 0f, lx - b[1])
    val ey = maxOf(b[2] - ly, 0f, ly - b[3])
    return Offset(ex, ey).getDistance()
}

fun Shape.translate(d: Offset): Shape = when (this) {
    is Shape.Line -> copy(a = a + d, b = b + d)
    is Shape.Rect -> copy(a = a + d, b = b + d)
    is Shape.Circle -> copy(c = c + d)
    is Shape.Poly -> copy(pts = pts.map { it + d })
    is Shape.Point -> copy(p = p + d)
    is Shape.Text -> copy(pos = pos + d)
}

enum class SnapType(val label: String) {
    End("Uç"), Mid("Orta"), Center("Merkez"), Quadrant("Çeyrek"),
    Node("Nokta"), Intersection("Kesişim"), Nearest("Yakın"), Insert("Ekleme"),
}

/** Şeklin çizgi parçaları (kesişim ve en yakın nokta hesabı için). */
fun Shape.lineSegments(): List<Pair<Offset, Offset>> = when (this) {
    is Shape.Line -> listOf(a to b)
    is Shape.Rect -> {
        val cs = corners()
        (0 until 4).map { cs[it] to cs[(it + 1) % 4] }
    }
    is Shape.Poly -> segments()
    else -> emptyList()
}

/** Tür etiketli yakalama noktaları: uç, orta, merkez, çeyrek, nokta. */
fun Shape.snapCandidates(): List<Pair<Offset, SnapType>> = when (this) {
    is Shape.Line -> listOf(a to SnapType.End, b to SnapType.End, ((a + b) / 2f) to SnapType.Mid)
    is Shape.Rect -> {
        val cs = corners()
        cs.map { it to SnapType.End } +
            (0 until 4).map { ((cs[it] + cs[(it + 1) % 4]) / 2f) to SnapType.Mid }
    }
    is Shape.Circle -> listOf(
        c to SnapType.Center,
        Offset(c.x + r, c.y) to SnapType.Quadrant,
        Offset(c.x - r, c.y) to SnapType.Quadrant,
        Offset(c.x, c.y + r) to SnapType.Quadrant,
        Offset(c.x, c.y - r) to SnapType.Quadrant,
    )
    is Shape.Poly -> pts.map { it to SnapType.End } +
        segments().map { ((it.first + it.second) / 2f) to SnapType.Mid }
    is Shape.Point -> listOf(p to SnapType.Node)
    is Shape.Text -> listOf(pos to SnapType.Insert)
}

fun Shape.snapPoints(): List<Offset> = snapCandidates().map { it.first }

fun segIntersect(a: Offset, b: Offset, c: Offset, d: Offset): Offset? {
    val r = b - a
    val s = d - c
    val den = r.x * s.y - r.y * s.x
    if (abs(den) < 1e-9f) return null
    val qp = c - a
    val t = (qp.x * s.y - qp.y * s.x) / den
    val u = (qp.x * r.y - qp.y * r.x) / den
    if (t < 0f || t > 1f || u < 0f || u > 1f) return null
    return a + r * t
}

fun nearestOnSegment(p: Offset, a: Offset, b: Offset): Offset {
    val ab = b - a
    val len2 = ab.x * ab.x + ab.y * ab.y
    if (len2 == 0f) return a
    val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len2).coerceIn(0f, 1f)
    return a + ab * t
}

/** Şekil üzerinde verilen noktaya en yakın nokta. */
fun Shape.nearestPoint(p: Offset): Offset? = when (this) {
    is Shape.Circle -> {
        val d = p - c
        val len = d.getDistance()
        if (len == 0f) null else c + d * (r / len)
    }
    is Shape.Point -> this.p
    else -> lineSegments()
        .minByOrNull { distToSegment(p, it.first, it.second) }
        ?.let { nearestOnSegment(p, it.first, it.second) }
}

fun distToSegment(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val len2 = ab.x * ab.x + ab.y * ab.y
    if (len2 == 0f) return (p - a).getDistance()
    val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len2).coerceIn(0f, 1f)
    return (p - (a + ab * t)).getDistance()
}

/** Bir noktanın şekle olan en kısa uzaklığı (seçim için). */
fun Shape.distanceTo(p: Offset): Float = when (this) {
    is Shape.Line -> distToSegment(p, a, b)
    is Shape.Rect -> {
        val c = corners()
        (0 until 4).minOf { distToSegment(p, c[it], c[(it + 1) % 4]) }
    }
    is Shape.Circle -> abs((p - c).getDistance() - r)
    is Shape.Poly -> {
        val segs = segments()
        if (segs.isEmpty()) {
            if (pts.size == 1) (p - pts[0]).getDistance() else Float.MAX_VALUE
        } else {
            segs.minOf { distToSegment(p, it.first, it.second) }
        }
    }
    is Shape.Point -> (p - this.p).getDistance()
    is Shape.Text -> boxDistance(p)
}

private fun polygonArea(pts: List<Offset>): Float {
    var sum = 0f
    for (i in pts.indices) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        sum += a.x * b.y - b.x * a.y
    }
    return abs(sum) / 2f
}

/** Obje Özellikleri penceresinde gösterilen metin. */
fun Shape.describe(layerName: String, ox: Double = 0.0, oy: Double = 0.0): String = when (this) {
    is Shape.Line -> {
        val d = b - a
        val ang = Math.toDegrees(kotlin.math.atan2(d.y, d.x).toDouble()).toFloat()
        "Tür: Çizgi\nKatman: $layerName\nBaşlangıç: ${num(a.x + ox)}, ${num(a.y + oy)}\n" +
            "Bitiş: ${num(b.x + ox)}, ${num(b.y + oy)}\nUzunluk: ${num(d.getDistance(), 3)}\nAçı: ${num(ang)}°"
    }
    is Shape.Rect -> {
        val w = abs(b.x - a.x)
        val h = abs(b.y - a.y)
        "Tür: Dörtgen\nKatman: $layerName\nGenişlik: ${num(w, 3)}\nYükseklik: ${num(h, 3)}\n" +
            "Alan: ${num(w * h, 3)}\nÇevre: ${num(2 * (w + h), 3)}"
    }
    is Shape.Circle -> {
        val pi = Math.PI.toFloat()
        "Tür: Daire\nKatman: $layerName\nMerkez: ${num(c.x + ox)}, ${num(c.y + oy)}\nYarıçap: ${num(r, 3)}\n" +
            "Çevre: ${num(2 * pi * r, 3)}\nAlan: ${num(pi * r * r, 3)}"
    }
    is Shape.Poly -> {
        val per = segments().sumOf { (it.second - it.first).getDistance().toDouble() }.toFloat()
        if (closed) {
            "Tür: Alan\nKatman: $layerName\nNokta sayısı: ${pts.size}\nÇevre: ${num(per, 3)}\n" +
                "Alan: ${num(polygonArea(pts), 3)}"
        } else {
            "Tür: Çoklu doğru\nKatman: $layerName\nNokta sayısı: ${pts.size}\nToplam uzunluk: ${num(per, 3)}"
        }
    }
    is Shape.Point -> "Tür: Nokta\nKatman: $layerName\nX: ${num(p.x + ox, 3)}\nY: ${num(p.y + oy, 3)}"
    is Shape.Text -> "Tür: Yazı\nKatman: $layerName\nMetin: $text\nKonum: ${num(pos.x + ox)}, ${num(pos.y + oy)}\n" +
        "Yükseklik: ${num(height, 3)}\nAçı: ${num(rotation)}°"
}

/** Çizim, katmanlar + geri al / yinele geçmişi. Şekil listesi değişmezdir; her işlem yeni liste üretir. */
class CadDocument {
    var shapes by mutableStateOf<List<Shape>>(emptyList())
        private set

    var layers by mutableStateOf(listOf(Layer(0, "0", Color.White)))
        private set

    private var nextLayerId = 1

    /** Büyük koordinatlar için yerel orijin: gerçek koordinat = yerel + origin. */
    var originX by mutableStateOf(0.0)
        private set
    var originY by mutableStateOf(0.0)
        private set
    private val palette = listOf(
        Color(0xFFEF5350), Color(0xFF66BB6A), Color(0xFF42A5F5), Color(0xFFFFEE58),
        Color(0xFFAB47BC), Color(0xFF26C6DA), Color(0xFFFFA726), Color(0xFFFFFFFF),
    )

    private val undoStack = mutableStateListOf<List<Shape>>()
    private val redoStack = mutableStateListOf<List<Shape>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    // ---- Katmanlar ----------------------------------------------------------

    fun layer(id: Int): Layer = layers.firstOrNull { it.id == id } ?: layers[0]

    fun addLayer(name: String): Int {
        val id = nextLayerId++
        layers = layers + Layer(id, name, palette[id % palette.size])
        return id
    }

    /** Katman 0 ve içinde nesne bulunan katmanlar silinemez. */
    fun removeLayer(id: Int): Boolean {
        if (id == 0 || shapes.any { it.layer == id }) return false
        layers = layers.filter { it.id != id }
        return true
    }

    fun updateLayer(id: Int, change: (Layer) -> Layer) {
        layers = layers.map { if (it.id == id) change(it) else it }
    }

    fun nextColor(current: Color): Color {
        val i = palette.indexOf(current)
        return palette[(i + 1) % palette.size]
    }

    /** Açılan dosyayla tüm çizimi değiştirir (geri alma geçmişi sıfırlanır). */
    fun load(newShapes: List<Shape>, newLayers: List<Layer>, ox: Double, oy: Double) {
        undoStack.clear()
        redoStack.clear()
        layers = newLayers
        nextLayerId = (newLayers.maxOfOrNull { it.id } ?: 0) + 1
        originX = ox
        originY = oy
        shapes = newShapes
    }

    // ---- Şekiller -----------------------------------------------------------

    fun commit(new: List<Shape>) {
        undoStack.add(shapes)
        redoStack.clear()
        shapes = new
    }

    fun add(s: Shape) = commit(shapes + s)

    fun removeAt(i: Int) = commit(shapes.filterIndexed { idx, _ -> idx != i })

    fun replaceAt(i: Int, s: Shape) = commit(shapes.mapIndexed { idx, old -> if (idx == i) s else old })

    fun clear() = commit(emptyList())

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.add(shapes)
        shapes = undoStack.removeAt(undoStack.lastIndex)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.add(shapes)
        shapes = redoStack.removeAt(redoStack.lastIndex)
    }
}
