package com.example.minicad

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.sqrt

fun Shape.translate(d: Offset): Shape = movedBy(d)

/** İki doğru parçasının kesişimi (yoksa null). */
fun segIntersect(a1: Offset, a2: Offset, b1: Offset, b2: Offset): Offset? {
    val d1x = a2.x - a1.x
    val d1y = a2.y - a1.y
    val d2x = b2.x - b1.x
    val d2y = b2.y - b1.y
    val den = d1x * d2y - d1y * d2x
    if (abs(den) < 1e-9f) return null
    val wx = b1.x - a1.x
    val wy = b1.y - a1.y
    val t = (wx * d2y - wy * d2x) / den
    val u = (wx * d1y - wy * d1x) / den
    if (t < 0f || t > 1f || u < 0f || u > 1f) return null
    return Offset(a1.x + t * d1x, a1.y + t * d1y)
}

fun nearestOnSegment(p: Offset, a: Offset, b: Offset): Offset {
    val abx = b.x - a.x
    val aby = b.y - a.y
    val len2 = abx * abx + aby * aby
    if (len2 == 0f) return a
    val t = (((p.x - a.x) * abx + (p.y - a.y) * aby) / len2).coerceIn(0f, 1f)
    return Offset(a.x + abx * t, a.y + aby * t)
}

/** Şekil üzerinde p'ye en yakın nokta ("Yakın" yakalaması). */
fun Shape.nearestPoint(p: Offset): Offset? = when (this) {
    is Shape.Circle -> {
        val v = p - c
        val d = v.getDistance()
        if (d < 1e-6f) null else Offset(c.x + v.x / d * r, c.y + v.y / d * r)
    }
    is Shape.Arc -> {
        val v = p - c
        val d = v.getDistance()
        if (d < 1e-6f || !hasAngle(angleOf(v))) null else Offset(c.x + v.x / d * r, c.y + v.y / d * r)
    }
    is Shape.Point -> this.p
    is Shape.Text -> null
    else -> lineSegments().minByOrNull { distToSegment(p, it.first, it.second) }
        ?.let { nearestOnSegment(p, it.first, it.second) }
}

/** from noktasından şekle inen dikmenin ayağı ("Dik" yakalaması). */
fun Shape.perpFoot(from: Offset): Offset? = when (this) {
    is Shape.Circle -> nearestPoint(from)
    is Shape.Arc -> nearestPoint(from)
    is Shape.Point, is Shape.Text -> null
    else -> {
        var best: Offset? = null
        var bd = Float.MAX_VALUE
        for ((a, b) in lineSegments()) {
            val abx = b.x - a.x
            val aby = b.y - a.y
            val len2 = abx * abx + aby * aby
            if (len2 == 0f) continue
            val t = ((from.x - a.x) * abx + (from.y - a.y) * aby) / len2
            if (t < 0f || t > 1f) continue
            val f = Offset(a.x + abx * t, a.y + aby * t)
            val d = (f - from).getDistance()
            if (d < bd) { bd = d; best = f }
        }
        best
    }
}

/** Sonsuz doğru (a→b) ile şeklin kesişimlerinin doğru üzerindeki t parametreleri (p = a + t*(b-a)). */
fun lineParams(a: Offset, b: Offset, o: Shape): List<Float> {
    val out = ArrayList<Float>()
    val dx = b.x - a.x
    val dy = b.y - a.y
    when (o) {
        is Shape.Circle, is Shape.Arc -> {
            val c: Offset
            val r: Float
            if (o is Shape.Circle) { c = o.c; r = o.r } else if (o is Shape.Arc) { c = o.c; r = o.r } else return out
            val fx = a.x - c.x
            val fy = a.y - c.y
            val qa = dx * dx + dy * dy
            val qb = 2f * (dx * fx + dy * fy)
            val qc = fx * fx + fy * fy - r * r
            val disc = qb * qb - 4f * qa * qc
            if (qa < 1e-12f || disc < 0f) return out
            val sq = sqrt(disc)
            for (t in listOf((-qb - sq) / (2f * qa), (-qb + sq) / (2f * qa))) {
                val pt = Offset(a.x + dx * t, a.y + dy * t)
                if (o is Shape.Arc && !o.hasAngle(angleOf(pt - c))) continue
                out.add(t)
            }
        }
        else -> for ((p, q) in o.lineSegments()) {
            val ex = q.x - p.x
            val ey = q.y - p.y
            val den = dx * ey - dy * ex
            if (abs(den) < 1e-9f) continue
            val wx = p.x - a.x
            val wy = p.y - a.y
            val t = (wx * ey - wy * ex) / den
            val u = (wx * dy - wy * dx) / den
            if (u in 0f..1f) out.add(t)
        }
    }
    return out
}

private fun lineLine(p1: Offset, d1: Offset, p2: Offset, d2: Offset): Offset? {
    val den = d1.x * d2.y - d1.y * d2.x
    if (abs(den) < 1e-9f) return null
    val wx = p2.x - p1.x
    val wy = p2.y - p1.y
    val t = (wx * d2.y - wy * d2.x) / den
    return Offset(p1.x + d1.x * t, p1.y + d1.y * t)
}

private fun unitLeft(a: Offset, b: Offset): Offset? {
    val d = b - a
    val len = d.getDistance()
    if (len < 1e-9f) return null
    return Offset(-d.y / len, d.x / len)
}

/** Paralel (offset): side noktasının bulunduğu tarafa dist kadar kaydırılmış kopya. */
fun offsetShape(s: Shape, dist: Float, side: Offset): Shape? {
    if (dist <= 0f) return null
    return when (s) {
        is Shape.Line -> {
            val n = unitLeft(s.a, s.b) ?: return null
            val sg = if ((side.x - s.a.x) * n.x + (side.y - s.a.y) * n.y >= 0f) 1f else -1f
            val d = n * (sg * dist)
            s.copy(a = s.a + d, b = s.b + d)
        }
        is Shape.Circle -> {
            val inside = (side - s.c).getDistance() < s.r
            val nr = if (inside) s.r - dist else s.r + dist
            if (nr <= 0f) null else s.copy(r = nr)
        }
        is Shape.Arc -> {
            val inside = (side - s.c).getDistance() < s.r
            val nr = if (inside) s.r - dist else s.r + dist
            if (nr <= 0f) null else s.copy(r = nr)
        }
        is Shape.Rect -> {
            val x0 = minOf(s.a.x, s.b.x)
            val x1 = maxOf(s.a.x, s.b.x)
            val y0 = minOf(s.a.y, s.b.y)
            val y1 = maxOf(s.a.y, s.b.y)
            val inside = side.x in x0..x1 && side.y in y0..y1
            val k = if (inside) -dist else dist
            if (x1 - x0 + 2f * k <= 0f || y1 - y0 + 2f * k <= 0f) null
            else Shape.Rect(Offset(x0 - k, y0 - k), Offset(x1 + k, y1 + k), s.layer)
        }
        is Shape.Poly -> offsetPoly(s, dist, side)
        else -> null
    }
}

private fun offsetPoly(s: Shape.Poly, dist: Float, side: Offset): Shape? {
    val pts = s.pts
    val n = pts.size
    if (n < 2) return null
    val closed = s.closed && n > 2
    val segCount = if (closed) n else n - 1
    fun sa(i: Int) = pts[i]
    fun sb(i: Int) = pts[(i + 1) % n]
    // En yakın kenara göre taraf
    var bi = 0
    var bd = Float.MAX_VALUE
    for (i in 0 until segCount) {
        val d = distToSegment(side, sa(i), sb(i))
        if (d < bd) { bd = d; bi = i }
    }
    val n0 = unitLeft(sa(bi), sb(bi)) ?: return null
    val sg = if ((side.x - sa(bi).x) * n0.x + (side.y - sa(bi).y) * n0.y >= 0f) 1f else -1f
    val sh = ArrayList<Pair<Offset, Offset>>() // kaydırılmış kenar: başlangıç, yön
    for (i in 0 until segCount) {
        val nn = unitLeft(sa(i), sb(i)) ?: return null
        val d = nn * (sg * dist)
        sh.add((sa(i) + d) to (sb(i) - sa(i)))
    }
    val out = ArrayList<Offset>()
    if (closed) {
        for (i in 0 until n) {
            val prev = sh[(i - 1 + n) % n]
            val cur = sh[i]
            out.add(lineLine(prev.first, prev.second, cur.first, cur.second) ?: cur.first)
        }
    } else {
        out.add(sh[0].first)
        for (i in 1 until n - 1) {
            val prev = sh[i - 1]
            val cur = sh[i]
            out.add(lineLine(prev.first, prev.second, cur.first, cur.second) ?: cur.first)
        }
        out.add(sh[segCount - 1].first + sh[segCount - 1].second)
    }
    return Shape.Poly(out, closed, s.layer)
}

/** Çizgiyi tc (tıklanan parametre) etrafında en yakın kesişimlere kadar keser. */
fun trimLine(line: Shape.Line, tc: Float, others: List<Shape>): List<Shape>? {
    val hits = ArrayList<Float>()
    for (o in others) for (t in lineParams(line.a, line.b, o)) if (t > 1e-4f && t < 1f - 1e-4f) hits.add(t)
    if (hits.isEmpty()) return null
    val lo = hits.filter { it <= tc }.maxOrNull()
    val hi = hits.filter { it > tc }.minOrNull()
    val d = line.b - line.a
    val res = ArrayList<Shape>()
    if (lo != null) res.add(Shape.Line(line.a, line.a + d * lo, line.layer))
    if (hi != null) res.add(Shape.Line(line.a + d * hi, line.b, line.layer))
    return res
}

/** Çizginin tıklanan ucunu ilk kesişen nesneye kadar uzatır. */
fun extendLine(line: Shape.Line, tc: Float, others: List<Shape>): Shape.Line? {
    val d = line.b - line.a
    val atEnd = tc >= 0.5f
    val ts = ArrayList<Float>()
    for (o in others) for (t in lineParams(line.a, line.b, o)) {
        if (atEnd && t > 1f + 1e-4f) ts.add(t)
        if (!atEnd && t < -1e-4f) ts.add(t)
    }
    if (ts.isEmpty()) return null
    return if (atEnd) line.copy(b = line.a + d * ts.min()) else line.copy(a = line.a + d * ts.max())
}

/** Doğru (a→b) üzerinde p'nin izdüşüm parametresi. */
fun paramOn(a: Offset, b: Offset, p: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len2 = dx * dx + dy * dy
    return if (len2 == 0f) 0f else ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2
}
