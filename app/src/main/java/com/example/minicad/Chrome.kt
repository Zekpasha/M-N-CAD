package com.example.minicad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Katman paneli genişliği (dp). */
const val LAYER_PANEL_DP = 230f

@Composable
private fun ChromeChip(label: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .background(if (on) Hc.Active else Color.Transparent, shape)
            .border(1.dp, if (on) Hc.ActiveBorder else Hc.Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            (if (on) "▾ " else "▸ ") + label,
            fontSize = 12.sp,
            color = if (on) Color.White else Hc.Muted,
        )
    }
}

/** Bölümleri gizleyip gösteren ince çubuk (her zaman görünür). Gizlenen bölümün yeri çizim alanına katılır. */
@Composable
fun ChromeBar(ws: Workspace) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Hc.Panel2)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChromeChip("Menü", ws.menuOpen) { ws.menuOpen = !ws.menuOpen }
        ChromeChip("Yakalama", ws.snapOpen) { ws.snapOpen = !ws.snapOpen }
        ChromeChip("Katmanlar", ws.layerPanelOpen) { ws.layerPanelOpen = !ws.layerPanelOpen }
        ChromeChip("Komut", ws.cmdOpen) { ws.cmdOpen = !ws.cmdOpen }
        ChromeChip("Durum", ws.statusOpen) { ws.statusOpen = !ws.statusOpen }
    }
}

/** Katman paneli çizim alanının ÜSTÜNDE durur; gizlenince altında kalan çizim görünür. */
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
            LayerPanel(st, Modifier.width(LAYER_PANEL_DP.dp).fillMaxHeight())
            Box(Modifier.width(1.dp).fillMaxHeight().background(Hc.Line))
        }
    }
    Box(
        Modifier
            .align(Alignment.TopStart)
            .padding(start = if (openNow) (LAYER_PANEL_DP + 1f).dp else 0.dp, top = 8.dp)
            .width(20.dp)
            .height(48.dp)
            .background(Hc.Panel)
            .border(1.dp, Hc.Line)
            .clickable { ws.layerPanelOpen = !ws.layerPanelOpen },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (openNow) "◀" else "▶", fontSize = 11.sp, color = Hc.Ink)
    }
}
