package app.monivie.geo

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.monivie.MainActivity
import app.monivie.MonivieApp
import app.monivie.R
import app.monivie.data.Fmt
import app.monivie.data.Sources
import app.monivie.data.Sport
import app.monivie.data.Workout
import app.monivie.ui.usesPace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** État de l'enregistrement en cours, lu par l'écran et la notification. */
data class LiveRecording(
    val status: Status = Status.IDLE,
    val sport: Sport = Sport.RUNNING,
    val trackId: String? = null,
    val routeId: String? = null,
    val startedAt: Long = 0,
    /** Temps écoulé hors pauses manuelles (ms). */
    val elapsedMs: Long = 0,
    val movingMs: Long = 0,
    val distance: Double = 0.0,
    val ascent: Double = 0.0,
    val descent: Double = 0.0,
    val speed: Double = 0.0,
    val autoPaused: Boolean = false,
    /** Alerte d'immobilité en cours : « Je vais bien » attendu. */
    val alarm: Boolean = false,
    /** Retour par le même chemin : nombre de points de la trace à refaire à l'envers (0 = non), et distance faite à ce moment. */
    val backtrack: Int = 0,
    val backFrom: Double = 0.0,
    /** Segment en cours (en direct) : nom, départ (ms) et record (s). */
    val segName: String? = null,
    val segStart: Long = 0,
    val segBest: Double? = null,
    /** Sauts détectés (BMX, skate, roller, VTT). */
    val jumps: Int = 0,
    /** Baisse rapide de la pression (hPa) : risque d'orage. */
    val stormDrop: Double? = null,
    val accuracy: Double? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val altitude: Double? = null,
    val points: List<GeoPoint> = emptyList(),
    val kmTimes: List<Long> = emptyList(),
    /** Capteurs Bluetooth : dernières valeurs, et nombre de capteurs connectés. */
    val sensors: SensorValues = SensorValues(),
    /** Instants (ms) où le bouton « Tour » a été touché. */
    val laps: List<Long> = emptyList(),
    /** Fractionné guidé en cours, et où on en est. */
    val plan: IntervalPlan? = null,
    val step: Intervals.At? = null,
) {
    enum class Status { IDLE, RUNNING, PAUSED }
    val active get() = status != Status.IDLE
    /** Vitesse moyenne en mouvement (m/s). */
    val avgSpeed get() = if (movingMs > 0) distance / (movingMs / 1000.0) else 0.0
}

/** Commandes de l'enregistrement GPS (le travail est fait par [RecordService]). */
object Recorder {
    internal val _state = MutableStateFlow(LiveRecording())
    val state: StateFlow<LiveRecording> = _state.asStateFlow()

    fun hasPermission(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun start(c: Context, sport: Sport, routeId: String?, plan: IntervalPlan? = null) = send(c, RecordService.START) {
        putExtra("sport", sport.key); putExtra("route", routeId); putExtra("plan", plan?.toJson()?.toString())
    }
    /** Nouveau tour (bouton « Tour »). */
    fun lap(c: Context) = send(c, RecordService.LAP)
    fun pause(c: Context) = send(c, RecordService.PAUSE)
    fun resume(c: Context) = send(c, RecordService.RESUME)
    fun safeOk(c: Context) = send(c, RecordService.SAFE_OK)
    /** Revenir au départ par le même chemin (ou arrêter de le faire). */
    fun backtrack(c: Context, on: Boolean) = send(c, if (on) RecordService.BACK else RecordService.BACK_OFF)
    fun setSport(c: Context, sport: Sport) = send(c, RecordService.SPORT) { putExtra("sport", sport.key) }

    /** Enregistrement interrompu (appli arrêtée par le système) à reprendre ou à enregistrer. */
    fun pending(c: Context): Boolean = prefs(c).getString("track", null) != null && !_state.value.active
    fun resumePending(c: Context) = send(c, RecordService.RESTORE)

    private fun send(c: Context, action: String, extras: Intent.() -> Unit = {}) {
        ContextCompat.startForegroundService(c, Intent(c, RecordService::class.java).setAction(action).apply(extras))
    }

    internal fun prefs(c: Context) = c.getSharedPreferences("enregistrement", Context.MODE_PRIVATE)

    /**
     * Termine l'enregistrement. [save] : en faire une séance (sinon tout est effacé).
     * Renvoie la séance créée.
     */
    suspend fun finish(c: Context, save: Boolean, title: String? = null): Workout? {
        val app = c.applicationContext as MonivieApp
        val p = prefs(c)
        val track = p.getString("track", null) ?: _state.value.trackId
        val sport = Sport.of(p.getString("sport", null) ?: _state.value.sport.key)
        val routeId = p.getString("route", null)
        val laps = Laps.fromJson(p.getString("laps", null))
        val jumps = Jumps.fromJson(p.getString("sauts", null))
        val planName = p.getString("plan", null)?.let { runCatching { IntervalPlan.fromJson(org.json.JSONObject(it)).name }.getOrNull() }
        c.stopService(Intent(c, RecordService::class.java))
        _state.value = LiveRecording()
        p.edit(commit = true) { clear() }
        if (track == null) return null
        val points = app.db.track(track)
        if (!save || points.size < 2) { app.db.deleteTrack(track); return null }
        val w = workoutOf(track, sport, points, title, routeId?.let { app.db.route(it)?.name })
        val toHc = runCatching { (app.hc.workoutWritePermissions - app.hc.grantedPermissions()).isEmpty() }.getOrDefault(false)
        app.sportData.setLaps(track, laps)
        app.sportData.setJumps(track, jumps)
        app.repo.addWorkout(w, toHc)
        runCatching { app.sportData.afterNewWorkout(w, points) }
        runCatching { app.sportData.sessionDone(planName) }
        runCatching { app.sportData.markNewTrophies(w) }
        app.scope.launch { Podium.syncQuietly(app) }
        return w
    }

    /** Séance tirée d'une trace (enregistrée ou importée). */
    fun workoutOf(id: String, sport: Sport, points: List<GeoPoint>, title: String?, routeName: String? = null, source: String = Sources.GPS): Workout {
        val start = Instant.ofEpochMilli(points.first().t ?: System.currentTimeMillis())
        val moving = Geo.movingSeconds(points)
        val (up, _) = Geo.climb(points)
        val hrs = points.mapNotNull { it.hr }
        return Workout(
            id = id, source = source, sport = sport,
            start = start, end = start.plusSeconds(moving.toLong().coerceAtLeast(60)),
            distanceM = Geo.length(points), avgHr = hrs.takeIf { it.isNotEmpty() }?.average(), maxHr = hrs.maxOrNull(),
            title = title?.takeIf { it.isNotBlank() } ?: routeName ?: autoTitle(sport, start),
            ascentM = up, trackId = id,
        )
    }

    /** « Course du matin », « Sortie VTT de l'après-midi »… */
    fun autoTitle(sport: Sport, start: Instant): String {
        val h = start.atZone(ZoneId.systemDefault()).hour
        val moment = when (h) { in 5..11 -> "du matin"; in 12..13 -> "du midi"; in 14..17 -> "de l'après-midi"; in 18..21 -> "du soir"; else -> "de nuit" }
        val what = when (sport) {
            Sport.RUNNING -> "Course"; Sport.TRAIL -> "Trail"; Sport.WALKING -> "Marche"; Sport.HIKING -> "Randonnée"
            Sport.CYCLING -> "Sortie vélo"; Sport.MTB -> "Sortie VTT"; Sport.ROLLER -> "Roller"; Sport.SKATEBOARD -> "Session skate"; Sport.BMX -> "Session BMX"
            Sport.SKIING -> "Ski"; Sport.KAYAK -> "Sortie kayak"; Sport.SWIMMING -> "Nage"; else -> sport.label
        }
        return "$what $moment"
    }
}

/** Service au premier plan : reçoit le GPS (et le baromètre) même écran éteint. */
class RecordService : Service(), LocationListener, SensorEventListener {

    private lateinit var app: MonivieApp
    private var builder: TrackBuilder? = null
    private var track: String? = null
    private var index = 0
    private var status = LiveRecording.Status.IDLE
    private var activeSince = 0L
    private var elapsedBefore = 0L
    private var baro: Double? = null
    private var wake: PowerManager.WakeLock? = null
    private var hub: SensorHub? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastNotif = 0L
    private var speaker: Speaker? = null
    private var voice = Voice.Settings()
    private var announcer: Announcer? = null
    private var paceAlert: ZoneAlert? = null
    /** Alerte « la nuit tombe » : dite une seule fois par sortie. */
    private var nightWarned = false
    private var guide: OffRoute? = null
    private var liveSegs: LiveSegments? = null
    private var jumpDet: Jumps.Detector? = null
    /** Cadence au téléphone, quand aucun capteur Bluetooth ne la donne. */
    private var stepCad: StepCadence? = null
    private var pressure: Double? = null
    private var storm: StormWatch? = null
    private var metronome: Metronome? = null
    private var stormDrop: Double? = null
    private fun phoneCadence(): Double? = stepCad?.cadence(android.os.SystemClock.elapsedRealtime())
    private val jumps = ArrayList<Jumps.Jump>()
    private var lastGuide = 0L
    private var lastDaylight = 0L
    private var hrAlert: ZoneAlert? = null
    private var laps = ArrayList<Long>()
    private var intervals: Intervals? = null
    private var autoLapKm = 0.0
    private var safety = Safety.Settings()
    private var still: Safety.Stillness? = null
    private var ringtone: android.media.Ringtone? = null
    private val tick = object : Runnable {
        override fun run() { publish(); safetyCheck(); handler.postDelayed(this, if (screenOn() || still?.alarming == true) 1000 else 5000) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as MonivieApp
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Relancé par Android en arrière-plan, le service peut ne plus avoir droit au GPS : l'enregistrement reste « à reprendre »
        if (runCatching { startInForeground() }.isFailure) { stopSelf(); return START_NOT_STICKY }
        val p = Recorder.prefs(this)
        when (intent?.action) {
            START -> if (builder == null) {
                val sport = Sport.of(intent.getStringExtra("sport"))
                val id = "gps:" + UUID.randomUUID()
                p.edit(commit = true) {
                    putString("track", id); putString("sport", sport.key); putString("route", intent.getStringExtra("route"))
                    putLong("start", System.currentTimeMillis()); putLong("elapsed", 0)
                    putString("plan", intent.getStringExtra("plan")); remove("laps"); remove("etape"); remove("tours-auto"); remove("retour"); remove("retour-km"); remove("sauts")
                }
                begin(id, sport, 0L, emptyList())
            }
            PAUSE -> if (status == LiveRecording.Status.RUNNING) {
                elapsedBefore += System.currentTimeMillis() - activeSince
                status = LiveRecording.Status.PAUSED
                builder?.pause()
                metronome?.stop()
                p.edit { putLong("elapsed", elapsedBefore); putBoolean("paused", true) }
                gps()
                if (voice.enabled && voice.sayPause) speaker?.say("Pause.")
                publish()
            }
            RESUME -> if (status == LiveRecording.Status.PAUSED) {
                activeSince = System.currentTimeMillis()
                status = LiveRecording.Status.RUNNING
                p.edit { putBoolean("paused", false) }
                gps()
                metronome?.start()
                still?.reset(System.currentTimeMillis())
                if (voice.enabled && voice.sayPause) speaker?.say("Reprise.")
                publish()
            }
            LAP -> if (status != LiveRecording.Status.IDLE) builder?.let { b ->
                val now = System.currentTimeMillis()
                laps += now
                p.edit { putString("laps", Laps.toJson(laps)) }
                if (voice.enabled) {
                    val l = Laps.of(b.points, laps).getOrNull(laps.size - 1)
                    speaker?.say("Tour ${laps.size}" + (l?.let { ". " + Voice.duration(it.seconds) + ", " + Voice.distance(it.meters) } ?: "") + ".")
                }
                publish()
            }
            BACK -> builder?.takeIf { it.points.size >= 2 }?.let { b ->
                p.edit { putInt("retour", b.points.size); putFloat("retour-km", b.distance.toFloat()) }
                setupGuide()
                say("Retour au départ par le même chemin : " + Voice.distance(b.distance) + ".")
                publish()
            }
            BACK_OFF -> { p.edit { remove("retour"); remove("retour-km") }; setupGuide(); publish() }
            SAFE_OK -> {
                still?.reset(System.currentTimeMillis()); stopAlarm(); publish()
                (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(ALERT_ID)
            }
            SPORT -> {
                val s = Sport.of(intent.getStringExtra("sport"))
                p.edit { putString("sport", s.key) }
                builder?.let { old ->
                    // Le sport change les seuils (vitesse plausible, arrêt) : on reconstruit avec les mêmes points
                    val nb = TrackBuilder(s); nb.restore(old.points); builder = nb
                }
                val wasAcc = jumpDet != null || stepCad != null
                jumpDet = if (s in Jumps.SPORTS) Jumps.Detector() else null
                stepCad = if (s in StepCadence.SPORTS) StepCadence() else null
                if (!wasAcc && (jumpDet != null || stepCad != null)) listen()
                publish()
            }
            // Reprise après un arrêt de l'appli (ou relance par le système : intent nul)
            RESTORE, null -> if (builder == null) {
                val id = p.getString("track", null)
                if (id == null) { stopSelf(); return START_NOT_STICKY }
                // Relancé par Android pendant une pause demandée : on reste en pause
                val paused = intent == null && p.getBoolean("paused", false)
                if (!paused) p.edit { putBoolean("paused", false) }
                begin(id, Sport.of(p.getString("sport", null)), p.getLong("elapsed", 0), app.db.track(id), paused)
            }
        }
        return START_STICKY
    }

    private fun begin(id: String, sport: Sport, elapsed: Long, saved: List<GeoPoint>, paused: Boolean = false) {
        track = id
        index = saved.size
        builder = TrackBuilder(sport).also { if (saved.isNotEmpty()) { it.restore(saved); it.pause() } }
        elapsedBefore = elapsed
        activeSince = System.currentTimeMillis()
        status = if (paused) LiveRecording.Status.PAUSED else LiveRecording.Status.RUNNING
        val p = Recorder.prefs(this)
        laps = ArrayList(Laps.fromJson(p.getString("laps", null)))
        voice = app.sportData.voice
        autoLapKm = app.sportData.autoLapKm
        safety = app.sportData.safety
        still = if (safety.ready) Safety.Stillness(safety.minutes * 60_000L) else null
        // Balise : un SMS au départ d'une nouvelle sortie ; à la reprise d'une sortie interrompue, le prochain point dans N minutes
        beaconStartPending = saved.isEmpty(); lastBeacon = System.currentTimeMillis()
        intervals = p.getString("plan", null)?.let { j -> runCatching { IntervalPlan.fromJson(org.json.JSONObject(j)) }.getOrNull() }?.let { plan ->
            val e = p.getString("etape", null)?.split(";")
            Intervals(plan, e?.getOrNull(0)?.toIntOrNull() ?: 0, e?.getOrNull(1)?.toDoubleOrNull() ?: 0.0, e?.getOrNull(2)?.toDoubleOrNull() ?: 0.0)
        }
        val b = builder!!
        announcer = Announcer(voice).also { it.resumeAt(b.distance, b.movingMs / 1000.0) }
        // Les alertes d'allure et de pouls se taisent pendant un fractionné : ses récupérations sont lentes exprès.
        nightWarned = false; lastDaylight = 0L
        jumps.clear(); jumps += Jumps.fromJson(p.getString("sauts", null))
        jumpDet = if (sport in Jumps.SPORTS) Jumps.Detector() else null
        stepCad = if (sport in StepCadence.SPORTS) StepCadence() else null
        storm = StormWatch(); stormDrop = null
        metronome?.stop()
        metronome = if (voice.metronome > 0 && sport in Metronome.SPORTS) Metronome(voice.metronome) else null
        if (status == LiveRecording.Status.RUNNING) metronome?.start()
        setupGuide()
        liveSegs = runCatching { app.sportData.segments().filter { sport in it.sport.family() }.map { it to app.sportData.efforts(it.id).firstOrNull()?.seconds } }
            .getOrNull()?.takeIf { it.isNotEmpty() }?.let { LiveSegments(it) }
        paceAlert = if (voice.paceAlert && sport.usesPace && intervals == null) ZoneAlert(1000.0 / voice.paceSlow, 1000.0 / voice.paceFast) else null
        hrAlert = if (voice.hrAlert && intervals == null) ZoneAlert(voice.hrLow.toDouble(), voice.hrHigh.toDouble()) else null
        if (speaker == null && (voice.enabled || intervals != null || paceAlert != null || hrAlert != null)) speaker = Speaker(this)
        if (saved.isEmpty()) intervals?.let { iv -> speaker?.say(Voice.step(iv.plan, iv.at(0.0, 0.0))) }
        listen()
        if (hub == null && Sensors.paired(this).isNotEmpty()) hub = SensorHub(this).also { it.start() }
        handler.removeCallbacks(tick); handler.post(tick)
    }

    /** Une position par seconde pendant l'activité, une toutes les 10 s pendant une pause (batterie). */
    @SuppressLint("MissingPermission")
    private fun gps() {
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        if (Recorder.hasPermission(this)) runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, if (status == LiveRecording.Status.PAUSED) 10_000L else 1000L, 0f, this, Looper.getMainLooper())
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun listen() {
        gps()
        val sm = getSystemService(SENSOR_SERVICE) as SensorManager
        // Batterie : les mesures sont regroupées par la puce des capteurs (horodatage exact conservé),
        // le processeur n'est réveillé qu'une fois par paquet au lieu de 5 à 50 fois par seconde.
        // Baromètre : une mesure par seconde suffit (altitude, alerte orage), livrées par paquets de 5 s.
        sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sm.registerListener(this, it, 1_000_000, 5_000_000) }
        // Cadence et sauts : l'accéléromètre seulement pour ces sports (~50 mesures/s), livrées par paquets de 2 s
        if (jumpDet != null || stepCad != null) sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, 2_000_000) }
        if (wake == null) wake = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "monivie:enregistrement").apply { acquire() }
    }

    override fun onLocationChanged(l: Location) {
        val b = builder ?: return
        val alt = when {
            Build.VERSION.SDK_INT >= 34 && l.hasMslAltitude() -> l.mslAltitudeMeters
            l.hasAltitude() -> l.altitude
            else -> null
        }
        val s = hub?.now()
        val fix = Fix(l.time.takeIf { it > 0 } ?: System.currentTimeMillis(), l.latitude, l.longitude,
            if (l.hasAccuracy()) l.accuracy.toDouble() else 50.0, alt, baro, s?.hr, s?.cadence ?: phoneCadence(), s?.power)
        if (status != LiveRecording.Status.RUNNING) {
            Recorder._state.value = Recorder._state.value.copy(accuracy = fix.acc, lat = fix.lat, lon = fix.lon)
            return
        }
        still?.position(fix.lat, fix.lon, System.currentTimeMillis())
        val kept = b.add(fix)
        if (kept != null && status == LiveRecording.Status.RUNNING) pressure?.let { storm?.sample(fix.t, it, alt) }?.let { drop ->
            stormDrop = drop; say(StormWatch.say(drop)); speaker?.buzz(); publish()
        }
        if (kept != null && status == LiveRecording.Status.RUNNING) liveSegs?.update(kept, b.distance)?.let { e ->
            LiveSegments.say(e)?.let { say(it) }
            if (e is LiveSegments.Event.Finish) speaker?.buzz()
            publish()
        }
        if (kept != null) track?.let { app.db.appendTrackPoint(it, index++, kept) }
        coach(b)
        if (status == LiveRecording.Status.RUNNING) guideCheck(fix.lat, fix.lon)
        // Écran éteint : personne ne regarde les chiffres, la notification est mise à jour toutes les 5 s
        if (screenOn() || System.currentTimeMillis() - lastNotif > 5000) publish()
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            if (status != LiveRecording.Status.RUNNING) return
            val v = e.values
            val mag = kotlin.math.sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
            stepCad?.sample(e.timestamp / 1_000_000, mag)
            val d = jumpDet ?: return
            d.sample(e.timestamp / 1_000_000, mag)?.let { j ->
                jumps += Jumps.Jump(System.currentTimeMillis(), j.air)
                Recorder.prefs(this).edit { putString("sauts", Jumps.toJson(jumps)) }
                publish()
            }
            return
        }
        if (e.sensor.type == Sensor.TYPE_PRESSURE) pressure = e.values[0].toDouble()
        if (e.sensor.type == Sensor.TYPE_PRESSURE) baro = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0]).toDouble()
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    @Deprecated("Android < 10") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    /** Annonces du coach et étapes du fractionné, d'après le temps en mouvement et la distance. */
    private fun coach(b: TrackBuilder) {
        val moving = b.movingMs / 1000.0
        intervals?.let { iv ->
            val (at, changed) = iv.update(moving, b.distance)
            if (changed) {
                Recorder.prefs(this).edit { putString("etape", "${iv.index};${iv.startSeconds};${iv.startMeters}") }
                speaker?.say(Voice.step(iv.plan, at)); speaker?.buzz()
            }
        }
        // Tour automatique : une marque à chaque palier franchi (avec les tours manuels, ils se suivent)
        if (autoLapKm > 0) {
            val done = (b.distance / 1000 / autoLapKm).toInt()
            val autos = Recorder.prefs(this).getInt("tours-auto", 0)
            if (done > autos) {
                laps += System.currentTimeMillis()
                Recorder.prefs(this).edit { putString("laps", Laps.toJson(laps)); putInt("tours-auto", done) }
            }
        }
        paceAlert?.let { a ->
            val v = b.speed.takeIf { !b.autoPaused && it > 0.5 }
            a.check(v, moving)?.let { side -> speaker?.say(Voice.paceAlert(side, b.speed)); if (side != 0) speaker?.buzz() }
        }
        hrAlert?.let { a ->
            val hr = hub?.now()?.hr?.takeIf { it > 0 && !b.autoPaused }
            a.check(hr, moving)?.let { side -> hr?.let { speaker?.say(Voice.hrAlert(side, it)) }; if (side != 0) speaker?.buzz() }
        }
        // Rando, VTT… : prévenir une fois si le retour au départ risque de finir de nuit
        if (!nightWarned && b.distance > 1000) {
            val now = System.currentTimeMillis()
            if (now - lastDaylight > 60_000) {
                lastDaylight = now
                Daylight.status(b.points, b.movingMs.takeIf { it > 0 }?.let { b.distance / (it / 1000.0) } ?: 0.0, now)?.takeIf { it.late }?.let { s ->
                    nightWarned = true
                    say(Daylight.warning(s)); speaker?.buzz()
                }
            }
        }
        if (voice.enabled && announcer?.due(b.distance, moving) == true) {
            val split = b.kmTimes.takeIf { it.isNotEmpty() }?.let { k -> (k.last() - (k.getOrNull(k.size - 2) ?: 0L)) / 1000.0 }
            speaker?.say(Voice.update(voice, b.sport, b.sport.usesPace, b.distance, moving, split, hub?.now()?.hr))
        }
    }

    // ------------------------------------------------------------ Parcours suivi, à la voix

    /** Le parcours suivi : celui choisi au départ, ou la trace à l'envers pour rentrer. */
    private fun setupGuide() {
        val b = builder ?: return
        val p = Recorder.prefs(this)
        val back = p.getInt("retour", 0)
        val pts = if (back >= 2) OffRoute.backtrack(b.points, back) else p.getString("route", null)?.let { app.db.routePoints(it) }
        guide = pts?.takeIf { it.size >= 2 }?.let { OffRoute(it) }
        lastGuide = 0L
    }

    private fun guideCheck(lat: Double, lon: Double) {
        val g = guide ?: return
        val now = System.currentTimeMillis()
        if (now - lastGuide < 4000) return
        lastGuide = now
        when (g.check(lat, lon)) {
            true -> { say("Vous avez quitté le parcours."); speaker?.buzz() }
            false -> say("De retour sur le parcours.")
            null -> {}
        }
    }

    /** Une phrase importante : dite même si le coach vocal est coupé. */
    private fun say(text: String) {
        if (speaker == null) speaker = Speaker(this)
        speaker?.say(text)
    }

    // ------------------------------------------------------------ Sécurité

    /** Immobile trop longtemps : alarme, puis SMS au contact si personne ne répond. Rien pendant une pause demandée. */
    private var lastBeacon = 0L
    private var beaconStartPending = false

    /** Balise par SMS : au premier point GPS du départ, puis toutes les N minutes de sortie (pas en pause). */
    private fun beaconCheck() {
        if (!safety.ready || safety.beacon <= 0) return
        val now = System.currentTimeMillis()
        val f = builder?.lastFix
        if (beaconStartPending) { if (f == null) return; beaconStartPending = false; lastBeacon = now; sendBeacon(true); return }
        if (status == LiveRecording.Status.RUNNING && now - lastBeacon >= safety.beacon * 60_000L) { lastBeacon = now; sendBeacon(false) }
    }

    private fun sendBeacon(start: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return
        val b = builder ?: return
        val f = b.lastFix
        val battery = runCatching { (getSystemService(BATTERY_SERVICE) as android.os.BatteryManager).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()
        val elapsed = elapsedBefore + if (status == LiveRecording.Status.RUNNING) System.currentTimeMillis() - activeSince else 0
        val text = Safety.beaconText(b.sport, start, f?.lat, f?.lon, b.distance / 1000, elapsed / 60_000, battery?.takeIf { it in 0..100 })
        runCatching {
            val sms = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.telephony.SmsManager::class.java) else @Suppress("DEPRECATION") android.telephony.SmsManager.getDefault()
            sms.sendMultipartTextMessage(safety.phone, null, sms.divideMessage(text), null, null)
        }
    }

    private fun safetyCheck() {
        beaconCheck()
        val st = still ?: return
        val now = System.currentTimeMillis()
        if (status != LiveRecording.Status.RUNNING) { st.reset(now); if (ringtone != null) stopAlarm(); return }
        when (st.check(now)) {
            Safety.Stillness.Event.ALARM -> startAlarm()
            Safety.Stillness.Event.SEND -> { stopAlarm(); sendAlert() }
            null -> {}
        }
    }

    private fun startAlarm() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ALERT_CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "Alertes de sécurité", NotificationManager.IMPORTANCE_HIGH))
        val ok = PendingIntent.getService(this, 3, Intent(this, RecordService::class.java).setAction(SAFE_OK), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(ALERT_ID, NotificationCompat.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_record)
                .setContentTitle("Tout va bien ?")
                .setContentText("Sans réponse dans 1 minute, un SMS part vers " + safety.name.ifBlank { "votre contact" } + ".")
                .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(open).setFullScreenIntent(open, true).setAutoCancel(true)
                .addAction(0, "Je vais bien", ok).build())
        }
        runCatching {
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            ringtone = android.media.RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }
        if (speaker == null) speaker = Speaker(this)
        speaker?.say("Tout va bien ? Touchez Je vais bien. Sinon, un message part dans une minute.")
        speaker?.buzz()
    }

    private fun stopAlarm() { runCatching { ringtone?.stop() }; ringtone = null }

    private fun sendAlert() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val f = builder?.lastFix
        val battery = runCatching { (getSystemService(BATTERY_SERVICE) as android.os.BatteryManager).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()
        val text = Safety.alertText(builder?.sport ?: Sport.OTHER, safety.minutes, f?.lat, f?.lon, battery?.takeIf { it in 0..100 })
        val sent = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED && runCatching {
            val sms = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.telephony.SmsManager::class.java) else @Suppress("DEPRECATION") android.telephony.SmsManager.getDefault()
            sms.sendMultipartTextMessage(safety.phone, null, sms.divideMessage(text), null, null)
        }.isSuccess
        runCatching {
            nm.notify(ALERT_ID, NotificationCompat.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_record)
                .setContentTitle(if (sent) "Alerte envoyée à " + safety.name.ifBlank { safety.phone } else "Alerte non envoyée")
                .setContentText(if (sent) "Votre position est partie par SMS." else "Autorisez les SMS dans Coach › Sécurité.")
                .setPriority(NotificationCompat.PRIORITY_HIGH).build())
        }
    }

    private fun screenOn() = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive

    private fun publish() {
        val b = builder ?: return
        val p = Recorder.prefs(this)
        val elapsed = elapsedBefore + if (status == LiveRecording.Status.RUNNING) System.currentTimeMillis() - activeSince else 0
        val f = b.lastFix
        Recorder._state.value = LiveRecording(
            status = status, sport = b.sport, trackId = track, routeId = p.getString("route", null),
            startedAt = p.getLong("start", 0), elapsedMs = elapsed, movingMs = b.movingMs, distance = b.distance,
            ascent = b.ascent, descent = b.descent, speed = b.speed, autoPaused = b.autoPaused,
            accuracy = f?.acc, lat = f?.lat, lon = f?.lon, altitude = b.points.lastOrNull()?.ele,
            points = if (Recorder._state.value.points.size == b.points.size) Recorder._state.value.points else b.points.toList(),
            kmTimes = b.kmTimes.toList(),
            sensors = (hub?.now() ?: SensorValues()).let { v -> if (v.cadence == null) v.copy(cadence = phoneCadence()) else v },
            laps = laps.toList(),
            plan = intervals?.plan,
            step = intervals?.at(b.movingMs / 1000.0, b.distance),
            alarm = still?.alarming == true,
            segName = liveSegs?.active?.segment?.name, segStart = liveSegs?.active?.startT ?: 0, segBest = liveSegs?.active?.best,
            jumps = jumps.size, stormDrop = stormDrop,
            backtrack = p.getInt("retour", 0), backFrom = p.getFloat("retour-km", 0f).toDouble(),
        )
        if (System.currentTimeMillis() - lastNotif > 5000) {
            lastNotif = System.currentTimeMillis()
            p.edit { putLong("elapsed", elapsed) }
            runCatching { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, notification()) }
        }
    }

    private fun notification(): Notification {
        val s = Recorder._state.value
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setAction(OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val toggle = PendingIntent.getService(this, 1, Intent(this, RecordService::class.java)
            .setAction(if (s.status == LiveRecording.Status.PAUSED) RESUME else PAUSE), PendingIntent.FLAG_IMMUTABLE)
        val text = buildList {
            add(Fmt.num(s.distance / 1000, 2) + " km")
            add(chrono(s.elapsedMs))
            if (s.status == LiveRecording.Status.PAUSED) add("en pause") else if (s.autoPaused) add("arrêt")
        }.joinToString(" · ")
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle(s.sport.label + " en cours")
            .setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open)
            .addAction(0, if (s.status == LiveRecording.Status.PAUSED) "Reprendre" else "Pause", toggle)
            .build()
    }

    private fun startInForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Enregistrement d'une activité", NotificationManager.IMPORTANCE_LOW))
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIF_ID, notification())
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        stopAlarm()
        metronome?.stop(); metronome = null
        runCatching { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(this) }
        runCatching { (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(this) }
        runCatching { wake?.release() }
        runCatching { hub?.stop() }
        speaker?.shutdown(); speaker = null
        super.onDestroy()
    }

    companion object {
        const val START = "app.monivie.enregistrement.DEMARRER"
        const val PAUSE = "app.monivie.enregistrement.PAUSE"
        const val RESUME = "app.monivie.enregistrement.REPRENDRE"
        const val RESTORE = "app.monivie.enregistrement.RESTAURER"
        const val SPORT = "app.monivie.enregistrement.SPORT"
        const val LAP = "app.monivie.enregistrement.TOUR"
        const val OPEN = "app.monivie.enregistrement.OUVRIR"
        const val SAFE_OK = "app.monivie.enregistrement.TOUT_VA_BIEN"
        const val BACK = "app.monivie.enregistrement.RETOUR"
        const val BACK_OFF = "app.monivie.enregistrement.RETOUR_FIN"
        private const val ALERT_CHANNEL = "securite"
        private const val ALERT_ID = 43
        private const val CHANNEL = "enregistrement"
        private const val NOTIF_ID = 42

        fun chrono(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }
    }
}
