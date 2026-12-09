package com.example.minicad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChoiceChip(label: String, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Text(
        label,
        fontSize = 13.sp,
        color = if (active) Color.White else Hc.Muted,
        modifier = Modifier
            .background(if (active) Hc.Active else Color.Transparent, shape)
            .border(1.dp, if (active) Hc.ActiveBorder else Hc.Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun CrsPicker(value: Crs, onChange: (Crs) -> Unit) {
    val utm = value.k0 < 0.99995
    val cms = if (utm) Crs.Cm6 else Crs.Cm3
    Text("Datum", fontSize = 12.sp, color = Hc.Muted)
    ChipRow {
        Datum.entries.forEach { d ->
            ChoiceChip(d.label, value.datum == d) { onChange(value.copy(defined = true, datum = d)) }
        }
    }
    Text("Projeksiyon", fontSize = 12.sp, color = Hc.Muted)
    ChipRow {
        ChoiceChip("TM 3°", !utm) {
            val cm = if (value.cm in Crs.Cm3) value.cm else 33
            onChange(value.copy(defined = true, k0 = 1.0, cm = cm))
        }
        ChoiceChip("UTM 6°", utm) {
            val cm = if (value.cm in Crs.Cm6) value.cm else Crs.Cm6.minByOrNull { kotlin.math.abs(it - value.cm) } ?: 33
            onChange(value.copy(defined = true, k0 = Crs.K_UTM, cm = cm))
        }
    }
    Text("Orta meridyen (DOM)", fontSize = 12.sp, color = Hc.Muted)
    ChipRow {
        cms.forEach { c -> ChoiceChip("$c°", value.cm == c) { onChange(value.copy(defined = true, cm = c)) } }
    }
}

private fun dec(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

/** Çizimin koordinat sistemini ve eksen adlandırmasını belirler. */
@Composable
fun CrsDialog(st: CadState) {
    var crs by remember { mutableStateOf(if (st.doc.crs.defined) st.doc.crs else Crs(true)) }
    AlertDialog(
        onDismissRequest = { st.dialog = Dlg.None },
        title = { Text("Koordinat Sistemi") },
        text = {
            Column {
                Text("Çizimdeki koordinatların hangi sistemde olduğunu belirtin. Koordinatlar değişmez.", fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                CrsPicker(crs) { crs = it }
                Spacer(Modifier.height(6.dp))
                Text("Eksen adları", fontSize = 12.sp, color = Hc.Muted)
                ChipRow {
                    ChoiceChip("Y (doğu), X (kuzey)", st.trAxes) { st.trAxes = true }
                    ChoiceChip("X (doğu), Y (kuzey)", !st.trAxes) { st.trAxes = false }
                }
            }
        },
        confirmButton = { TextButton({ st.declareCrs(crs); st.dialog = Dlg.None }) { Text("Uygula") } },
        dismissButton = {
            Row {
                TextButton({ st.declareCrs(Crs.Default); st.dialog = Dlg.None }) { Text("Tanımsız yap") }
                TextButton({ st.dialog = Dlg.None }) { Text("İptal") }
            }
        },
    )
}

/** Nokta hesaplayıcı ve tüm çizimi dönüştürme. */
@Composable
fun ConvertDialog(st: CadState) {
    val from = st.doc.crs
    var to by remember { mutableStateOf(if (from.defined) from.copy(datum = if (from.datum == Datum.ED50) Datum.ITRF96 else Datum.ED50) else Crs(true)) }
    var h by remember { mutableStateOf("") }
    var v by remember { mutableStateOf("") }
    val hv = dec(h)
    val vv = dec(v)
    val result = if (from.defined && hv != null && vv != null) {
        // Girdi sırası: yatay eksen (Y/doğu), düşey eksen (X/kuzey)
        val r = Geo.convert(from, to, hv, vv)
        val g = Geo.toGeodetic(to, r.first, r.second)
        "${st.hLabel}: ${num(r.first, 3)}\n${st.vLabel}: ${num(r.second, 3)}\n" +
            "Enlem: ${Geo.dms(g.first, true)}\nBoylam: ${Geo.dms(g.second, false)}"
    } else ""
    AlertDialog(
        onDismissRequest = { st.dialog = Dlg.None },
        title = { Text("Koordinat Dönüştür") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!from.defined) {
                    Text("Önce Harita → Koordinat Sistemi ile çizimin sistemini tanımlayın.")
                } else {
                    Text("Kaynak: ${from.label}", fontSize = 12.sp, color = Hc.Muted)
                    Text("Hedef sistem", fontSize = 12.sp, color = Hc.Muted)
                    CrsPicker(to) { to = it }
                    Spacer(Modifier.height(6.dp))
                    Row {
                        OutlinedTextField(
                            value = h, onValueChange = { h = it }, label = { Text(st.hLabel) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).padding(end = 4.dp),
                        )
                        OutlinedTextField(
                            value = v, onValueChange = { v = it }, label = { Text(st.vLabel) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).padding(start = 4.dp),
                        )
                    }
                    if (result.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(result, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "ED50 ↔ ITRF96 dönüşümü Türkiye için tek bir 7 parametreli dönüşümdür (≈2 m).",
                        fontSize = 11.sp, color = Hc.Muted,
                    )
                }
            }
        },
        confirmButton = {
            if (from.defined) {
                TextButton({ st.convertDrawing(to); st.dialog = Dlg.None }) { Text("Tüm çizimi dönüştür") }
            } else {
                TextButton({ st.dialog = Dlg.Crs }) { Text("Sistemi tanımla") }
            }
        },
        dismissButton = { TextButton({ st.dialog = Dlg.None }) { Text("Kapat") } },
    )
}

/** Pafta ayarları. */
@Composable
fun PaftaDialog(st: CadState) {
    var ps by remember { mutableStateOf(st.pafta) }
    AlertDialog(
        onDismissRequest = { st.dialog = Dlg.None },
        title = { Text("Pafta Ayarları") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Kağıt", fontSize = 12.sp, color = Hc.Muted)
                ChipRow { Paper.entries.forEach { p -> ChoiceChip(p.label, ps.paper == p) { ps = ps.copy(paper = p) } } }
                ChipRow {
                    ChoiceChip("Yatay", ps.landscape) { ps = ps.copy(landscape = true) }
                    ChoiceChip("Dikey", !ps.landscape) { ps = ps.copy(landscape = false) }
                }
                Text("Ölçek", fontSize = 12.sp, color = Hc.Muted)
                ChipRow { PaftaScales.forEach { s -> ChoiceChip("1/$s", ps.scale == s) { ps = ps.copy(scale = s) } } }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = ps.project, onValueChange = { ps = ps.copy(project = it) },
                    label = { Text("Proje adı") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = ps.title, onValueChange = { ps = ps.copy(title = it) },
                    label = { Text("Pafta adı / no") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                OutlinedTextField(
                    value = ps.drawn, onValueChange = { ps = ps.copy(drawn = it) },
                    label = { Text("Çizen") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Çerçeve alanı: ${num(ps.worldW, 1)} × ${num(ps.worldH, 1)} m (çizim biriminin metre olduğu varsayılır).",
                    fontSize = 11.sp, color = Hc.Muted,
                )
            }
        },
        confirmButton = {
            TextButton({ st.pafta = ps; st.paftaShow = true; st.dialog = Dlg.None }) { Text("Tamam") }
        },
        dismissButton = {
            Row {
                TextButton({
                    val auto = autoPafta(st.doc, ps)
                    if (auto != null) ps = auto
                }) { Text("Otomatik sığdır") }
                TextButton({ st.dialog = Dlg.None }) { Text("İptal") }
            }
        },
    )
}

/** Nokta dosyası içe aktarma: sütun düzeni seçimi ve önizleme. */
@Composable
fun PointImportDialog(st: CadState) {
    val file = st.pendingPoints ?: return
    var cols by remember { mutableStateOf(PointCols.NEKZ) }
    val parsed = remember(cols, file) { runCatching { parsePointFile(file.second, cols) }.getOrNull() }
    AlertDialog(
        onDismissRequest = { st.pendingPoints = null; st.dialog = Dlg.None },
        title = { Text("Nokta Dosyası") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(file.first, fontSize = 12.sp, color = Hc.Muted)
                Text("Sütun düzeni", fontSize = 12.sp, color = Hc.Muted)
                PointCols.entries.forEach { c ->
                    Row(Modifier.padding(vertical = 2.dp)) { ChoiceChip(c.label, cols == c) { cols = c } }
                }
                Spacer(Modifier.height(6.dp))
                if (parsed == null || parsed.points.isEmpty()) {
                    Text("Bu düzenle nokta okunamadı.", fontSize = 13.sp)
                } else {
                    Text("${parsed.points.size} nokta okundu, ${parsed.skippedLines} satır atlandı.", fontSize = 13.sp)
                    parsed.points.take(3).forEach {
                        Text(
                            "${it.no}  ${st.hLabel}=${num(it.east, 3)}  ${st.vLabel}=${num(it.north, 3)}" +
                                (it.z?.let { z -> "  Z=${num(z, 3)}" } ?: ""),
                            fontSize = 12.sp, color = Hc.Muted,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    parsed?.let { st.importPoints(file.first, it) }
                    st.pendingPoints = null
                    st.dialog = Dlg.None
                },
                enabled = parsed != null && parsed.points.isNotEmpty(),
            ) { Text("Aktar") }
        },
        dismissButton = { TextButton({ st.pendingPoints = null; st.dialog = Dlg.None }) { Text("İptal") } },
    )
}

@Composable
fun Dialogs(st: CadState) {
    when (st.dialog) {
        Dlg.Crs -> CrsDialog(st)
        Dlg.Convert -> ConvertDialog(st)
        Dlg.Pafta -> PaftaDialog(st)
        Dlg.PointImport -> if (st.pendingPoints != null) PointImportDialog(st)
        Dlg.AreaName -> AreaNameDialog(st)
        Dlg.None -> Unit
    }
}

@Composable
private fun AreaNameDialog(st: CadState) {
    var name by remember { mutableStateOf(st.firstAreaName()) }
    AlertDialog(
        onDismissRequest = { st.dialog = Dlg.None },
        title = { Text("Alan adı") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Alan adı (ör. 4792/1)") },
            )
        },
        confirmButton = {
            TextButton({ st.setAreaName(name); st.dialog = Dlg.None }) { Text("Tamam") }
        },
        dismissButton = { TextButton({ st.dialog = Dlg.None }) { Text("İptal") } },
    )
}
