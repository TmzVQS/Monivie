package app.monivie.geo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import app.monivie.MainActivity
import app.monivie.MonivieApp
import app.monivie.R
import app.monivie.data.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Widget de l'écran d'accueil : km et sorties de la semaine, premier objectif, bouton pour partir.
 * Pas de minuterie : l'appli le redessine quand une sortie change (et Android toutes les 3 h, pour le lundi).
 */
class SportWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { draw(context, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        /** Redessine les widgets posés (rien à faire s'il n'y en a pas). */
        fun refresh(context: Context) {
            val m = AppWidgetManager.getInstance(context)
            val ids = m.getAppWidgetIds(ComponentName(context, SportWidget::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch { runCatching { draw(context, m, ids) } }
        }

        private fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val app = context.applicationContext as MonivieApp
            val today = LocalDate.now()
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val week = WeekSummary.of(app.repo.workouts(monday, monday.plusDays(6)), today)
            val goal = app.sportData.goals.firstOrNull()?.let { g ->
                val from = g.period.range(today).start
                g to g.progress(app.repo.workouts(from, today), today)
            }
            val v = RemoteViews(context.packageName, R.layout.widget_week)
            v.setTextViewText(R.id.widget_main, Fmt.num(week.meters / 1000, if (week.meters < 100_000) 1 else 0) + " km")
            v.setTextViewText(R.id.widget_sub, week.subtitle())
            if (goal != null) {
                val (g, p) = goal
                v.setViewVisibility(R.id.widget_goal, View.VISIBLE)
                v.setProgressBar(R.id.widget_goal, 100, (p.second * 100).toInt().coerceIn(0, 100), false)
                v.setTextViewText(R.id.widget_title, "Objectif : " + Fmt.num(p.first, 1) + " / " + Fmt.num(g.target, 0) + " " + g.metric.unit)
            } else {
                v.setViewVisibility(R.id.widget_goal, View.GONE)
                v.setTextViewText(R.id.widget_title, "Cette semaine")
            }
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val go = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java).setAction(RecordService.OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            v.setOnClickPendingIntent(R.id.widget_go, go)
            manager.updateAppWidget(ids, v)
        }
    }
}
