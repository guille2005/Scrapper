package com.guille.limpiagaleria.data

import android.net.Uri

/** Una foto de la galería tal como la devuelve MediaStore. */
data class MediaImage(
    val id: Long,
    val uri: Uri,
    val name: String,
    val relativePath: String,
    val bucket: String,
    val sizeBytes: Long,
    val dateMillis: Long,
    val width: Int,
    val height: Int,
)

enum class Reason { SCREENSHOT, DUPLICATE }

/**
 * Una foto propuesta para revisar.
 * Si es un duplicado, [original] es la copia que se conserva (nunca se propone borrarla).
 */
data class Candidate(
    val image: MediaImage,
    val reason: Reason,
    val original: MediaImage? = null,
)

enum class Decision { DELETE, KEEP }

data class ScanProgress(val message: String, val fraction: Float?)
