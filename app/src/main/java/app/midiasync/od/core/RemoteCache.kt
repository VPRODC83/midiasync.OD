package app.midiasync.od.core

import java.io.File

/**
 * Guarda a lista de arquivos do OneDrive durante UMA rodada de análise, para não precisar
 * listar tudo de novo cada vez que o Android pausa e retoma a tarefa.
 * Só é reaproveitada pela mesma rodada (mesmo runId) e por no máximo 24 horas.
 */
class RemoteCache(private val file: File) {

    fun load(runId: Long, now: Long = System.currentTimeMillis()): List<RemoteFile>? {
        if (!file.exists() || now - runId !in 0..ResultStore.VALIDITY_MILLIS) return null
        val lines = file.readLines()
        if (lines.firstOrNull() != "run\t$runId") return null
        return try {
            lines.drop(1).map { l ->
                val p = l.split('\t')
                RemoteFile(id = p[0], size = p[1].toLong(), quickXorHash = p[2].ifEmpty { null }, name = p[3], path = p[4])
            }
        } catch (e: Exception) { null }
    }

    fun save(runId: Long, files: List<RemoteFile>) {
        fun c(s: String) = s.replace('\t', ' ').replace('\n', ' ')
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { w ->
            w.write("run\t$runId"); w.newLine()
            files.forEach { w.write("${it.id}\t${it.size}\t${it.quickXorHash ?: ""}\t${c(it.name)}\t${c(it.path)}"); w.newLine() }
        }
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun clear() { file.delete() }
}
