package com.example.minicad

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {

    private var pendingDxf: String? = null

    /** Açılmak üzere seçilen dosya (ad, içerik). CadScreen işleyince null yapılır. */
    private val openedFile = mutableStateOf<Pair<String, ByteArray>?>(null)

    private val saveLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val text = pendingDxf
            pendingDxf = null
            if (uri != null && text != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.US_ASCII)) }
                    Toast.makeText(this, "Kaydedildi", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Kaydedilemedi: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

    private val openLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null) openedFile.value = displayName(uri) to bytes
                } catch (e: Exception) {
                    Toast.makeText(this, "Dosya okunamadı: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "dosya"
        }
        return uri.lastPathSegment ?: "dosya"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CadScreen(
                    onExport = { dxf ->
                        pendingDxf = dxf
                        saveLauncher.launch("cizim.dxf")
                    },
                    onOpen = { openLauncher.launch(arrayOf("*/*")) },
                    openedFile = openedFile.value,
                    onOpenHandled = { openedFile.value = null },
                )
            }
        }
    }
}
