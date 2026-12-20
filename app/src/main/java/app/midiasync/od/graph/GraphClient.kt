package app.midiasync.od.graph

import app.midiasync.od.auth.AuthManager
import app.midiasync.od.core.RemoteFile
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Acesso SOMENTE LEITURA ao OneDrive pela Microsoft Graph. Não existe nenhuma chamada que altere ou apague arquivos na nuvem. */
class GraphClient(private val auth: AuthManager) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private fun get(url: String): Response {
        var attempt = 0
        while (true) {
            val token = runBlocking { auth.accessToken() }
            val resp = http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute()
            if ((resp.code == 429 || resp.code in 500..599) && attempt < 6) {
                val wait = resp.header("Retry-After")?.toLongOrNull() ?: (2L shl attempt)
                resp.close(); Thread.sleep(wait.coerceAtMost(120) * 1000); attempt++; continue
            }
            if (resp.code == 401 && attempt < 1) { resp.close(); attempt++; continue }
            if (!resp.isSuccessful) {
                val body = resp.body?.string()?.take(300); resp.close()
                throw IOException("Graph HTTP ${resp.code}: $body")
            }
            return resp
        }
    }

    private fun json(url: String) = get(url).use { JSONObject(it.body!!.string()) }

    fun me(): String {
        val o = json("$BASE/me?\$select=displayName,userPrincipalName,mail")
        val name = o.optString("displayName")
        val mail = o.optString("mail").ifBlank { o.optString("userPrincipalName") }
        return listOf(name, mail).filter { it.isNotBlank() }.joinToString(" — ")
    }

    /** Resolve a pasta escolhida: vazio = "Álbum da Câmera" (Camera Roll), "/" = OneDrive inteiro, outro = caminho. */
    fun resolveFolder(folder: String): Pair<String, String> {
        val f = folder.trim()
        val o = when {
            f.isEmpty() -> json("$BASE/me/drive/special/cameraroll?\$select=id,name")
            f == "/" -> json("$BASE/me/drive/root?\$select=id,name")
            else -> {
                val path = f.trim('/').split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                json("$BASE/me/drive/root:/$path?\$select=id,name")
            }
        }
        return o.getString("id") to o.optString("name")
    }

    /** Lista todos os arquivos dentro da pasta (inclusive subpastas por ano/mês), com tamanho e hash do servidor. */
    fun listAll(folderId: String, rootName: String, onProgress: (Int) -> Unit): List<RemoteFile> {
        val out = ArrayList<RemoteFile>()
        val queue = ArrayDeque<Pair<String, String>>().apply { add(folderId to rootName) }
        while (queue.isNotEmpty()) {
            val (id, path) = queue.removeFirst()
            var url: String? = "$BASE/me/drive/items/$id/children".toHttpUrl().newBuilder()
                .addQueryParameter("\$top", "200")
                .addQueryParameter("\$select", "id,name,size,file,folder")
                .build().toString()
            while (url != null) {
                val page = json(url)
                val items = page.getJSONArray("value")
                for (i in 0 until items.length()) {
                    val it = items.getJSONObject(i)
                    val name = it.getString("name")
                    when {
                        it.has("folder") -> queue.add(it.getString("id") to "$path/$name")
                        it.has("file") -> out.add(
                            RemoteFile(
                                id = it.getString("id"),
                                path = "$path/$name",
                                name = name,
                                size = it.optLong("size", -1),
                                quickXorHash = it.getJSONObject("file").optJSONObject("hashes")
                                    ?.optString("quickXorHash")?.ifBlank { null },
                            )
                        )
                    }
                }
                onProgress(out.size)
                url = page.optString("@odata.nextLink").ifBlank { null }
            }
        }
        return out
    }

    /** Baixa o conteúdo de um arquivo (usado só na comparação byte a byte; nada é salvo no celular). */
    fun download(itemId: String): InputStream {
        val resp = get("$BASE/me/drive/items/$itemId/content")
        return object : FilterInputStream(resp.body!!.byteStream()) {
            override fun close() { super.close(); resp.close() }
        }
    }

    companion object { private const val BASE = "https://graph.microsoft.com/v1.0" }
}
