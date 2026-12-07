package com.example.minicad

import android.graphics.Paint
import android.graphics.Path as APath
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/** Kağıt boyutları (dik konumda mm). */
enum class Paper(val label: String, val w: Float, val h: Float) {
    A4("A4", 210f, 297f), A3("A3", 297f, 420f), A2("A2", 420f, 594f), A1("A1", 594f, 841f), A0("A0", 841f, 1189f),
}

val PaftaScales = listOf(250, 500, 1000, 2000, 2500, 5000, 10000)

/** Pafta ayarları. center: çizim alanının merkezi (yerel dünya koordinatı, metre). */
data class PaftaSettings(
    val paper: Paper = Paper.A3,
    val landscape: Boolean = true,
    val scale: Int = 1000,
    val center: Offset = Offset.Zero,
    val title: String = "",
    val project: String = "",
    val drawn: String = "",
) {
    val sheetW: Float get() = if (landscape) paper.h else paper.w
    val sheetH: Float get() = if (landscape) paper.w else paper.h

    /** Çizim alanı (mm): çerçeve içi, antet şeridi hariç. */
    val areaW: Float get() = sheetW - 2f * FRAME
    val areaH: Float get() = sheetH - 2f * FRAME - ANTET

    /** Çizim alanının dünya (metre) boyutu. */
    val worldW: Float get() = areaW * scale / 1000f
    val worldH: Float get() = areaH * scale / 1000f

    companion object {
        const val FRAME = 10f
        const val OUTER = 4f
        const val ANTET = 30f
    }
}

/** Çizimin kapladığı alana sığan en küçük ölçeği seçip merkezi ayarlar. Çizim boşsa null. */
fun autoPafta(doc: CadDocument, base: PaftaSettings): PaftaSettings? {
    val bs = doc.shapes.filter { doc.layer(it.layer).visible }.map { it.bounds() }
    if (bs.isEmpty()) return null
    val minX = bs.minOf { it[0] }
    val minY = bs.minOf { it[1] }
    val maxX = bs.maxOf { it[2] }
    val maxY = bs.maxOf { it[3] }
    val w = max(maxX - minX, 1f) * 1.08f
    val h = max(maxY - minY, 1f) * 1.08f
    val sc = PaftaScales.firstOrNull { w <= base.areaW * it / 1000f && h <= base.areaH * it / 1000f }
        ?: PaftaScales.last()
    return base.copy(scale = sc, center = Offset((minX + maxX) / 2f, (minY + maxY) / 2f))
}

private fun pdfColor(c: Color): Int {
    val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    val k = when {
        lum > 0.8f -> 0f
        lum > 0.55f -> 0.6f
        else -> 1f
    }
    return android.graphics.Color.rgb((c.red * 255 * k).toInt(), (c.green * 255 * k).toInt(), (c.blue * 255 * k).toInt())
}

private fun today(): String = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())

private fun fmt0(v: Double) = String.format(Locale.US, "%.0f", v)

/** Ölçekli pafta PDF'i: çerçeve, koordinat ağı, kuzey oku, antet ve çizim. */
fun buildPaftaPdf(
    doc: CadDocument,
    ps: PaftaSettings,
    showPointNo: Boolean,
    showPointZ: Boolean,
    hLabel: String,
    vLabel: String,
): ByteArray {
    val ptmm = 72f / 25.4f
    val pdf = PdfDocument()
    val info = PdfDocument.PageInfo.Builder(
        Math.round(ps.sheetW * ptmm), Math.round(ps.sheetH * ptmm), 1,
    ).create()
    val page = pdf.startPage(info)
    val cv = page.canvas

    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = android.graphics.Color.BLACK }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = android.graphics.Color.BLACK }
    fun txt(s: String, x: Float, y: Float, sizeMm: Float, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = false) {
        fill.textSize = sizeMm * ptmm
        fill.textAlign = align
        fill.isFakeBoldText = bold
        fill.color = android.graphics.Color.BLACK
        cv.drawText(s, x * ptmm, y * ptmm, fill)
        fill.isFakeBoldText = false
    }
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, wMm: Float) {
        stroke.strokeWidth = wMm * ptmm
        cv.drawLine(x1 * ptmm, y1 * ptmm, x2 * ptmm, y2 * ptmm, stroke)
    }
    fun rect(x1: Float, y1: Float, x2: Float, y2: Float, wMm: Float) {
        stroke.strokeWidth = wMm * ptmm
        cv.drawRect(x1 * ptmm, y1 * ptmm, x2 * ptmm, y2 * ptmm, stroke)
    }

    val W = ps.sheetW
    val H = ps.sheetH
    val F = PaftaSettings.FRAME
    // Çerçeveler
    rect(PaftaSettings.OUTER, PaftaSettings.OUTER, W - PaftaSettings.OUTER, H - PaftaSettings.OUTER, 0.3f)
    rect(F, F, W - F, H - F, 0.7f)
    val ax0 = F
    val ay0 = F
    val ax1 = W - F
    val ay1 = H - F - PaftaSettings.ANTET
    line(ax0, ay1, ax1, ay1, 0.7f)

    // Dünya -> sayfa (mm)
    val k = 1000f / ps.scale
    val acx = (ax0 + ax1) / 2f
    val acy = (ay0 + ay1) / 2f
    fun px(wx: Float) = acx + (wx - ps.center.x) * k
    fun py(wy: Float) = acy - (wy - ps.center.y) * k

    // Köşe koordinatları (üst boşluk)
    val halfW = ps.worldW / 2.0
    val halfH = ps.worldH / 2.0
    val absCx = ps.center.x + doc.originX
    val absCy = ps.center.y + doc.originY
    val ll = "$hLabel=${String.format(Locale.US, "%.2f", absCx - halfW)}  $vLabel=${String.format(Locale.US, "%.2f", absCy - halfH)}"
    val ur = "$hLabel=${String.format(Locale.US, "%.2f", absCx + halfW)}  $vLabel=${String.format(Locale.US, "%.2f", absCy + halfH)}"
    txt("Sol alt: $ll", F, F - 1.5f, 2.2f)
    txt("Sağ üst: $ur", W - F, F - 1.5f, 2.2f, Paint.Align.RIGHT)

    // Çizim alanı içinde kırp
    cv.save()
    cv.clipRect(ax0 * ptmm, ay0 * ptmm, ax1 * ptmm, ay1 * ptmm)

    // Koordinat ağı (+ işaretleri)
    val step = ps.scale / 10.0
    val gx0 = ceil((absCx - halfW) / step) * step
    val gy0 = ceil((absCy - halfH) / step) * step
    var gx = gx0
    while (gx <= absCx + halfW) {
        var gy = gy0
        while (gy <= absCy + halfH) {
            val x = px((gx - doc.originX).toFloat())
            val y = py((gy - doc.originY).toFloat())
            line(x - 2f, y, x + 2f, y, 0.12f)
            line(x, y - 2f, x, y + 2f, 0.12f)
            gy += step
        }
        gx += step
    }
    gx = gx0
    while (gx <= absCx + halfW) {
        txt(fmt0(gx), px((gx - doc.originX).toFloat()), ay1 - 1f, 2.2f, Paint.Align.CENTER)
        gx += step
    }
    var gy = gy0
    while (gy <= absCy + halfH) {
        txt(fmt0(gy), ax0 + 1f, py((gy - doc.originY).toFloat()) - 0.6f, 2.2f)
        gy += step
    }

    // Çizim
    for (s in doc.shapes) {
        val ly = doc.layer(s.layer)
        if (!ly.visible) continue
        val col = pdfColor(ly.color)
        stroke.color = col
        stroke.strokeWidth = 0.18f * ptmm
        when (s) {
            is Shape.Line -> cv.drawLine(px(s.a.x) * ptmm, py(s.a.y) * ptmm, px(s.b.x) * ptmm, py(s.b.y) * ptmm, stroke)
            is Shape.Rect -> {
                val p = APath()
                s.corners().forEachIndexed { i, c ->
                    if (i == 0) p.moveTo(px(c.x) * ptmm, py(c.y) * ptmm) else p.lineTo(px(c.x) * ptmm, py(c.y) * ptmm)
                }
                p.close()
                cv.drawPath(p, stroke)
            }
            is Shape.Poly -> {
                val p = APath()
                s.pts.forEachIndexed { i, c ->
                    if (i == 0) p.moveTo(px(c.x) * ptmm, py(c.y) * ptmm) else p.lineTo(px(c.x) * ptmm, py(c.y) * ptmm)
                }
                if (s.closed && s.pts.size > 2) p.close()
                cv.drawPath(p, stroke)
            }
            is Shape.Circle -> cv.drawCircle(px(s.c.x) * ptmm, py(s.c.y) * ptmm, s.r * k * ptmm, stroke)
            is Shape.Arc -> {
                val cx = px(s.c.x) * ptmm
                val cy = py(s.c.y) * ptmm
                val r = s.r * k * ptmm
                cv.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -(s.start + s.sweep), s.sweep, false, stroke)
            }
            is Shape.Point -> {
                val x = px(s.p.x)
                val y = py(s.p.y)
                stroke.color = col
                line2(cv, stroke, ptmm, x - 1.2f, y, x + 1.2f, y)
                line2(cv, stroke, ptmm, x, y - 1.2f, x, y + 1.2f)
                fill.color = col
                if (showPointNo && s.no.isNotEmpty()) {
                    fill.textSize = 2.2f * ptmm
                    fill.textAlign = Paint.Align.LEFT
                    cv.drawText(s.no, (x + 1.5f) * ptmm, (y - 0.8f) * ptmm, fill)
                }
                if (showPointZ && s.z != null) {
                    fill.textSize = 2.0f * ptmm
                    fill.textAlign = Paint.Align.LEFT
                    cv.drawText(String.format(Locale.US, "%.2f", s.z), (x + 1.5f) * ptmm, (y + 2.4f) * ptmm, fill)
                }
            }
            is Shape.Text -> {
                val x = px(s.pos.x)
                val y = py(s.pos.y)
                val hMm = s.height * k
                fill.color = col
                fill.textSize = hMm / 0.72f * ptmm
                fill.textAlign = when (s.hAlign) { 1 -> Paint.Align.CENTER; 2 -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
                val lines = s.text.split('\n')
                cv.save()
                cv.translate(x * ptmm, y * ptmm)
                cv.rotate(-s.rotation)
                val shift = when (s.vAlign) { 1 -> 0f; 2 -> hMm / 2f; 3 -> hMm; else -> 0f }
                lines.forEachIndexed { i, ln ->
                    cv.drawText(ln, 0f, (shift + i * hMm * 1.2f) * ptmm, fill)
                }
                cv.restore()
            }
        }
    }
    cv.restore()

    // Kuzey oku
    val nx = ax1 - 10f
    val ny = ay0 + 20f
    line(nx, ny, nx, ny - 12f, 0.4f)
    val ar = APath()
    ar.moveTo(nx * ptmm, (ny - 14f) * ptmm)
    ar.lineTo((nx - 1.8f) * ptmm, (ny - 9f) * ptmm)
    ar.lineTo((nx + 1.8f) * ptmm, (ny - 9f) * ptmm)
    ar.close()
    fill.color = android.graphics.Color.BLACK
    cv.drawPath(ar, fill)
    txt("K", nx, ny - 15.5f, 3.2f, Paint.Align.CENTER, true)

    // Antet
    val w = ax1 - ax0
    val c1 = ax0 + w * 0.5f
    val c2 = ax0 + w * 0.75f
    line(c1, ay1, c1, H - F, 0.5f)
    line(c2, ay1, c2, H - F, 0.5f)
    val t0 = ay1 + 7f
    txt("PROJE", ax0 + 2f, ay1 + 4f, 2.2f)
    txt(ps.project.ifBlank { "-" }, ax0 + 2f, t0 + 3f, 4.2f, bold = true)
    txt("PAFTA: ${ps.title.ifBlank { "-" }}", ax0 + 2f, t0 + 12f, 3.4f)
    txt("ÖLÇEK", c1 + 2f, ay1 + 4f, 2.2f)
    txt("1/${ps.scale}", c1 + 2f, t0 + 6f, 6f, bold = true)
    txt("Tarih: ${today()}", c1 + 2f, t0 + 14f, 3f)
    txt("ÇİZEN", c2 + 2f, ay1 + 4f, 2.2f)
    txt(ps.drawn.ifBlank { "-" }, c2 + 2f, t0 + 4f, 3.6f)
    txt(doc.crs.label, c2 + 2f, t0 + 12f, 2.6f)
    txt("HARECAD", c2 + 2f, t0 + 17f, 2.6f, bold = true)

    pdf.finishPage(page)
    val bos = ByteArrayOutputStream()
    pdf.writeTo(bos)
    pdf.close()
    return bos.toByteArray()
}

private fun line2(cv: android.graphics.Canvas, p: Paint, ptmm: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
    cv.drawLine(x1 * ptmm, y1 * ptmm, x2 * ptmm, y2 * ptmm, p)
}

// ---- Alan listesi raporu ---------------------------------------------------------------

private class Pager(val pdf: PdfDocument) {
    var page: PdfDocument.Page? = null
    var cv: android.graphics.Canvas? = null
    var y = 0f
    var n = 0

    fun newPage() {
        page?.let { pdf.finishPage(it) }
        n++
        val p = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create())
        page = p
        cv = p.canvas
        y = 50f
    }

    fun need(h: Float) {
        if (page == null || y + h > 800f) newPage()
    }

    fun finish() {
        page?.let { pdf.finishPage(it) }
        page = null
    }
}

/** Kapalı şekillerin (alan, daire, dörtgen) alan, çevre ve köşe koordinatlarını listeler. */
fun buildAreaReportPdf(doc: CadDocument, hLabel: String, vLabel: String): ByteArray {
    val pdf = PdfDocument()
    val pg = Pager(pdf)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    fun put(s: String, x: Float, size: Float, bold: Boolean = false, right: Boolean = false) {
        paint.textSize = size
        paint.isFakeBoldText = bold
        paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        pg.cv!!.drawText(s, x, pg.y, paint)
    }

    pg.newPage()
    put("ALAN LİSTESİ", 40f, 16f, true)
    pg.y += 16f
    put("${today()}   |   ${doc.crs.label}   |   HARECAD", 40f, 9f)
    pg.y += 22f

    val items = doc.shapes.mapNotNull { s ->
        val a = s.areaOrNull() ?: return@mapNotNull null
        Triple(s, a, s.perimeterOrNull() ?: 0.0)
    }
    if (items.isEmpty()) {
        put("Çizimde kapalı alan (Alan, Dörtgen, Daire) yok.", 40f, 11f)
        pg.finish()
        val b0 = ByteArrayOutputStream(); pdf.writeTo(b0); pdf.close(); return b0.toByteArray()
    }

    fun head() {
        put("No", 40f, 10f, true)
        put("Katman", 80f, 10f, true)
        put("Alan (m²)", 330f, 10f, true, true)
        put("Alan (ha)", 410f, 10f, true, true)
        put("Çevre (m)", 495f, 10f, true, true)
        pg.y += 4f
        val st = Paint().apply { strokeWidth = 0.6f; color = android.graphics.Color.BLACK }
        pg.cv!!.drawLine(40f, pg.y, 555f, pg.y, st)
        pg.y += 13f
    }
    head()
    var total = 0.0
    items.forEachIndexed { i, (s, a, per) ->
        if (pg.y + 14f > 800f) { pg.newPage(); head() }
        put("${i + 1}", 40f, 10f)
        put(doc.layer(s.layer).name.take(24), 80f, 10f)
        put(String.format(Locale.US, "%.3f", a), 330f, 10f, right = true)
        put(String.format(Locale.US, "%.4f", a / 10000.0), 410f, 10f, right = true)
        put(String.format(Locale.US, "%.3f", per), 495f, 10f, right = true)
        pg.y += 14f
        total += a
    }
    pg.y += 4f
    pg.need(20f)
    put("TOPLAM", 80f, 10f, true)
    put(String.format(Locale.US, "%.3f", total), 330f, 10f, true, true)
    put(String.format(Locale.US, "%.4f", total / 10000.0), 410f, 10f, true, true)
    pg.y += 28f

    // Köşe koordinatları
    pg.need(30f)
    put("KÖŞE KOORDİNATLARI", 40f, 12f, true)
    pg.y += 16f
    items.forEachIndexed { i, (s, a, _) ->
        val pts: List<Offset> = when (s) {
            is Shape.Poly -> s.pts
            is Shape.Rect -> s.corners()
            else -> emptyList()
        }
        if (pts.isEmpty()) return@forEachIndexed
        pg.need(30f)
        put("Parsel ${i + 1}  (${String.format(Locale.US, "%.3f", a)} m²)", 40f, 10f, true)
        pg.y += 13f
        pts.forEachIndexed { j, p ->
            pg.need(13f)
            put("${j + 1}", 50f, 9f)
            put("$hLabel: ${String.format(Locale.US, "%.3f", p.x + doc.originX)}", 90f, 9f)
            put("$vLabel: ${String.format(Locale.US, "%.3f", p.y + doc.originY)}", 250f, 9f)
            pg.y += 12f
        }
        pg.y += 8f
    }
    pg.finish()
    val bos = ByteArrayOutputStream()
    pdf.writeTo(bos)
    pdf.close()
    return bos.toByteArray()
}
