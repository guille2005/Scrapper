package com.guille.limpiagaleria.data

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Analiza la galería SOLO leyendo. Esta clase nunca borra ni modifica nada.
 */
class GalleryScanner(private val resolver: ContentResolver) {

    suspend fun scan(onProgress: (ScanProgress) -> Unit): List<Candidate> =
        withContext(Dispatchers.IO) {
            onProgress(ScanProgress("Leyendo la lista de fotos…", null))
            val images = queryImages()

            onProgress(ScanProgress("Buscando capturas de pantalla…", null))
            val screenshots = images.filter(::isScreenshot)

            val duplicates = findExactDuplicates(images, onProgress)

            // Primero los duplicados; luego las capturas que no estén ya en la lista.
            val alreadyListed = duplicates.map { it.image.id }.toHashSet()
            duplicates + screenshots
                .filter { it.id !in alreadyListed }
                .sortedByDescending { it.dateMillis }
                .map { Candidate(it, Reason.SCREENSHOT) }
        }

    private fun queryImages(): List<MediaImage> {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
        )
        val result = ArrayList<MediaImage>()
        // Por defecto MediaStore ya excluye lo que está en la papelera y lo pendiente.
        resolver.query(collection, projection, null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val wCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = if (c.isNull(takenCol)) 0L else c.getLong(takenCol)
                val added = if (c.isNull(addedCol)) 0L else c.getLong(addedCol) * 1000L
                result += MediaImage(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = c.getString(nameCol) ?: "",
                    relativePath = c.getString(pathCol) ?: "",
                    bucket = c.getString(bucketCol) ?: "",
                    sizeBytes = if (c.isNull(sizeCol)) 0L else c.getLong(sizeCol),
                    dateMillis = if (taken > 0) taken else added,
                    width = c.getInt(wCol),
                    height = c.getInt(hCol),
                )
            }
        }
        return result
    }

    private fun isScreenshot(img: MediaImage): Boolean {
        val path = img.relativePath.lowercase()
        val bucket = img.bucket.lowercase()
        val name = img.name.lowercase()
        return "screenshot" in path ||
            "captura" in path ||
            bucket == "screenshots" ||
            bucket.startsWith("capturas") ||
            name.startsWith("screenshot") ||
            name.startsWith("captura de pantalla")
    }

    /**
     * Duplicados EXACTOS: mismo tamaño en bytes y mismo hash SHA-256 del contenido.
     * Solo se calcula el hash de las fotos que comparten tamaño con otra, así es rápido.
     * En cada grupo se conserva la más antigua; el resto se proponen para borrar.
     */
    private suspend fun findExactDuplicates(
        images: List<MediaImage>,
        onProgress: (ScanProgress) -> Unit,
    ): List<Candidate> {
        val sameSizeGroups = images
            .filter { it.sizeBytes > 0 }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }

        val total = sameSizeGroups.sumOf { it.size }
        var done = 0
        val candidates = ArrayList<Candidate>()

        for (group in sameSizeGroups) {
            val byHash = HashMap<String, MutableList<MediaImage>>()
            for (img in group) {
                coroutineContext.ensureActive()
                val hash = sha256(img)
                if (hash != null) byHash.getOrPut(hash) { ArrayList() } += img
                done++
                if (done % 5 == 0 || done == total) {
                    onProgress(
                        ScanProgress(
                            "Comparando posibles duplicados ($done de $total)…",
                            done.toFloat() / total,
                        )
                    )
                }
            }
            for (same in byHash.values) {
                if (same.size < 2) continue
                val sorted = same.sortedWith(compareBy({ it.dateMillis }, { it.id }))
                val original = sorted.first()
                sorted.drop(1).forEach { candidates += Candidate(it, Reason.DUPLICATE, original) }
            }
        }
        return candidates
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
            null // Si no se puede leer una foto, simplemente no se considera duplicada.
        }
    }
}
