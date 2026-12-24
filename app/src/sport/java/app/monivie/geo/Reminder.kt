package app.monivie.geo

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import app.monivie.MainActivity
import app.monivie.MonivieApp
import app.monivie.R
import app.monivie.BuildConfig
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Rappels d'entraînement : une notification les jours choisis à l'heure choisie (« C'est l'heure de bouger »,
 * avec la séance du plan s'il y en a un), sauf si une séance est déjà faite ce jour-là. Tout sur le téléphone.
 */
object Reminder {
    data class Settings(val enabled: Boolean = false, val days: Set<DayOfWeek> = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SUNDAY),
                        val hour: Int = 18, val minute: Int = 0)

    private fun prefs(c: Context) = c.getSharedPreferences("rappel-entrainement", Context.MODE_PRIVATE)

    fun get(c: Context): Settings = prefs(c).let { p ->
        Settings(p.getBoolean("actif", false),
            p.getString("jours", null)?.split(',')?.mapNotNull { it.toIntOrNull()?.takeIf { d -> d in 1..7 }?.let(DayOfWeek::of) }?.toSet() ?: Settings().days,
            p.getInt("heure", 18), p.getInt("minute", 0))
    }

    fun set(c: Context, s: Settings) {
        prefs(c).edit().putBoolean("actif", s.enabled).putString("jours", s.days.joinToString(",") { it.value.toString() })
            .putInt("heure", s.hour).putInt("minute", s.minute).apply()
        arm(c)
    }

    /** Prochain rappel après [now] (null : aucun jour choisi). */
    fun next(s: Settings, now: LocalDateTime): LocalDateTime? {
        if (s.days.isEmpty()) return null
        for (k in 0..7) {
            val d = now.toLocalDate().plusDays(k.toLong())
            val at = d.atTime(s.hour, s.minute)
            if (d.dayOfWeek in s.days && at.isAfter(now)) return at
        }
        return null
    }

    private fun pending(c: Context) = PendingIntent.getBroadcast(c, 1800, Intent(c, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** (Re)programme le prochain rappel ; à l'ouverture de l'appli, après un rappel et au démarrage du téléphone. */
    fun arm(c: Context) {
        val alarms = c.getSystemService(AlarmManager::class.java) ?: return
        val s = get(c)
        val at = if (s.enabled) next(s, LocalDateTime.now()) else null
        if (at == null) { runCatching { alarms.cancel(pending(c)) }; return }
        // Sans permission d'alarme exacte : dans les 10 minutes qui suivent l'heure choisie (sinon Android le décale jusqu'à 1 h)
        runCatching { alarms.setWindow(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 10 * 60_000L, pending(c)) }
    }

    /** Le texte du rappel : la séance du plan, sinon l'objectif de la semaine, sinon un mot simple. */
    fun text(app: MonivieApp): String {
        val sd = app.sportData
        sd.trainingPlan?.let { (p, _) -> sd.nextSession?.let { return p.name + " : " + it.title.replaceFirstChar { ch -> ch.lowercase() } + "." } }
        return "Une sortie, une séance au parc ou à la salle : quelques minutes suffisent."
    }

    fun fire(c: Context) {
        val app = c.applicationContext as MonivieApp
        arm(c)
        val today = LocalDate.now()
        val done = runCatching { app.repo.workouts(today, today.plusDays(1)).any { it.start.atZone(ZoneId.systemDefault()).toLocalDate() == today } }.getOrDefault(false)
        if (BuildConfig.DEBUG) android.util.Log.d("MoniRappel", "rappel : déjà fait aujourd'hui = $done")
        if (done) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Rappels d'entraînement", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 1801, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(1802, NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat_record)
                .setContentTitle("C'est l'heure de bouger").setContentText(text(app))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text(app)))
                .setContentIntent(open).setAutoCancel(true).build())
        }.onFailure { if (BuildConfig.DEBUG) android.util.Log.w("MoniRappel", "notification", it) }
    }

    private const val CHANNEL = "rappels"
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { Reminder.arm(context); return }
        val r = goAsync()
        Thread { try { Reminder.fire(context) } finally { r.finish() } }.start()
    }
}
