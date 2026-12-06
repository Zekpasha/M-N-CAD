package com.example.minicad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

/** Tüm koordinatlar "dünya" uzayında (mm), Y yukarı doğru. */
sealed interface Shape {
    data class Line(val a: Offset, val b: Offset) : Shape
    data class Rect(val a: Offset, val b: Offset) : Shape
    data class Circle(val c: Offset, val r: Float) : Shape
    data class Poly(val pts: List<Offset>) : Shape
}

enum class Tool(val label: String, val key: String) {
    Select("Seç", "V"),
    Line("Çizgi", "L"),
    Rect("Dikdörtgen", "R"),
    Circle("Daire", "C"),
    Poly("Polyline", "P"),
}

fun Shape.Rect.corners(): List<Offset> =
    listOf(Offset(a.x, a.y), Offset(b.x, a.y), Offset(b.x, b.y), Offset(a.x, b.y))

/** Nesne yakalama (snap) noktaları: uç, orta, köşe, merkez, çeyrek noktalar. */
fun Shape.snapPoints(): List<Offset> = when (this) {
    is Shape.Line -> listOf(a, b, (a + b) / 2f)
    is Shape.Rect -> corners()
    is Shape.Circle -> listOf(
        c, Offset(c.x + r, c.y), Offset(c.x - r, c.y), Offset(c.x, c.y + r), Offset(c.x, c.y - r),
    )
    is Shape.Poly -> pts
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
    is Shape.Poly -> if (pts.size < 2) Float.MAX_VALUE
    else (0 until pts.size - 1).minOf { distToSegment(p, pts[it], pts[it + 1]) }
}

/** Çizim + geri al / yinele geçmişi. Şekil listesi değişmezdir (immutable), her işlem yeni liste üretir. */
class CadDocument {
    var shapes by mutableStateOf<List<Shape>>(emptyList())
        private set

    private val undoStack = mutableStateListOf<List<Shape>>()
    private val redoStack = mutableStateListOf<List<Shape>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun commit(new: List<Shape>) {
        undoStack.add(shapes)
        redoStack.clear()
        shapes = new
    }

    fun add(s: Shape) = commit(shapes + s)

    fun removeAt(i: Int) = commit(shapes.filterIndexed { idx, _ -> idx != i })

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
