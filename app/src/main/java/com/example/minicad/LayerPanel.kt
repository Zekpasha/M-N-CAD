package com.example.minicad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PanelInk = Hc.Ink
private val PanelTitle = Hc.Title
private val PanelLine = Hc.Line

@Composable
fun LayerPanel(st: CadState, modifier: Modifier = Modifier) {
    var showAdd by remember { mutableStateOf(false) }
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }

    Column(modifier.background(Hc.Bg)) {
        Text(
            "Katman Yöneticisi",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = PanelTitle,
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 8.dp),
        )

        // Araç satırı: + / −
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PanelButton("+") { showAdd = true }
            PanelButton("−") {
                val id = st.currentLayer
                if (st.doc.removeLayer(id)) {
                    st.currentLayer = 0
                } else {
                    st.infoText = "Katman silinemedi. Katman 0 ve içinde nesne bulunan katmanlar silinemez."
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(PanelLine))

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val layers = st.doc.layers
            val seen = HashSet<String>()
            layers.forEach { layer ->
                val key = groupKey(layer.name)
                if (key == null) {
                    LayerRow(st, layer, 0)
                } else if (seen.add(key)) {
                    val parent = layers.firstOrNull { it.name == key }
                    val kids = layers.filter { it.name.startsWith(key + "_") }
                    GroupHeader(st, key, parent, kids, collapsed)
                    if (collapsed[key] != true) kids.forEach { LayerRow(st, it, 1) }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("Katman ${st.doc.layers.size}") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Yeni katman") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Katman adı") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = name.trim()
                    if (n.isNotEmpty()) st.currentLayer = st.doc.addLayer(n)
                    showAdd = false
                }) { Text("Ekle") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("İptal") } },
        )
    }
}

@Composable
private fun PanelButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(28.dp)
            .background(Hc.Panel)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 18.sp, color = PanelInk)
    }
}

@Composable
private fun LayerRow(st: CadState, layer: Layer, indent: Int = 0) {
    val isCurrent = st.currentLayer == layer.id
    Row(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(if (isCurrent) Hc.Active else Color.Transparent)
            .clickable { st.currentLayer = layer.id }
            .padding(start = 10.dp + (14 * indent).dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            layer.name,
            fontSize = 13.sp,
            color = if (layer.visible) PanelInk else Hc.Disabled,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        LineTypeButton(st, layer)
        Spacer(Modifier.width(6.dp))
        // Renk (tıklayınca RGB / palet penceresi açılır)
        var colorOpen by remember { mutableStateOf(false) }
        Box(
            Modifier
                .size(16.dp)
                .background(layer.color, CircleShape)
                .clickable { colorOpen = true },
        )
        if (colorOpen) {
            LayerColorDialog(
                layerName = layer.name,
                initial = layer.color,
                onDismiss = { colorOpen = false },
                onPick = { c ->
                    st.doc.updateLayer(layer.id) { it.copy(color = c) }
                    colorOpen = false
                },
            )
        }
        Spacer(Modifier.width(8.dp))
        // Görünürlük
        Box(Modifier.clickable { st.doc.updateLayer(layer.id) { it.copy(visible = !it.visible) } }.padding(2.dp)) {
            EyeIcon(layer.visible)
        }
        Spacer(Modifier.width(4.dp))
        // Kilit
        Box(Modifier.clickable { st.doc.updateLayer(layer.id) { it.copy(locked = !it.locked) } }.padding(2.dp)) {
            LockIcon(layer.locked)
        }
    }
}

@Composable
private fun EyeIcon(visible: Boolean) {
    val color = if (visible) Hc.IconDark else Hc.Disabled
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension / 18f
        drawOval(
            color,
            topLeft = Offset(1f * s, 4f * s),
            size = Size(16f * s, 10f * s),
            style = Stroke(width = 1.6f * s),
        )
        if (visible) {
            drawCircle(color, 2.6f * s, Offset(9f * s, 9f * s))
        } else {
            drawLine(
                color, Offset(2f * s, 16f * s), Offset(16f * s, 2f * s),
                strokeWidth = 1.8f * s, cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun LockIcon(locked: Boolean) {
    val color = if (locked) Hc.IconDark else Hc.Disabled
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension / 18f
        // Gövde
        drawRect(color, topLeft = Offset(3f * s, 8f * s), size = Size(12f * s, 8f * s))
        // Kulp (kilitliyse kapalı, değilse yana kaymış)
        val x = if (locked) 5f else 8f
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(x * s, 1.5f * s),
            size = Size(8f * s, 10f * s),
            style = Stroke(width = 1.8f * s),
        )
    }
}


/** "@tabaka" ana tabaka, "@tabaka_alttabaka" alt tabakadır; anahtar "@tabaka". */
private fun groupKey(name: String): String? = if (name.startsWith("@")) name.substringBefore('_') else null

@Composable
private fun GroupHeader(
    st: CadState,
    key: String,
    parent: Layer?,
    kids: List<Layer>,
    collapsed: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Boolean>,
) {
    val all = listOfNotNull(parent) + kids
    val visible = parent?.visible ?: kids.any { it.visible }
    val locked = parent?.locked ?: (kids.isNotEmpty() && kids.all { it.locked })
    val isCurrent = parent != null && st.currentLayer == parent.id
    val closed = collapsed[key] == true
    Row(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(if (isCurrent) Hc.Active else Hc.Panel)
            .clickable { if (parent != null) st.currentLayer = parent.id }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clickable { collapsed[key] = !closed },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (closed) "▸" else "▾", fontSize = 14.sp, color = PanelInk)
        }
        Text(
            parent?.name ?: key,
            fontSize = 13.sp,
            color = if (visible) PanelInk else Hc.Disabled,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (kids.isNotEmpty()) {
            Text("${kids.size}", fontSize = 11.sp, color = Hc.Disabled)
            Spacer(Modifier.width(6.dp))
        }
        if (parent != null) {
            LineTypeButton(st, parent)
            Spacer(Modifier.width(6.dp))
            var colorOpen by remember { mutableStateOf(false) }
            Box(
                Modifier.size(16.dp).background(parent.color, CircleShape).clickable { colorOpen = true },
            )
            if (colorOpen) {
                LayerColorDialog(
                    layerName = parent.name,
                    initial = parent.color,
                    onDismiss = { colorOpen = false },
                    onPick = { c ->
                        st.doc.updateLayer(parent.id) { it.copy(color = c) }
                        colorOpen = false
                    },
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        // Ana tabakayı aç/kapatınca tüm alt tabakalar da aynı duruma geçer.
        Box(
            Modifier.clickable {
                val nv = !visible
                all.forEach { l -> st.doc.updateLayer(l.id) { it.copy(visible = nv) } }
            }.padding(2.dp),
        ) { EyeIcon(visible) }
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier.clickable {
                val nv = !locked
                all.forEach { l -> st.doc.updateLayer(l.id) { it.copy(locked = nv) } }
            }.padding(2.dp),
        ) { LockIcon(locked) }
    }
}


private fun dashEffect(lt: LineType): PathEffect? = lt.dash?.let { PathEffect.dashPathEffect(it, 0f) }

/** Katmanın çizgi tipini gösteren küçük düğme; tıklayınca çizgi tipi listesi açılır. */
@Composable
private fun LineTypeButton(st: CadState, layer: Layer) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .width(36.dp)
            .height(18.dp)
            .background(Color(0xFF14171B))
            .border(1.dp, PanelLine)
            .clickable { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(18.dp).padding(horizontal = 4.dp)) {
            drawLine(
                PanelInk, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f),
                strokeWidth = 2f, pathEffect = dashEffect(layer.lineType),
            )
        }
    }
    if (open) {
        val ink = LocalContentColor.current
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Çizgi tipi: ${layer.name}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LineType.entries.forEach { lt ->
                        val sel = lt == layer.lineType
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(if (sel) Color(0x33448AFF) else Color.Transparent)
                                .clickable {
                                    st.doc.updateLayer(layer.id) { it.copy(lineType = lt) }
                                    open = false
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Canvas(Modifier.width(110.dp).height(16.dp)) {
                                drawLine(
                                    ink, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f),
                                    strokeWidth = 2.5f, pathEffect = dashEffect(lt),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(lt.label, fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Kapat") } },
        )
    }
}

/** Katman paneli çizim alanının üstünde durur; sağ kenarındaki tutamakla gizlenip gösterilir. */
@Composable
fun BoxScope.LayerOverlay(ws: Workspace, st: CadState) {
    val openNow = ws.layerPanelOpen
    if (openNow) {
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                // Panelin altındaki çizim alanına dokunuş/fare olayları geçmesin.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                },
        ) {
            LayerPanel(st, Modifier.width(230.dp).fillMaxHeight())
            Box(Modifier.width(1.dp).fillMaxHeight().background(Hc.Line))
        }
    }
    Box(
        Modifier
            .align(Alignment.TopStart)
            .padding(start = if (openNow) 231.dp else 0.dp, top = 8.dp)
            .width(20.dp)
            .height(48.dp)
            .background(Hc.Panel)
            .border(1.dp, Hc.Line)
            .clickable { ws.layerPanelOpen = !ws.layerPanelOpen },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (openNow) "◀" else "▶", fontSize = 11.sp, color = PanelInk)
    }
}
