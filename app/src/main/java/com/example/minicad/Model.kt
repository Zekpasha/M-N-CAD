package com.example.minicad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Tüm koordinatlar "dünya" uzayında (çizim birimi, genelde metre), Y yukarı doğru. */
sealed interface Shape {
    val layer: Int

    data class Line(val a: Offset, val b: Offset, override val layer: Int = 0) : Shape
    data class Rect(val a: Offset, val b: Offset, override val layer: Int = 0) : Shape
    data class Circle(val c: Offset, val r: Float, override val layer: Int = 0) : Shape

    /** Yay: merkez, yarıçap, başlangıç açısı (derece) ve saat yönünün tersine tarama açısı. */
    data class Arc(
        val c: Offset,
        val r: Float,
        val start: Float,
        val sweep: Float,
        override val layer: Int = 0,
    ) : Shape

    /** Çoklu doğru; kapalıysa alan nesnesidir ve isteğe bağlı bir alan adı (ör. parsel "4792/1") taşır. */
    data class Poly(
        val pts: List<Offset>,
        val closed: Boolean = false,
        override val layer: Int = 0,
        val name: String = "",
    ) : Shape

    /** Nokta; isteğe bağlı nokta numarası ve kot (Z). */
    data class Point(
        val p: Offset,
        override val layer: Int = 0,
        val no: String = "",
        val z: Double? = null,
    ) : Shape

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
    Arc("Yay", "Y"),
    Text("Yazı", "T"),
    Move("Kaydır", "M"),
    Copy("Kopyala", "O"),
    Rotate("Döndür", "D"),
    Scale("Ölçekle", "S"),
    Parallel("Paralel Al", "B"),
    Trim("Kes", "E"),
    Extend("Uzat", "U"),
    Delete("Sil", "Del"),
    Info("Obje Özellikleri", "I"),
    Xyz("XYZ Sor", "X"),
    Ruler("Cetvel", "K"),
    ZoomWindow("Pencere Büyüt", "W"),
    PaftaPlace("Pafta Yerleştir", ""),
}

/** Katman çizgi tipi. dash: ekran pikseli cinsinden aç/kapa dizisi; ltype: DXF LTYPE deseni (çizim birimi). */
enum class LineType(val label: String, val dxf: String, val dash: FloatArray?, val ltype: List<Double>) {
    Continuous("Sürekli", "CONTINUOUS", null, emptyList()),
    Dashed("Kesikli", "DASHED", floatArrayOf(10f, 6f), listOf(0.5, -0.25)),
    Dotted("Noktalı", "DOT", floatArrayOf(2f, 5f), listOf(0.0, -0.25)),
    DashDot("Kesik-Nokta", "DASHDOT", floatArrayOf(12f, 5f, 2f, 5f), listOf(0.5, -0.25, 0.0, -0.25)),
    Center("Eksen", "CENTER", floatArrayOf(20f, 5f, 5f, 5f), listOf(1.25, -0.25, 0.25, -0.25)),
    Hidden("Gizli", "HIDDEN", floatArrayOf(5f, 4f), listOf(0.25, -0.125)),
    Phantom("Hayalet", "PHANTOM", floatArrayOf(20f, 5f, 5f, 5f, 5f, 5f), listOf(1.25, -0.25, 0.25, -0.25, 0.25, -0.25));

    companion object {
        fun fromDxf(name: String): LineType = entries.firstOrNull { it.dxf.equals(name.trim(), ignoreCase = true) } ?: Continuous
    }
}

data class Layer(
    val id: Int,
    val name: String,
    val color: Color,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val lineType: LineType = LineType.Continuous,
)

fun num(v: Float, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f", v)

fun num(v: Double, decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f", v)

// ---- Temel geometri yardımcıları -------------------------------------------------

val DEG2RAD: Float = (Math.PI / 180.0).toFloat()

fun norm360(a: Float): Float {
    var r = a % 360f
    if (r < 0f) r += 360f
    return r
}

fun angleOf(v: Offset): Float = Math.toDegrees(atan2(v.y.toDouble(), v.x.toDouble())).toFloat()

fun polar(c: Offset, r: Float, deg: Float): Offset {
    val rad = deg * DEG2RAD
    return Offset(c.x + r * cos(rad), c.y + r * sin(rad))
}

fun rotPt(p: Offset, base: Offset, cosA: Float, sinA: Float): Offset {
    val dx = p.x - base.x
    val dy = p.y - base.y
    return Offset(base.x + dx * cosA - dy * sinA, base.y + dx * sinA + dy * cosA)
}

fun Shape.Rect.corners(): List<Offset> =
    listOf(Offset(a.x, a.y), Offset(b.x, a.y), Offset(b.x, b.y), Offset(a.x, b.y))

fun Shape.Arc.startPt(): Offset = polar(c, r, start)
fun Shape.Arc.endPt(): Offset = polar(c, r, start + sweep)
fun Shape.Arc.midPt(): Offset = polar(c, r, start + sweep / 2f)

/** Verilen açı (derece) yayın tarama aralığında mı? */
fun Shape.Arc.hasAngle(angle: Float): Boolean = norm360(angle - start) <= sweep + 1e-3f

/** Üç noktadan (başlangıç, ara, bitiş) yay. Noktalar doğrusal ise null. */
fun arcFrom3(p1: Offset, p2: Offset, p3: Offset, layer: Int): Shape.Arc? {
    val bx = p2.x - p1.x
    val by = p2.y - p1.y
    val cx = p3.x - p1.x
    val cy = p3.y - p1.y
    val d = 2f * (bx * cy - by * cx)
    if (abs(d) < 1e-9f) return null
    val b2 = bx * bx + by * by
    val c2 = cx * cx + cy * cy
    val ux = (cy * b2 - by * c2) / d
    val uy = (bx * c2 - cx * b2) / d
    val center = Offset(p1.x + ux, p1.y + uy)
    val radius = (p1 - center).getDistance()
    val a1 = angleOf(p1 - center)
    val a2 = angleOf(p2 - center)
    val a3 = angleOf(p3 - center)
    val ccw = norm360(a3 - a1)
    val mid = norm360(a2 - a1)
    return if (mid < ccw) {
        Shape.Arc(center, radius, norm360(a1), ccw, layer)
    } else {
        Shape.Arc(center, radius, norm360(a3), norm360(a1 - a3), layer)
    }
}

private fun Shape.Poly.segments(): List<Pair<Offset, Offset>> {
    val n = pts.size
    if (n < 2) return emptyList()
    val open = (0 until n - 1).map { pts[it] to pts[it + 1] }
    return if (closed && n > 2) open + (pts[n - 1] to pts[0]) else open
}

/** Şeklin düz çizgi parçaları (Line, Rect, Poly). Diğerleri için boş. */
fun Shape.lineSegments(): List<Pair<Offset, Offset>> = when (this) {
    is Shape.Line -> listOf(a to b)
    is Shape.Rect -> {
        val cs = corners()
        (0 until 4).map { cs[it] to cs[(it + 1) % 4] }
    }
    is Shape.Poly -> segments()
    else -> emptyList()
}

// ---- Yazı kutusu --------------------------------------------------------------------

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

// ---- Dönüşümler -----------------------------------------------------------------------

fun Shape.movedBy(d: Offset): Shape = when (this) {
    is Shape.Line -> copy(a = a + d, b = b + d)
    is Shape.Rect -> copy(a = a + d, b = b + d)
    is Shape.Circle -> copy(c = c + d)
    is Shape.Arc -> copy(c = c + d)
    is Shape.Poly -> copy(pts = pts.map { it + d })
    is Shape.Point -> copy(p = p + d)
    is Shape.Text -> copy(pos = pos + d)
}

fun Shape.rotatedBy(base: Offset, deg: Float): Shape {
    val rad = deg * DEG2RAD
    val ca = cos(rad)
    val sa = sin(rad)
    fun rp(q: Offset) = rotPt(q, base, ca, sa)
    return when (this) {
        is Shape.Line -> copy(a = rp(a), b = rp(b))
        is Shape.Rect -> {
            val axisAligned = abs(sa) < 1e-6f || abs(ca) < 1e-6f
            if (axisAligned) copy(a = rp(a), b = rp(b)) else Shape.Poly(corners().map { rp(it) }, true, layer)
        }
        is Shape.Circle -> copy(c = rp(c))
        is Shape.Arc -> copy(c = rp(c), start = norm360(start + deg))
        is Shape.Poly -> copy(pts = pts.map { rp(it) })
        is Shape.Point -> copy(p = rp(p))
        is Shape.Text -> copy(pos = rp(pos), rotation = rotation + deg)
    }
}

fun Shape.scaledBy(base: Offset, k: Float): Shape {
    fun sp(q: Offset) = Offset(base.x + (q.x - base.x) * k, base.y + (q.y - base.y) * k)
    return when (this) {
        is Shape.Line -> copy(a = sp(a), b = sp(b))
        is Shape.Rect -> copy(a = sp(a), b = sp(b))
        is Shape.Circle -> copy(c = sp(c), r = r * k)
        is Shape.Arc -> copy(c = sp(c), r = r * k)
        is Shape.Poly -> copy(pts = pts.map { sp(it) })
        is Shape.Point -> copy(p = sp(p))
        is Shape.Text -> copy(pos = sp(pos), height = height * k)
    }
}

/** Tüm noktaları verilen dönüşümden geçirir (koordinat sistemi dönüşümü için). Dörtgen çokgene döner. */
fun Shape.mapPoints(f: (Offset) -> Offset): Shape = when (this) {
    is Shape.Line -> copy(a = f(a), b = f(b))
    is Shape.Rect -> Shape.Poly(corners().map(f), true, layer)
    is Shape.Circle -> copy(c = f(c))
    is Shape.Arc -> copy(c = f(c))
    is Shape.Poly -> copy(pts = pts.map(f))
    is Shape.Point -> copy(p = f(p))
    is Shape.Text -> copy(pos = f(pos))
}

/** minX, minY, maxX, maxY */
fun Shape.bounds(): FloatArray {
    fun of(pts: List<Offset>) = floatArrayOf(
        pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y },
    )
    return when (this) {
        is Shape.Line -> of(listOf(a, b))
        is Shape.Rect -> of(listOf(a, b))
        is Shape.Circle -> floatArrayOf(c.x - r, c.y - r, c.x + r, c.y + r)
        is Shape.Arc -> {
            val pts = arrayListOf(startPt(), endPt())
            for (q in 0..3) if (hasAngle(q * 90f)) pts.add(polar(c, r, q * 90f))
            of(pts)
        }
        is Shape.Poly -> if (pts.isEmpty()) floatArrayOf(0f, 0f, 0f, 0f) else of(pts)
        is Shape.Point -> floatArrayOf(p.x, p.y, p.x, p.y)
        is Shape.Text -> {
            val b = localBox()
            val rad = rotation * DEG2RAD
            val ca = cos(rad)
            val sa = sin(rad)
            val corners = listOf(
                Offset(b[0], b[2]), Offset(b[1], b[2]), Offset(b[1], b[3]), Offset(b[0], b[3]),
            ).map { Offset(pos.x + it.x * ca - it.y * sa, pos.y + it.x * sa + it.y * ca) }
            of(corners)
        }
    }
}

fun Shape.onLayer(l: Int): Shape = when (this) {
    is Shape.Line -> copy(layer = l)
    is Shape.Rect -> copy(layer = l)
    is Shape.Circle -> copy(layer = l)
    is Shape.Arc -> copy(layer = l)
    is Shape.Poly -> copy(layer = l)
    is Shape.Point -> copy(layer = l)
    is Shape.Text -> copy(layer = l)
}

/** Dörtgen ya da çoklu doğruyu çizgilere ayırır; diğer şekiller için null. */
fun Shape.explode(): List<Shape>? = when (this) {
    is Shape.Rect, is Shape.Poly -> lineSegments().map { Shape.Line(it.first, it.second, layer) }
    else -> null
}

// ---- Yakalama --------------------------------------------------------------------------

enum class SnapType(val label: String) {
    End("Uç"), Mid("Orta"), Center("Merkez"), Quadrant("Çeyrek"),
    Node("Nokta"), Intersection("Kesişim"), Nearest("Yakın"), Insert("Ekleme"), Perp("Dik"),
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
    is Shape.Arc -> {
        val out = arrayListOf(c to SnapType.Center, startPt() to SnapType.End, endPt() to SnapType.End, midPt() to SnapType.Mid)
        for (q in 0..3) if (hasAngle(q * 90f)) out.add(polar(c, r, q * 90f) to SnapType.Quadrant)
        out
    }
    is Shape.Poly -> pts.map { it to SnapType.End } +
        segments().map { ((it.first + it.second) / 2f) to SnapType.Mid }
    is Shape.Point -> listOf(p to SnapType.Node)
    is Shape.Text -> listOf(pos to SnapType.Insert)
}

fun Shape.snapPoints(): List<Offset> = snapCandidates().map { it.first }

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
    is Shape.Arc -> {
        if (hasAngle(angleOf(p - c))) {
            abs((p - c).getDistance() - r)
        } else {
            minOf((p - startPt()).getDistance(), (p - endPt()).getDistance())
        }
    }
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

// ---- Alan / çevre --------------------------------------------------------------------------

fun polygonArea(pts: List<Offset>): Double {
    if (pts.size < 3) return 0.0
    val o = pts[0]
    var sum = 0.0
    for (i in pts.indices) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        sum += (a.x - o.x).toDouble() * (b.y - o.y) - (b.x - o.x).toDouble() * (a.y - o.y)
    }
    return abs(sum) / 2.0
}

private fun perimeterOf(pts: List<Offset>, closed: Boolean): Double {
    var sum = 0.0
    for (i in 0 until pts.size - 1) sum += (pts[i + 1] - pts[i]).getDistance().toDouble()
    if (closed && pts.size > 2) sum += (pts.last() - pts.first()).getDistance().toDouble()
    return sum
}

/** Kapalı şekiller için alan; diğerleri için null. */
fun Shape.areaOrNull(): Double? = when (this) {
    is Shape.Rect -> abs((b.x - a.x).toDouble() * (b.y - a.y))
    is Shape.Circle -> Math.PI * r.toDouble() * r
    is Shape.Poly -> if (closed && pts.size > 2) polygonArea(pts) else null
    else -> null
}

fun Shape.perimeterOrNull(): Double? = when (this) {
    is Shape.Rect -> 2.0 * (abs(b.x - a.x) + abs(b.y - a.y))
    is Shape.Circle -> 2.0 * Math.PI * r
    is Shape.Poly -> if (pts.size >= 2) perimeterOf(pts, closed) else null
    else -> null
}

/** Obje Özellikleri penceresinde gösterilen metin. hl/vl: yatay ve düşey eksen adları. */
fun Shape.describe(
    layerName: String,
    ox: Double = 0.0,
    oy: Double = 0.0,
    hl: String = "X",
    vl: String = "Y",
): String = when (this) {
    is Shape.Line -> {
        val d = b - a
        val ang = Math.toDegrees(atan2(d.y.toDouble(), d.x.toDouble())).toFloat()
        "Tür: Çizgi\nKatman: $layerName\nBaşlangıç ($hl, $vl): ${num(a.x + ox)}, ${num(a.y + oy)}\n" +
            "Bitiş ($hl, $vl): ${num(b.x + ox)}, ${num(b.y + oy)}\nUzunluk: ${num(d.getDistance(), 3)}\nAçı: ${num(ang)}°"
    }
    is Shape.Rect -> {
        val w = abs(b.x - a.x)
        val h = abs(b.y - a.y)
        "Tür: Dörtgen\nKatman: $layerName\nGenişlik: ${num(w, 3)}\nYükseklik: ${num(h, 3)}\n" +
            "Alan: ${num(w * h, 3)}\nÇevre: ${num(2 * (w + h), 3)}"
    }
    is Shape.Circle -> {
        val pi = Math.PI.toFloat()
        "Tür: Daire\nKatman: $layerName\nMerkez ($hl, $vl): ${num(c.x + ox)}, ${num(c.y + oy)}\nYarıçap: ${num(r, 3)}\n" +
            "Çevre: ${num(2 * pi * r, 3)}\nAlan: ${num(pi * r * r, 3)}"
    }
    is Shape.Arc -> {
        val rad = sweep * DEG2RAD
        "Tür: Yay\nKatman: $layerName\nMerkez ($hl, $vl): ${num(c.x + ox)}, ${num(c.y + oy)}\nYarıçap: ${num(r, 3)}\n" +
            "Başlangıç açısı: ${num(start)}°\nAçı: ${num(sweep)}°\nYay uzunluğu: ${num(r * rad, 3)}"
    }
    is Shape.Poly -> {
        val per = perimeterOf(pts, closed)
        if (closed) {
            "Tür: Alan\nKatman: $layerName\n" + (if (name.isNotEmpty()) "Alan adı: $name\n" else "") +
                "Nokta sayısı: ${pts.size}\nÇevre: ${num(per, 3)}\n" +
                "Alan: ${num(polygonArea(pts), 3)}"
        } else {
            "Tür: Çoklu doğru\nKatman: $layerName\nNokta sayısı: ${pts.size}\nToplam uzunluk: ${num(per, 3)}"
        }
    }
    is Shape.Point -> buildString {
        append("Tür: Nokta\nKatman: $layerName\n")
        if (no.isNotEmpty()) append("Nokta no: $no\n")
        append("$hl: ${num(p.x + ox, 3)}\n$vl: ${num(p.y + oy, 3)}")
        if (z != null) append("\nKot (Z): ${num(z, 3)}")
    }
    is Shape.Text -> "Tür: Yazı\nKatman: $layerName\nMetin: $text\nKonum ($hl, $vl): ${num(pos.x + ox)}, ${num(pos.y + oy)}\n" +
        "Yükseklik: ${num(height, 3)}\nAçı: ${num(rotation)}°"
}

// ---- Belge -----------------------------------------------------------------------------------

/** Çizim, katmanlar, koordinat sistemi + geri al / yinele geçmişi. Şekil listesi değişmezdir. */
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

    var crs by mutableStateOf(Crs.Default)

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

    /** Adı verilen katmanı bulur, yoksa oluşturur. */
    fun ensureLayer(name: String): Int =
        layers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id ?: addLayer(name)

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

    // ---- Belge değiştirme -------------------------------------------------------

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

    /** Koordinat sistemi dönüşümü gibi tüm belgeyi yenileyen işlemler (geri alınamaz). */
    fun replaceAll(newShapes: List<Shape>, ox: Double, oy: Double, newCrs: Crs) {
        undoStack.clear()
        redoStack.clear()
        originX = ox
        originY = oy
        crs = newCrs
        shapes = newShapes
    }

    /** Çizim boşsa yerel orijini ayarlar. */
    fun setOriginIfEmpty(ox: Double, oy: Double) {
        if (shapes.isEmpty()) {
            originX = ox
            originY = oy
        }
    }

    // ---- Şekiller -----------------------------------------------------------

    fun commit(new: List<Shape>) {
        undoStack.add(shapes)
        redoStack.clear()
        shapes = new
    }

    fun add(s: Shape) = commit(shapes + s)

    fun addAll(list: List<Shape>) = commit(shapes + list)

    fun removeAt(i: Int) = commit(shapes.filterIndexed { idx, _ -> idx != i })

    fun removeAll(indices: Set<Int>) = commit(shapes.filterIndexed { idx, _ -> idx !in indices })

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
