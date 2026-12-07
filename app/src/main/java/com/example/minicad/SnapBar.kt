package com.example.minicad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Yakalama türüne göre imleç işareti (AutoCAD / Netcad benzeri). */
fun DrawScope.drawSnapMarker(
    type: SnapType,
    c: Offset,
    color: Color,
    r: Float = 7f,
    strokeW: Float = 2f,
) {
    val st = Stroke(width = strokeW)
    when (type) {
        SnapType.End -> drawRect(color, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = st)
        SnapType.Mid -> {
            val p = Path()
            p.moveTo(c.x, c.y - r); p.lineTo(c.x - r, c.y + r); p.lineTo(c.x + r, c.y + r); p.close()
            drawPath(p, color, style = st)
        }
        SnapType.Center -> drawCircle(color, r, c, style = st)
        SnapType.Quadrant -> {
            val p = Path()
            p.moveTo(c.x, c.y - r); p.lineTo(c.x + r, c.y); p.lineTo(c.x, c.y + r); p.lineTo(c.x - r, c.y); p.close()
            drawPath(p, color, style = st)
        }
        SnapType.Node -> {
            drawCircle(color, r, c, style = st)
            drawLine(color, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeW)
            drawLine(color, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), strokeW)
        }
        SnapType.Intersection -> {
            drawLine(color, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeW)
            drawLine(color, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), strokeW)
        }
        SnapType.Insert -> {
            drawRect(color, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = st)
            drawLine(color, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeW)
            drawLine(color, Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeW)
        }
        SnapType.Perp -> {
            drawLine(color, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y + r), strokeW)
            drawLine(color, Offset(c.x - r, c.y - r), Offset(c.x - r, c.y + r), strokeW)
            drawLine(color, Offset(c.x - r, c.y), Offset(c.x, c.y), strokeW)
            drawLine(color, Offset(c.x, c.y), Offset(c.x, c.y + r), strokeW)
        }
        SnapType.Nearest -> {
            val p = Path()
            p.moveTo(c.x - r, c.y - r); p.lineTo(c.x + r, c.y - r)
            p.lineTo(c.x - r, c.y + r); p.lineTo(c.x + r, c.y + r); p.close()
            drawPath(p, color, style = st)
        }
    }
}

@Composable
private fun SnapChip(
    label: String,
    active: Boolean,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier
            .background(if (active) Hc.Active else Color.Transparent, shape)
            .border(1.dp, if (active) Hc.ActiveBorder else Hc.Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading()
        Text(
            label,
            fontSize = 12.sp,
            color = if (active) Color.White else Hc.Muted,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun Divider() {
    Box(Modifier.width(1.dp).height(20.dp).background(Hc.Line))
}

/** Ribbon'un altındaki nokta yakalama seçenekleri çubuğu. Aktif olanlar vurgulanır. */
@Composable
fun SnapBar(st: CadState) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Hc.Panel2)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Yakalama", fontSize = 11.sp, color = Hc.Muted)
        SnapChip(
            "Nesne (F3)",
            active = st.objectSnap,
            leading = { IconView(Ico.Snap, 16.dp) },
        ) { st.objectSnap = !st.objectSnap }
        Divider()
        SnapType.entries.forEach { t ->
            val on = st.objectSnap && t in st.snapTypes
            SnapChip(
                t.label,
                active = on,
                leading = {
                    Canvas(Modifier.size(14.dp)) {
                        drawSnapMarker(
                            t, Offset(size.width / 2f, size.height / 2f),
                            if (on) Hc.Marker else Hc.Muted, r = 5f, strokeW = 1.8f,
                        )
                    }
                },
            ) { st.toggleSnap(t) }
        }
        Divider()
        SnapChip(
            "Izgara (F9)",
            active = st.gridOn,
            leading = { IconView(Ico.Grid, 16.dp) },
        ) { st.gridOn = !st.gridOn }
        SnapChip(
            "Ortho (F8)",
            active = st.ortho,
            leading = { IconView(Ico.Ortho, 16.dp) },
        ) { st.ortho = !st.ortho }
    }
}
