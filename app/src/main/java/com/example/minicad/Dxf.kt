package com.example.minicad

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.util.Locale

private fun dxfNum(v: Double): String = String.format(Locale.US, "%.4f", v)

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

/** Katman rengine en yakın ACI (1-7) rengi. */
private fun aciOf(c: Color): Int =
    AciColors.entries.minByOrNull { (_, v) ->
        val dr = v.red - c.red
        val dg = v.green - c.green
        val db = v.blue - c.blue
        dr * dr + dg * dg + db * db
    }?.key ?: 7

/** ASCII olmayan karakterleri DXF'in \U+XXXX gösterimine çevirir. */
private fun dxfText(t: String): String {
    val sb = StringBuilder()
    for (ch in t) {
        if (ch.code < 128) sb.append(ch) else sb.append("\\U+").append(String.format("%04X", ch.code))
    }
    return sb.toString()
}

private fun StringBuilder.line(layer: String, a: Offset, b: Offset, ox: Double, oy: Double) {
    pair(0, "LINE"); pair(8, layer)
    pair(10, dxfNum(a.x + ox)); pair(20, dxfNum(a.y + oy)); pair(30, "0.0")
    pair(11, dxfNum(b.x + ox)); pair(21, dxfNum(b.y + oy)); pair(31, "0.0")
}

/** ASCII DXF: katman tablosu + LINE, CIRCLE, ARC, POINT (kot Z ile), TEXT/MTEXT. Gerçek koordinatlar (yerel orijin eklenmiş) yazılır. */
fun CadDocument.toDxf(): String {
    val ox = originX
    val oy = originY
    val sb = StringBuilder()

    sb.pair(0, "SECTION"); sb.pair(2, "TABLES")
    sb.pair(0, "TABLE"); sb.pair(2, "APPID"); sb.pair(70, "1")
    sb.pair(0, "APPID"); sb.pair(2, "HARECAD"); sb.pair(70, "0")
    sb.pair(0, "ENDTAB")
    sb.pair(0, "TABLE"); sb.pair(2, "LTYPE"); sb.pair(70, LineType.entries.size.toString())
    for (lt in LineType.entries) {
        sb.pair(0, "LTYPE"); sb.pair(2, lt.dxf); sb.pair(70, "0"); sb.pair(3, lt.label)
        sb.pair(72, "65"); sb.pair(73, lt.ltype.size.toString())
        sb.pair(40, dxfNum(lt.ltype.sumOf { Math.abs(it) }))
        for (e in lt.ltype) sb.pair(49, dxfNum(e))
    }
    sb.pair(0, "ENDTAB")
    sb.pair(0, "TABLE"); sb.pair(2, "LAYER"); sb.pair(70, layers.size.toString())
    for (l in layers) {
        sb.pair(0, "LAYER"); sb.pair(2, dxfName(l.name)); sb.pair(70, "0")
        sb.pair(62, aciOf(l.color).toString())
        // Gerçek RGB rengi (AutoCAD true color, 0xRRGGBB onluk)
        sb.pair(420, ((Math.round(l.color.red * 255f) shl 16) or (Math.round(l.color.green * 255f) shl 8) or Math.round(l.color.blue * 255f)).toString())
        sb.pair(6, l.lineType.dxf)
    }
    sb.pair(0, "ENDTAB"); sb.pair(0, "ENDSEC")

    sb.pair(0, "SECTION"); sb.pair(2, "ENTITIES")
    for (s in shapes) {
        val layer = dxfName(layer(s.layer).name)
        when (s) {
            is Shape.Line -> sb.line(layer, s.a, s.b, ox, oy)
            is Shape.Rect -> {
                val c = s.corners()
                for (i in 0 until 4) sb.line(layer, c[i], c[(i + 1) % 4], ox, oy)
            }
            is Shape.Circle -> {
                sb.pair(0, "CIRCLE"); sb.pair(8, layer)
                sb.pair(10, dxfNum(s.c.x + ox)); sb.pair(20, dxfNum(s.c.y + oy)); sb.pair(30, "0.0")
                sb.pair(40, dxfNum(s.r.toDouble()))
            }
            is Shape.Arc -> {
                sb.pair(0, "ARC"); sb.pair(8, layer)
                sb.pair(10, dxfNum(s.c.x + ox)); sb.pair(20, dxfNum(s.c.y + oy)); sb.pair(30, "0.0")
                sb.pair(40, dxfNum(s.r.toDouble()))
                sb.pair(50, dxfNum(norm360(s.start).toDouble()))
                sb.pair(51, dxfNum(norm360(s.start + s.sweep).toDouble()))
            }
            is Shape.Poly -> {
                if (s.pts.size < 2) {
                    // atla
                } else {
                    sb.pair(0, "POLYLINE"); sb.pair(8, layer); sb.pair(66, "1")
                    sb.pair(10, "0.0"); sb.pair(20, "0.0"); sb.pair(30, "0.0")
                    sb.pair(70, if (s.closed && s.pts.size > 2) "1" else "0")
                    if (s.name.isNotEmpty()) { sb.pair(1001, "HARECAD"); sb.pair(1000, dxfText(s.name)) }
                    for (p in s.pts) {
                        sb.pair(0, "VERTEX"); sb.pair(8, layer)
                        sb.pair(10, dxfNum(p.x + ox)); sb.pair(20, dxfNum(p.y + oy)); sb.pair(30, "0.0")
                    }
                    sb.pair(0, "SEQEND"); sb.pair(8, layer)
                }
            }
            is Shape.Text -> {
                val x = dxfNum(s.pos.x + ox)
                val y = dxfNum(s.pos.y + oy)
                if (s.text.contains('\n')) {
                    sb.pair(0, "MTEXT"); sb.pair(8, layer)
                    sb.pair(10, x); sb.pair(20, y); sb.pair(30, "0.0")
                    sb.pair(40, dxfNum(s.height.toDouble()))
                    val row = when (s.vAlign) { 3 -> 0; 2 -> 1; else -> 2 }
                    sb.pair(71, (row * 3 + s.hAlign.coerceIn(0, 2) + 1).toString())
                    sb.pair(1, s.text.split('\n').joinToString("\\P") { dxfText(it) })
                    sb.pair(50, dxfNum(s.rotation.toDouble()))
                } else {
                    sb.pair(0, "TEXT"); sb.pair(8, layer)
                    sb.pair(10, x); sb.pair(20, y); sb.pair(30, "0.0")
                    sb.pair(40, dxfNum(s.height.toDouble()))
                    sb.pair(1, dxfText(s.text))
                    sb.pair(50, dxfNum(s.rotation.toDouble()))
                    if (s.hAlign != 0 || s.vAlign != 0) {
                        sb.pair(72, s.hAlign.toString())
                        sb.pair(11, x); sb.pair(21, y); sb.pair(31, "0.0")
                        sb.pair(73, s.vAlign.toString())
                    }
                }
            }
            is Shape.Point -> {
                sb.pair(0, "POINT"); sb.pair(8, layer)
                sb.pair(10, dxfNum(s.p.x + ox)); sb.pair(20, dxfNum(s.p.y + oy)); sb.pair(30, dxfNum(s.z ?: 0.0))
            }
        }
    }
    sb.pair(0, "ENDSEC"); sb.pair(0, "EOF")
    return sb.toString()
}
