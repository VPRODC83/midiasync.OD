package app.midiasync.od.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.midiasync.od.Settings
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Login com a conta Microsoft (OAuth 2.0 + PKCE, via AppAuth). Abre o navegador no site oficial da Microsoft.
 *
 * Permissões pedidas (somente leitura):
 *   - Files.Read     -> ler a lista e o conteúdo dos SEUS arquivos do OneDrive. O app não consegue apagar nem alterar nada lá.
 *   - User.Read      -> mostrar qual conta está conectada (nome/e‑mail), para você conferir.
 *   - offline_access -> renovar o acesso sem pedir login toda vez.
 */
class AuthManager(private val context: Context) {
    private val settings = Settings(context)
    private val store = SecureStore(context)

    private fun serviceConfig(): AuthorizationServiceConfiguration {
        val t = settings.tenant
        return AuthorizationServiceConfiguration(
            Uri.parse("https://login.microsoftonline.com/$t/oauth2/v2.0/authorize"),
            Uri.parse("https://login.microsoftonline.com/$t/oauth2/v2.0/token"),
        )
    }

    private fun loadState(): AuthState? =
        store.get(KEY_STATE)?.let { runCatching { AuthState.jsonDeserialize(it) }.getOrNull() }

    private fun saveState(state: AuthState?) = store.put(KEY_STATE, state?.jsonSerializeString())

    val isSignedIn: Boolean get() = loadState()?.isAuthorized == true

    fun signInIntent(): Intent {
        val clientId = settings.effectiveClientId
        require(clientId.isNotBlank()) { "Informe o Client ID nas Configurações." }
        val request = AuthorizationRequest.Builder(
            serviceConfig(), clientId, ResponseTypeValues.CODE, Uri.parse(REDIRECT_URI)
        ).setScopes(SCOPES).setPrompt("select_account").build()
        val service = AuthorizationService(context)
        return service.getAuthorizationRequestIntent(request)
    }

    /** Conclui o login com o retorno do navegador. */
    suspend fun completeSignIn(data: Intent?) {
        val resp = data?.let { AuthorizationResponse.fromIntent(it) }
        val ex = data?.let { AuthorizationException.fromIntent(it) }
        if (resp == null) throw IllegalStateException(ex?.errorDescription ?: ex?.error ?: "Login cancelado.")
        val state = AuthState(resp, ex)
        val service = AuthorizationService(context)
        try {
            val token = suspendCancellableCoroutine { cont ->
                service.performTokenRequest(resp.createTokenExchangeRequest()) { tr, e ->
                    if (tr != null) cont.resume(tr)
                    else cont.resumeWithException(IllegalStateException(e?.errorDescription ?: e?.error ?: "Falha no login."))
                }
            }
            state.update(token, null)
            saveState(state)
        } finally {
            service.dispose()
        }
    }

    /** Devolve um token de acesso válido, renovando-o se necessário. */
    suspend fun accessToken(): String {
        val state = loadState() ?: throw NotSignedInException()
        val service = AuthorizationService(context)
        try {
            return suspendCancellableCoroutine { cont ->
                state.performActionWithFreshTokens(service) { token, _, e ->
                    saveState(state)
                    if (token != null) cont.resume(token)
                    else cont.resumeWithException(NotSignedInException(e?.errorDescription ?: e?.error))
                }
            }
        } finally {
            service.dispose()
        }
    }

    fun signOut() = saveState(null)

    class NotSignedInException(msg: String? = null) : Exception(msg ?: "Conecte sua conta Microsoft novamente.")

    companion object {
        const val REDIRECT_URI = "app.midiasync.od://auth"
        private const val KEY_STATE = "auth_state"
        private val SCOPES = listOf("Files.Read", "User.Read", "offline_access")
    }
}
