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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.guille.limpiagaleria.R
import com.guille.limpiagaleria.data.MediaImage
import com.guille.limpiagaleria.ui.theme.DeleteRed
import com.guille.limpiagaleria.ui.theme.KeepGreen
import com.guille.limpiagaleria.ui.theme.LogoYellow
import java.text.DateFormat
import java.util.Date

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
                Phase.HOME -> HomeScreen(state, vm)
                Phase.SWIPE -> SwipeScreen(state, vm)
                Phase.GRID -> GridScreen(state, vm)
                Phase.DUPLICATES -> DuplicatesScreen(state, vm)
                Phase.SIMILAR -> SimilarScreen(state, vm)
                Phase.SUMMARY -> SummaryScreen(state, vm)
                Phase.DONE -> DoneScreen(state, onHome = vm::goHome)
            }
        }
    }
}

/* ------------------------------ Logo ------------------------------ */

@Composable
fun Logo(size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(LogoYellow),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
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
        Logo(140.dp)
        Spacer(Modifier.height(16.dp))
        Text("Limpia Galería", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Tu galería, a dieta 🗑️📸", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        Text(
            "Busca duplicados, fotos parecidas, capturas, memes y cosas de WhatsApp, comida y fotos borrosas. " +
                "Tú decides qué se va.\n\nNada se borra hasta que lo confirmes, y todo va a la " +
                "papelera del sistema, desde donde se puede recuperar.\n\n" +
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
        Logo(96.dp)
        Spacer(Modifier.height(24.dp))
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

@Composable
private fun DoneScreen(state: UiState, onHome: () -> Unit) {
    val context = LocalContext.current
    CenteredColumn {
        Logo(120.dp)
        Spacer(Modifier.height(16.dp))
        Text("¡Ñam! Hecho 😋", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "${state.trashedCount} fotos movidas a la papelera " +
                "(${Formatter.formatShortFileSize(context, state.trashedBytes)}).\n\n" +
                "Si te arrepientes, puedes recuperarlas desde la papelera de tu galería.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onHome) { Text("Volver al inicio") }
    }
}

/* ------------------------- Papelera (con confirmación) ------------------------- */

/**
 * Devuelve una función que, tras NUESTRA confirmación, pide a Android que mueva las fotos a la
 * papelera. Android muestra además su propia confirmación. Si se cancela, no se borra nada.
 */
@Composable
fun rememberTrashAction(vm: CleanerViewModel): (List<MediaImage>) -> Unit {
    val context = LocalContext.current
    var inFlight by remember { mutableStateOf<List<MediaImage>>(emptyList()) }
    var toConfirm by remember { mutableStateOf<List<MediaImage>?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result -> vm.onTrashResult(result.resultCode == Activity.RESULT_OK, inFlight) }

    toConfirm?.let { list ->
        val bytes = list.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { toConfirm = null },
            title = { Text("¿Mover ${list.size} fotos a la papelera?") },
            text = {
                Text(
                    "Se liberarán unos ${Formatter.formatShortFileSize(context, bytes)}.\n\n" +
                        "Android te mostrará una última confirmación. Después podrás recuperarlas " +
                        "desde la papelera de tu galería durante unos 30 días."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    toConfirm = null
                    try {
                        inFlight = list
                        val pending = MediaStore.createTrashRequest(context.contentResolver, list.map { it.uri }, true)
                        launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                    } catch (e: Exception) {
                        vm.showMessage("No se pudo pedir el borrado: ${e.message}")
                    }
                }) { Text("Sí, mover a la papelera", color = DeleteRed) }
            },
            dismissButton = { TextButton(onClick = { toConfirm = null }) { Text("Cancelar") } },
        )
    }
    return { list -> if (list.isNotEmpty()) toConfirm = list }
}

/* -------------------------------- Utilidades ------------------------------ */

/** Miniatura que se marca/desmarca al tocarla. Mantén pulsado para verla en grande. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SelectableThumb(
    img: MediaImage,
    marked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    var zoom by remember { mutableStateOf(false) }
    if (zoom) PhotoViewer(img) { zoom = false }
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .border(3.dp, if (marked) DeleteRed else KeepGreen, RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onToggle, onLongClick = { zoom = true })
    ) {
        Thumbnail(
            img.uri, 320,
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (marked) 0.55f else 1f },
        )
        Text(
            if (marked) "🗑" else "✓",
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .background(if (marked) DeleteRed else KeepGreen, RoundedCornerShape(50))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White,
        )
        if (badge != null) {
            Text(
                badge,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
fun PhotoViewer(img: MediaImage, onClose: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(12.dp)
        ) {
            Thumbnail(img.uri, 1600, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit)
            Text(img.name, color = Color.White)
            Text(
                "${formatDate(img.dateMillis)} · ${Formatter.formatShortFileSize(context, img.sizeBytes)} · " +
                    "${img.width}×${img.height} · ${img.relativePath}",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("Cerrar") }
        }
    }
}

@Composable
fun CenteredColumn(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

fun formatDate(ms: Long): String =
    if (ms <= 0) "Sin fecha"
    else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
