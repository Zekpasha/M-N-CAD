package com.example.minicad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- Renkler ------------------------------------------------------------------

private val InkColor = Hc.Ink
private val MutedColor = Hc.Muted
private val LineColor = Hc.Line
private val Coral = Hc.Accent
private val Slate = Hc.IconDark

// ---- İkonlar (kendi çizdiğimiz basit vektör ikonlar) ---------------------------

enum class Ico {
    Line, Poly, Area, Point, Circle, Arc, Text, Rect, Info, Xyz, Ruler, Delete, Move, Select,
    Fit, Redraw, Prev, ZoomWin, New, Save, Undo, Redo, Grid, Snap, Ortho, Open,
    Copy, Rotate, Scale, Offset, Trim, Extend, Explode, PtFile, Globe, Convert, Pafta, Pdf, List, Labels,
}

@Composable
fun IconView(ico: Ico, size: Dp, enabled: Boolean = true) {
    Canvas(Modifier.size(size)) {
        drawIco(ico, if (enabled) 1f else 0.35f)
    }
}

private fun DrawScope.drawIco(ico: Ico, alpha: Float) {
    val s = size.minDimension / 32f
    val c = Coral.copy(alpha = alpha)
    val d = Slate.copy(alpha = alpha)
    val w = 2.4f * s
    val stroke = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val dash = Stroke(width = 1.6f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * s, 3f * s)))

    fun p(x: Float, y: Float) = Offset(x * s, y * s)

    fun poly(color: Color, closed: Boolean, vararg pts: Float) {
        val path = Path()
        for (i in 0 until pts.size / 2) {
            val o = p(pts[2 * i], pts[2 * i + 1])
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        if (closed) path.close()
        drawPath(path, color, style = stroke)
    }

    when (ico) {
        Ico.Line -> {
            poly(c, false, 5f, 27f, 27f, 5f)
            drawCircle(d, 2.2f * s, p(5f, 27f))
            drawCircle(d, 2.2f * s, p(27f, 5f))
        }
        Ico.Poly -> poly(c, false, 4f, 25f, 11f, 9f, 20f, 19f, 28f, 6f)
        Ico.Area -> poly(c, true, 6f, 9f, 22f, 5f, 28f, 19f, 16f, 27f, 5f, 22f)
        Ico.Point -> {
            drawCircle(c, 9f * s, p(16f, 16f), style = stroke)
            drawCircle(d, 3.2f * s, p(16f, 16f))
        }
        Ico.Circle -> {
            drawCircle(c, 11f * s, p(16f, 16f), style = stroke)
            drawCircle(d, 1.8f * s, p(16f, 16f))
        }
        Ico.Arc -> drawArc(
            color = c, startAngle = 200f, sweepAngle = 140f, useCenter = false,
            topLeft = p(5f, 8f), size = Size(22f * s, 22f * s), style = stroke,
        )
        Ico.Text -> {
            poly(c, false, 6f, 27f, 15f, 5f, 24f, 27f)
            poly(c, false, 9.5f, 20f, 20.5f, 20f)
        }
        Ico.Rect -> drawRect(c, topLeft = p(5f, 8f), size = Size(22f * s, 16f * s), style = stroke)
        Ico.Info -> {
            val white = Color.White.copy(alpha = alpha)
            drawCircle(c, 13f * s, p(16f, 16f))
            drawCircle(white, 1.9f * s, p(16f, 10f))
            drawLine(white, p(16f, 14.5f), p(16f, 23f), strokeWidth = 3.2f * s, cap = StrokeCap.Round)
        }
        Ico.Xyz -> {
            drawLine(c, p(16f, 3f), p(16f, 29f), strokeWidth = w)
            drawLine(c, p(3f, 16f), p(29f, 16f), strokeWidth = w)
            drawCircle(d, 6f * s, p(16f, 16f), style = stroke)
        }
        Ico.Ruler -> {
            poly(d, true, 6f, 27f, 6f, 6f, 27f, 27f)
            poly(c, false, 6f, 13f, 10f, 13f)
            poly(c, false, 6f, 19f, 10f, 19f)
            poly(c, false, 13f, 27f, 13f, 23f)
            poly(c, false, 19f, 27f, 19f, 23f)
        }
        Ico.Delete -> {
            val red = Color(0xFFE53935).copy(alpha = alpha)
            drawLine(red, p(7f, 7f), p(25f, 25f), strokeWidth = 3.6f * s, cap = StrokeCap.Round)
            drawLine(red, p(25f, 7f), p(7f, 25f), strokeWidth = 3.6f * s, cap = StrokeCap.Round)
        }
        Ico.Move -> {
            poly(d, false, 16f, 3f, 16f, 29f)
            poly(d, false, 3f, 16f, 29f, 16f)
            poly(c, false, 12f, 7f, 16f, 3f, 20f, 7f)
            poly(c, false, 12f, 25f, 16f, 29f, 20f, 25f)
            poly(c, false, 7f, 12f, 3f, 16f, 7f, 20f)
            poly(c, false, 25f, 12f, 29f, 16f, 25f, 20f)
        }
        Ico.Select -> {
            val path = Path()
            val pts = floatArrayOf(8f, 5f, 8f, 25f, 14f, 20f, 18f, 28f, 21f, 26f, 17f, 19f, 24f, 19f)
            for (i in 0 until pts.size / 2) {
                val o = p(pts[2 * i], pts[2 * i + 1])
                if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            }
            path.close()
            drawPath(path, d)
        }
        Ico.Fit -> {
            poly(c, false, 4f, 10f, 4f, 4f, 10f, 4f)
            poly(c, false, 22f, 4f, 28f, 4f, 28f, 10f)
            poly(c, false, 28f, 22f, 28f, 28f, 22f, 28f)
            poly(c, false, 10f, 28f, 4f, 28f, 4f, 22f)
            drawRect(d, topLeft = p(12f, 12f), size = Size(8f * s, 8f * s), style = stroke)
        }
        Ico.Redraw -> {
            poly(c, false, 5f, 11f, 26f, 11f)
            poly(c, false, 21f, 6f, 26f, 11f, 21f, 16f)
            poly(d, false, 27f, 22f, 6f, 22f)
            poly(d, false, 11f, 17f, 6f, 22f, 11f, 27f)
        }
        Ico.Prev -> {
            drawRect(d, topLeft = p(4f, 5f), size = Size(24f * s, 22f * s), style = dash)
            poly(c, false, 22f, 16f, 10f, 16f)
            poly(c, false, 14f, 11f, 9f, 16f, 14f, 21f)
        }
        Ico.ZoomWin -> {
            drawRect(d, topLeft = p(3f, 3f), size = Size(18f * s, 18f * s), style = dash)
            drawCircle(c, 7f * s, p(15f, 15f), style = stroke)
            poly(c, false, 20.5f, 20.5f, 28f, 28f)
        }
        Ico.New -> {
            poly(d, true, 8f, 4f, 19f, 4f, 25f, 10f, 25f, 28f, 8f, 28f)
            poly(c, false, 19f, 4f, 19f, 10f, 25f, 10f)
        }
        Ico.Open -> {
            poly(d, true, 4f, 8f, 12f, 8f, 15f, 12f, 27f, 12f, 27f, 26f, 4f, 26f)
            poly(c, false, 4f, 26f, 8f, 17f, 30f, 17f)
        }
        Ico.Save -> {
            poly(d, true, 5f, 5f, 24f, 5f, 27f, 8f, 27f, 27f, 5f, 27f)
            drawRect(c, topLeft = p(10f, 5f), size = Size(11f * s, 7f * s), style = stroke)
            drawRect(c, topLeft = p(9f, 17f), size = Size(14f * s, 10f * s), style = stroke)
        }
        Ico.Undo -> {
            val path = Path()
            path.moveTo(25f * s, 25f * s)
            path.quadraticBezierTo(25f * s, 11f * s, 11f * s, 11f * s)
            drawPath(path, d, style = stroke)
            poly(c, false, 16f, 5f, 10f, 11f, 16f, 17f)
        }
        Ico.Redo -> {
            val path = Path()
            path.moveTo(7f * s, 25f * s)
            path.quadraticBezierTo(7f * s, 11f * s, 21f * s, 11f * s)
            drawPath(path, d, style = stroke)
            poly(c, false, 16f, 5f, 22f, 11f, 16f, 17f)
        }
        Ico.Grid -> {
            for (v in listOf(6f, 16f, 26f)) {
                poly(d, false, v, 4f, v, 28f)
                poly(d, false, 4f, v, 28f, v)
            }
        }
        Ico.Snap -> {
            drawRect(d, topLeft = p(7f, 7f), size = Size(18f * s, 18f * s), style = stroke)
            drawCircle(c, 3.4f * s, p(25f, 7f))
        }
        Ico.Ortho -> {
            poly(d, false, 6f, 5f, 6f, 26f, 27f, 26f)
            poly(c, false, 6f, 19f, 13f, 19f, 13f, 26f)
        }
        Ico.Copy -> {
            drawRect(d, topLeft = p(5f, 5f), size = Size(14f * s, 14f * s), style = stroke)
            drawRect(c, topLeft = p(13f, 13f), size = Size(14f * s, 14f * s), style = stroke)
        }
        Ico.Rotate -> {
            drawArc(
                color = c, startAngle = -60f, sweepAngle = 270f, useCenter = false,
                topLeft = p(6f, 6f), size = Size(20f * s, 20f * s), style = stroke,
            )
            poly(d, false, 18f, 3f, 23f, 7f, 17f, 10f)
            drawCircle(d, 2f * s, p(16f, 16f))
        }
        Ico.Scale -> {
            drawRect(d, topLeft = p(5f, 17f), size = Size(9f * s, 9f * s), style = stroke)
            drawRect(c, topLeft = p(5f, 5f), size = Size(22f * s, 22f * s), style = dash)
            poly(c, false, 12f, 20f, 26f, 6f)
            poly(c, false, 19f, 6f, 26f, 6f, 26f, 13f)
        }
        Ico.Offset -> {
            poly(d, false, 5f, 20f, 27f, 8f)
            poly(c, false, 5f, 28f, 27f, 16f)
        }
        Ico.Trim -> {
            poly(d, false, 4f, 24f, 28f, 24f)
            poly(c, false, 16f, 5f, 16f, 27f)
            poly(Color(0xFFE53935).copy(alpha = alpha), false, 19f, 20f, 27f, 28f)
        }
        Ico.Extend -> {
            poly(d, false, 4f, 16f, 17f, 16f)
            drawLine(c, p(17f, 16f), p(26f, 16f), strokeWidth = 1.8f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * s, 3f * s)))
            poly(d, false, 28f, 5f, 28f, 27f)
        }
        Ico.Explode -> {
            poly(c, false, 5f, 8f, 13f, 6f)
            poly(c, false, 18f, 9f, 27f, 7f)
            poly(c, false, 6f, 22f, 14f, 26f)
            poly(c, false, 19f, 24f, 27f, 20f)
        }
        Ico.PtFile -> {
            poly(d, true, 8f, 4f, 19f, 4f, 25f, 10f, 25f, 28f, 8f, 28f)
            drawCircle(c, 2.4f * s, p(13f, 15f))
            drawCircle(c, 2.4f * s, p(19f, 20f))
            drawCircle(c, 2.4f * s, p(13f, 23f))
        }
        Ico.Globe -> {
            drawCircle(d, 11f * s, p(16f, 16f), style = stroke)
            drawOval(c, topLeft = p(10f, 5f), size = Size(12f * s, 22f * s), style = stroke)
            poly(c, false, 5f, 16f, 27f, 16f)
        }
        Ico.Convert -> {
            poly(c, false, 5f, 12f, 27f, 12f)
            poly(c, false, 21f, 7f, 27f, 12f, 21f, 17f)
            poly(d, false, 27f, 21f, 5f, 21f)
            poly(d, false, 11f, 16f, 5f, 21f, 11f, 26f)
        }
        Ico.Pafta -> {
            drawRect(d, topLeft = p(4f, 5f), size = Size(24f * s, 22f * s), style = stroke)
            drawRect(c, topLeft = p(8f, 9f), size = Size(16f * s, 9f * s), style = stroke)
            poly(d, false, 4f, 21f, 28f, 21f)
        }
        Ico.Pdf -> {
            poly(d, true, 8f, 4f, 19f, 4f, 25f, 10f, 25f, 28f, 8f, 28f)
            poly(c, false, 12f, 15f, 21f, 15f)
            poly(c, false, 12f, 19f, 21f, 19f)
            poly(c, false, 12f, 23f, 18f, 23f)
        }
        Ico.List -> {
            for (y in listOf(9f, 16f, 23f)) {
                poly(c, false, 11f, y, 27f, y)
                drawCircle(d, 1.8f * s, p(6f, y))
            }
        }
        Ico.Labels -> {
            drawCircle(d, 3f * s, p(8f, 22f))
            poly(c, false, 14f, 12f, 27f, 12f)
            poly(c, false, 14f, 22f, 22f, 22f)
        }
    }
}

// ---- Ribbon bileşenleri ----------------------------------------------------------

@Composable
fun RibbonButton(
    label: String,
    ico: Ico,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier
            .width(64.dp)
            .background(if (active) Hc.Active else Color.Transparent, shape)
            .border(1.dp, if (active) Hc.ActiveBorder else Color.Transparent, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconView(ico, 32.dp, enabled)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 12.sp,
            lineHeight = 14.sp,
            color = if (enabled) InkColor else Hc.Disabled,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
        )
    }
}

@Composable
private fun RibbonGroup(title: String, content: @Composable RowScope.() -> Unit) {
    Row {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) { content() }
            Spacer(Modifier.height(2.dp))
            Text(title, fontSize = 11.sp, color = MutedColor)
        }
        Box(Modifier.width(1.dp).height(84.dp).background(LineColor))
    }
}

@Composable
private fun ToolBtn(st: CadState, tool: Tool, label: String, ico: Ico) {
    RibbonButton(label, ico, active = st.tool == tool) { st.selectTool(tool) }
}

private enum class RibbonTab(val label: String) {
    Dosya("Dosya"), Giris("Giriş"), Duzenle("Düzenle"), Harita("Harita"), Cikti("Çıktı"), Goruntu("Görünüm"),
}

private fun savePaftaPdf(st: CadState, io: FileIo) {
    if (st.doc.shapes.isEmpty()) { st.infoText = "Çizim boş."; return }
    st.paftaShow = true
    runCatching {
        buildPaftaPdf(st.doc, st.pafta, st.showPointNo, st.showPointZ, st.hLabel, st.vLabel)
    }.onSuccess { io.save("pafta.pdf", it) }
        .onFailure { st.infoText = "PDF oluşturulamadı: ${it.message}" }
}

private fun saveAreaReport(st: CadState, io: FileIo) {
    runCatching { buildAreaReportPdf(st.doc, st.hLabel, st.vLabel) }
        .onSuccess { io.save("alan_listesi.pdf", it) }
        .onFailure { st.infoText = "Rapor oluşturulamadı: ${it.message}" }
}

@Composable
private fun EditGroup(st: CadState) {
    RibbonGroup("Düzenleme Araçları") {
        ToolBtn(st, Tool.Select, "Seç", Ico.Select)
        ToolBtn(st, Tool.Delete, "Sil", Ico.Delete)
        ToolBtn(st, Tool.Move, "Kaydır", Ico.Move)
        ToolBtn(st, Tool.Copy, "Kopyala", Ico.Copy)
        ToolBtn(st, Tool.Rotate, "Döndür", Ico.Rotate)
        ToolBtn(st, Tool.Scale, "Ölçekle", Ico.Scale)
        ToolBtn(st, Tool.Parallel, "Paralel Al", Ico.Offset)
        ToolBtn(st, Tool.Trim, "Kes", Ico.Trim)
        ToolBtn(st, Tool.Extend, "Uzat", Ico.Extend)
        RibbonButton("Parçala", Ico.Explode) { st.explodeSelection() }
        RibbonButton("Alan Adı", Ico.Labels) { st.openAreaName() }
    }
}

@Composable
private fun ProjectGroup(ws: Workspace) {
    RibbonGroup("Projeler") {
        RibbonButton("Projeye Taşı", Ico.Move, enabled = ws.projects.isNotEmpty()) { ws.startTransfer(true) }
        RibbonButton("Projeye Kopyala", Ico.Copy) { ws.startTransfer(false) }
    }
}

@Composable
fun Ribbon(ws: Workspace, io: FileIo) {
    val st = ws.active.st
    var tab by remember { mutableStateOf(RibbonTab.Giris) }

    Column(Modifier.fillMaxWidth().background(Hc.TabStrip)) {
        // Sekmeler
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RibbonTab.entries.forEach { t ->
                val sel = t == tab
                Text(
                    t.label,
                    fontSize = 13.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                    color = InkColor,
                    modifier = Modifier
                        .background(if (sel) Hc.Panel else Color.Transparent)
                        .clickable { tab = t }
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(LineColor))

        // İçerik
        Row(
            Modifier
                .fillMaxWidth()
                .background(Hc.Panel)
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Start,
        ) {
            when (tab) {
                RibbonTab.Dosya -> {
                    RibbonGroup("Dosya") {
                        RibbonButton("Yeni Proje", Ico.New) { ws.newProject() }
                        RibbonButton("Aç (DXF/NCZ)", Ico.Open) { io.openDrawing() }
                        RibbonButton("DXF Kaydet", Ico.Save) { ws.save(ws.active, io) }
                        RibbonButton("NCZ Kaydet (deneysel)", Ico.Save) { ws.saveNcz(ws.active, io) }
                        RibbonButton("Projeyi Kapat", Ico.Delete) { ws.requestClose(ws.active) }
                    }
                    ProjectGroup(ws)
                    RibbonGroup("Nokta Dosyası") {
                        RibbonButton("Nokta Dosyası Aç", Ico.PtFile) { io.openPoints() }
                        RibbonButton("Nokta Listesi Kaydet", Ico.List) {
                            io.save("noktalar.txt", pointListText(st.doc).toByteArray(Charsets.UTF_8))
                        }
                    }
                    RibbonGroup("Geçmiş") {
                        RibbonButton("Geri Al", Ico.Undo, enabled = st.doc.canUndo) { st.undo() }
                        RibbonButton("Yinele", Ico.Redo, enabled = st.doc.canRedo) { st.redo() }
                    }
                }
                RibbonTab.Giris -> {
                    RibbonGroup("Çizim Araçları") {
                        ToolBtn(st, Tool.Line, "Çizgi", Ico.Line)
                        ToolBtn(st, Tool.Poly, "Çoklu Doğru", Ico.Poly)
                        ToolBtn(st, Tool.Area, "Alan", Ico.Area)
                        ToolBtn(st, Tool.Point, "Nokta", Ico.Point)
                        ToolBtn(st, Tool.Circle, "Daire", Ico.Circle)
                        ToolBtn(st, Tool.Rect, "Dörtgen", Ico.Rect)
                        ToolBtn(st, Tool.Arc, "Yay", Ico.Arc)
                        ToolBtn(st, Tool.Text, "Yazı", Ico.Text)
                    }
                    RibbonGroup("Sorgu Araçları") {
                        ToolBtn(st, Tool.Info, "Obje Özellikleri", Ico.Info)
                        ToolBtn(st, Tool.Xyz, "XYZ Sor", Ico.Xyz)
                        ToolBtn(st, Tool.Ruler, "Cetvel", Ico.Ruler)
                    }
                    EditGroup(st)
                    RibbonGroup("Görüntü Araçları") {
                        RibbonButton("Limit Bul", Ico.Fit) { st.zoomExtents() }
                        RibbonButton("Yeniden Çiz", Ico.Redraw) { st.pending = emptyList() }
                        RibbonButton("Önceki Pencere", Ico.Prev) { st.previousView() }
                        ToolBtn(st, Tool.ZoomWindow, "Pencere Büyüt", Ico.ZoomWin)
                    }
                }
                RibbonTab.Duzenle -> {
                    RibbonGroup("Geçmiş") {
                        RibbonButton("Geri Al", Ico.Undo, enabled = st.doc.canUndo) { st.undo() }
                        RibbonButton("Yinele", Ico.Redo, enabled = st.doc.canRedo) { st.redo() }
                    }
                    EditGroup(st)
                    ProjectGroup(ws)
                }
                RibbonTab.Harita -> {
                    RibbonGroup("Nokta Dosyası") {
                        RibbonButton("Nokta Dosyası Aç", Ico.PtFile) { io.openPoints() }
                        RibbonButton("Nokta Adları", Ico.Labels, active = st.showPointNo) { st.showPointNo = !st.showPointNo }
                        RibbonButton("Nokta Kotları", Ico.Labels, active = st.showPointZ) { st.showPointZ = !st.showPointZ }
                        RibbonButton("Nokta Listesi Kaydet", Ico.List) {
                            io.save("noktalar.txt", pointListText(st.doc).toByteArray(Charsets.UTF_8))
                        }
                    }
                    RibbonGroup("Koordinat Sistemi") {
                        RibbonButton("Sistem", Ico.Globe) { st.dialog = Dlg.Crs }
                        RibbonButton("Dönüştür", Ico.Convert) { st.dialog = Dlg.Convert }
                        ToolBtn(st, Tool.Xyz, "XYZ Sor", Ico.Xyz)
                    }
                }
                RibbonTab.Cikti -> {
                    RibbonGroup("Pafta") {
                        RibbonButton("Pafta Ayarları", Ico.Pafta) { st.dialog = Dlg.Pafta }
                        ToolBtn(st, Tool.PaftaPlace, "Pafta Yerleştir", Ico.Select)
                        RibbonButton("Otomatik Sığdır", Ico.Fit) {
                            val a = autoPafta(st.doc, st.pafta)
                            if (a == null) st.infoText = "Çizim boş." else { st.pafta = a; st.paftaShow = true }
                        }
                        RibbonButton("Çerçeve", Ico.Rect, active = st.paftaShow) { st.paftaShow = !st.paftaShow }
                    }
                    RibbonGroup("Çıktı") {
                        RibbonButton("Pafta PDF", Ico.Pdf) { savePaftaPdf(st, io) }
                        RibbonButton("Alan Listesi PDF", Ico.List) { saveAreaReport(st, io) }
                    }
                }
                RibbonTab.Goruntu -> {
                    RibbonGroup("Görüntü Araçları") {
                        RibbonButton("Limit Bul", Ico.Fit) { st.zoomExtents() }
                        RibbonButton("Önceki Pencere", Ico.Prev) { st.previousView() }
                        ToolBtn(st, Tool.ZoomWindow, "Pencere Büyüt", Ico.ZoomWin)
                    }
                    RibbonGroup("Pencereler") {
                        RibbonButton("Katmanlar", Ico.Labels, active = ws.layerPanelOpen) { ws.layerPanelOpen = !ws.layerPanelOpen }
                    }
                    RibbonGroup("Etiketler") {
                        RibbonButton("Nokta Adları", Ico.Labels, active = st.showPointNo) { st.showPointNo = !st.showPointNo }
                        RibbonButton("Nokta Kotları", Ico.Labels, active = st.showPointZ) { st.showPointZ = !st.showPointZ }
                        RibbonButton("Alan Adları", Ico.Labels, active = st.showAreaNames) { st.showAreaNames = !st.showAreaNames }
                        RibbonButton("Alan Değerleri", Ico.Labels, active = st.showAreas) { st.showAreas = !st.showAreas }
                    }
                    RibbonGroup("Yardımcılar") {
                        RibbonButton("Izgara (F9)", Ico.Grid, active = st.gridOn) { st.gridOn = !st.gridOn }
                        RibbonButton("Nesne (F3)", Ico.Snap, active = st.objectSnap) { st.objectSnap = !st.objectSnap }
                        RibbonButton("Ortho (F8)", Ico.Ortho, active = st.ortho) { st.ortho = !st.ortho }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(LineColor))
    }
}

/** Ribbon'un altındaki küçük hızlı erişim çubuğu. */
@Composable
fun QuickBar(ws: Workspace, io: FileIo) {
    val st = ws.active.st
    Row(
        Modifier.fillMaxWidth().background(Hc.Panel2).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuickIcon(Ico.New, true) { ws.newProject() }
        QuickIcon(Ico.Open, true) { io.openDrawing() }
        QuickIcon(Ico.Save, true) { ws.save(ws.active, io) }
        QuickIcon(Ico.Undo, st.doc.canUndo) { st.undo() }
        QuickIcon(Ico.Redo, st.doc.canRedo) { st.redo() }
        QuickIcon(Ico.Select, true) { st.selectTool(Tool.Select) }
        QuickIcon(Ico.Fit, true) { st.zoomExtents() }
        Spacer(Modifier.width(16.dp))
        Text("HARECAD", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Hc.Title)
    }
}

@Composable
private fun QuickIcon(ico: Ico, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(4.dp),
    ) {
        IconView(ico, 20.dp, enabled)
    }
}
