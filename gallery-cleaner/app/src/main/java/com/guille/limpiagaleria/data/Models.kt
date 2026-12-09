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
    val dateModified: Long,
    val width: Int,
    val height: Int,
) {
    val pixels: Long get() = width.toLong() * height.toLong()
}

enum class Category(val emoji: String, val title: String, val description: String) {
    DUPLICATES("👯", "Duplicados exactos", "Copias idénticas byte a byte. Se conserva siempre el original."),
    SIMILAR("🔍", "Fotos parecidas", "Ráfagas y fotos casi iguales. Tú eliges cuál se queda."),
    SCREENSHOTS("📱", "Capturas de pantalla", "Revísalas deslizando."),
    MEMES(
        "🤣", "Memes y WhatsApp",
        "Todo lo recibido por WhatsApp, Telegram, descargas… ordenado de más a menos meme. Bórralo de golpe.",
    ),
    FOOD("🍕", "Comida", "Fotos de platos y comida."),
    BLURRY("🌫️", "Posiblemente borrosas", "Fotos de cámara movidas o desenfocadas."),
}

/** Un grupo de duplicados exactos: el original se queda, las copias se proponen para borrar. */
data class DuplicateGroup(val original: MediaImage, val copies: List<MediaImage>)

/** Un grupo de fotos parecidas. [suggestedKeep] es la que proponemos conservar. */
data class SimilarGroup(val images: List<MediaImage>, val suggestedKeep: Long)

/** Lo que hemos encontrado en la galería. Las listas null aún se están analizando. */
data class Library(
    val totalImages: Int,
    val screenshots: List<MediaImage>,
    val duplicates: List<DuplicateGroup>,
    val similar: List<SimilarGroup>? = null,
    /** Imágenes recibidas, ordenadas de más a menos "meme". */
    val memes: List<MediaImage>? = null,
    val memeScores: Map<Long, Float> = emptyMap(),
    val textWords: Map<Long, Int> = emptyMap(),
    val food: List<MediaImage>? = null,
    val blurry: List<MediaImage>? = null,
) {
    fun imagesOf(c: Category): List<MediaImage>? = when (c) {
        Category.DUPLICATES -> duplicates.flatMap { it.copies }
        Category.SIMILAR -> similar?.flatMap { it.images }
        Category.SCREENSHOTS -> screenshots
        Category.MEMES -> memes
        Category.FOOD -> food
        Category.BLURRY -> blurry
    }

    /** Quita de todas las categorías las fotos ya enviadas a la papelera. */
    fun without(ids: Set<Long>): Library {
        fun List<MediaImage>.f() = filter { it.id !in ids }
        return copy(
            screenshots = screenshots.f(),
            duplicates = duplicates
                .filter { it.original.id !in ids }
                .map { it.copy(copies = it.copies.f()) }
                .filter { it.copies.isNotEmpty() },
            similar = similar
                ?.map { g -> g.copy(images = g.images.f()) }
                ?.filter { it.images.size > 1 }
                ?.map { g ->
                    if (g.images.any { it.id == g.suggestedKeep }) g
                    else g.copy(suggestedKeep = g.images.first().id)
                },
            memes = memes?.f(),
            food = food?.f(),
            blurry = blurry?.f(),
        )
    }
}

data class ScanProgress(val message: String, val fraction: Float?)
