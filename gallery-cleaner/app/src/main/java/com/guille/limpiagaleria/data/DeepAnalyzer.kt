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

/** Lo que calculamos de cada foto (todo en el móvil). */
data class Features(
    val dhash: Long,
    val blur: Float,
    val labels: Map<String, Float>,
    /** Palabras de texto detectadas; -1 si no se ha mirado. */
    val words: Int,
)

/**
 * Análisis profundo: huella visual (para fotos parecidas), nitidez, etiquetas de contenido
 * (comida, etc.) y texto (memes). Usa modelos de ML Kit incluidos en la app: no necesita internet.
 * Guarda los resultados en una caché privada para que la siguiente vez sea casi instantáneo.
 */
class DeepAnalyzer(private val context: Context) {

    private val cacheFile = File(context.filesDir, "analisis_v1.tsv")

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
        var bmp = context.contentResolver.loadThumbnail(img.uri, Size(512, 512), null)
        if (bmp.config != Bitmap.Config.ARGB_8888) bmp = bmp.copy(Bitmap.Config.ARGB_8888, false)

        val labels = Tasks.await(labeler.process(InputImage.fromBitmap(bmp, 0)))
            .associate { it.text to it.confidence }

        val words = if (Folders.isReceived(img)) {
            Tasks.await(ocr.process(InputImage.fromBitmap(bmp, 0))).text
                .split(Regex("\\s+"))
                .count { w -> w.count { it.isLetter() } >= 2 }
        } else -1

        Features(dhash(bmp), blurScore(bmp), labels, words)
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

    /** Nitidez (varianza del laplaciano). Valores bajos = foto borrosa. */
    private fun blurScore(bmp: Bitmap): Float {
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
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val lap = g[i - 1] + g[i + 1] + g[i - w] + g[i + w] - 4 * g[i]
            sum += lap
            sumSq += lap * lap
            n++
        }
        if (n == 0) return 0f
        val mean = sum / n
        return (sumSq / n - mean * mean).toFloat()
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
                if (p.size < 6) return@forEachLine
                val labels = if (p[4].isEmpty()) emptyMap() else p[4].split(',').associate {
                    val (k, v) = it.split('=')
                    k to v.toFloat()
                }
                map[p[0].toLong()] = p[1] to Features(p[2].toLong(), p[3].toFloat(), labels, p[5].toInt())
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
                    w.write("${img.id}\t${key(img)}\t${f.dhash}\t${f.blur}\t$labels\t${f.words}\n")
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
    private val MEMEISH = setOf("meme", "cartoon", "comics", "poster", "comic book", "font", "text")

    fun isFood(img: MediaImage, f: Features): Boolean =
        !Folders.isScreenshot(img) && f.labels.any { (k, v) -> k.lowercase() in FOOD && v >= 0.7f }

    fun isMeme(img: MediaImage, f: Features): Boolean {
        if (Folders.isScreenshot(img)) return false
        if (Folders.mentionsMeme(img)) return true
        if (!Folders.isReceived(img)) return false
        return f.words >= 4 || f.labels.any { (k, v) -> k.lowercase() in MEMEISH && v >= 0.6f }
    }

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
