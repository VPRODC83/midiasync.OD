package app.midiasync.od.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.midiasync.od.DeleteMode
import app.midiasync.od.Settings
import app.midiasync.od.auth.AuthManager
import app.midiasync.od.core.ResultStore
import app.midiasync.od.core.Status
import app.midiasync.od.core.Verdict
import app.midiasync.od.graph.GraphClient
import app.midiasync.od.media.LocalMedia
import app.midiasync.od.work.AnalysisWorker
import app.midiasync.od.work.ReminderWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Summary(
    val deletable: List<Verdict> = emptyList(),
    val deletableBytes: Long = 0,
    val kept: List<Verdict> = emptyList(),
    val expired: Int = 0,
    val finishedAt: Long = 0,
)

data class UiState(
    val signedIn: Boolean = false,
    val account: String? = null,
    val running: Boolean = false,
    val phase: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    val summary: Summary = Summary(),
    val message: String? = null,
    val lastError: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    val settings = Settings(app)
    val auth = AuthManager(app)
    private val store = AnalysisWorker.store(app)

    private val _state = MutableStateFlow(UiState(signedIn = auth.isSignedIn))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Fila de lotes a remover (cada lote abre uma confirmação do próprio Android). */
    private val pendingBatches = ArrayDeque<List<Verdict>>()
    private var removedNow = 0
    private var removedBytes = 0L

    init {
        viewModelScope.launch {
            WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(AnalysisWorker.UNIQUE).collect { infos ->
                val info = infos.firstOrNull()
                val running = info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED
                val p = info?.progress
                _state.update {
                    it.copy(
                        running = running,
                        phase = if (info?.state == WorkInfo.State.ENQUEUED) "Aguardando conexão (Wi‑Fi, se exigido)…"
                        else p?.getString(AnalysisWorker.K_PHASE) ?: it.phase,
                        done = p?.getInt(AnalysisWorker.K_DONE, 0) ?: 0,
                        total = p?.getInt(AnalysisWorker.K_TOTAL, 0) ?: 0,
                    )
                }
                if (!running) refresh()
            }
        }
        refreshAccount()
    }

    fun refreshAccount() {
        _state.update { it.copy(signedIn = auth.isSignedIn) }
        if (!auth.isSignedIn) return
        viewModelScope.launch(Dispatchers.IO) {
            val acc = runCatching { GraphClient(auth).me() }.getOrNull()
            _state.update { it.copy(account = acc) }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            val verdicts = store.load()
            val current = LocalMedia(ctx).byIds(verdicts.map { it.localId }.toSet())
            val now = System.currentTimeMillis()
            val deletable = verdicts.filter { ResultStore.isStillValid(it, current[it.localId], now) }
            val expired = verdicts.count { it.status == Status.CONFIRMED && it !in deletable }
            val kept = verdicts.filter { it.status != Status.CONFIRMED }
            val prefs = ctx.getSharedPreferences("analysis", Context.MODE_PRIVATE)
            _state.update {
                it.copy(
                    summary = Summary(deletable, deletable.sumOf { v -> v.size }, kept, expired, prefs.getLong("finishedAt", 0)),
                    lastError = prefs.getString("error", null),
                )
            }
        }
    }

    fun startAnalysis() {
        if (!auth.isSignedIn) { toast("Conecte sua conta Microsoft primeiro."); return }
        AnalysisWorker.start(ctx)
    }

    fun cancelAnalysis() = AnalysisWorker.cancel(ctx)

    fun signedIn() { refreshAccount() }

    fun signOut() { auth.signOut(); store.clear(); _state.update { it.copy(signedIn = false, account = null) }; refresh() }

    fun toast(msg: String?) = _state.update { it.copy(message = msg) }

    /**
     * Prepara a remoção: confere DE NOVO, agora, que cada item continua válido
     * (confirmado há menos de 24 h e não modificado desde então). Divide em lotes.
     */
    suspend fun prepareRemoval(): Int = withContext(Dispatchers.IO) {
        val verdicts = store.load()
        val current = LocalMedia(ctx).byIds(verdicts.map { it.localId }.toSet())
        val now = System.currentTimeMillis()
        val valid = verdicts.filter { ResultStore.isStillValid(it, current[it.localId], now) }
        pendingBatches.clear(); removedNow = 0; removedBytes = 0
        valid.chunked(BATCH).forEach { pendingBatches.addLast(it) }
        valid.size
    }

    /** Pedido de confirmação do Android para o próximo lote, ou null se acabou. */
    fun nextRemovalRequest(): PendingIntent? {
        val batch = pendingBatches.firstOrNull() ?: return null
        val uris = batch.map { Uri.parse(it.uri) }
        return if (settings.deleteMode == DeleteMode.TRASH) MediaStore.createTrashRequest(ctx.contentResolver, uris, true)
        else MediaStore.createDeleteRequest(ctx.contentResolver, uris)
    }

    /** Resultado da confirmação do Android para o lote atual. */
    fun onRemovalResult(approved: Boolean): Boolean {
        val batch = pendingBatches.removeFirstOrNull() ?: return false
        if (!approved) { pendingBatches.clear(); finishRemoval(); return false }
        removedNow += batch.size; removedBytes += batch.sumOf { it.size }
        store.remove(batch.map { it.localId }.toSet())
        if (pendingBatches.isEmpty()) { finishRemoval(); return false }
        return true
    }

    private fun finishRemoval() {
        if (removedNow > 0) {
            settings.lastCleanupMillis = System.currentTimeMillis()
            ReminderWorker.schedule(ctx)
            val where = if (settings.deleteMode == DeleteMode.TRASH) "movidas para a lixeira do Android" else "excluídas"
            toast("$removedNow mídias $where (${Format.bytes(removedBytes)}). Próximo lembrete em ${settings.reminderDays} dias.")
        } else toast("Nada foi removido.")
        refresh()
    }

    companion object { private const val BATCH = 1000 }
}
