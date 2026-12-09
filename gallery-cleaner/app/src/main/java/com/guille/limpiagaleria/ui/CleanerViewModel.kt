package com.guille.limpiagaleria.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.guille.limpiagaleria.data.Category
import com.guille.limpiagaleria.data.Classifier
import com.guille.limpiagaleria.data.DeepAnalyzer
import com.guille.limpiagaleria.data.Library
import com.guille.limpiagaleria.data.MediaImage
import com.guille.limpiagaleria.data.MediaRepository
import com.guille.limpiagaleria.data.QuickAnalyzer
import com.guille.limpiagaleria.data.ScanProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Phase { START, SCANNING, HOME, SWIPE, GRID, DUPLICATES, SIMILAR, SUMMARY, DONE }

/** Una revisión en curso de una categoría. Solo anota decisiones: no borra nada. */
data class Session(
    val category: Category,
    /** Fotos de la revisión deslizando. */
    val items: List<MediaImage> = emptyList(),
    val index: Int = 0,
    /** Orden en que se han decidido (para "Deshacer"). */
    val history: List<Long> = emptyList(),
    /** Fotos marcadas para borrar. */
    val marked: Set<Long> = emptySet(),
    /** Fotos parecidas: grupo actual. */
    val groupIndex: Int = 0,
    /** Fotos que se muestran en el resumen (marcadas al entrar). */
    val summaryShown: List<MediaImage> = emptyList(),
    /** A qué pantalla vuelve el resumen. */
    val returnPhase: Phase = Phase.HOME,
)

data class UiState(
    val phase: Phase = Phase.START,
    val progress: ScanProgress? = null,
    val deepProgress: ScanProgress? = null,
    val deepError: String? = null,
    val library: Library? = null,
    val session: Session? = null,
    val message: String? = null,
    val trashedCount: Int = 0,
    val trashedBytes: Long = 0,
) {
    val current: MediaImage? get() = session?.let { it.items.getOrNull(it.index) }
}

class CleanerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MediaRepository(app.contentResolver)
    private val quick = QuickAnalyzer(app.contentResolver)
    private val deep = DeepAnalyzer(app)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var deepJob: Job? = null
    private val trashedIds = HashSet<Long>()
    private var byId: Map<Long, MediaImage> = emptyMap()

    /* ------------------------------ Análisis ------------------------------ */

    fun startScan() {
        scanJob?.cancel()
        deepJob?.cancel()
        trashedIds.clear()
        _state.value = UiState(phase = Phase.SCANNING, progress = ScanProgress("Leyendo la lista de fotos…", null))
        scanJob = viewModelScope.launch {
            try {
                val (images, library) = withContext(Dispatchers.IO) {
                    val images = repo.queryImages()
                    val dups = quick.exactDuplicates(images) { p -> _state.update { it.copy(progress = p) } }
                    images to Library(
                        totalImages = images.size,
                        screenshots = quick.screenshots(images),
                        duplicates = dups,
                    )
                }
                byId = images.associateBy { it.id }
                _state.update { it.copy(phase = Phase.HOME, library = library, progress = null) }
                startDeep(images, library)
            } catch (e: SecurityException) {
                _state.value = UiState(message = "No tengo permiso para leer tus fotos.")
            }
        }
    }

    private fun startDeep(images: List<MediaImage>, library: Library) {
        val copies = library.duplicates.flatMap { g -> g.copies.map { it.id } }.toHashSet()
        val input = images.filter { it.id !in copies }.sortedByDescending { it.dateMillis }
        _state.update { it.copy(deepProgress = ScanProgress("Preparando análisis…", null), deepError = null) }
        deepJob = viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.Default) {
                    val features = deep.analyze(input) { p -> _state.update { it.copy(deepProgress = p) } }
                    _state.update { it.copy(deepProgress = ScanProgress("Agrupando fotos parecidas…", null)) }
                    val similar = Classifier.similarGroups(input, features)
                    val received = input.filter { com.guille.limpiagaleria.data.Folders.isReceived(it) || com.guille.limpiagaleria.data.Folders.mentionsMeme(it) }
                    val scores = received.associate { img ->
                        img.id to (features[img.id]?.let { Classifier.memeScore(img, it) } ?: 0f)
                    }
                    val words = received.associate { img -> img.id to (features[img.id]?.words ?: -1) }
                    val memes = received.sortedByDescending { scores[it.id] ?: 0f }
                    val food = input.filter { img -> features[img.id]?.let { Classifier.isFood(img, it) } == true }
                    val blurry = input.filter { img -> features[img.id]?.let { Classifier.isBlurry(img, it) } == true }
                    Library(0, emptyList(), emptyList(), similar, memes, scores, words, food, blurry)
                }
                _state.update { s ->
                    val lib = s.library ?: return@update s
                    s.copy(
                        deepProgress = null,
                        library = lib.copy(
                            similar = found.similar,
                            memes = found.memes,
                            memeScores = found.memeScores,
                            textWords = found.textWords,
                            food = found.food,
                            blurry = found.blurry,
                        ).without(trashedIds),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(deepProgress = null, deepError = "El análisis avanzado falló: ${e.message}") }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        deepJob?.cancel()
        _state.value = UiState()
    }

    /* ------------------------------ Navegación ------------------------------ */

    fun openCategory(c: Category) = _state.update { s ->
        val lib = s.library ?: return@update s
        when (c) {
            Category.DUPLICATES -> s.copy(
                phase = Phase.DUPLICATES,
                session = Session(c, marked = lib.duplicates.flatMap { g -> g.copies.map { it.id } }.toSet()),
            )
            Category.SIMILAR -> {
                val groups = lib.similar.orEmpty()
                if (groups.isEmpty()) return@update s
                s.copy(phase = Phase.SIMILAR, session = Session(c, marked = premark(groups[0])))
            }
            Category.MEMES -> {
                val items = lib.imagesOf(c).orEmpty()
                if (items.isEmpty()) return@update s
                // Solo vienen marcados los memes probables; el resto se marca con un toque.
                val likely = items.filter { (lib.memeScores[it.id] ?: 0f) >= Classifier.LIKELY_MEME }
                s.copy(phase = Phase.GRID, session = Session(c, items = items, marked = likely.map { it.id }.toSet()))
            }
            else -> {
                val items = lib.imagesOf(c).orEmpty()
                if (items.isEmpty()) return@update s
                s.copy(phase = Phase.SWIPE, session = Session(c, items = items))
            }
        }
    }

    /** Ver todas en cuadrícula, ya marcadas para borrar (se pueden desmarcar). */
    fun switchToGrid() = _state.update { s ->
        val ses = s.session ?: return@update s
        s.copy(phase = Phase.GRID, session = ses.copy(marked = ses.items.map { it.id }.toSet()))
    }

    /** Revisar una a una deslizando, empezando de cero. */
    fun switchToSwipe() = _state.update { s ->
        val ses = s.session ?: return@update s
        s.copy(phase = Phase.SWIPE, session = ses.copy(index = 0, history = emptyList(), marked = emptySet()))
    }

    fun goHome() = _state.update { it.copy(phase = Phase.HOME, session = null) }

    /* ---------------------------- Deslizar (swipe) ---------------------------- */

    fun decide(delete: Boolean) = _state.update { s ->
        val ses = s.session ?: return@update s
        val img = ses.items.getOrNull(ses.index) ?: return@update s
        val next = ses.copy(
            index = ses.index + 1,
            history = ses.history + img.id,
            marked = if (delete) ses.marked + img.id else ses.marked - img.id,
        )
        if (next.index >= next.items.size) toSummary(s.copy(session = next), Phase.SWIPE)
        else s.copy(session = next)
    }

    fun undo() = _state.update { s ->
        val ses = s.session ?: return@update s
        val last = ses.history.lastOrNull() ?: return@update s
        s.copy(
            phase = Phase.SWIPE,
            session = ses.copy(index = ses.index - 1, history = ses.history.dropLast(1), marked = ses.marked - last),
        )
    }

    /* ---------------------------- Fotos parecidas ---------------------------- */

    private fun premark(g: com.guille.limpiagaleria.data.SimilarGroup): Set<Long> =
        g.images.filter { it.id != g.suggestedKeep }.map { it.id }.toSet()

    fun toggle(id: Long) = _state.update { s ->
        val ses = s.session ?: return@update s
        s.copy(session = ses.copy(marked = if (id in ses.marked) ses.marked - id else ses.marked + id))
    }

    fun setMarked(ids: Collection<Long>, marked: Boolean) = _state.update { s ->
        val ses = s.session ?: return@update s
        s.copy(session = ses.copy(marked = if (marked) ses.marked + ids else ses.marked - ids.toSet()))
    }

    fun nextGroup() = _state.update { s ->
        val ses = s.session ?: return@update s
        val groups = s.library?.similar.orEmpty()
        val next = ses.groupIndex + 1
        if (next >= groups.size) toSummary(s, Phase.SIMILAR)
        else s.copy(session = ses.copy(groupIndex = next, marked = ses.marked + premark(groups[next])))
    }

    fun prevGroup() = _state.update { s ->
        val ses = s.session ?: return@update s
        if (ses.groupIndex == 0) s else s.copy(session = ses.copy(groupIndex = ses.groupIndex - 1))
    }

    /* -------------------------------- Resumen -------------------------------- */

    fun finishToSummary() = _state.update { s -> toSummary(s, s.phase) }

    private fun toSummary(s: UiState, from: Phase): UiState {
        val ses = s.session ?: return s
        val shown = ses.marked.mapNotNull { byId[it] }.sortedByDescending { it.dateMillis }
        return s.copy(phase = Phase.SUMMARY, session = ses.copy(summaryShown = shown, returnPhase = from))
    }

    fun backFromSummary() = _state.update { s ->
        val ses = s.session ?: return@update s.copy(phase = Phase.HOME)
        when (ses.returnPhase) {
            Phase.SWIPE -> {
                // Si ya se había revisado todo, vuelve a la última foto.
                if (ses.index >= ses.items.size && ses.history.isNotEmpty()) {
                    val last = ses.history.last()
                    s.copy(
                        phase = Phase.SWIPE,
                        session = ses.copy(index = ses.index - 1, history = ses.history.dropLast(1), marked = ses.marked - last),
                    )
                } else s.copy(phase = Phase.SWIPE)
            }
            else -> s.copy(phase = ses.returnPhase)
        }
    }

    /** Fotos que se enviarían a la papelera ahora mismo. */
    fun pendingTrash(): List<MediaImage> =
        _state.value.session?.marked?.mapNotNull { byId[it] }.orEmpty()

    fun onTrashResult(ok: Boolean, trashed: List<MediaImage>) = _state.update { s ->
        if (!ok) return@update s.copy(message = "Cancelado: no se ha borrado nada.")
        val ids = trashed.map { it.id }.toSet()
        trashedIds += ids
        s.copy(
            phase = Phase.DONE,
            session = null,
            library = s.library?.without(ids),
            trashedCount = trashed.size,
            trashedBytes = trashed.sumOf { it.sizeBytes },
        )
    }

    fun showMessage(text: String?) = _state.update { it.copy(message = text) }
}
