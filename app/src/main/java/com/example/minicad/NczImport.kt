package com.example.minicad

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import kotlin.math.abs

/**
 * Netcad NCZ dosyası okuyucusu (YALNIZCA OKUMA).
 *
 * Biçim, örnek bir NCZ ile DXF karşılığı karşılaştırılarak çözüldü; resmi bir belge yoktur.
 * Okunanlar: doğru (kind 2), çoklu doğru (7), yazı (5), nokta (1) ve katman tablosu.
 * Diğer nesne türleri atlanır ve rapora yazılır. Koordinatlar dosyada (Kuzey, Doğu) sırasındadır.
 */
private const val NCZ_ENTITY_A = 0x15
private const val NCZ_ENTITY_B = 0x16

private val NczColors: Map<Int, Color> = mapOf(
    1 to Color(0xFFFF5252), 2 to Color(0xFFFFEB3B), 3 to Color(0xFF69F0AE),
    4 to Color(0xFF18FFFF), 5 to Color(0xFF448AFF), 6 to Color(0xFFE040FB), 7 to Color.White,
    8 to Color(0xFF9E9E9E), 9 to Color(0xFFBDBDBD), 10 to Color(0xFFFF8A65), 11 to Color(0xFFFFB74D),
    12 to Color(0xFFAED581), 13 to Color(0xFF4DD0E1), 14 to Color(0xFF9FA8DA), 15 to Color(0xFFF48FB1),
)

/**
 * NCZ'den okunan, NCZ olarak yazarken şablon olarak kullanılan bilgiler (DENEYSEL).
 * raw: içe aktarılan her nesnenin özgün kayıt baytları (nesne değişmediyse aynen geri yazılır).
 */
class NczSource(
    val header: ByteArray,
    val raw: java.util.IdentityHashMap<Shape, ByteArray>,
    val keep: List<ByteArray>,
    val tmplLine: ByteArray?,
    val tmplText: ByteArray?,
    val tmplPoint: ByteArray?,
    val layerCount: Int,
)

private fun parseNczLayers(b: ByteBuffer, size: Int, raw: ByteArray): List<Layer> {
    val cp = Charset.forName("windows-1254")
    val key = "NC_DEFAULT".toByteArray(Charsets.US_ASCII)
    var at = -1
    var i = 0
    while (i + key.size < size && i < size - 1) {
        var ok = true
        for (k in key.indices) if (raw[i + k] != key[k]) { ok = false; break }
        if (ok) { at = i; break }
        i++
    }
    val layers = ArrayList<Layer>()
    layers.add(Layer(0, "NC_DEFAULT", Color.White))
    if (at < 0) return layers
    // Sonraki kayıtlar: [uzunluk][ad (20 bayt)] ve adın önünde 8 bayt öznitelik (ilki renk).
    var pos = at + 28
    var id = 1
    while (pos + 29 <= size && id < 255) {
        val n = raw[pos].toInt() and 0xFF
        if (n == 0 || n > 20) break
        var printable = true
        for (k in 1..n) if ((raw[pos + k].toInt() and 0xFF) < 32) { printable = false; break }
        if (!printable) break
        val name = String(raw, pos + 1, n, cp)
        val color = NczColors[raw[pos - 8].toInt() and 0xFF] ?: Color.White
        layers.add(Layer(id, name, color))
        id++
        pos += 29
    }
    return layers
}

fun parseNcz(bytes: ByteArray): DxfImportResult {
    val size = bytes.size
    if (size < 64) throw IllegalArgumentException("Dosya çok küçük, NCZ değil.")
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val start = b.getInt(45).toLong() and 0xFFFFFFFFL
    if (start < 50 || start >= size - 5) {
        throw IllegalArgumentException("NCZ biçimi tanınmadı (nesne bölümü bulunamadı).")
    }
    val cp = Charset.forName("windows-1254")

    var ox = Double.NaN
    var oy = 0.0
    fun pt(east: Double, north: Double): Offset {
        if (ox.isNaN()) {
            if (abs(east) > 100000.0 || abs(north) > 100000.0) {
                ox = Math.round(east / 1000.0) * 1000.0
                oy = Math.round(north / 1000.0) * 1000.0
            } else {
                ox = 0.0
                oy = 0.0
            }
        }
        return Offset((east - ox).toFloat(), (north - oy).toFloat())
    }

    val shapes = ArrayList<Shape>()
    val skipped = LinkedHashMap<String, Int>()
    val usedLayers = HashSet<Int>()
    val seenLines = HashSet<String>()
    var pos = start.toInt()
    var records = 0
    val raw = java.util.IdentityHashMap<Shape, ByteArray>()
    val keep = ArrayList<ByteArray>()
    var tmplLine: ByteArray? = null
    var tmplText: ByteArray? = null
    var tmplPoint: ByteArray? = null

    while (pos + 5 <= size) {
        val t = bytes[pos].toInt() and 0xFF
        val len = b.getInt(pos + 1)
        if (len < 0 || pos.toLong() + 5L + len.toLong() > size.toLong()) break
        val p = pos + 5
        records++
        if ((t == NCZ_ENTITY_A || t == NCZ_ENTITY_B) && len >= 4) {
            val kind = bytes[p + 1].toInt() and 0xFF
            val layer = bytes[p + 2].toInt() and 0xFF
            var added = true
            var keepRaw = false
            when {
                kind == 2 && len >= 77 -> {
                    val n1 = b.getDouble(p + 45); val e1 = b.getDouble(p + 53)
                    val n2 = b.getDouble(p + 61); val e2 = b.getDouble(p + 69)
                    val key = "$layer:$n1:$e1:$n2:$e2"
                    if (seenLines.add(key)) {
                        shapes.add(Shape.Line(pt(e1, n1), pt(e2, n2), layer))
                        if (tmplLine == null && len == 101) tmplLine = bytes.copyOfRange(p, p + len)
                    } else {
                        added = false
                    }
                }
                kind == 7 && t == NCZ_ENTITY_A && len >= 156 && (len - 108) % 24 == 0 -> {
                    val cnt = (len - 108) / 24
                    val pts = ArrayList<Offset>(cnt)
                    for (i in 0 until cnt) {
                        val o = p + 108 + 24 * i
                        pts.add(pt(b.getDouble(o + 8), b.getDouble(o)))
                    }
                    var closed = false
                    if (pts.size >= 4 && pts.first() == pts.last()) {
                        pts.removeAt(pts.size - 1)
                        closed = true
                    }
                    shapes.add(Shape.Poly(pts, closed, layer))
                }
                kind == 5 && len >= 93 -> {
                    val sl = bytes[p + 92].toInt() and 0xFF
                    if (p + 93 + sl <= size) {
                        val txt = String(bytes, p + 93, sl, cp).trim()
                        val n0 = b.getDouble(p + 3); val e0 = b.getDouble(p + 11)
                        val minN = b.getDouble(p + 45); val minE = b.getDouble(p + 53)
                        val maxN = b.getDouble(p + 61); val maxE = b.getDouble(p + 69)
                        val a = b.getDouble(p + 77)
                        val rotRad = b.getFloat(p + 85)
                        val rot = norm360(Math.toDegrees(rotRad.toDouble()).toFloat())
                        val r180 = rot % 180f
                        var h = when {
                            r180 < 1f || r180 > 179f -> maxN - minN
                            abs(r180 - 90f) < 1f -> maxE - minE
                            a > 0.05 && a <= 50.0 -> a
                            else -> minOf(maxN - minN, maxE - minE)
                        }
                        if (!(h > 0.0) || h > 1000.0) h = 2.5
                        if (txt.isNotEmpty()) {
                            shapes.add(Shape.Text(pt(e0, n0), txt, h.toFloat(), rot, 0, 0, layer))
                            if (tmplText == null) tmplText = bytes.copyOfRange(p, p + 93)
                        } else {
                            added = false
                        }
                    } else {
                        added = false
                    }
                }
                kind == 1 && len >= 98 -> {
                    val n = bytes[p + 81].toInt() and 0xFF
                    val label = if (82 + n <= len) String(bytes, p + 82, n, cp) else ""
                    val n0 = b.getDouble(p + 3); val e0 = b.getDouble(p + 11)
                    shapes.add(Shape.Point(pt(e0, n0), layer, label, null))
                    if (tmplPoint == null && len == 104) tmplPoint = bytes.copyOfRange(p, p + len)
                }
                else -> {
                    added = false
                    keepRaw = true
                    val k = "NCZ tür $kind"
                    skipped[k] = (skipped[k] ?: 0) + 1
                }
            }
            if (added) {
                usedLayers.add(layer)
                raw[shapes[shapes.size - 1]] = bytes.copyOfRange(pos, pos + 5 + len)
            } else if (keepRaw) {
                keep.add(bytes.copyOfRange(pos, pos + 5 + len))
            }
        } else if (t == 0x1e || t == 0x1f) {
            keep.add(bytes.copyOfRange(pos, pos + 5 + len))
        }
        // 0x17, 0x1b, 0x1d, 0x1e, 0x1f: dizin/yardımcı düğümler; nesne değil, sessizce geçilir.
        pos += 5 + len
    }

    if (shapes.isEmpty()) {
        throw IllegalArgumentException("NCZ içinde okunabilir nesne bulunamadı ($records kayıt tarandı).")
    }

    val table = parseNczLayers(b, size, bytes).toMutableList()
    // Tabloda olmayan katman numaraları için yedek katman üret.
    val maxUsed = usedLayers.maxOrNull() ?: 0
    while (table.size <= maxUsed) table.add(Layer(table.size, "KATMAN ${table.size}", Color.White))

    return DxfImportResult(
        shapes = shapes,
        layers = table,
        originX = if (ox.isNaN()) 0.0 else ox,
        originY = oy,
        skipped = skipped,
        bulgeCount = 0,
        ncz = NczSource(
            header = bytes.copyOfRange(0, start.toInt()),
            raw = raw,
            keep = keep,
            tmplLine = tmplLine,
            tmplText = tmplText,
            tmplPoint = tmplPoint,
            layerCount = table.size,
        ),
    )
}
