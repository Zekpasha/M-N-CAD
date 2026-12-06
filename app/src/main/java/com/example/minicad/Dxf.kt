package com.example.minicad

import java.util.Locale

private fun fmt(v: Float): String = String.format(Locale.US, "%.4f", v)

private fun StringBuilder.pair(code: Int, value: String) {
    append(code).append('\n').append(value).append('\n')
}

private fun StringBuilder.line(a: androidx.compose.ui.geometry.Offset, b: androidx.compose.ui.geometry.Offset) {
    pair(0, "LINE"); pair(8, "0")
    pair(10, fmt(a.x)); pair(20, fmt(a.y)); pair(30, "0.0")
    pair(11, fmt(b.x)); pair(21, fmt(b.y)); pair(31, "0.0")
}

/** Basit ASCII DXF (ENTITIES bölümü): LINE ve CIRCLE. AutoCAD, LibreCAD, QCAD vb. açar. */
fun CadDocument.toDxf(): String {
    val sb = StringBuilder()
    sb.pair(0, "SECTION"); sb.pair(2, "ENTITIES")
    for (s in shapes) {
        when (s) {
            is Shape.Line -> sb.line(s.a, s.b)
            is Shape.Rect -> {
                val c = s.corners()
                for (i in 0 until 4) sb.line(c[i], c[(i + 1) % 4])
            }
            is Shape.Circle -> {
                sb.pair(0, "CIRCLE"); sb.pair(8, "0")
                sb.pair(10, fmt(s.c.x)); sb.pair(20, fmt(s.c.y)); sb.pair(30, "0.0")
                sb.pair(40, fmt(s.r))
            }
            is Shape.Poly -> for (i in 0 until s.pts.size - 1) sb.line(s.pts[i], s.pts[i + 1])
        }
    }
    sb.pair(0, "ENDSEC"); sb.pair(0, "EOF")
    return sb.toString()
}
