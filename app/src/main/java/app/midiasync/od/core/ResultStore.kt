package app.midiasync.od.core

import java.io.File

/**
 * Guarda o resultado da análise em um arquivo privado do app (texto separado por TAB).
 * Permite retomar uma análise interrompida e aplica a regra de validade de 24 horas.
 */
class ResultStore(private val file: File) {

    @Synchronized
    fun load(): List<Verdict> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { parse(it) }
    }

    @Synchronized
    fun save(verdicts: Collection<Verdict>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { w -> verdicts.forEach { w.write(format(it)); w.newLine() } }
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    @Synchronized
    fun remove(ids: Set<Long>) = save(load().filterNot { it.localId in ids })

    @Synchronized
    fun clear() { file.delete() }

    private fun clean(s: String?) = (s ?: "").replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun format(v: Verdict) = listOf(
        v.localId.toString(), v.uri, clean(v.displayPath), v.size.toString(), v.modifiedSec.toString(),
        v.status.name, clean(v.remotePath), v.checkedAtMillis.toString(), clean(v.detail),
    ).joinToString("\t")

    private fun parse(line: String): Verdict? = try {
        val p = line.split('\t')
        Verdict(
            localId = p[0].toLong(), uri = p[1], displayPath = p[2], size = p[3].toLong(),
            modifiedSec = p[4].toLong(), status = Status.valueOf(p[5]),
            remotePath = p[6].ifEmpty { null }, checkedAtMillis = p[7].toLong(),
            detail = p.getOrNull(8)?.ifEmpty { null },
        )
    } catch (e: Exception) { null }

    companion object {
        const val VALIDITY_MILLIS = 24L * 60 * 60 * 1000

        /** Uma confirmação só vale por 24 h e só se o arquivo não mudou desde então. */
        fun isStillValid(v: Verdict, current: LocalFile?, now: Long): Boolean =
            v.status == Status.CONFIRMED &&
                now - v.checkedAtMillis in 0..VALIDITY_MILLIS &&
                current != null &&
                current.size == v.size &&
                current.modifiedSec == v.modifiedSec

        /**
         * Para retomar uma análise pausada: reaproveita confirmações ainda válidas e qualquer
         * resultado já obtido NESTA rodada, desde que o arquivo não tenha mudado.
         * O reaproveitamento nunca transforma um resultado em CONFIRMED.
         */
        fun canReuse(v: Verdict, current: LocalFile?, now: Long, runStartedAt: Long): Boolean =
            isStillValid(v, current, now) ||
                (v.checkedAtMillis >= runStartedAt && now - v.checkedAtMillis in 0..VALIDITY_MILLIS &&
                    current != null && current.size == v.size && current.modifiedSec == v.modifiedSec)
    }
}
