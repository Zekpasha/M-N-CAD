package com.example.minicad

import androidx.compose.ui.geometry.Offset
import java.util.Locale

private fun dxfNum(v: Float): String = String.format(Locale.US, "%.4f", v)

private fun StringBuilder.pair(code: Int, value: String) {
    append(code).append('\n').append(value).append('\n')
}

/** DXF katman adları ASCII olmalı: Türkçe harfleri dönüştür, geri kalanı '_' yap. */
private fun dxfName(s: String): String {
    val map = mapOf(
        'ç' to 'c', 'Ç' to 'C', 'ğ' to 'g', 'Ğ' to 'G', 'ı' to 'i', 'İ' to 'I',
        'ö' to 'o', 'Ö' to 'O', 'ş' to 's', 'Ş' to 'S', 'ü' to 'u', 'Ü' to 'U',
    )
    val sb = StringBuilder()
    for (ch in s) {
        val c = map[ch] ?: ch
        val ok = (c.isLetterOrDigit() && c.code < 128) || c == '_' || c == '-'
        sb.append(if (ok) c else '_')
    }
    return sb.toString().ifEmpty { "0" }
}

private fun StringBuilder.line(layer: String, a: Offset, b: Offset) {
    pair(0, "LINE"); pair(8, layer)
    pair(10, dxfNum(a.x)); pair(20, dxfNum(a.y)); pair(30, "0.0")
    pair(11, dxfNum(b.x)); pair(21, dxfNum(b.y)); pair(31, "0.0")
}

/** Basit ASCII DXF (ENTITIES bölümü): LINE, CIRCLE, POINT. Katman adları korunur. */
fun CadDocument.toDxf(): String {
    val sb = StringBuilder()
    sb.pair(0, "SECTION"); sb.pair(2, "ENTITIES")
    for (s in shapes) {
        val layer = dxfName(layer(s.layer).name)
        when (s) {
            is Shape.Line -> sb.line(layer, s.a, s.b)
            is Shape.Rect -> {
                val c = s.corners()
                for (i in 0 until 4) sb.line(layer, c[i], c[(i + 1) % 4])
            }
            is Shape.Circle -> {
                sb.pair(0, "CIRCLE"); sb.pair(8, layer)
                sb.pair(10, dxfNum(s.c.x)); sb.pair(20, dxfNum(s.c.y)); sb.pair(30, "0.0")
                sb.pair(40, dxfNum(s.r))
            }
            is Shape.Poly -> {
                for (i in 0 until s.pts.size - 1) sb.line(layer, s.pts[i], s.pts[i + 1])
                if (s.closed && s.pts.size > 2) sb.line(layer, s.pts.last(), s.pts.first())
            }
            is Shape.Point -> {
                sb.pair(0, "POINT"); sb.pair(8, layer)
                sb.pair(10, dxfNum(s.p.x)); sb.pair(20, dxfNum(s.p.y)); sb.pair(30, "0.0")
            }
        }
    }
    sb.pair(0, "ENDSEC"); sb.pair(0, "EOF")
    return sb.toString()
}
