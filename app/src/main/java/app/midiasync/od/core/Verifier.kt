package app.midiasync.od.core

import java.io.InputStream

/** Abstrai de onde vêm os bytes, para o verificador poder ser testado sem Android nem rede. */
interface ByteSource {
    fun openLocal(file: LocalFile): InputStream
    fun openRemote(file: RemoteFile): InputStream
}

/**
 * Decide, para cada mídia local, se existe uma cópia IDÊNTICA no OneDrive.
 *
 * Regras (nenhuma depende de nome, pasta ou data):
 *  1. Calcula o QuickXorHash do arquivo local lendo-o inteiro.
 *  2. Procura no OneDrive arquivos com o MESMO tamanho e o MESMO hash.
 *  3. Modo HASH: encontrou -> CONFIRMED.
 *     Modo BYTES: baixa o candidato e compara byte a byte; só confirma se forem idênticos.
 *  4. Em caso de dúvida (erro de leitura, rede, tamanho que muda) o resultado NUNCA é CONFIRMED.
 */
class Verifier(
    remoteFiles: List<RemoteFile>,
    private val mode: VerificationMode,
    private val source: ByteSource,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val byHash: Map<Pair<Long, String>, List<RemoteFile>> = remoteFiles
        .filter { it.quickXorHash != null }
        .groupBy { it.size to it.quickXorHash!! }

    /** Arquivos sem hash no servidor: só podem ser confirmados no modo BYTES (candidatos por tamanho+nome). */
    private val noHashBySizeName: Map<Pair<Long, String>, List<RemoteFile>> = remoteFiles
        .filter { it.quickXorHash == null }
        .groupBy { it.size to it.name.lowercase() }

    fun verify(local: LocalFile, onBytes: (Int) -> Unit = {}): Verdict {
        fun verdict(status: Status, remote: RemoteFile? = null, detail: String? = null) = Verdict(
            localId = local.id,
            uri = local.uri,
            displayPath = local.relativePath + local.name,
            size = local.size,
            modifiedSec = local.modifiedSec,
            status = status,
            remotePath = remote?.path,
            checkedAtMillis = clock(),
            detail = detail,
        )

        val (hash, readBytes) = try {
            source.openLocal(local).use { QuickXorHash.ofStream(it, onBytes) }
        } catch (e: Exception) {
            return verdict(Status.ERROR, detail = "Falha ao ler no celular: ${e.message}")
        }
        if (readBytes != local.size) {
            return verdict(Status.ERROR, detail = "Tamanho lido ($readBytes) difere do registrado (${local.size})")
        }

        val hashCandidates = byHash[local.size to hash].orEmpty()
        if (mode == VerificationMode.HASH) {
            return if (hashCandidates.isNotEmpty()) verdict(Status.CONFIRMED, hashCandidates.first())
            else verdict(Status.NOT_FOUND)
        }

        val candidates = hashCandidates + noHashBySizeName[local.size to local.name.lowercase()].orEmpty()
        if (candidates.isEmpty()) return verdict(Status.NOT_FOUND)

        var lastError: String? = null
        for (remote in candidates) {
            try {
                if (sameBytes(local, remote)) return verdict(Status.CONFIRMED, remote)
            } catch (e: Exception) {
                lastError = "Falha ao baixar/comparar ${remote.path}: ${e.message}"
            }
        }
        return if (lastError != null) verdict(Status.ERROR, detail = lastError)
        else verdict(Status.CONTENT_DIFFERS, candidates.first())
    }

    private fun sameBytes(local: LocalFile, remote: RemoteFile): Boolean =
        source.openLocal(local).use { a -> source.openRemote(remote).use { b -> streamsEqual(a, b) } }

    companion object {
        fun streamsEqual(a: InputStream, b: InputStream): Boolean {
            val bufA = ByteArray(256 * 1024)
            val bufB = ByteArray(256 * 1024)
            while (true) {
                val n = readFully(a, bufA)
                val m = readFully(b, bufB)
                if (n != m) return false
                if (n == 0) return true
                for (i in 0 until n) if (bufA[i] != bufB[i]) return false
            }
        }

        /** Lê até encher o buffer ou acabar o fluxo (fluxos de rede entregam pedaços menores). */
        private fun readFully(input: InputStream, buf: ByteArray): Int {
            var total = 0
            while (total < buf.size) {
                val r = input.read(buf, total, buf.size - total)
                if (r < 0) break
                total += r
            }
            return total
        }
    }
}
