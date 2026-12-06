package com.example.minicad

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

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
)

private class Rec(val type: String) {
    val pairs = ArrayList<Pair<Int, String>>()
    fun s(code: Int): String? = pairs.firstOrNull { it.first == code }?.second
    fun d(code: Int): Double? = s(code)?.toDoubleOrNull()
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

/** ASCII DXF okur: LINE, CIRCLE, POINT, ARC, LWPOLYLINE, POLYLINE. Katman adları ve renkleri korunur. */
fun parseDxf(bytes: ByteArray): DxfImportResult {
    val recs = records(decode(bytes))

    val layerColors = HashMap<String, Int>()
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
                    if (x != null && y != null) shapes.add(Shape.Point(pt(x, y), layer))
                }
                "ARC" -> {
                    val x = r.d(10); val y = r.d(20); val rad = r.d(40)
                    if (x != null && y != null && rad != null && rad > 0.0) {
                        val a0 = r.d(50) ?: 0.0
                        val a1 = r.d(51) ?: 360.0
                        var sweep = a1 - a0
                        if (sweep <= 0.0) sweep += 360.0
                        val n = ceil(sweep / 5.0).toInt().coerceAtLeast(2)
                        val pts = (0..n).map { k ->
                            val a = Math.toRadians(a0 + sweep * k / n)
                            pt(x + rad * cos(a), y + rad * sin(a))
                        }
                        shapes.add(Shape.Poly(pts, false, layer))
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
                    if (pts.size >= 2) shapes.add(Shape.Poly(pts, closed, layer))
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
                    if (pts.size >= 2) shapes.add(Shape.Poly(pts, closed, layer))
                }
                else -> skipped[r.type] = (skipped[r.type] ?: 0) + 1
            }
        }
        idx++
    }

    val layers = layerIds.map { (name, id) ->
        val color = layerColors[name]?.let { AciColors[it] } ?: Color.White
        Layer(id, name, color)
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
