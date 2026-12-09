package com.example.minicad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun to255(v: Float): Int = Math.round(v * 255f).coerceIn(0, 255)

private fun hexOf(r: Int, g: Int, b: Int): String = String.format("%02X%02X%02X", r, g, b)

/** Katman rengi seçici: RGB değerleri, #RRGGBB kodu ya da palet üzerinden. */
@Composable
fun LayerColorDialog(layerName: String, initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    var rs by remember { mutableStateOf(to255(initial.red).toString()) }
    var gs by remember { mutableStateOf(to255(initial.green).toString()) }
    var bs by remember { mutableStateOf(to255(initial.blue).toString()) }
    var hex by remember { mutableStateOf(hexOf(to255(initial.red), to255(initial.green), to255(initial.blue))) }

    val rv = rs.toIntOrNull()?.coerceIn(0, 255)
    val gv = gs.toIntOrNull()?.coerceIn(0, 255)
    val bv = bs.toIntOrNull()?.coerceIn(0, 255)
    val valid = rv != null && gv != null && bv != null
    val cur = if (valid) Color(rv!!, gv!!, bv!!) else initial

    fun setAll(c: Color) {
        val r = to255(c.red); val g = to255(c.green); val b = to255(c.blue)
        rs = r.toString(); gs = g.toString(); bs = b.toString()
        hex = hexOf(r, g, b)
    }

    fun syncHex() {
        val r = rs.toIntOrNull(); val g = gs.toIntOrNull(); val b = bs.toIntOrNull()
        if (r != null && g != null && b != null) {
            hex = hexOf(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
        }
    }

    // Palet: 5 ton satırı (10 renk tonu) + gri satırı
    val palette = remember {
        val rows = ArrayList<List<Color>>()
        val shades = listOf(1f to 1f, 1f to 0.75f, 0.6f to 1f, 0.35f to 1f, 1f to 0.45f)
        for ((sat, v) in shades) {
            rows.add((0 until 10).map { Color.hsv(it * 36f, sat, v) })
        }
        rows.add((0 until 10).map { val g = (it * 255) / 9; Color(g, g, g) })
        rows
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Katman rengi: $layerName") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(cur)
                            .border(1.dp, Color.Gray),
                    )
                    Spacer(Modifier.size(12.dp))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { v ->
                            val t = v.removePrefix("#").uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                            hex = t
                            if (t.length == 6) {
                                rs = t.substring(0, 2).toInt(16).toString()
                                gs = t.substring(2, 4).toInt(16).toString()
                                bs = t.substring(4, 6).toInt(16).toString()
                            }
                        },
                        label = { Text("Hex (RRGGBB)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = rs,
                        onValueChange = { rs = it.filter { c -> c.isDigit() }.take(3); syncHex() },
                        label = { Text("R") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gs,
                        onValueChange = { gs = it.filter { c -> c.isDigit() }.take(3); syncHex() },
                        label = { Text("G") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = bs,
                        onValueChange = { bs = it.filter { c -> c.isDigit() }.take(3); syncHex() },
                        label = { Text("B") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "Palet",
                    fontSize = 12.sp,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                palette.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(bottom = 3.dp)) {
                        row.forEach { c ->
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .background(c)
                                    .border(if (c == cur) 2.dp else 1.dp, if (c == cur) Color.White else Color.DarkGray)
                                    .clickable { setAll(c) },
                            )
                        }
                    }
                }
                if (!valid) {
                    Text("RGB değerleri 0-255 arasında olmalı.", fontSize = 12.sp, color = Color(0xFFFF8A80), modifier = Modifier.padding(top = 6.dp))
                }
                Box(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { if (valid) onPick(cur) }, enabled = valid) { Text("Tamam") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}
