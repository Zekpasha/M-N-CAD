package com.example.minicad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Açık bir proje: kendi belgesi, görünümü ve seçimi vardır. */
class Project(val id: Int, name: String) {
    val doc = CadDocument()
    val st = CadState(doc)
    var name by mutableStateOf(name)
    var untitled by mutableStateOf(true)
    private var saved by mutableStateOf<List<Shape>>(doc.shapes)

    /** Son kayıttan beri nesneler değişti mi. */
    val dirty: Boolean get() = doc.shapes !== saved

    fun markSaved() { saved = doc.shapes }
}

/** Açık projelerin listesi ve aktif proje. */
class Workspace {
    val projects = mutableStateListOf<Project>()
    var activeIndex by mutableIntStateOf(0)
    var closeRequest by mutableStateOf<Project?>(null)
    /** Gizlenebilir bölümler (true = görünür). Katman paneli çizim alanının üstünde durur. */
    var layerPanelOpen by mutableStateOf(true)
    var menuOpen by mutableStateOf(true)
    var snapOpen by mutableStateOf(true)
    var cmdOpen by mutableStateOf(true)
    var statusOpen by mutableStateOf(true)
    /** Nesne aktarma penceresi: null kapalı, true taşı, false kopyala. */
    var transferMove by mutableStateOf<Boolean?>(null)
    /** Son açılan NCZ'nin şablon bilgisi; NCZ kaydı bunu kullanır (deneysel). */
    var nczSource: NczSource? = null
    private var lastCanvas = IntSize.Zero
    private var nextId = 1

    init { newProject() }

    val active: Project get() = projects[activeIndex.coerceIn(0, projects.size - 1)]

    fun onCanvasSize(size: IntSize) {
        lastCanvas = size
        projects.forEach { it.st.onCanvasSize(size) }
    }

    fun newProject(): Project {
        val prev = projects.getOrNull(activeIndex)
        val p = Project(nextId, "Proje $nextId")
        nextId++
        if (prev != null) p.st.inheritSettings(prev.st)
        if (lastCanvas.width > 0) p.st.onCanvasSize(lastCanvas)
        projects.add(p)
        select(projects.size - 1)
        return p
    }

    fun select(i: Int) {
        if (i !in projects.indices) return
        val old = projects.getOrNull(activeIndex)
        if (old != null && i != activeIndex) {
            old.st.cursor = null
            old.st.cmdText = ""
            old.st.boxStart = null
        }
        activeIndex = i
    }

    fun next() {
        if (projects.size > 1) select((activeIndex + 1) % projects.size)
    }

    /** DXF'i yeni projede açar; aktif proje boş ve adsızsa onu kullanır. */
    fun openAsProject(fileName: String, r: DxfImportResult) {
        val a = active
        val p = if (a.untitled && a.doc.shapes.isEmpty()) a else newProject()
        p.name = fileName.substringBeforeLast('.').ifBlank { fileName }
        p.untitled = false
        p.st.applyImport(fileName, r)
        if (r.ncz != null) nczSource = r.ncz
        p.markSaved()
        select(projects.indexOf(p))
    }

    private fun safeName(n: String): String {
        val s = n.map { if (it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' || it == ' ') it else '_' }
            .joinToString("").trim()
        return s.ifBlank { "cizim" }
    }

    /** Projeyi DXF olarak kaydeder; başarılı olursa kaydedildi sayar ve then çalışır. */
    fun save(p: Project, io: FileIo, then: (() -> Unit)? = null) {
        val bytes = p.doc.toDxf().toByteArray(Charsets.US_ASCII)
        io.save("${safeName(p.name)}.dxf", bytes) { ok ->
            if (ok) {
                p.markSaved()
                p.untitled = false
                then?.invoke()
            }
        }
    }

    /** DENEYSEL: projeyi, açılmış NCZ'nin şablonuyla YENİ bir .ncz dosyası olarak kaydeder. */
    fun saveNcz(p: Project, io: FileIo) {
        val src = nczSource
        if (src == null) {
            p.st.infoText = "NCZ olarak kaydetmek için önce bir NCZ dosyası açılmalı: şablon olarak onun başlığı kullanılır."
            return
        }
        val r = buildNcz(p.doc, src)
        val bytes = r.bytes
        io.save("${safeName(p.name)}_yeni.ncz", bytes) { ok ->
            if (ok) {
                p.st.infoText = "NCZ (DENEYSEL) yazıldı.\n\nÖzgün haliyle korunan: ${r.reused}\nŞablondan üretilen: ${r.generated}" +
                    "\nOkunamayan nesne kaydı korunan: ${r.kept}" +
                    (if (r.lost > 0) "\nYazılamayan: ${r.lost}" else "") +
                    "\n\nDosya Netcad ile sınanmadı. Netcad'de açılmazsa DXF kaydını kullanın. Orijinal NCZ'nin üzerine yazmayın."
            }
        }
    }

    /** Kapatma isteği: değişiklik varsa önce sorar. */
    fun requestClose(p: Project) {
        if (p.dirty) closeRequest = p else closeNow(p)
    }

    fun closeNow(p: Project) {
        val i = projects.indexOf(p)
        if (i < 0) return
        closeRequest = null
        projects.removeAt(i)
        if (projects.isEmpty()) {
            newProject()
            return
        }
        activeIndex = when {
            i < activeIndex -> activeIndex - 1
            i == activeIndex -> minOf(i, projects.size - 1)
            else -> activeIndex
        }
    }

    /** Aktif projedeki seçili nesneleri hedef projeye taşır ya da kopyalar. */
    fun transfer(src: Project, dst: Project, move: Boolean) {
        val sd = src.doc
        val dd = dst.doc
        val idx = src.st.selection.sorted().filter { it in sd.shapes.indices }
        if (idx.isEmpty() || src === dst) return
        val shapes = idx.map { sd.shapes[it] }
        val conv = sd.crs.defined && dd.crs.defined && sd.crs != dd.crs

        if (dd.shapes.isEmpty()) {
            if (conv) {
                val b = shapes.map { it.bounds() }
                val cx = (b.minOf { it[0] } + b.maxOf { it[2] }) / 2.0 + sd.originX
                val cy = (b.minOf { it[1] } + b.maxOf { it[3] }) / 2.0 + sd.originY
                val c = Geo.convert(sd.crs, dd.crs, cx, cy)
                dd.setOriginIfEmpty(Math.round(c.first / 1000.0) * 1000.0, Math.round(c.second / 1000.0) * 1000.0)
            } else {
                dd.setOriginIfEmpty(sd.originX, sd.originY)
                if (!dd.crs.defined) dd.crs = sd.crs
            }
        }
        val ox = dd.originX
        val oy = dd.originY
        val layerMap = HashMap<Int, Int>()
        val out = shapes.map { s ->
            val newLayer = layerMap.getOrPut(s.layer) {
                val l = sd.layer(s.layer)
                val existed = dd.layers.any { it.name.equals(l.name, ignoreCase = true) }
                val id = dd.ensureLayer(l.name)
                if (!existed) dd.updateLayer(id) { it.copy(color = l.color) }
                id
            }
            val moved: Shape = if (conv) {
                s.mapPoints { p ->
                    val r = Geo.convert(sd.crs, dd.crs, p.x + sd.originX, p.y + sd.originY)
                    Offset((r.first - ox).toFloat(), (r.second - oy).toFloat())
                }
            } else {
                s.movedBy(Offset((sd.originX - ox).toFloat(), (sd.originY - oy).toFloat()))
            }
            moved.onLayer(newLayer)
        }
        dd.addAll(out)
        if (move) sd.removeAll(idx.toSet())
        src.st.selection = emptySet()
        src.st.confirmed = false
        select(projects.indexOf(dst))
        dst.st.zoomExtents()
        dst.st.selection = (dd.shapes.size - out.size until dd.shapes.size).toSet()
        dst.st.infoText = "${out.size} nesne ${src.name} → ${dst.name} projesine ${if (move) "taşındı" else "kopyalandı"}." +
            (if (conv) "\nKoordinat sistemleri farklı olduğu için nesneler dönüştürüldü." else "")
    }
}

// ---- Arayüz ------------------------------------------------------------------------------

/** Birden fazla proje açıkken, yakalama çubuğunun altında proje adları. */
@Composable
fun ProjectBar(ws: Workspace) {
    if (ws.projects.size < 2) return
    Row(
        Modifier
            .fillMaxWidth()
            .background(Hc.TabStrip)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Projeler", fontSize = 11.sp, color = Hc.Muted)
        ws.projects.forEachIndexed { i, p ->
            val on = i == ws.activeIndex
            val shape = RoundedCornerShape(4.dp)
            Row(
                Modifier
                    .background(if (on) Hc.Active else Color.Transparent, shape)
                    .border(1.dp, if (on) Hc.ActiveBorder else Hc.Line, shape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    p.name + if (p.dirty) " •" else "",
                    fontSize = 12.sp,
                    color = if (on) Color.White else Hc.Muted,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clickable { ws.select(i) }.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                )
                Text(
                    "×",
                    fontSize = 14.sp,
                    color = if (on) Color.White else Hc.Muted,
                    modifier = Modifier.clickable { ws.requestClose(p) }.padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                )
            }
        }
    }
}

/** Kapatma onayı ve nesne aktarma pencereleri. */
@Composable
fun ProjectDialogs(ws: Workspace, io: FileIo) {
    ws.closeRequest?.let { p ->
        AlertDialog(
            onDismissRequest = { ws.closeRequest = null },
            title = { Text("Projeyi kapat") },
            text = { Text("\"${p.name}\" projesinde kaydedilmemiş değişiklikler var. Kapatmadan önce kaydedilsin mi?") },
            confirmButton = {
                TextButton({
                    ws.closeRequest = null
                    ws.save(p, io) { ws.closeNow(p) }
                }) { Text("Kaydet") }
            },
            dismissButton = {
                Row {
                    TextButton({ ws.closeNow(p) }) { Text("Kaydetme") }
                    TextButton({ ws.closeRequest = null }) { Text("İptal") }
                }
            },
        )
    }

    ws.transferMove?.let { move ->
        val src = ws.active
        val targets = ws.projects.filter { it !== src }
        AlertDialog(
            onDismissRequest = { ws.transferMove = null },
            title = { Text(if (move) "Projeye taşı" else "Projeye kopyala") },
            text = {
                Column {
                    Text("${src.st.selection.size} seçili nesne hangi projeye ${if (move) "taşınsın" else "kopyalansın"}?", fontSize = 13.sp)
                    targets.forEach { t ->
                        Row(Modifier.padding(top = 6.dp)) {
                            ChoiceChip(t.name, false) {
                                ws.transferMove = null
                                ws.transfer(src, t, move)
                            }
                        }
                    }
                    Row(Modifier.padding(top = 6.dp)) {
                        ChoiceChip("+ Yeni proje", false) {
                            ws.transferMove = null
                            val n = ws.newProject()
                            ws.select(ws.projects.indexOf(src))
                            ws.transfer(src, n, move)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ ws.transferMove = null }) { Text("İptal") } },
        )
    }
}

/** Seçili nesneleri başka projeye taşımayı/kopyalamayı başlatır. */
fun Workspace.startTransfer(move: Boolean) {
    val st = active.st
    if (st.selection.isEmpty()) {
        st.infoText = "Önce aktarılacak nesneleri seçin."
        return
    }
    transferMove = move
}
