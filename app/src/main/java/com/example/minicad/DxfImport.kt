package com.example.minicad

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlin.math.abs
import kotlin.math.atan2

/** AutoCAD renk indeksi (ACI) 1-7. */
val AciColors: Map<Int, Color> = mapOf(
    1 to Color(0xFFFF5252), 2 to Color(0xFFFFEB3B), 3 to Color(0xFF69F0AE),
    4 to Color(0xFF18FFFF), 5 to Color(0xFF448AFF), 6 to Color(0xFFE040FB), 7 to Color.White,
)

data class DxfImportResult(
    val shapes: List<Shape>,
    val layers: List<Layer>,
    val originX: Double,
    val originY: Double,
    val skipped: Map<String, Int>,
    val bulgeCount: Int,
    val ncz: NczSource? = null,
)

private class Rec(val type: String) {
    val pairs = ArrayList<Pair<Int, String>>()
    fun s(code: Int): String? = pairs.firstOrNull { it.first == code }?.second
    fun d(code: Int): Double? = s(code)?.toDoubleOrNull()
}

/** DXF yazı kodlarını (\\P, \\U+XXXX, MTEXT biçim kodları, %%c vb.) düz metne çevirir. */
private fun cleanDxfText(raw: String): String {
    var s = raw
    s = Regex("""\\U\+([0-9A-Fa-f]{4})""").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }
    s = s.replace("\\P", "\n").replace("\\~", " ")
    s = s.replace("\\\\", "\u0000")
    s = Regex("""\\S([^;]*);""").replace(s) { it.groupValues[1].replace('^', '/').replace('#', '/') }
    s = Regex("""\\[ACFHQTWacfhqtw][^;]*;""").replace(s, "")
    s = Regex("""\\[LlOoKk]""").replace(s, "")
    s = s.replace("{", "").replace("}", "")
    s = s.replace("\u0000", "\\")
    s = s.replace("%%c", "Ø", true).replace("%%d", "°", true).replace("%%p", "±", true)
        .replace("%%u", "", true).replace("%%o", "", true)
    return s.trim('\n', ' ')
}

private fun decode(bytes: ByteArray): String {
    val head = String(bytes, 0, minOf(bytes.size, 22), Charsets.ISO_8859_1)
    if (head.startsWith("AutoCAD Binary DXF")) {
        throw IllegalArgumentException("İkili (binary) DXF desteklenmiyor. Dosyayı ASCII DXF olarak kaydedin.")
    }
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: Exception) {
        // Türkçe CAD dosyaları çoğunlukla Windows-1254 kodlamasındadır.
        String(bytes, Charset.forName("windows-1254"))
    }
}

private fun records(text: String): List<Rec> {
    val lines = text.removePrefix("﻿").split('\n')
    val out = ArrayList<Rec>()
    var cur: Rec? = null
    var i = 0
    while (i + 1 < lines.size) {
        val code = lines[i].trim().toIntOrNull()
        if (code == null) { i += 1; continue }
        val value = lines[i + 1].trim()
        i += 2
        if (code == 0) {
            cur = Rec(value)
            out.add(cur)
        } else {
            cur?.pairs?.add(code to value)
        }
    }
    return out
}

/** HARECAD'in yazdığı genişletilmiş veriden (1001 HARECAD, 1000 ad) alan adını okur. */
private fun xName(r: Rec): String {
    val i = r.pairs.indexOfFirst { it.first == 1001 && it.second == "HARECAD" }
    if (i < 0) return ""
    val v = r.pairs.drop(i + 1).firstOrNull { it.first == 1000 }?.second ?: return ""
    return cleanDxfText(v)
}

/** ASCII DXF okur: LINE, CIRCLE, POINT, ARC, LWPOLYLINE, POLYLINE. Katman adları ve renkleri korunur. */
fun parseDxf(bytes: ByteArray): DxfImportResult {
    val recs = records(decode(bytes))

    val layerColors = HashMap<String, Int>()
    val layerRgb = HashMap<String, Color>()
    val layerLt = HashMap<String, LineType>()
    val layerIds = LinkedHashMap<String, Int>()
    layerIds["0"] = 0
    val shapes = ArrayList<Shape>()
    val skipped = LinkedHashMap<String, Int>()
    var bulges = 0
    var ox = Double.NaN
    var oy = 0.0

    // Float hassasiyeti için büyük (ör. UTM) koordinatlarda yerel orijin kullanılır.
    fun pt(x: Double, y: Double): Offset {
        if (ox.isNaN()) {
            if (abs(x) > 100000.0 || abs(y) > 100000.0) {
                ox = Math.round(x / 1000.0) * 1000.0
                oy = Math.round(y / 1000.0) * 1000.0
            } else {
                ox = 0.0
                oy = 0.0
            }
        }
        return Offset((x - ox).toFloat(), (y - oy).toFloat())
    }

    fun layerId(name: String): Int = layerIds.getOrPut(name) { layerIds.size }

    var section = ""
    var idx = 0
    while (idx < recs.size) {
        val r = recs[idx]
        if (r.type == "SECTION") {
            section = r.s(2) ?: ""
        } else if (r.type == "ENDSEC") {
            section = ""
        } else if (section == "TABLES" && r.type == "LAYER") {
            val n = r.s(2)
            val c = r.s(62)?.toIntOrNull()
            if (n != null && c != null) layerColors[n] = abs(c)
            if (n != null) r.s(6)?.let { layerLt[n] = LineType.fromDxf(it) }
            val rgb = r.s(420)?.toIntOrNull()
            if (n != null && rgb != null) layerRgb[n] = Color(0xFF000000.toInt() or (rgb and 0xFFFFFF))
        } else if (section == "ENTITIES") {
            val layer = layerId(r.s(8) ?: "0")
            when (r.type) {
                "LINE" -> {
                    val x1 = r.d(10); val y1 = r.d(20); val x2 = r.d(11); val y2 = r.d(21)
                    if (x1 != null && y1 != null && x2 != null && y2 != null) {
                        shapes.add(Shape.Line(pt(x1, y1), pt(x2, y2), layer))
                    }
                }
                "CIRCLE" -> {
                    val x = r.d(10); val y = r.d(20); val rad = r.d(40)
                    if (x != null && y != null && rad != null && rad > 0.0) {
                        shapes.add(Shape.Circle(pt(x, y), rad.toFloat(), layer))
                    }
                }
                "POINT" -> {
                    val x = r.d(10); val y = r.d(20)
                    if (x != null && y != null) shapes.add(Shape.Point(pt(x, y), layer, "", r.d(30)?.takeIf { it != 0.0 }))
                }
                "ARC" -> {
                    val x = r.d(10); val y = r.d(20); val rad = r.d(40)
                    if (x != null && y != null && rad != null && rad > 0.0) {
                        val a0 = r.d(50) ?: 0.0
                        val a1 = r.d(51) ?: 360.0
                        var sweep = a1 - a0
                        if (sweep <= 0.0) sweep += 360.0
                        shapes.add(
                            Shape.Arc(pt(x, y), rad.toFloat(), norm360(a0.toFloat()), sweep.toFloat(), layer),
                        )
                    }
                }
                "LWPOLYLINE" -> {
                    val pts = ArrayList<Offset>()
                    var px: Double? = null
                    for ((code, v) in r.pairs) {
                        if (code == 10) {
                            px = v.toDoubleOrNull()
                        } else if (code == 20) {
                            val x = px
                            val y = v.toDoubleOrNull()
                            if (x != null && y != null) pts.add(pt(x, y))
                            px = null
                        } else if (code == 42) {
                            if (abs(v.toDoubleOrNull() ?: 0.0) > 1e-9) bulges++
                        }
                    }
                    val closed = ((r.s(70)?.toIntOrNull() ?: 0) and 1) == 1
                    if (pts.size >= 2) shapes.add(Shape.Poly(pts, closed, layer, if (closed) xName(r) else ""))
                }
                "POLYLINE" -> {
                    val closed = ((r.s(70)?.toIntOrNull() ?: 0) and 1) == 1
                    val pts = ArrayList<Offset>()
                    var j = idx + 1
                    while (j < recs.size && recs[j].type == "VERTEX") {
                        val x = recs[j].d(10)
                        val y = recs[j].d(20)
                        if (x != null && y != null) pts.add(pt(x, y))
                        if (abs(recs[j].d(42) ?: 0.0) > 1e-9) bulges++
                        j++
                    }
                    if (j < recs.size && recs[j].type == "SEQEND") j++
                    idx = j - 1
                    if (pts.size >= 2) shapes.add(Shape.Poly(pts, closed, layer, if (closed) xName(r) else ""))
                }
                "TEXT", "MTEXT" -> {
                    val isM = r.type == "MTEXT"
                    val raw = if (isM) {
                        r.pairs.filter { it.first == 3 }.joinToString("") { it.second } + (r.s(1) ?: "")
                    } else {
                        r.s(1) ?: ""
                    }
                    val txt = cleanDxfText(raw)
                    val x = r.d(10)
                    val y = r.d(20)
                    if (x != null && y != null && txt.isNotBlank()) {
                        val h = (r.d(40) ?: 2.5).toFloat().let { if (it > 0f) it else 2.5f }
                        var rot = (r.d(50) ?: 0.0).toFloat()
                        var ha = 0
                        var va = 0
                        if (isM) {
                            val dx = r.d(11)
                            val dy = r.d(21)
                            if (r.d(50) == null && dx != null && dy != null) {
                                rot = Math.toDegrees(atan2(dy, dx)).toFloat()
                            }
                            val a = (r.s(71)?.toIntOrNull() ?: 1).coerceIn(1, 9)
                            ha = (a - 1) % 3
                            va = 3 - (a - 1) / 3
                        }
                        var px: Double = x
                        var py: Double = y
                        if (!isM) {
                            val h72 = r.s(72)?.toIntOrNull() ?: 0
                            val h73 = r.s(73)?.toIntOrNull() ?: 0
                            if (h72 != 0 || h73 != 0) {
                                if (h72 == 3 || h72 == 5) {
                                    ha = 0
                                    va = 0
                                } else {
                                    ha = if (h72 == 4) 1 else h72.coerceIn(0, 2)
                                    va = if (h72 == 4) 2 else h73.coerceIn(0, 3)
                                    val ax = r.d(11)
                                    val ay = r.d(21)
                                    if (ax != null && ay != null) { px = ax; py = ay }
                                }
                            }
                        }
                        shapes.add(Shape.Text(pt(px, py), txt, h, rot, ha, va, layer))
                    }
                }
                else -> skipped[r.type] = (skipped[r.type] ?: 0) + 1
            }
        }
        idx++
    }

    val layers = layerIds.map { (name, id) ->
        val color = layerRgb[name] ?: layerColors[name]?.let { AciColors[it] } ?: Color.White
        Layer(id, name, color, lineType = layerLt[name] ?: LineType.Continuous)
    }
    return DxfImportResult(
        shapes = shapes,
        layers = layers,
        originX = if (ox.isNaN()) 0.0 else ox,
        originY = oy,
        skipped = skipped,
        bulgeCount = bulges,
    )
}
