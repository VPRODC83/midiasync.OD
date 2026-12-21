package app.midiasync.od.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.midiasync.od.MainActivity
import app.midiasync.od.R

object Notifications {
    const val CH_PROGRESS = "progress"
    const val CH_REMINDER = "reminder"
    const val ID_PROGRESS = 1001
    const val ID_DONE = 1002
    const val ID_REMINDER = 1003
    const val EXTRA_START_ANALYSIS = "start_analysis"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Análise em andamento", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_REMINDER, "Lembretes e resultados", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun openApp(context: Context, startAnalysis: Boolean = false): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_START_ANALYSIS, startAnalysis)
        return PendingIntent.getActivity(
            context, if (startAnalysis) 2 else 1, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun progress(context: Context, text: String, done: Int, total: Int) =
        NotificationCompat.Builder(context, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Conferindo mídias no OneDrive")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(0), done.coerceAtLeast(0), total <= 0)
            .setContentIntent(openApp(context))
            .build()

    /** Progresso como notificação comum, quando o Android não permite o modo "primeiro plano". */
    fun showProgress(context: Context, text: String, done: Int, total: Int) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(context).notify(ID_PROGRESS, progress(context, text, done, total))
    }

    fun cancelProgress(context: Context) = NotificationManagerCompat.from(context).cancel(ID_PROGRESS)

    fun show(context: Context, id: Int, title: String, text: String, startAnalysis: Boolean = false, actionLabel: String? = null) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        val b = NotificationCompat.Builder(context, CH_REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, startAnalysis))
        if (actionLabel != null) b.addAction(0, actionLabel, openApp(context, startAnalysis))
        NotificationManagerCompat.from(context).notify(id, b.build())
    }
}
