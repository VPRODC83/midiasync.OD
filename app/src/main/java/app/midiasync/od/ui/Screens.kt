package app.midiasync.od.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.midiasync.od.DeleteMode
import app.midiasync.od.core.Status
import app.midiasync.od.core.VerificationMode
import app.midiasync.od.media.LocalMedia
import app.midiasync.od.work.ReminderWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

object Format {
    fun bytes(b: Long): String {
        if (b < 1024) return "$b B"
        val u = listOf("KB", "MB", "GB", "TB"); var v = b / 1024.0; var i = 0
        while (v >= 1024 && i < u.size - 1) { v /= 1024; i++ }
        return "%.1f %s".format(v, u[i])
    }
    fun date(ms: Long): String = if (ms <= 0) "—" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, state: UiState, onSignIn: () -> Unit, onRemove: () -> Unit, onOpenResults: () -> Unit) {
    val s = vm.settings
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section("Conta Microsoft") {
            if (state.signedIn) {
                Text(state.account ?: "Conectada")
                Text("Acesso somente leitura ao OneDrive.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Conecte a conta onde fica o backup das suas fotos.")
                Button(onClick = onSignIn) { Text("Entrar com a Microsoft") }
            }
        }

        Section("Análise") {
            Text(
                "Confere se as mídias com mais de ${s.ageDays} dias das pastas escolhidas têm cópia idêntica no OneDrive " +
                    "(modo: ${if (s.mode == VerificationMode.BYTES) "byte a byte" else "hash"}). A análise não apaga nada."
            )
            if (state.running) {
                Text(state.phase ?: "Preparando…")
                if (state.total > 0) LinearProgressIndicator(progress = { state.done / state.total.toFloat() }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedButton(onClick = vm::cancelAnalysis) { Text("Interromper (o progresso fica salvo)") }
            } else {
                Button(onClick = vm::startAnalysis, enabled = state.signedIn) { Text("Analisar agora") }
                state.lastError?.let { Text("Última tentativa falhou: $it", color = MaterialTheme.colorScheme.error) }
            }
        }

        val sum = state.summary
        if (!state.running && (sum.deletable.isNotEmpty() || sum.kept.isNotEmpty() || sum.expired > 0)) {
            Section("Resultado") {
                Text("Análise de ${Format.date(sum.finishedAt)}", style = MaterialTheme.typography.bodySmall)
                Text("✔ ${sum.deletable.size} mídias confirmadas no OneDrive — ${Format.bytes(sum.deletableBytes)}", fontWeight = FontWeight.Bold)
                if (sum.kept.isNotEmpty()) Text("✖ ${sum.kept.size} NÃO confirmadas — ficarão no celular", color = MaterialTheme.colorScheme.error)
                if (sum.expired > 0) Text("⏱ ${sum.expired} confirmações vencidas (mais de 24 h ou arquivo alterado) — analise de novo")
                OutlinedButton(onClick = onOpenResults) { Text("Ver detalhes") }
                if (sum.deletable.isNotEmpty()) {
                    Button(
                        onClick = onRemove,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(if (s.deleteMode == DeleteMode.TRASH) "Mover ${sum.deletable.size} para a lixeira" else "Excluir ${sum.deletable.size} do celular")
                    }
                }
            }
        }

        Section("Lembrete") {
            Text("Última limpeza: ${Format.date(s.lastCleanupMillis)}")
            Text(if (s.remindersEnabled && s.nextReminderMillis > 0) "Próximo aviso: ${Format.date(s.nextReminderMillis)}" else "Nenhum aviso agendado.")
        }
    }
}

@Composable
fun ResultsScreen(state: UiState) {
    val sum = state.summary
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section("Serão mantidas no celular (${sum.kept.size})") {
            if (sum.kept.isEmpty()) Text("Nenhuma.")
            sum.kept.take(300).forEach { v ->
                val why = when (v.status) {
                    Status.NOT_FOUND -> "não encontrada no OneDrive"
                    Status.CONTENT_DIFFERS -> "existe parecida, mas o conteúdo é diferente"
                    Status.ERROR -> "erro: ${v.detail ?: "desconhecido"}"
                    Status.CONFIRMED -> ""
                }
                Text("• ${v.displayPath} — $why", style = MaterialTheme.typography.bodySmall)
            }
            if (sum.kept.size > 300) Text("… e mais ${sum.kept.size - 300}.")
        }
        Section("Confirmadas (${sum.deletable.size})") {
            sum.deletable.take(300).forEach { v ->
                Text("• ${v.displayPath}  =  OneDrive: ${v.remotePath}", style = MaterialTheme.typography.bodySmall)
            }
            if (sum.deletable.size > 300) Text("… e mais ${sum.deletable.size - 300}.")
        }
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, state: UiState, onSignIn: () -> Unit) {
    val s = vm.settings
    val ctx = LocalContext.current
    var clientId by remember { mutableStateOf(s.clientIdOverride) }
    var tenant by remember { mutableStateOf(s.tenant) }
    var age by remember { mutableStateOf(s.ageDays.toString()) }
    var remind by remember { mutableStateOf(s.reminderDays.toString()) }
    var remindersOn by remember { mutableStateOf(s.remindersEnabled) }
    var mode by remember { mutableStateOf(s.mode) }
    var del by remember { mutableStateOf(s.deleteMode) }
    var wifi by remember { mutableStateOf(s.wifiOnly) }
    var remote by remember { mutableStateOf(s.remoteFolder) }
    var selected by remember { mutableStateOf(s.localFolders) }
    var folders by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    LaunchedEffect(Unit) { folders = withContext(Dispatchers.IO) { runCatching { LocalMedia(ctx).folders() }.getOrDefault(emptyList()) } }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section("Conta") {
            OutlinedTextField(clientId, { clientId = it; s.clientIdOverride = it }, label = { Text("Client ID (opcional se já embutido)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(
                if (s.effectiveClientId.isBlank()) "Nenhum Client ID configurado. Veja o README do projeto." else "Client ID em uso: ${s.effectiveClientId.take(8)}…",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(tenant, { tenant = it; s.tenant = it }, label = { Text("Tipo de conta (common / consumers)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (state.signedIn) OutlinedButton(onClick = vm::signOut) { Text("Desconectar conta e apagar dados locais do app") }
            else Button(onClick = onSignIn) { Text("Entrar com a Microsoft") }
        }

        Section("O que analisar") {
            OutlinedTextField(age, { age = it.filter(Char::isDigit); age.toIntOrNull()?.let { d -> s.ageDays = d } },
                label = { Text("Manter no celular os últimos N dias") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(remote, { remote = it; s.remoteFolder = it }, label = { Text("Pasta no OneDrive") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Vazio = Álbum da Câmera (padrão do backup). \"/\" = OneDrive inteiro (mais lento). Ou um caminho, ex.: /Imagens/Celular", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("Pastas do celular:")
            if (folders.isEmpty()) Text("Conceda acesso às fotos para listar as pastas.", style = MaterialTheme.typography.bodySmall)
            folders.forEach { (path, count) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(path in selected, { on -> selected = if (on) selected + path else selected - path; s.localFolders = selected })
                    Text("$path ($count)")
                }
            }
        }

        Section("Nível de verificação") {
            Choice("Byte a byte (recomendado): baixa cada arquivo do OneDrive e compara tudo", mode == VerificationMode.BYTES) { mode = VerificationMode.BYTES; s.mode = mode }
            Choice("Hash: compara a impressão digital do OneDrive, sem baixar", mode == VerificationMode.HASH) { mode = VerificationMode.HASH; s.mode = mode }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(wifi, { wifi = it; s.wifiOnly = it }); Spacer(Modifier.padding(4.dp)); Text("Analisar só no Wi‑Fi")
            }
        }

        Section("Como remover") {
            Choice("Mover para a lixeira do Android (recuperável por ~30 dias; o espaço só é liberado quando a lixeira esvazia)", del == DeleteMode.TRASH) { del = DeleteMode.TRASH; s.deleteMode = del }
            Choice("Excluir definitivamente (libera espaço na hora; sem volta no celular)", del == DeleteMode.DELETE) { del = DeleteMode.DELETE; s.deleteMode = del }
        }

        Section("Lembrete") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(remindersOn, { remindersOn = it; s.remindersEnabled = it; if (!it) ReminderWorker.cancel(ctx) })
                Spacer(Modifier.padding(4.dp)); Text("Avisar quando for hora de limpar de novo")
            }
            OutlinedTextField(remind, { remind = it.filter(Char::isDigit); remind.toIntOrNull()?.let { d -> s.reminderDays = d } },
                label = { Text("Avisar após N dias da última limpeza") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick); Text(text)
    }
}

@Composable
fun WarningCard(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(12.dp))
    }
}
