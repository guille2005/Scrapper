package com.guille.limpiagaleria.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.guille.limpiagaleria.data.Candidate
import com.guille.limpiagaleria.data.Decision
import com.guille.limpiagaleria.data.Reason
import com.guille.limpiagaleria.ui.theme.DeleteRed
import com.guille.limpiagaleria.ui.theme.KeepGreen
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

@Composable
fun App(vm: CleanerViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.showMessage(null)
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (state.phase) {
                Phase.START -> StartScreen(onScan = vm::startScan)
                Phase.SCANNING -> ScanningScreen(state, onCancel = vm::cancelScan)
                Phase.REVIEW -> ReviewScreen(state, vm)
                Phase.SUMMARY -> SummaryScreen(state, vm)
                Phase.DONE -> DoneScreen(state, onAgain = vm::startScan)
            }
        }
    }
}

/* ---------------------------- Permisos / inicio ---------------------------- */

private enum class Access { FULL, PARTIAL, NONE }

private fun permissionsToRequest(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun granted(context: Context, perm: String) =
    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

private fun currentAccess(context: Context): Access = when {
    Build.VERSION.SDK_INT >= 33 && granted(context, Manifest.permission.READ_MEDIA_IMAGES) -> Access.FULL
    Build.VERSION.SDK_INT >= 34 &&
        granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
    Build.VERSION.SDK_INT < 33 && granted(context, Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.FULL
    else -> Access.NONE
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
private fun StartScreen(onScan: () -> Unit) {
    val context = LocalContext.current
    var access by remember { mutableStateOf(currentAccess(context)) }
    var askedOnce by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = currentAccess(context) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedOnce = true
        access = currentAccess(context)
        if (access == Access.FULL) onScan()
    }

    CenteredColumn {
        Text("Limpia Galería", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "Busca capturas de pantalla y fotos duplicadas exactas. Tú decides cada una " +
                "deslizando: ← borrar, → guardar.\n\nNada se borra hasta que lo confirmes al final, " +
                "y todo va a la papelera del sistema, desde donde se puede recuperar.\n\n" +
                "Todo ocurre en tu móvil: la app no tiene acceso a internet.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        when (access) {
            Access.FULL -> Button(onClick = onScan) { Text("Analizar galería") }
            Access.PARTIAL -> {
                Text(
                    "Solo has dado acceso a algunas fotos. El análisis solo verá esas.",
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { openAppSettings(context) }) { Text("Dar acceso a todas (Ajustes)") }
                TextButton(onClick = onScan) { Text("Analizar solo las permitidas") }
            }
            Access.NONE -> {
                Button(onClick = { launcher.launch(permissionsToRequest()) }) { Text("Dar permiso y analizar") }
                if (askedOnce) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Sin permiso para ver fotos no puedo analizar nada. " +
                            "Si no aparece el aviso, actívalo en Ajustes → Permisos → Fotos.",
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = { openAppSettings(context) }) { Text("Abrir Ajustes") }
                }
            }
        }
    }
}

@Composable
private fun ScanningScreen(state: UiState, onCancel: () -> Unit) {
    CenteredColumn {
        val p = state.progress
        val fraction = p?.fraction
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else {
            CircularProgressIndicator()
        }
        Spacer(Modifier.height(16.dp))
        Text(p?.message ?: "Analizando…", textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onCancel) { Text("Cancelar") }
    }
}

/* -------------------------------- Revisión -------------------------------- */

@Composable
private fun ReviewScreen(state: UiState, vm: CleanerViewModel) {
    val current = state.current ?: return
    var confirmExit by remember { mutableStateOf(false) }
    BackHandler { confirmExit = true }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("¿Salir de la revisión?") },
            text = { Text("Se perderán las decisiones tomadas. No se borrará nada.") },
            confirmButton = { TextButton(onClick = { confirmExit = false; vm.reset() }) { Text("Salir") } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Seguir revisando") } },
        )
    }

    val marked = state.decisions.values.count { it == Decision.DELETE }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${state.index + 1} de ${state.candidates.size}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text("Para borrar: $marked", color = DeleteRed)
        }
        LinearProgressIndicator(
            progress = { state.index.toFloat() / state.candidates.size },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            key(current.image.id) {
                SwipeCard(
                    candidate = current,
                    onDelete = { vm.decide(Decision.DELETE) },
                    onKeep = { vm.decide(Decision.KEEP) },
                )
            }
        }

        Text(
            "Desliza ← para borrar · → para guardar",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.decide(Decision.DELETE) },
                colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) { Text("Borrar") }
            OutlinedButton(onClick = vm::undo, enabled = state.index > 0) { Text("Deshacer") }
            Button(
                onClick = { vm.decide(Decision.KEEP) },
                colors = ButtonDefaults.buttonColors(containerColor = KeepGreen, contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) { Text("Guardar") }
        }
        TextButton(onClick = vm::finishReview, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Terminar ya y ver resumen (el resto se guarda)")
        }
    }
}

@Composable
private fun SwipeCard(candidate: Candidate, onDelete: () -> Unit, onKeep: () -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val threshold = widthPx * 0.28f
    var offset by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val img = candidate.image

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
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(if (candidate.reason == Reason.DUPLICATE) "Duplicado exacto" else "Captura de pantalla")
                        },
                    )
                    Text(img.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(
                        "${formatDate(img.dateMillis)} · ${Formatter.formatShortFileSize(context, img.sizeBytes)}" +
                            " · ${img.relativePath}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    candidate.original?.let { orig ->
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Thumbnail(
                                uri = orig.uri,
                                sizePx = 160,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                "Se conserva el original: ${orig.relativePath}${orig.name}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            // Etiqueta que aparece al deslizar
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

/* -------------------------------- Resumen --------------------------------- */

@Composable
private fun SummaryScreen(state: UiState, vm: CleanerViewModel) {
    val context = LocalContext.current
    BackHandler { vm.backToReview() }

    // Las fotos que estaban marcadas al llegar al resumen (para poder desmarcar y volver a marcar).
    val shown = remember { state.toDelete }
    val toDelete = state.toDelete
    val bytes = toDelete.sumOf { it.image.sizeBytes }
    var confirm by remember { mutableStateOf(false) }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result -> vm.onTrashResult(result.resultCode == Activity.RESULT_OK) }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Mover ${toDelete.size} fotos a la papelera?") },
            text = {
                Text(
                    "Se liberarán unos ${Formatter.formatShortFileSize(context, bytes)}.\n\n" +
                        "Android te mostrará una última confirmación. Después podrás recuperarlas " +
                        "desde la papelera de tu galería durante unos 30 días."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    try {
                        val uris = toDelete.map { it.image.uri }
                        val pending = MediaStore.createTrashRequest(context.contentResolver, uris, true)
                        trashLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                    } catch (e: Exception) {
                        vm.showMessage("No se pudo pedir el borrado: ${e.message}")
                    }
                }) { Text("Sí, mover a la papelera", color = DeleteRed) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Resumen", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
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
            contentPadding = PaddingValues(2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(shown, key = { it.image.id }) { c ->
                val selected = state.decisions[c.image.id] == Decision.DELETE
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { vm.toggleInSummary(c.image.id) }
                ) {
                    Thumbnail(c.image.uri, 256, Modifier.fillMaxSize().graphicsLayer { alpha = if (selected) 1f else 0.35f })
                    Text(
                        if (selected) "🗑" else "✓",
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .background(if (selected) DeleteRed else KeepGreen, RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { confirm = true },
            enabled = toDelete.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = DeleteRed, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Mover ${toDelete.size} a la papelera…") }
        Row {
            TextButton(onClick = vm::backToReview) { Text("Volver a revisar") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::reset) { Text("Salir sin borrar") }
        }
    }
}

/* --------------------------------- Final ---------------------------------- */

@Composable
private fun DoneScreen(state: UiState, onAgain: () -> Unit) {
    val context = LocalContext.current
    CenteredColumn {
        if (state.trashedCount > 0) {
            Text("¡Hecho!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(
                "${state.trashedCount} fotos movidas a la papelera " +
                    "(${Formatter.formatShortFileSize(context, state.trashedBytes)}).\n\n" +
                    "Si te arrepientes, puedes recuperarlas desde la papelera de tu galería.",
                textAlign = TextAlign.Center,
            )
        } else {
            Text("¡Todo limpio!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("No he encontrado capturas de pantalla ni duplicados exactos.", textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAgain) { Text("Analizar de nuevo") }
    }
}

/* -------------------------------- Utilidades ------------------------------ */

@Composable
private fun CenteredColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

private fun formatDate(ms: Long): String =
    if (ms <= 0) "Sin fecha"
    else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
