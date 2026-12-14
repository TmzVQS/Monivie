package app.monivie.geo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.monivie.MainActivity
import app.monivie.R
import app.monivie.ui.Around
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Recherche « autour de moi » au premier plan : elle va jusqu'au bout même appli en fond ou écran verrouillé.
 * Pendant : « zone 3 sur 12 ». À la fin, la notification devient « Recherche terminée » ; un toucher ouvre
 * Explorer et l'efface (et elle n'apparaît pas si l'on regarde déjà Explorer).
 * Le travail lui-même (cases, cache) est fait par [Around], à côté de l'écran Explorer.
 */
class AroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val req = Around.pending ?: run { stopSelf(); return START_NOT_STICKY }
        Around.pending = null
        channels(this)
        val n = progress(this, null)
        if (Build.VERSION.SDK_INT >= 29) startForeground(RUNNING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(RUNNING_ID, n)
        nm(this).cancel(DONE_ID)
        // Une nouvelle recherche remplace celle en cours
        job?.cancel()
        job = scope.launch {
            val result = Around.run(this@AroundService, req) { text ->
                nm(this@AroundService).notify(RUNNING_ID, progress(this@AroundService, text))
            }
            // Une recherche plus récente a pris le relais : c'est elle qui finira
            if (coroutineContext[Job] !== job) return@launch
            stopForeground(STOP_FOREGROUND_REMOVE)
            // Annulée (✕ ou autre recherche) : rien à annoncer ; déjà sur Explorer : le résultat est sous les yeux
            if (result != null && !Around.onScreen) nm(this@AroundService).notify(DONE_ID, done(this@AroundService, result))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Toucher la notification de fin : ouvrir Explorer. */
        const val OPEN = "app.monisport.explorer.OUVRIR"
        private const val CHANNEL_RUN = "autour"
        private const val CHANNEL_DONE = "autour-fini"
        private const val RUNNING_ID = 51
        private const val DONE_ID = 52

        internal fun start(c: Context, req: Around.Request) {
            Around.pending = req
            ContextCompat.startForegroundService(c, Intent(c, AroundService::class.java))
        }

        /** Explorer est à l'écran : la notification « terminée » n'a plus de raison d'être. */
        fun clearDone(c: Context) = nm(c).cancel(DONE_ID)

        private fun nm(c: Context) = c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        private fun channels(c: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = nm(c)
            if (nm.getNotificationChannel(CHANNEL_RUN) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL_RUN, "Recherche autour de moi", NotificationManager.IMPORTANCE_LOW))
            if (nm.getNotificationChannel(CHANNEL_DONE) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Recherche terminée", NotificationManager.IMPORTANCE_DEFAULT))
        }

        private fun open(c: Context): PendingIntent = PendingIntent.getActivity(c, 3,
            Intent(c, MainActivity::class.java).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        private fun progress(c: Context, text: String?): Notification = NotificationCompat.Builder(c, CHANNEL_RUN)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle("Recherche autour de vous")
            .setContentText(text ?: "Lieux et itinéraires d'OpenStreetMap…")
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setProgress(0, 0, text == null)
            .setContentIntent(open(c))
            .build()

        private fun done(c: Context, r: Around.Result): Notification = NotificationCompat.Builder(c, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle(r.title)
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setAutoCancel(true)
            .setContentIntent(open(c))
            .build()
    }
}
