package com.guille.limpiagaleria.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.guille.limpiagaleria.data.Candidate
import com.guille.limpiagaleria.data.Decision
import com.guille.limpiagaleria.data.GalleryScanner
import com.guille.limpiagaleria.data.ScanProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Phase { START, SCANNING, REVIEW, SUMMARY, DONE }

data class UiState(
    val phase: Phase = Phase.START,
    val progress: ScanProgress? = null,
    val candidates: List<Candidate> = emptyList(),
    val index: Int = 0,
    val decisions: Map<Long, Decision> = emptyMap(),
    val message: String? = null,
    val trashedCount: Int = 0,
    val trashedBytes: Long = 0,
) {
    val current: Candidate? get() = candidates.getOrNull(index)
    val toDelete: List<Candidate>
        get() = candidates.filter { decisions[it.image.id] == Decision.DELETE }
}

class CleanerViewModel(app: Application) : AndroidViewModel(app) {

    private val scanner = GalleryScanner(app.contentResolver)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var scanJob: Job? = null

    fun startScan() {
        scanJob?.cancel()
        _state.value = UiState(phase = Phase.SCANNING, progress = ScanProgress("Preparando…", null))
        scanJob = viewModelScope.launch {
            try {
                val found = scanner.scan { p -> _state.update { it.copy(progress = p) } }
                _state.update {
                    it.copy(
                        phase = if (found.isEmpty()) Phase.DONE else Phase.REVIEW,
                        candidates = found,
                        index = 0,
                        decisions = emptyMap(),
                        progress = null,
                        message = null,
                    )
                }
            } catch (e: SecurityException) {
                _state.value = UiState(message = "No tengo permiso para leer tus fotos.")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        _state.value = UiState()
    }

    /** Solo anota la decisión. No borra nada. */
    fun decide(decision: Decision) = _state.update { s ->
        val c = s.current ?: return@update s
        val next = s.index + 1
        s.copy(
            decisions = s.decisions + (c.image.id to decision),
            index = next,
            phase = if (next >= s.candidates.size) Phase.SUMMARY else Phase.REVIEW,
        )
    }

    fun undo() = _state.update { s ->
        if (s.index == 0) return@update s
        val prev = s.index - 1
        s.copy(
            index = prev,
            decisions = s.decisions - s.candidates[prev].image.id,
            phase = Phase.REVIEW,
        )
    }

    /** Ir al resumen sin revisar el resto (lo no revisado se GUARDA). */
    fun finishReview() = _state.update { it.copy(phase = Phase.SUMMARY) }

    fun backToReview() = _state.update { s ->
        // Si ya se había revisado todo, vuelve a la última foto.
        s.copy(phase = Phase.REVIEW, index = s.index.coerceAtMost(s.candidates.size - 1))
            .let { if (it.index < s.index) it.copy(decisions = it.decisions - s.candidates[it.index].image.id) else it }
    }

    /** Quitar una foto de la lista de borrado desde el resumen. */
    fun toggleInSummary(id: Long) = _state.update { s ->
        val now = s.decisions[id]
        s.copy(decisions = s.decisions + (id to if (now == Decision.DELETE) Decision.KEEP else Decision.DELETE))
    }

    fun onTrashResult(ok: Boolean) = _state.update { s ->
        if (ok) {
            val deleted = s.toDelete
            s.copy(
                phase = Phase.DONE,
                trashedCount = deleted.size,
                trashedBytes = deleted.sumOf { it.image.sizeBytes },
                message = null,
            )
        } else {
            s.copy(message = "Cancelado: no se ha borrado nada.")
        }
    }

    fun showMessage(text: String?) = _state.update { it.copy(message = text) }

    fun reset() {
        scanJob?.cancel()
        _state.value = UiState()
    }
}
