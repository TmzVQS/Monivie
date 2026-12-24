package app.monivie

import android.app.Application
import app.monivie.data.Db
import app.monivie.data.HealthConnect
import app.monivie.data.Prefs
import app.monivie.data.Repo
import app.monivie.data.Withings
import app.monivie.net.Http
import app.monivie.report.Report
import app.monivie.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MonivieApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        /** Ouvert quand la base et les réglages sont prêts (un fournisseur de contenu peut être appelé avant). */
        val ready = java.util.concurrent.CountDownLatch(1)
    }

    lateinit var prefs: Prefs; private set
    lateinit var db: Db; private set
    lateinit var hc: HealthConnect; private set
    lateinit var withings: Withings; private set
    lateinit var repo: Repo; private set
    lateinit var report: Report; private set
    lateinit var appleImport: app.monivie.data.AppleHealthImport; private set
    lateinit var updater: Updater; private set
    lateinit var backup: app.monivie.data.Backup; private set

    override fun onCreate() {
        super.onCreate()
        // Version de test : signale dans le journal tout accès disque ou réseau fait sur le fil de l'écran (saccades)
        if (BuildConfig.DEBUG) android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.Builder()
            .detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().build())
        prefs = Prefs(this)
        db = Db(this)
        hc = HealthConnect(this) { prefs.sex != "H" }
        withings = Withings(prefs, db, Http.client)
        repo = Repo(prefs, db, hc, withings, scope)
        report = Report(this, repo, prefs)
        if (app.monivie.iphone.IphoneLink.alwaysReady(this)) runCatching { app.monivie.iphone.IphoneService.start(this) }
        // Ce qui est propre à Moni-vie ou à Moni-sport (cartes, GPS…)
        Flavor.onCreate(this)
        appleImport = app.monivie.data.AppleHealthImport(this, db, prefs) { repo.computeDerived(); repo.changed() }
        ready.countDown()
        updater = Updater(this)
        backup = app.monivie.data.Backup(this, prefs, db, Http.client) { repo.computeDerived(); repo.changed(); repo.syncInBackground() }
        // Sauvegarde automatique (au plus une fois par jour) après chaque synchro terminée
        scope.launch {
            var wasRunning = false
            repo.sync.collect { s -> if (wasRunning && !s.running) backup.autoIfDue(); wasRunning = s.running }
        }
        // Et une vérification toutes les 6 h, même appli fermée, pour qu'aucun jour ne manque
        app.monivie.data.BackupWorker.schedule(this)
    }
}
