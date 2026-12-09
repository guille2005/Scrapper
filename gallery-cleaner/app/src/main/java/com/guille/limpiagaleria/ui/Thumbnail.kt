package com.guille.limpiagaleria.ui

import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Caché en memoria de miniaturas (1/8 de la memoria de la app) para que el scroll vaya fluido. */
private object ThumbCache {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }
    fun get(uri: Uri, size: Int): ImageBitmap? = cache.get("$uri@$size")
    fun put(uri: Uri, size: Int, bmp: ImageBitmap) { cache.put("$uri@$size", bmp) }
}

/** Miniatura cargada desde el propio móvil (sin internet ni librerías externas). */
@Composable
fun Thumbnail(
    uri: Uri,
    sizePx: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val cached = ThumbCache.get(uri, sizePx)
    val state by produceState<Result<ImageBitmap>?>(cached?.let { Result.success(it) }, uri, sizePx) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null).asImageBitmap()
                    .also { ThumbCache.put(uri, sizePx, it) }
            }
        }
    }
    val bitmap = state?.getOrNull()
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (state?.isFailure == true) Text("Sin vista previa", style = MaterialTheme.typography.labelSmall)
        }
    }
}
