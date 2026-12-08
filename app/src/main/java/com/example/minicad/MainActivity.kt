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

    private var pendingBytes: ByteArray? = null
    private var pendingDone: ((Boolean) -> Unit)? = null
    private var openKind = "dxf"

    /** Açılmak üzere seçilen dosya. CadScreen işleyince null yapılır. */
    private val openedFile = mutableStateOf<OpenedFile?>(null)

    private val saveLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val data = pendingBytes
            val done = pendingDone
            pendingBytes = null
            pendingDone = null
            var ok = false
            if (uri != null && data != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    ok = true
                    Toast.makeText(this, "Kaydedildi", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Kaydedilemedi: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            done?.invoke(ok)
        }

    private val openLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null) openedFile.value = OpenedFile(openKind, displayName(uri), bytes)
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
        val io = FileIo(
            openDrawing = { openKind = "dxf"; openLauncher.launch(arrayOf("*/*")) },
            openPoints = { openKind = "points"; openLauncher.launch(arrayOf("*/*")) },
            saveImpl = { name, bytes, done ->
                pendingBytes = bytes
                pendingDone = done
                saveLauncher.launch(name)
            },
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CadScreen(
                    io = io,
                    openedFile = openedFile.value,
                    onOpenHandled = { openedFile.value = null },
                )
            }
        }
    }
}
