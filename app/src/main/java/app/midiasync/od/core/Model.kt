package app.midiasync.od.core

/** Arquivo no OneDrive. quickXorHash vem em Base64, calculado pelo servidor (pode faltar em casos raros). */
data class RemoteFile(
    val id: String,
    val path: String,
    val name: String,
    val size: Long,
    val quickXorHash: String?,
)

/** Mídia no celular (vinda do MediaStore). */
data class LocalFile(
    val id: Long,
    val uri: String,
    val name: String,
    val relativePath: String,
    val size: Long,
    /** Data de captura em ms (DATE_TAKEN) ou, se ausente, data de modificação. */
    val takenMillis: Long,
    /** DATE_MODIFIED em segundos — usado para detectar se o arquivo mudou depois da verificação. */
    val modifiedSec: Long,
    val isVideo: Boolean,
)

enum class Status {
    /** Existe no OneDrive um arquivo com o mesmo conteúdo (hash+tamanho; e byte a byte no modo BYTES). */
    CONFIRMED,
    /** Nenhum arquivo com o mesmo conteúdo foi encontrado no OneDrive. */
    NOT_FOUND,
    /** Havia candidato com mesmo hash/tamanho, mas a comparação byte a byte falhou. */
    CONTENT_DIFFERS,
    /** Não foi possível ler o arquivo local ou baixar o remoto. */
    ERROR,
}

enum class VerificationMode { HASH, BYTES }

data class Verdict(
    val localId: Long,
    val uri: String,
    val displayPath: String,
    val size: Long,
    val modifiedSec: Long,
    val status: Status,
    val remotePath: String?,
    val checkedAtMillis: Long,
    val detail: String? = null,
)
