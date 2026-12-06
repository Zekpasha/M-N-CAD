package com.example.minicad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.abs

/** Tüm koordinatlar "dünya" uzayında (mm), Y yukarı doğru. */
sealed interface Shape {
    val layer: Int

    data class Line(val a: Offset, val b: Offset, override val layer: Int = 0) : Shape
    data class Rect(val a: Offset, val b: Offset, override val layer: Int = 0) : Shape
    data class Circle(val c: Offset, val r: Float, override val layer: Int = 0) : Shape
    data class Poly(val pts: List<Offset>, val closed: Boolean = false, override val layer: Int = 0) : Shape
    data class Point(val p: Offset, override val layer: Int = 0) : Shape
}

enum class Tool(val label: String, val key: String) {
    Select("Seç", "V"),
    Line("Çizgi", "L"),
    Poly("Çoklu Doğru", "P"),
    Area("Alan", "A"),
    Point("Nokta", "N"),
    Rect("Dörtgen", "R"),
    Circle("Daire", "C"),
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

fun Shape.Rect.corners(): List<Offset> =
    listOf(Offset(a.x, a.y), Offset(b.x, a.y), Offset(b.x, b.y), Offset(a.x, b.y))

private fun Shape.Poly.segments(): List<Pair<Offset, Offset>> {
    val n = pts.size
    if (n < 2) return emptyList()
    val open = (0 until n - 1).map { pts[it] to pts[it + 1] }
    return if (closed && n > 2) open + (pts[n - 1] to pts[0]) else open
}

fun Shape.translate(d: Offset): Shape = when (this) {
    is Shape.Line -> copy(a = a + d, b = b + d)
    is Shape.Rect -> copy(a = a + d, b = b + d)
    is Shape.Circle -> copy(c = c + d)
    is Shape.Poly -> copy(pts = pts.map { it + d })
    is Shape.Point -> copy(p = p + d)
}

/** Nesne yakalama (snap) noktaları: uç, orta, köşe, merkez, çeyrek noktalar. */
fun Shape.snapPoints(): List<Offset> = when (this) {
    is Shape.Line -> listOf(a, b, (a + b) / 2f)
    is Shape.Rect -> corners()
    is Shape.Circle -> listOf(
        c, Offset(c.x + r, c.y), Offset(c.x - r, c.y), Offset(c.x, c.y + r), Offset(c.x, c.y - r),
    )
    is Shape.Poly -> pts
    is Shape.Point -> listOf(p)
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
fun Shape.describe(layerName: String): String = when (this) {
    is Shape.Line -> {
        val d = b - a
        val ang = Math.toDegrees(kotlin.math.atan2(d.y, d.x).toDouble()).toFloat()
        "Tür: Çizgi\nKatman: $layerName\nBaşlangıç: ${num(a.x)}, ${num(a.y)}\n" +
            "Bitiş: ${num(b.x)}, ${num(b.y)}\nUzunluk: ${num(d.getDistance(), 3)}\nAçı: ${num(ang)}°"
    }
    is Shape.Rect -> {
        val w = abs(b.x - a.x)
        val h = abs(b.y - a.y)
        "Tür: Dörtgen\nKatman: $layerName\nGenişlik: ${num(w, 3)}\nYükseklik: ${num(h, 3)}\n" +
            "Alan: ${num(w * h, 3)}\nÇevre: ${num(2 * (w + h), 3)}"
    }
    is Shape.Circle -> {
        val pi = Math.PI.toFloat()
        "Tür: Daire\nKatman: $layerName\nMerkez: ${num(c.x)}, ${num(c.y)}\nYarıçap: ${num(r, 3)}\n" +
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
    is Shape.Point -> "Tür: Nokta\nKatman: $layerName\nX: ${num(p.x, 3)}\nY: ${num(p.y, 3)}"
}

/** Çizim, katmanlar + geri al / yinele geçmişi. Şekil listesi değişmezdir; her işlem yeni liste üretir. */
class CadDocument {
    var shapes by mutableStateOf<List<Shape>>(emptyList())
        private set

    var layers by mutableStateOf(listOf(Layer(0, "0", Color.White)))
        private set

    private var nextLayerId = 1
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
