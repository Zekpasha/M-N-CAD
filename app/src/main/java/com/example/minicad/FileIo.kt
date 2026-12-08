package com.example.minicad

/** Dosya açma / kaydetme işlemleri (MainActivity sağlar). */
class FileIo(
    val openDrawing: () -> Unit,
    val openPoints: () -> Unit,
    private val saveImpl: (String, ByteArray, ((Boolean) -> Unit)?) -> Unit,
) {
    /** Dosyayı kaydeder; onDone kullanıcı kaydı tamamlayınca (true) ya da vazgeçince (false) çağrılır. */
    fun save(name: String, bytes: ByteArray, onDone: ((Boolean) -> Unit)? = null) = saveImpl(name, bytes, onDone)
}

/** Açılmak üzere seçilen dosya. kind: "dxf" ya da "points". */
class OpenedFile(val kind: String, val name: String, val bytes: ByteArray)
