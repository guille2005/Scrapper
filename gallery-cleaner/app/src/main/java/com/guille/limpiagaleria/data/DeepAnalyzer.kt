package com.guille.limpiagaleria.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/** Lo que calculamos de cada foto (todo en el móvil). */
data class Features(
    val dhash: Long,
    val blur: Float,
    val labels: Map<String, Float>,
    /** Palabras de texto detectadas; -1 si no se ha mirado. */
    val words: Int,
    /** Fracción de la imagen que es completamente lisa (dibujos, fondos de color, rótulos). */
    val flat: Float,
    /** Franja lisa (blanca o negra) arriba o abajo, típica de los memes con texto. */
    val band: Boolean,
)

/**
 * Análisis profundo: huella visual (para fotos parecidas), nitidez, etiquetas de contenido
 * (comida, etc.) y texto (memes). Usa modelos de ML Kit incluidos en la app: no necesita internet.
 * Guarda los resultados en una caché privada para que la siguiente vez sea casi instantáneo.
 */
class DeepAnalyzer(private val context: Context) {

    private val cacheFile = File(context.filesDir, "analisis_v2.tsv")

    suspend fun analyze(
        images: List<MediaImage>,
        onProgress: (ScanProgress) -> Unit,
    ): Map<Long, Features> {
        val cache = loadCache()
        val result = HashMap<Long, Features>()
        val pending = ArrayList<MediaImage>()
        for (img in images) {
            val hit = cache[img.id]
            if (hit != null && hit.first == key(img)) result[img.id] = hit.second else pending += img
        }

        if (pending.isNotEmpty()) {
            val labeler = ImageLabeling.getClient(
                ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build()
            )
            val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                pending.forEachIndexed { i, img ->
                    coroutineContext.ensureActive()
                    features(img, labeler, ocr)?.let { result[img.id] = it }
                    if (i % 10 == 0 || i == pending.size - 1) {
                        onProgress(
                            ScanProgress(
                                "Analizando fotos (${i + 1} de ${pending.size})…",
                                (i + 1f) / pending.size,
                            )
                        )
                    }
                    if (i % 300 == 299) saveCache(images, result)
                }
            } finally {
                labeler.close()
                ocr.close()
                saveCache(images, result)
            }
        }
        return result
    }

    private fun features(
        img: MediaImage,
        labeler: com.google.mlkit.vision.label.ImageLabeler,
        ocr: com.google.mlkit.vision.text.TextRecognizer,
    ): Features? = try {
        // Las recibidas se miran con más resolución para leer bien el texto.
        val side = if (Folders.isReceived(img)) 1024 else 512
        var bmp = context.contentResolver.loadThumbnail(img.uri, Size(side, side), null)
        if (bmp.config != Bitmap.Config.ARGB_8888) bmp = bmp.copy(Bitmap.Config.ARGB_8888, false)

        val labels = Tasks.await(labeler.process(InputImage.fromBitmap(bmp, 0)))
            .associate { it.text to it.confidence }

        val words = if (Folders.isReceived(img)) {
            Tasks.await(ocr.process(InputImage.fromBitmap(bmp, 0))).text
                .split(Regex("\\s+"))
                .count { w -> w.count { it.isLetter() } >= 2 }
        } else -1

        val st = pixelStats(bmp)
        Features(dhash(bmp), st.blur, labels, words, st.flat, st.band)
    } catch (e: Exception) {
        null
    }

    /** Huella visual de 64 bits: fotos parecidas tienen huellas parecidas. */
    private fun dhash(bmp: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(bmp, 9, 8, true)
        val px = IntArray(72)
        s.getPixels(px, 0, 9, 0, 0, 9, 8)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            if (gray(px[y * 9 + x]) > gray(px[y * 9 + x + 1])) hash = hash or (1L shl bit)
            bit++
        }
        return hash
    }

    private class PixelStats(val blur: Float, val flat: Float, val band: Boolean)

    /**
     * Nitidez (varianza del laplaciano: bajo = borrosa), fracción de zonas lisas y si hay una
     * franja lisa blanca/negra arriba o abajo.
     */
    private fun pixelStats(bmp: Bitmap): PixelStats {
        val scale = 256f / maxOf(bmp.width, bmp.height)
        val w = maxOf(3, (bmp.width * scale).toInt())
        val h = maxOf(3, (bmp.height * scale).toInt())
        val s = Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = IntArray(w * h)
        s.getPixels(px, 0, w, 0, 0, w, h)
        val g = FloatArray(w * h) { gray(px[it]) }
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        var flatCount = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val lap = g[i - 1] + g[i + 1] + g[i - w] + g[i + w] - 4 * g[i]
            sum += lap
            sumSq += lap * lap
            if (abs(lap) < 1.5f) flatCount++
            n++
        }
        if (n == 0) return PixelStats(0f, 0f, false)
        val mean = sum / n
        val bandRows = maxOf(1, (h * 0.16f).toInt())
        fun isBand(from: Int): Boolean {
            var light = 0
            var dark = 0
            val total = bandRows * w
            for (y in from until from + bandRows) for (x in 0 until w) {
                val v = g[y * w + x]
                if (v > 215f) light++ else if (v < 40f) dark++
            }
            return light >= total * 0.7f || dark >= total * 0.7f
        }
        val band = isBand(0) || isBand(h - bandRows)
        return PixelStats((sumSq / n - mean * mean).toFloat(), flatCount.toFloat() / n, band)
    }

    private fun gray(c: Int): Float =
        0.299f * ((c shr 16) and 0xff) + 0.587f * ((c shr 8) and 0xff) + 0.114f * (c and 0xff)

    /* ------------------------------ Caché ------------------------------ */

    private fun key(img: MediaImage) = "${img.dateModified}:${img.sizeBytes}"

    private fun loadCache(): Map<Long, Pair<String, Features>> {
        if (!cacheFile.exists()) return emptyMap()
        val map = HashMap<Long, Pair<String, Features>>()
        try {
            cacheFile.forEachLine { line ->
                val p = line.split('\t')
                if (p.size < 8) return@forEachLine
                val labels = if (p[4].isEmpty()) emptyMap() else p[4].split(',').associate {
                    val (k, v) = it.split('=')
                    k to v.toFloat()
                }
                map[p[0].toLong()] = p[1] to Features(
                    p[2].toLong(), p[3].toFloat(), labels, p[5].toInt(), p[6].toFloat(), p[7] == "1",
                )
            }
        } catch (e: Exception) {
            return emptyMap() // caché dañada: se recalcula
        }
        return map
    }

    private fun saveCache(images: List<MediaImage>, result: Map<Long, Features>) {
        try {
            val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                for (img in images) {
                    val f = result[img.id] ?: continue
                    val labels = f.labels.entries.joinToString(",") {
                        "${it.key.replace(Regex("[,=\\t\\n]"), " ")}=${it.value}"
                    }
                    w.write("${img.id}\t${key(img)}\t${f.dhash}\t${f.blur}\t$labels\t${f.words}\t${f.flat}\t${if (f.band) 1 else 0}\n")
                }
            }
            tmp.renameTo(cacheFile)
        } catch (e: Exception) {
            // Si no se puede guardar la caché no pasa nada: la próxima vez se recalcula.
        }
    }
}

/** Reglas para convertir las características en categorías. */
object Classifier {
    private val FOOD = setOf(
        "food", "cuisine", "dish", "dessert", "fast food", "pizza", "cake", "bread", "fruit",
        "vegetable", "meat", "seafood", "sushi", "pasta", "salad", "soup", "cookie", "ice cream",
        "hamburger", "sandwich", "cheese", "breakfast", "lunch", "dinner", "baked goods",
        "noodle", "rice", "chocolate", "snack", "taco", "steak",
    )
    private val MEMEISH = setOf(
        "meme", "cartoon", "comics", "poster", "comic book", "font", "text", "illustration",
        "animation", "anime", "art", "drawing", "sketch", "logo", "graphics", "brand", "advertising",
    )
    private val PHOTOISH = setOf(
        "selfie", "smile", "skin", "beard", "eyelash", "sky", "beach", "mountain", "plant", "flower",
        "tree", "lake", "river", "sunset", "pet", "dog", "cat", "car", "building", "room", "bedroom",
    )

    /**
     * Probabilidad aproximada (0–1) de que una imagen recibida sea un meme o "basura":
     * texto grande, franjas blancas/negras con texto, dibujos y zonas lisas, tamaños que no son de cámara.
     */
    fun memeScore(img: MediaImage, f: Features): Float {
        var s = 0f
        val words = maxOf(0, f.words)
        s += minOf(words, 15) / 15f * 0.40f
        if (words in 1..2) s += 0.05f
        val memeLabel = f.labels.filterKeys { it.lowercase() in MEMEISH }.values.maxOrNull() ?: 0f
        s += memeLabel * 0.30f
        if (f.band) s += 0.20f
        if (f.flat > 0.35f) s += 0.15f
        if (!cameraLike(img)) s += 0.10f else s -= 0.10f
        val photoLabel = f.labels.filterKeys { it.lowercase() in PHOTOISH }.values.maxOrNull() ?: 0f
        if (photoLabel > 0.75f && words < 3) s -= 0.20f
        if (Folders.mentionsMeme(img)) s += 0.5f
        return s.coerceIn(0f, 1f)
    }

    const val LIKELY_MEME = 0.40f

    /** Proporción y tamaño típicos de una foto de cámara (4:3, 16:9, 3:2…) reenviada. */
    private fun cameraLike(img: MediaImage): Boolean {
        val long = maxOf(img.width, img.height)
        val short = minOf(img.width, img.height)
        if (long < 1000 || short == 0) return false
        val r = long.toFloat() / short
        return listOf(4f / 3f, 16f / 9f, 3f / 2f, 2f, 20f / 9f, 19.5f / 9f).any { abs(r - it) < 0.03f }
    }

    fun isFood(img: MediaImage, f: Features): Boolean =
        !Folders.isScreenshot(img) && f.labels.any { (k, v) -> k.lowercase() in FOOD && v >= 0.7f }

    fun isBlurry(img: MediaImage, f: Features): Boolean =
        Folders.isCamera(img) && f.blur in 0f..BLUR_THRESHOLD

    private const val BLUR_THRESHOLD = 40f

    /**
     * Agrupa fotos parecidas comparando sus huellas visuales:
     * - fotos hechas con menos de 1 hora de diferencia: bastante parecidas (ráfagas);
     * - cualquier fecha: casi idénticas (la misma foto reenviada o recomprimida).
     */
    fun similarGroups(images: List<MediaImage>, features: Map<Long, Features>): List<SimilarGroup> {
        val items = images
            .filter { !Folders.isScreenshot(it) }
            .mapNotNull { img -> features[img.id]?.let { img to it } }
            // Imágenes lisas (todo negro, todo blanco…) dan huellas engañosas.
            .filter { (_, f) -> java.lang.Long.bitCount(f.dhash) in 6..58 }
            .sortedBy { it.first.dateMillis }
        val n = items.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val next = parent[c]; parent[c] = r; c = next }
            return r
        }
        fun union(a: Int, b: Int) { parent[find(a)] = find(b) }
        fun dist(a: Int, b: Int) = java.lang.Long.bitCount(items[a].second.dhash xor items[b].second.dhash)

        val hour = 60 * 60 * 1000L
        for (i in 0 until n) {
            var j = i + 1
            while (j < n && items[j].first.dateMillis - items[i].first.dateMillis <= hour) {
                if (dist(i, j) <= 10) union(i, j)
                j++
            }
        }
        if (n <= 20000) {
            for (i in 0 until n) for (j in i + 1 until n) if (dist(i, j) <= 4) union(i, j)
        }

        return (0 until n).groupBy { find(it) }.values
            .filter { it.size > 1 }
            .map { idx ->
                val group = idx.map { items[it] }
                val best = group.maxWith(
                    compareBy<Pair<MediaImage, Features>>({ it.first.pixels }, { it.second.blur }, { it.first.sizeBytes })
                )
                SimilarGroup(group.map { it.first }.sortedBy { it.dateMillis }, best.first.id)
            }
            .sortedByDescending { g -> g.images.maxOf { it.dateMillis } }
    }
}
