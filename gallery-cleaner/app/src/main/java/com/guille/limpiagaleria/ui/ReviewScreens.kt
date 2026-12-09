package com.guille.limpiagaleria.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.guille.limpiagaleria.data.Category
import com.guille.limpiagaleria.data.Classifier
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import com.guille.limpiagaleria.data.MediaImage
import com.guille.limpiagaleria.ui.theme.DeleteRed
import com.guille.limpiagaleria.ui.theme.KeepGreen
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Al salir con fotos marcadas, pregunta antes de perder las decisiones. */
@Composable
private fun ExitGuard(hasMarks: Boolean, onExit: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    BackHandler { if (hasMarks) ask = true else onExit() }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("¿Salir de la revisión?") },
            text = { Text("Se perderán las fotos marcadas. No se borrará nada.") },
            confirmButton = { TextButton(onClick = { ask = false; onExit() }) { Text("Salir") } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Seguir revisando") } },
        )
    }
}

/* ------------------------------ Deslizar ------------------------------ */

@Composable
fun SwipeScreen(state: UiState, vm: CleanerViewModel) {
    val ses = state.session ?: return
    val current = state.current ?: return
    ExitGuard(ses.marked.isNotEmpty(), vm::goHome)

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${ses.category.emoji} ${ses.index + 1} de ${ses.items.size}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text("Para borrar: ${ses.marked.size}", color = DeleteRed)
        }
        LinearProgressIndicator(
            progress = { ses.index.toFloat() / ses.items.size },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            key(current.id) {
                SwipeCard(
                    img = current,
                    label = ses.category.title,
                    onDelete = { vm.decide(delete = true) },
                    onKeep = { vm.decide(delete = false) },
                )
            }
        }

        Text(
            "Desliza ← para borrar · → para guardar",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.decide(delete = true) },
                colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) { Text("Borrar") }
            OutlinedButton(onClick = vm::undo, enabled = ses.history.isNotEmpty()) { Text("Deshacer") }
            Button(
                onClick = { vm.decide(delete = false) },
                colors = ButtonDefaults.buttonColors(containerColor = KeepGreen, contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) { Text("Guardar") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = vm::switchToGrid) { Text("Ver todas en cuadrícula") }
            TextButton(onClick = vm::finishToSummary) { Text("Terminar y ver resumen") }
        }
    }
}

@Composable
private fun SwipeCard(img: MediaImage, label: String, onDelete: () -> Unit, onKeep: () -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val threshold = widthPx * 0.28f
    var offset by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Card(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = offset
                rotationZ = (offset / widthPx) * 12f
            }
            .pointerInput(img.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (!leaving) scope.launch {
                            when {
                                offset < -threshold -> {
                                    leaving = true
                                    animate(offset, -widthPx * 1.5f) { v, _ -> offset = v }
                                    onDelete()
                                }
                                offset > threshold -> {
                                    leaving = true
                                    animate(offset, widthPx * 1.5f) { v, _ -> offset = v }
                                    onKeep()
                                }
                                else -> animate(offset, 0f) { v, _ -> offset = v }
                            }
                        }
                    },
                    onDragCancel = { scope.launch { animate(offset, 0f) { v, _ -> offset = v } } },
                    onHorizontalDrag = { change, amount ->
                        if (!leaving) {
                            change.consume()
                            offset += amount
                        }
                    },
                )
            },
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Thumbnail(
                    uri = img.uri,
                    sizePx = 1080,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black),
                )
                Column(Modifier.padding(12.dp)) {
                    AssistChip(onClick = {}, label = { Text(label) })
                    Text(img.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(
                        "${formatDate(img.dateMillis)} · ${Formatter.formatShortFileSize(context, img.sizeBytes)}" +
                            " · ${img.relativePath}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val alpha = (abs(offset) / threshold).coerceIn(0f, 1f)
            if (offset != 0f) {
                val deleting = offset < 0
                Text(
                    if (deleting) "BORRAR" else "GUARDAR",
                    color = if (deleting) DeleteRed else KeepGreen,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(if (deleting) Alignment.TopEnd else Alignment.TopStart)
                        .padding(20.dp)
                        .graphicsLayer { this.alpha = alpha }
                        .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                        .border(3.dp, if (deleting) DeleteRed else KeepGreen, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/* ------------------------------ Cuadrícula ------------------------------ */

/**
 * Todas las fotos de la categoría a la vista, ya marcadas para borrar.
 * Tocar = desmarcar/marcar · mantener pulsado = ver en grande.
 */
private enum class GridFilter(val label: String) {
    ALL("Todo"), LIKELY("Memes probables"), TEXT("Con texto"), REST("Resto")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GridScreen(state: UiState, vm: CleanerViewModel) {
    val ses = state.session ?: return
    val lib = state.library ?: return
    val context = LocalContext.current
    val trash = rememberTrashAction(vm)
    BackHandler { vm.goHome() }

    val isMemes = ses.category == Category.MEMES
    var filter by remember { mutableStateOf(GridFilter.ALL) }
    fun likely(img: MediaImage) = (lib.memeScores[img.id] ?: 0f) >= Classifier.LIKELY_MEME
    fun hasText(img: MediaImage) = (lib.textWords[img.id] ?: 0) >= 3
    fun matches(f: GridFilter, img: MediaImage) = when (f) {
        GridFilter.ALL -> true
        GridFilter.LIKELY -> likely(img)
        GridFilter.TEXT -> hasText(img)
        GridFilter.REST -> !likely(img)
    }

    val all = ses.items
    val photos = if (isMemes) all.filter { matches(filter, it) } else all
    val selected = all.filter { it.id in ses.marked }
    val bytes = selected.sumOf { it.sizeBytes }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            "${ses.category.emoji} ${ses.category.title}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            if (isMemes) {
                "${all.size} imágenes recibidas, de más a menos meme. Vienen marcados (🗑) los memes probables. " +
                    "Toca para cambiar; mantén pulsado para ampliar. \"Marcar\" y \"Desmarcar\" afectan a lo que ves."
            } else {
                "${all.size} fotos. Todas vienen marcadas para borrar (🗑). Toca las que quieras salvar (✓); " +
                    "mantén pulsado para verlas en grande."
            },
            style = MaterialTheme.typography.bodySmall,
        )
        if (isMemes) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GridFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text("${f.label} (${all.count { matches(f, it) }})") },
                    )
                }
            }
        }
        Row {
            TextButton(onClick = { vm.setMarked(photos.map { it.id }, true) }) { Text("Marcar (${photos.size})") }
            TextButton(onClick = { vm.setMarked(photos.map { it.id }, false) }) { Text("Desmarcar") }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(photos, key = { it.id }) { img ->
                SelectableThumb(img, marked = img.id in ses.marked, onToggle = { vm.toggle(img.id) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { trash(selected) },
            enabled = selected.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Borrar ${selected.size} (${Formatter.formatShortFileSize(context, bytes)})…") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = vm::switchToSwipe) { Text("Revisar una a una") }
            TextButton(onClick = vm::goHome) { Text("Volver sin borrar") }
        }
    }
}

/* -------------------------- Duplicados exactos -------------------------- */

@Composable
fun DuplicatesScreen(state: UiState, vm: CleanerViewModel) {
    val ses = state.session ?: return
    val groups = state.library?.duplicates.orEmpty()
    val context = LocalContext.current
    val trash = rememberTrashAction(vm)
    BackHandler { vm.goHome() }

    val allCopies = groups.flatMap { it.copies }
    val selected = allCopies.filter { it.id in ses.marked }
    val bytes = selected.sumOf { it.sizeBytes }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("👯 Duplicados exactos", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "${allCopies.size} copias en ${groups.size} grupos. El original (borde verde, a la izquierda) " +
                "se queda siempre. Toca una copia para no borrarla; mantén pulsado para ampliar.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row {
            TextButton(onClick = { vm.setMarked(allCopies.map { it.id }, true) }) { Text("Marcar todas") }
            TextButton(onClick = { vm.setMarked(allCopies.map { it.id }, false) }) { Text("Desmarcar todas") }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(groups, key = { it.original.id }) { g ->
                Column {
                    Text(
                        g.original.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item(key = "o") {
                            OriginalThumb(g.original)
                        }
                        items(g.copies, key = { it.id }) { c ->
                            SelectableThumb(
                                c,
                                marked = c.id in ses.marked,
                                onToggle = { vm.toggle(c.id) },
                                modifier = Modifier.size(96.dp),
                                badge = c.relativePath.trimEnd('/').substringAfterLast('/'),
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(top = 8.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { trash(selected) },
            enabled = selected.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Borrar ${selected.size} copias (${Formatter.formatShortFileSize(context, bytes)})…") }
        TextButton(onClick = vm::goHome, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Volver sin borrar")
        }
    }
}

@Composable
private fun OriginalThumb(img: MediaImage) {
    var zoom by remember { mutableStateOf(false) }
    if (zoom) PhotoViewer(img) { zoom = false }
    Box(
        Modifier
            .size(96.dp)
            .border(3.dp, KeepGreen, RoundedCornerShape(8.dp))
            .padding(3.dp)
    ) {
        Thumbnail(img.uri, 320, Modifier.fillMaxSize())
        Text(
            "Original",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(KeepGreen, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp),
        )
        TextButton(onClick = { zoom = true }, modifier = Modifier.align(Alignment.TopEnd).size(32.dp), contentPadding = PaddingValues(0.dp)) {
            Text("🔍")
        }
    }
}

/* ---------------------------- Fotos parecidas ---------------------------- */

@Composable
fun SimilarScreen(state: UiState, vm: CleanerViewModel) {
    val ses = state.session ?: return
    val groups = state.library?.similar.orEmpty()
    val group = groups.getOrNull(ses.groupIndex) ?: return
    ExitGuard(ses.marked.isNotEmpty(), vm::goHome)
    val context = LocalContext.current
    val allMarked = group.images.all { it.id in ses.marked }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "🔍 Grupo ${ses.groupIndex + 1} de ${groups.size}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text("Para borrar: ${ses.marked.size}", color = DeleteRed)
        }
        LinearProgressIndicator(
            progress = { ses.groupIndex.toFloat() / groups.size },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
        Text(
            "He elegido la que parece mejor (⭐) para quedarse. Toca para cambiar: ✓ se queda, 🗑 se va. " +
                "Mantén pulsado para verla en grande.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (allMarked) {
            Text("Ojo: vas a borrar TODAS las fotos de este grupo.", color = DeleteRed, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(group.images, key = { it.id }) { img ->
                val star = if (img.id == group.suggestedKeep) "⭐ " else ""
                SelectableThumb(
                    img,
                    marked = img.id in ses.marked,
                    onToggle = { vm.toggle(img.id) },
                    badge = "$star${img.width}×${img.height} · ${Formatter.formatShortFileSize(context, img.sizeBytes)}",
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::prevGroup, enabled = ses.groupIndex > 0) { Text("‹") }
            OutlinedButton(
                onClick = {
                    vm.setMarked(group.images.map { it.id }, false)
                    vm.nextGroup()
                },
                modifier = Modifier.weight(1f),
            ) { Text("Guardar todas") }
            Button(onClick = vm::nextGroup, modifier = Modifier.weight(1f)) { Text("Siguiente ›") }
        }
        TextButton(onClick = vm::finishToSummary, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Terminar ya y ver resumen")
        }
    }
}

/* -------------------------------- Resumen --------------------------------- */

@Composable
fun SummaryScreen(state: UiState, vm: CleanerViewModel) {
    val ses = state.session ?: return
    val context = LocalContext.current
    val trash = rememberTrashAction(vm)
    BackHandler { vm.backFromSummary() }

    val shown = ses.summaryShown
    val toDelete = shown.filter { it.id in ses.marked }
    val bytes = toDelete.sumOf { it.sizeBytes }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("Resumen · ${ses.category.title}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        if (shown.isEmpty()) {
            Text("No has marcado ninguna foto para borrar. No se borrará nada.")
        } else {
            Text(
                "Marcadas para borrar: ${toDelete.size} (${Formatter.formatShortFileSize(context, bytes)}). " +
                    "Toca una foto para quitarla o volver a marcarla."
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(shown, key = { it.id }) { img ->
                SelectableThumb(img, marked = img.id in ses.marked, onToggle = { vm.toggle(img.id) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { trash(toDelete) },
            enabled = toDelete.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Mover ${toDelete.size} a la papelera…") }
        Row {
            TextButton(onClick = vm::backFromSummary) { Text("Volver a revisar") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::goHome) { Text("Salir sin borrar") }
        }
    }
}
