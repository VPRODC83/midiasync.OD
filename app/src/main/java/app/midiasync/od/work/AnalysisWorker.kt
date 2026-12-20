package app.midiasync.od.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.midiasync.od.Settings
import app.midiasync.od.auth.AuthManager
import app.midiasync.od.core.ByteSource
import app.midiasync.od.core.LocalFile
import app.midiasync.od.core.RemoteFile
import app.midiasync.od.core.ResultStore
import app.midiasync.od.core.Status
import app.midiasync.od.core.Verdict
import app.midiasync.od.core.Verifier
import app.midiasync.od.graph.GraphClient
import app.midiasync.od.media.LocalMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

/**
 * Análise: SÓ LÊ. Não apaga nada. Roda em primeiro plano (com notificação) para não ser interrompida
 * ao sair do app. Se for interrompida, o progresso fica salvo e a próxima análise reaproveita o que
 * já foi confirmado nas últimas 24 horas.
 */
class AnalysisWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val settings = Settings(ctx)
        val store = store(ctx)
        val auth = AuthManager(ctx)
        val graph = GraphClient(auth)

        fun fg(text: String, done: Int, total: Int) = ForegroundInfo(
            Notifications.ID_PROGRESS, Notifications.progress(ctx, text, done, total),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

        try {
            setForeground(fg("Lendo a lista de arquivos do OneDrive…", 0, 0))
            setProgress(workDataOf(K_PHASE to "Lendo a lista de arquivos do OneDrive…"))

            val (folderId, folderName) = graph.resolveFolder(settings.remoteFolder)
            val remote: List<RemoteFile> = graph.listAll(folderId, folderName) { n ->
                setProgressAsync(workDataOf(K_PHASE to "Lendo o OneDrive: $n arquivos encontrados…"))
            }
            if (remote.isEmpty()) error("A pasta \"$folderName\" do OneDrive está vazia. Confira a pasta nas Configurações.")

            val local = LocalMedia(ctx).older(settings.ageDays, settings.localFolders).sortedBy { it.takenMillis }
            val now = System.currentTimeMillis()
            val previous = store.load().associateBy { it.localId }
            val results = LinkedHashMap<Long, Verdict>()

            val source = object : ByteSource {
                override fun openLocal(file: LocalFile) =
                    ctx.contentResolver.openInputStream(Uri.parse(file.uri)) ?: throw FileNotFoundException(file.uri)
                override fun openRemote(file: RemoteFile) = graph.download(file.id)
            }
            val verifier = Verifier(remote, settings.mode, source)

            local.forEachIndexed { index, f ->
                if (isStopped) { store.save(results.values); return@withContext Result.failure() }
                val prev = previous[f.id]
                val v = if (prev != null && ResultStore.isStillValid(prev, f, now)) prev else verifier.verify(f)
                results[f.id] = v
                if (index % 10 == 0 || index == local.size - 1) {
                    val text = "${index + 1} de ${local.size}: ${f.name}"
                    setProgress(workDataOf(K_PHASE to text, K_DONE to index + 1, K_TOTAL to local.size))
                    setForeground(fg(text, index + 1, local.size))
                }
                if (index % 25 == 0) store.save(results.values)
            }
            store.save(results.values)
            ctx.getSharedPreferences("analysis", Context.MODE_PRIVATE).edit()
                .putLong("finishedAt", System.currentTimeMillis()).putString("error", null).apply()

            val ok = results.values.count { it.status == Status.CONFIRMED }
            val notOk = results.size - ok
            Notifications.show(
                ctx, Notifications.ID_DONE, "Análise concluída",
                "$ok mídias confirmadas no OneDrive" + (if (notOk > 0) ", $notOk serão mantidas no celular" else "") +
                    ". Abra o app para revisar. Nada foi apagado ainda.",
            )
            Result.success()
        } catch (e: Exception) {
            val msg = if (e is AuthManager.NotSignedInException) e.message ?: "Conecte sua conta novamente." else (e.message ?: e.toString())
            ctx.getSharedPreferences("analysis", Context.MODE_PRIVATE).edit().putString("error", msg).apply()
            Notifications.show(ctx, Notifications.ID_DONE, "A análise não terminou", "$msg Nada foi apagado.")
            Result.failure(workDataOf(K_ERROR to msg))
        }
    }

    companion object {
        const val UNIQUE = "analysis"
        const val K_PHASE = "phase"
        const val K_DONE = "done"
        const val K_TOTAL = "total"
        const val K_ERROR = "error"

        fun store(ctx: Context) = ResultStore(File(ctx.filesDir, "analysis.tsv"))

        fun start(ctx: Context) {
            val s = Settings(ctx)
            ctx.getSharedPreferences("analysis", Context.MODE_PRIVATE).edit().putString("error", null).apply()
            val req = OneTimeWorkRequestBuilder<AnalysisWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .build()
                ).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.KEEP, req)
        }

        fun cancel(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(UNIQUE)
    }
}
