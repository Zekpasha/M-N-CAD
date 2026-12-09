package com.example.minicad

import androidx.compose.ui.geometry.Offset
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * DENEYSEL NCZ yazıcı. Netcad ile sınanmadı.
 *
 * Yöntem: açılmış bir NCZ'nin başlığını (tablolar) aynen alır, nesne kayıtlarını yeniden yazar.
 * - NCZ'den okunup DEĞİŞMEMİŞ nesneler: özgün baytlarıyla geri yazılır.
 * - Yeni / değişen doğru, yazı, nokta: şablon kayıttan üretilir.
 * - Değişen çoklu doğru, dörtgen, daire, yay: doğru parçalarına bölünerek yazılır (çoklu doğru kimliği kaybolur).
 * - Okunamayan nesne kayıtları (tür 4, 6, 13 vb.): proje NCZ'den türemişse aynen korunur.
 * - Netcad'in uzamsal dizin düğümleri (0x1b/0x1d) yazılmaz; Netcad dosyayı açarken yeniden kurmazsa dosya açılmayabilir.
 * - Başlık dışında dosya boyutu güncellenir. Tabloya katman eklenemez: sonradan eklenen katmandaki nesneler NC_DEFAULT'a yazılır.
 */
private val Cp1254: Charset = Charset.forName("windows-1254")

private fun putD(a: ByteArray, off: Int, v: Double) {
    ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putDouble(off, v)
}

private fun putF(a: ByteArray, off: Int, v: Float) {
    ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putFloat(off, v)
}

private fun putI(a: ByteArray, off: Int, v: Int) {
    ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putInt(off, v)
}

/** Şablon yoksa null döner; yazılacak nesne atlanır ve sayılır. */
class NczWriteResult(val bytes: ByteArray, val reused: Int, val generated: Int, val lost: Int, val kept: Int)

fun buildNcz(doc: CadDocument, src: NczSource): NczWriteResult {
    val out = ByteArrayOutputStream(src.header.size + 1_000_000)
    out.write(src.header)
    out.write(byteArrayOf(0x17, 0, 0, 0, 0))
    val ox = doc.originX
    val oy = doc.originY
    var reused = 0
    var generated = 0
    var lost = 0

    fun lay(id: Int): Int = if (id in 0 until src.layerCount) id else 0

    fun emit(payload: ByteArray) {
        val h = ByteArray(5)
        h[0] = 0x15
        putI(h, 1, payload.size)
        out.write(h)
        out.write(payload)
    }

    fun line(layer: Int, x1: Double, y1: Double, x2: Double, y2: Double) {
        val t = src.tmplLine
        if (t == null) { lost++; return }
        val p = t.copyOf()
        p[2] = layer.toByte()
        p[30] = layer.toByte()
        val n1 = y1 + oy; val e1 = x1 + ox; val n2 = y2 + oy; val e2 = x2 + ox
        putD(p, 3, n1); putD(p, 11, e1)
        // 45-76: sınır kutusu (min, max); 3: başlangıç; 81: bitiş noktası
        putD(p, 45, min(n1, n2)); putD(p, 53, min(e1, e2)); putD(p, 61, max(n1, n2)); putD(p, 69, max(e1, e2))
        putD(p, 81, n2); putD(p, 89, e2)
        emit(p)
        generated++
    }

    fun chain(layer: Int, pts: List<Offset>, closed: Boolean) {
        for (i in 0 until pts.size - 1) {
            line(layer, pts[i].x.toDouble(), pts[i].y.toDouble(), pts[i + 1].x.toDouble(), pts[i + 1].y.toDouble())
        }
        if (closed && pts.size > 2) {
            line(layer, pts.last().x.toDouble(), pts.last().y.toDouble(), pts[0].x.toDouble(), pts[0].y.toDouble())
        }
    }

    fun text(s: Shape.Text, layer: Int) {
        val t = src.tmplText
        if (t == null) { lost++; return }
        val bytes = s.text.toByteArray(Cp1254).let { if (it.size > 255) it.copyOf(255) else it }
        val p = ByteArray(93 + bytes.size)
        System.arraycopy(t, 0, p, 0, 92)
        p[2] = layer.toByte()
        p[30] = layer.toByte()
        val h = s.height.toDouble()
        val w = h * 0.62 * bytes.size
        val n0 = s.pos.y + oy
        val e0 = s.pos.x + ox
        val r = s.rotation * PI / 180.0
        val c = cos(r); val sn = sin(r)
        // Yazı kutusunun (0,0)-(w,h) köşelerini döndürüp kuzey/doğu sınırlarını al.
        val corners = listOf(0.0 to 0.0, w to 0.0, w to h, 0.0 to h)
        var minN = Double.MAX_VALUE; var minE = Double.MAX_VALUE
        var maxN = -Double.MAX_VALUE; var maxE = -Double.MAX_VALUE
        for ((u, v) in corners) {
            val e = e0 + u * c - v * sn
            val n = n0 + u * sn + v * c
            minN = min(minN, n); maxN = max(maxN, n); minE = min(minE, e); maxE = max(maxE, e)
        }
        putD(p, 3, n0); putD(p, 11, e0)
        putD(p, 45, minN); putD(p, 53, minE); putD(p, 61, maxN); putD(p, 69, maxE)
        putF(p, 77, 0f)
        putF(p, 81, h.toFloat())
        putF(p, 85, r.toFloat())
        p[92] = bytes.size.toByte()
        System.arraycopy(bytes, 0, p, 93, bytes.size)
        emit(p)
        generated++
    }

    fun point(s: Shape.Point, layer: Int) {
        val t = src.tmplPoint
        if (t == null) { lost++; return }
        val label = s.no.toByteArray(Cp1254).let { if (it.size > 200) it.copyOf(200) else it }
        val head = 82
        val tail = 16
        val p = ByteArray(head + label.size + tail)
        System.arraycopy(t, 0, p, 0, head - 1)
        p[2] = layer.toByte()
        p[30] = layer.toByte()
        val n0 = s.p.y + oy
        val e0 = s.p.x + ox
        putD(p, 3, n0); putD(p, 11, e0)
        putD(p, 45, n0); putD(p, 53, e0); putD(p, 61, n0); putD(p, 69, e0)
        p[81] = label.size.toByte()
        System.arraycopy(label, 0, p, head, label.size)
        System.arraycopy(t, t.size - tail, p, head + label.size, tail)
        emit(p)
        generated++
    }

    var derived = false
    for (s in doc.shapes) {
        val layer = lay(s.layer)
        val orig = src.raw[s]
        if (orig != null && layer == s.layer) {
            out.write(orig)
            reused++
            derived = true
            continue
        }
        when (s) {
            is Shape.Line -> line(layer, s.a.x.toDouble(), s.a.y.toDouble(), s.b.x.toDouble(), s.b.y.toDouble())
            is Shape.Poly -> chain(layer, s.pts, s.closed)
            is Shape.Rect -> chain(
                layer,
                listOf(s.a, Offset(s.b.x, s.a.y), s.b, Offset(s.a.x, s.b.y)),
                true,
            )
            is Shape.Circle -> {
                val pts = (0 until 72).map {
                    val a = 2.0 * PI * it / 72.0
                    Offset(s.c.x + (s.r * cos(a)).toFloat(), s.c.y + (s.r * sin(a)).toFloat())
                }
                chain(layer, pts, true)
            }
            is Shape.Arc -> {
                val steps = max(2, (abs(s.sweep) / 5f).toInt() + 1)
                val pts = (0..steps).map {
                    val a = (s.start + s.sweep * it / steps) * PI / 180.0
                    Offset(s.c.x + (s.r * cos(a)).toFloat(), s.c.y + (s.r * sin(a)).toFloat())
                }
                chain(layer, pts, false)
            }
            is Shape.Text -> text(s, layer)
            is Shape.Point -> point(s, layer)
        }
    }

    var kept = 0
    if (derived) {
        for (k in src.keep) { out.write(k); kept++ }
    }
    val res = out.toByteArray()
    putI(res, 5, res.size)
    return NczWriteResult(res, reused, generated, lost, kept)
}
