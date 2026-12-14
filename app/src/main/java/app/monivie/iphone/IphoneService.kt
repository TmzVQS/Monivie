package app.monivie.iphone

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

/**
 * « Toujours prêt » (facultatif) : Moni-vie (ou Moni-sport) peut recevoir les envois de l'iPhone même fermé.
 * Une notification discrète le signale ; le serveur ne fait qu'attendre (pas de réveil, pas de GPS).
 */
class IphoneService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Réception depuis l'iPhone", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle("Prêt à recevoir de l'iPhone")
            .setContentText(if (app.monivie.Edition.sport) "Sur le Wi-Fi de la maison, l'iPhone peut envoyer ses séances et tracés GPS."
                else "Sur le Wi-Fi de la maison, l'iPhone peut envoyer ses données de Santé.")
            .setOngoing(true).setSilent(true).setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID, n)
        if (!holding) { holding = true; IphoneLink.acquire(this) }
        return START_STICKY
    }

    private var holding = false

    override fun onDestroy() {
        if (holding) IphoneLink.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "iphone"
        private const val ID = 43
        fun start(c: Context) { if (IphoneLink.paired(c)) ContextCompat.startForegroundService(c, Intent(c, IphoneService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, IphoneService::class.java)) }
    }
}
