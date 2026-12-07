package com.example.minicad

/** Dosya açma / kaydetme işlemleri (MainActivity sağlar). */
class FileIo(
    val openDrawing: () -> Unit,
    val openPoints: () -> Unit,
    val save: (name: String, bytes: ByteArray) -> Unit,
)

/** Açılmak üzere seçilen dosya. kind: "dxf" ya da "points". */
class OpenedFile(val kind: String, val name: String, val bytes: ByteArray)

fun FileIo.saveDxf(doc: CadDocument) = save("cizim.dxf", doc.toDxf().toByteArray(Charsets.US_ASCII))
