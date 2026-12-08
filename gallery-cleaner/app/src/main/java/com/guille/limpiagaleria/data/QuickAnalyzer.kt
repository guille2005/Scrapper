package com.guille.limpiagaleria.data

import android.content.ContentResolver
import kotlinx.coroutines.ensureActive
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Análisis rápido: capturas de pantalla y duplicados exactos. Solo lectura. */
class QuickAnalyzer(private val resolver: ContentResolver) {

    fun screenshots(images: List<MediaImage>): List<MediaImage> =
        images.filter(Folders::isScreenshot).sortedByDescending { it.dateMillis }

    /**
     * Duplicados EXACTOS: mismo tamaño en bytes y mismo hash SHA-256 del contenido.
     * Solo se calcula el hash de las fotos que comparten tamaño con otra.
     * En cada grupo se conserva la más antigua.
     */
    suspend fun exactDuplicates(
        images: List<MediaImage>,
        onProgress: (ScanProgress) -> Unit,
    ): List<DuplicateGroup> {
        val sameSizeGroups = images
            .filter { it.sizeBytes > 0 }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }

        val total = sameSizeGroups.sumOf { it.size }
        var done = 0
        val groups = ArrayList<DuplicateGroup>()

        for (group in sameSizeGroups) {
            val byHash = HashMap<String, MutableList<MediaImage>>()
            for (img in group) {
                coroutineContext.ensureActive()
                val hash = sha256(img)
                if (hash != null) byHash.getOrPut(hash) { ArrayList() } += img
                done++
                if (done % 5 == 0 || done == total) {
                    onProgress(ScanProgress("Buscando duplicados exactos ($done de $total)…", done.toFloat() / total))
                }
            }
            for (same in byHash.values) {
                if (same.size < 2) continue
                val sorted = same.sortedWith(compareBy({ it.dateMillis }, { it.id }))
                groups += DuplicateGroup(sorted.first(), sorted.drop(1))
            }
        }
        return groups.sortedByDescending { g -> g.copies.sumOf { it.sizeBytes } }
    }

    private fun sha256(img: MediaImage): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = resolver.openInputStream(img.uri) ?: return null
            input.use {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = it.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { b -> "%02x".format(b) }
        } catch (e: Exception) {
            null // Si no se puede leer una foto, no se considera duplicada.
        }
    }
}
