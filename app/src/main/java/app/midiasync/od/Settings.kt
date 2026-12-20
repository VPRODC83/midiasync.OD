package app.midiasync.od

import android.content.Context
import app.midiasync.od.core.VerificationMode

enum class DeleteMode { TRASH, DELETE }

/** Todas as preferências ficam só no celular (armazenamento privado do app). Nada vem pré-preenchido com dados pessoais. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Client ID efetivo: o informado pelo usuário ou, se vazio, o embutido na compilação (pode ser vazio). */
    val effectiveClientId: String get() = clientIdOverride.ifBlank { BuildConfig.DEFAULT_CLIENT_ID }.trim()

    var clientIdOverride: String
        get() = p.getString("clientId", "")!!
        set(v) = p.edit().putString("clientId", v.trim()).apply()

    /** "common" = contas pessoais e corporativas; "consumers" = só pessoais; ou o ID de um locatário. */
    var tenant: String
        get() = p.getString("tenant", "common")!!
        set(v) = p.edit().putString("tenant", v.trim().ifEmpty { "common" }).apply()

    var ageDays: Int
        get() = p.getInt("ageDays", 90)
        set(v) = p.edit().putInt("ageDays", v.coerceIn(1, 3650)).apply()

    var reminderDays: Int
        get() = p.getInt("reminderDays", 90)
        set(v) = p.edit().putInt("reminderDays", v.coerceIn(1, 3650)).apply()

    var remindersEnabled: Boolean
        get() = p.getBoolean("remindersEnabled", true)
        set(v) = p.edit().putBoolean("remindersEnabled", v).apply()

    var mode: VerificationMode
        get() = VerificationMode.valueOf(p.getString("mode", VerificationMode.BYTES.name)!!)
        set(v) = p.edit().putString("mode", v.name).apply()

    var deleteMode: DeleteMode
        get() = DeleteMode.valueOf(p.getString("deleteMode", DeleteMode.TRASH.name)!!)
        set(v) = p.edit().putString("deleteMode", v.name).apply()

    var wifiOnly: Boolean
        get() = p.getBoolean("wifiOnly", true)
        set(v) = p.edit().putBoolean("wifiOnly", v).apply()

    /** Vazio = pasta especial "Álbum da Câmera" (Camera Roll) do OneDrive. "/" = OneDrive inteiro. */
    var remoteFolder: String
        get() = p.getString("remoteFolder", "")!!
        set(v) = p.edit().putString("remoteFolder", v.trim()).apply()

    /** Pastas do celular a analisar (RELATIVE_PATH do MediaStore, ex.: "DCIM/Camera/"). */
    var localFolders: Set<String>
        get() = p.getStringSet("localFolders", setOf("DCIM/Camera/"))!!.toSet()
        set(v) = p.edit().putStringSet("localFolders", v).apply()

    var lastCleanupMillis: Long
        get() = p.getLong("lastCleanup", 0L)
        set(v) = p.edit().putLong("lastCleanup", v).apply()

    var nextReminderMillis: Long
        get() = p.getLong("nextReminder", 0L)
        set(v) = p.edit().putLong("nextReminder", v).apply()
}
