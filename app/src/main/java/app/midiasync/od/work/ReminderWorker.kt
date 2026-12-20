package app.midiasync.od.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import app.midiasync.od.Settings
import java.util.concurrent.TimeUnit

/** Mostra o lembrete periódico. Não analisa nem apaga nada sozinho: só convida você a abrir o app. */
class ReminderWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        if (!Settings(applicationContext).remindersEnabled) return Result.success()
        Notifications.show(
            applicationContext, Notifications.ID_REMINDER,
            "midiasync.OD",
            "Chegou a hora de limpar suas mídias novamente. Deseja analisar?",
            startAnalysis = true, actionLabel = "Analisar",
        )
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "reminder"

        /** Agenda o próximo lembrete para daqui a N dias (substitui o anterior). */
        fun schedule(ctx: Context) {
            val s = Settings(ctx)
            if (!s.remindersEnabled) { cancel(ctx); return }
            val days = s.reminderDays.toLong()
            s.nextReminderMillis = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(days)
            val req = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(days, TimeUnit.DAYS).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(ctx: Context) {
            Settings(ctx).nextReminderMillis = 0
            WorkManager.getInstance(ctx).cancelUniqueWork(UNIQUE)
        }
    }
}
