package app.midiasync.od

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.midiasync.od.ui.Format
import app.midiasync.od.ui.HomeScreen
import app.midiasync.od.ui.MainViewModel
import app.midiasync.od.ui.ResultsScreen
import app.midiasync.od.ui.SettingsScreen
import app.midiasync.od.ui.WarningCard
import app.midiasync.od.work.Notifications
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val signIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        lifecycleScope.launch {
            try { vm.auth.completeSignIn(r.data); vm.signedIn() }
            catch (e: Exception) { vm.toast("Login não concluído: ${e.message}") }
        }
    }

    private val removal = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (vm.onRemovalResult(r.resultCode == Activity.RESULT_OK)) launchNextRemoval()
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }

    private fun launchSignIn() {
        try { signIn.launch(vm.auth.signInIntent()) } catch (e: Exception) { vm.toast(e.message) }
    }

    private fun launchNextRemoval() {
        val pi = vm.nextRemovalRequest() ?: return
        removal.launch(IntentSenderRequest.Builder(pi.intentSender).build())
    }

    private fun requestMediaPermissions() {
        val wanted = if (Build.VERSION.SDK_INT >= 33)
            listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
        else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permissions.launch(missing.toTypedArray())
    }

    /** Android 14+: se o usuário deu acesso só a "fotos selecionadas", a análise ficaria incompleta. */
    private fun hasOnlyPartialAccess(): Boolean =
        Build.VERSION.SDK_INT >= 34 &&
            checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("intro", MODE_PRIVATE)
        val startAnalysis = savedInstanceState == null &&
            intent?.getBooleanExtra(Notifications.EXTRA_START_ANALYSIS, false) == true
        intent?.removeExtra(Notifications.EXTRA_START_ANALYSIS)

        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                val state by vm.state.collectAsStateWithLifecycle()
                var tab by remember { mutableIntStateOf(0) }
                var showIntro by remember { mutableStateOf(!prefs.getBoolean("accepted", false)) }
                var confirmRemove by remember { mutableStateOf<Int?>(null) }
                val snack = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()

                LaunchedEffect(state.message) { state.message?.let { snack.showSnackbar(it); vm.toast(null) } }
                LaunchedEffect(showIntro) {
                    if (!showIntro) {
                        requestMediaPermissions()
                        // Veio do lembrete ("Deseja analisar?"): inicia a análise, que só lê e não apaga nada.
                        if (startAnalysis) { tab = 0; vm.startAnalysis() }
                    }
                }

                if (showIntro) AlertDialog(
                    onDismissRequest = {},
                    title = { Text("Antes de começar") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(
                                "• Este app APAGA fotos e vídeos do seu celular — mas só os que ele confirmar que têm cópia idêntica no OneDrive, e só depois da sua confirmação e da confirmação do próprio Android.\n\n" +
                                    "• Ele nunca apaga nem altera nada no OneDrive (acesso somente leitura).\n\n" +
                                    "• O OneDrive é a ÚNICA cópia que restará. Se algo acontecer com a sua conta (exclusão, invasão, assinatura vencida), essas mídias podem ser perdidas.\n\n" +
                                    "• Leia o guia de uso seguro no README do projeto antes da primeira limpeza.\n\n" +
                                    "Software livre, fornecido sem garantia."
                            )
                        }
                    },
                    confirmButton = { TextButton({ prefs.edit().putBoolean("accepted", true).apply(); showIntro = false }) { Text("Entendi os riscos") } },
                    dismissButton = { TextButton({ finish() }) { Text("Sair") } },
                )

                confirmRemove?.let { n ->
                    val trash = vm.settings.deleteMode == DeleteMode.TRASH
                    AlertDialog(
                        onDismissRequest = { confirmRemove = null },
                        title = { Text(if (trash) "Mover para a lixeira?" else "Excluir definitivamente?") },
                        text = {
                            Text(
                                "$n mídias (${Format.bytes(state.summary.deletableBytes)}) foram confirmadas no OneDrive nas últimas 24 horas e não mudaram desde então.\n\n" +
                                    (if (trash) "Elas irão para a lixeira do Android e poderão ser restauradas por cerca de 30 dias. O espaço só é liberado quando a lixeira esvaziar."
                                    else "Elas serão excluídas do celular sem possibilidade de recuperação no aparelho. A única cópia passará a ser a do OneDrive.") +
                                    "\n\nEm seguida o Android vai pedir a sua confirmação."
                            )
                        },
                        confirmButton = { TextButton({ confirmRemove = null; launchNextRemoval() }) { Text("Continuar") } },
                        dismissButton = { TextButton({ confirmRemove = null }) { Text("Cancelar") } },
                    )
                }

                Scaffold(
                    topBar = { TopAppBar(title = { Text("midiasync.OD") }) },
                    snackbarHost = { SnackbarHost(snack) },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Home, null) }, label = { Text("Início") })
                            NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.List, null) }, label = { Text("Detalhes") })
                            NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Configurações") })
                        }
                    },
                ) { pad ->
                    Column(Modifier.padding(pad)) {
                        if (hasOnlyPartialAccess()) WarningCard("Você permitiu acesso só a algumas fotos. Para analisar tudo, permita acesso a TODAS as fotos e vídeos nas configurações do Android.")
                        when (tab) {
                            0 -> HomeScreen(
                                vm, state,
                                onSignIn = ::launchSignIn,
                                onRemove = { scope.launch { val n = vm.prepareRemoval(); if (n > 0) confirmRemove = n else vm.toast("Nenhuma confirmação válida. Analise de novo.") } },
                                onOpenResults = { tab = 1 },
                            )
                            1 -> ResultsScreen(state)
                            else -> SettingsScreen(vm, state, onSignIn = ::launchSignIn)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); vm.refresh() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // App já aberto e o usuário tocou no lembrete: inicia a análise (somente leitura).
        if (intent.getBooleanExtra(Notifications.EXTRA_START_ANALYSIS, false) &&
            getSharedPreferences("intro", MODE_PRIVATE).getBoolean("accepted", false)
        ) vm.startAnalysis()
        intent.removeExtra(Notifications.EXTRA_START_ANALYSIS)
        setIntent(intent)
    }
}
