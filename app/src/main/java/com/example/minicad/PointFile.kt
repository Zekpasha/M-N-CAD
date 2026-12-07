package com.example.minicad

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Nokta dosyası sütun düzeni. n=nokta no, e=doğu (Y), k=kuzey (X), z=kot. */
enum class PointCols(val label: String, val tokens: String) {
    NEKZ("No, Y(Doğu), X(Kuzey), Z", "nekz"),
    NKEZ("No, X(Kuzey), Y(Doğu), Z", "nkez"),
    EKZ("Y(Doğu), X(Kuzey), Z", "ekz"),
    KEZ("X(Kuzey), Y(Doğu), Z", "kez"),
    NEK("No, Y(Doğu), X(Kuzey)", "nek"),
    EK("Y(Doğu), X(Kuzey)", "ek"),
}

data class PointRec(val no: String, val east: Double, val north: Double, val z: Double?)

data class PointParseResult(val points: List<PointRec>, val skippedLines: Int)

private fun decodeText(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()
} catch (e: Exception) {
    String(bytes, Charset.forName("windows-1254"))
}

private fun toD(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

/** TXT / CSV / NCN nokta dosyasını okur. Ayraç: boşluk, sekme, virgül ya da noktalı virgül. */
fun parsePointFile(bytes: ByteArray, cols: PointCols): PointParseResult {
    val text = decodeText(bytes).removePrefix("﻿")
    val out = ArrayList<PointRec>()
    var skipped = 0
    for (raw in text.split('\n')) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        if (line.startsWith("#") || line.startsWith("//")) continue
        val tokens = if (line.contains(';') || line.contains('\t')) {
            line.split(Regex("[;\t]")).map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            line.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        }
        if (tokens.size < cols.tokens.length) { skipped++; continue }
        var no = ""
        var e: Double? = null
        var k: Double? = null
        var z: Double? = null
        var bad = false
        for ((i, ch) in cols.tokens.withIndex()) {
            val t = tokens[i]
            when (ch) {
                'n' -> no = t
                'e' -> { e = toD(t); if (e == null) bad = true }
                'k' -> { k = toD(t); if (k == null) bad = true }
                'z' -> z = toD(t)
            }
        }
        if (bad || e == null || k == null) { skipped++; continue }
        out.add(PointRec(no, e, k, z))
    }
    return PointParseResult(out, skipped)
}

/** "No Y X Z" biçiminde nokta listesi metni (NCN/TXT). */
fun pointListText(doc: CadDocument): String {
    val sb = StringBuilder()
    var i = 1
    for (s in doc.shapes) {
        if (s !is Shape.Point) continue
        val no = if (s.no.isNotEmpty()) s.no else (i).toString()
        sb.append(no).append(' ')
            .append(String.format(Locale.US, "%.3f %.3f", s.p.x + doc.originX, s.p.y + doc.originY))
        if (s.z != null) sb.append(String.format(Locale.US, " %.3f", s.z))
        sb.append('\n')
        i++
    }
    return sb.toString()
}
