package com.guille.limpiagaleria.ui

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guille.limpiagaleria.data.Category

@Composable
fun HomeScreen(state: UiState, vm: CleanerViewModel) {
    val context = LocalContext.current
    val lib = state.library ?: return

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(56.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Limpia Galería", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${lib.totalImages} fotos en tu galería", style = MaterialTheme.typography.bodyMedium)
            }
        }

        state.deepProgress?.let { p ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "🧠 ${p.message}",
                    style = MaterialTheme.typography.bodySmall,
                )
                val f = p.fraction
                if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    "La primera vez tarda un poco; las siguientes es casi instantáneo. " +
                        "Ya puedes revisar duplicados y capturas.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        state.deepError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(Category.entries.toList()) { c ->
                val images = lib.imagesOf(c)
                val ready = images != null
                val count = images?.size ?: 0
                val bytes = images?.sumOf { it.sizeBytes } ?: 0L
                val subtitle = when {
                    !ready -> "Analizando…"
                    count == 0 -> "Nada que limpiar 🎉"
                    c == Category.DUPLICATES ->
                        "$count copias · ${Formatter.formatShortFileSize(context, bytes)}"
                    c == Category.MEMES -> {
                        val likely = images.orEmpty().count {
                            (lib.memeScores[it.id] ?: 0f) >= com.guille.limpiagaleria.data.Classifier.LIKELY_MEME
                        }
                        "$likely memes probables de $count recibidas · ${Formatter.formatShortFileSize(context, bytes)}"
                    }
                    c == Category.SIMILAR ->
                        "${lib.similar?.size ?: 0} grupos · $count fotos"
                    else -> "$count fotos · ${Formatter.formatShortFileSize(context, bytes)}"
                }
                val enabled = ready && count > 0
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { vm.openCategory(c) },
                    colors = if (enabled) CardDefaults.cardColors()
                    else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.emoji, fontSize = 32.sp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(c.description, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (enabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!ready) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (enabled) Text("›", fontSize = 28.sp)
                    }
                }
            }
        }

        TextButton(
            onClick = vm::startScan,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 8.dp),
        ) { Text("Volver a analizar la galería") }
    }
}
