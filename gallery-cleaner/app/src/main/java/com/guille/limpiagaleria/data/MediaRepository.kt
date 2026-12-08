package com.guille.limpiagaleria.data

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.MediaStore

/** Lee la lista de fotos. Solo lectura: nunca modifica nada. */
class MediaRepository(private val resolver: ContentResolver) {

    fun queryImages(): List<MediaImage> {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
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
            val modCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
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
                    dateModified = if (c.isNull(modCol)) 0L else c.getLong(modCol),
                    width = c.getInt(wCol),
                    height = c.getInt(hCol),
                )
            }
        }
        return result
    }
}

object Folders {
    fun isScreenshot(img: MediaImage): Boolean {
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

    private val received = listOf(
        "whatsapp", "telegram", "instagram", "twitter", "reddit", "download", "facebook",
        "messenger", "tiktok", "pinterest", "signal", "discord", "meme",
    )

    /** Imágenes recibidas o descargadas (no hechas con la cámara). */
    fun isReceived(img: MediaImage): Boolean {
        val p = (img.relativePath + "/" + img.bucket).lowercase()
        return received.any { it in p }
    }

    fun mentionsMeme(img: MediaImage): Boolean =
        "meme" in (img.relativePath + "/" + img.name).lowercase()

    fun isCamera(img: MediaImage): Boolean {
        val p = img.relativePath.lowercase()
        return p.startsWith("dcim/") && !isScreenshot(img)
    }
}
