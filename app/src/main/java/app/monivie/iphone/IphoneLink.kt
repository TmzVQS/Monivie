package app.monivie.iphone

import app.monivie.Edition
import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Base64
import app.monivie.MonivieApp
import app.monivie.data.SecretBox
import app.monivie.data.AppleHealthImport
import app.monivie.geo.Geo
import app.monivie.geo.GeoFiles
import app.monivie.data.Sources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Réception des données de Santé envoyées par Moni-vie pour iPhone, sur le Wi-Fi de la maison.
 *
 * Jumelage sans caméra (voir [Pairing] et [LinkV2]) : l'iPhone trouve ce téléphone sur le réseau (Bonjour),
 * les deux échangent des clés Diffie-Hellman et affichent le même code à 6 chiffres, confirmé ici.
 * Tout ce qui circule ensuite est chiffré
 * (AES-256-GCM : nonce de 12 octets, puis texte chiffré et étiquette ; données associées = l'en-tête du message).
 * L'iPhone trouve ce téléphone par son adresse, ou sur le réseau (Bonjour, `_monivie._tcp`).
 *
 * - `GET /v2/bonjour` : présence (rien de personnel) ;
 * - `POST /v2/jumelage`, `POST /v2/jumelage/<id>/cle`, puis `GET /v2/jumelage/<id>` : jumelage (seulement quand on l'a lancé ici) ;
 * - `POST /v2/etat` : séances qui ont déjà leur tracé (l'iPhone ne renvoie pas ceux-là) ;
 * - `POST /v2/envoi` : un export Santé (zip compressé), lu comme l'export manuel d'Apple Santé ;
 *   en-tête `X-Depuis: AAAA-MM-JJ` : seulement les données à partir de ce jour (envois suivants).
 *
 * L'ancien protocole (v1) n'est plus accepté : il faut relier l'iPhone une nouvelle fois.
 */
object IphoneLink {
    /** Moni-vie et Moni-sport ont chacune leur adresse : l'iPhone envoie la santé à l'une, les entraînements à l'autre. */
    val PORT = if (Edition.sport) 47822 else 47821
    val SERVICE = if (Edition.sport) "_monisport._tcp." else "_monivie._tcp."
    private const val MAX_BODY = 300L * 1024 * 1024
    private const val PROTOCOL = 2
    /** Connexions à la fois : un appareil du Wi-Fi qui en ouvre des centaines ne peut pas épuiser l'appli. */
    private val slots = java.util.concurrent.Semaphore(16)
    private val oneAtATime = Any()

    data class State(
        val listening: Boolean = false,
        val receiving: Boolean = false,
        val lastReceived: Long = 0,
        val lastSummary: String? = null,
        val error: String? = null,
        /** Jumelage en cours : ouvert jusqu'à… (0 = fermé), et la demande d'un iPhone à confirmer. */
        val pairingUntil: Long = 0,
        val request: PairRequest? = null,
    )

    /** Demande de jumelage d'un iPhone : [code] à comparer avec celui affiché par l'iPhone. */
    data class PairRequest(val id: String, val name: String, val code: String, internal val key: ByteArray, val status: String = "attente")

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var server: ServerSocket? = null
    private var nsd: NsdManager.RegistrationListener? = null
    private var users = 0

    private fun prefs(c: Context) = c.getSharedPreferences("iphone", Context.MODE_PRIVATE)

    /** Dernière clé déchiffrée, gardée tant que la valeur enregistrée ne change pas : le coffre Android est lent (Réglages s'affichait avec un à-coup). */
    @Volatile private var keyCache: Pair<String, ByteArray?>? = null
    fun key(c: Context): ByteArray? {
        if (prefs(c).getInt("protocole", 1) < PROTOCOL) return null
        val stored = prefs(c).getString("cle", null) ?: return null
        keyCache?.let { (s, k) -> if (s == stored) return k }
        val k = SecretBox.open(stored)?.let { Base64.decode(it, Base64.NO_WRAP) }
        keyCache = stored to k
        return k
    }
    fun paired(c: Context) = key(c) != null
    /** Relié avec l'ancien protocole : à refaire une fois. */
    fun outdated(c: Context) = prefs(c).getString("cle", null) != null && prefs(c).getInt("protocole", 1) < PROTOCOL
    fun pairedName(c: Context): String = prefs(c).getString("nom", "").orEmpty()
    fun alwaysReady(c: Context) = prefs(c).getBoolean("toujours", false)
    fun setAlwaysReady(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("toujours", on).apply()
        if (on) IphoneService.start(c) else IphoneService.stop(c)
    }

    fun unpair(c: Context) {
        prefs(c).edit().clear().apply()
        IphoneService.stop(c)
    }

    /** Ouvre le jumelage pendant 5 minutes (un iPhone peut alors demander à se relier). */
    fun openPairing() { session = null; _state.value = _state.value.copy(pairingUntil = System.currentTimeMillis() + 5 * 60_000, request = null) }
    fun closePairing() { session = null; _state.value = _state.value.copy(pairingUntil = 0, request = _state.value.request?.takeIf { it.status != "attente" }) }
    /** Clé de l'iPhone annoncée, pas encore montrée. */
    @Volatile private var session: LinkV2.Session? = null
    private fun pairingOpen() = System.currentTimeMillis() < _state.value.pairingUntil

    /** La personne a vérifié le code : la clé est gardée, l'iPhone en est averti. */
    fun accept(c: Context) {
        val r = _state.value.request ?: return
        prefs(c).edit().putString("cle", SecretBox.seal(Base64.encodeToString(r.key, Base64.NO_WRAP))).putString("nom", r.name.take(60)).putInt("protocole", PROTOCOL)
            .remove("compteur").remove("recu").remove("resume").apply()
        if (alwaysReady(c)) IphoneService.start(c)
        _state.value = _state.value.copy(request = r.copy(status = "accepte"), pairingUntil = 0)
    }

    fun refuse() {
        val r = _state.value.request ?: return
        _state.value = _state.value.copy(request = r.copy(status = "refuse"))
    }

    /** Adresse IPv4 du téléphone sur le Wi-Fi. */
    fun localIp(c: Context): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("eth")) }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull()?.hostAddress
    }.getOrNull()

    // ------------------------------------------------------------------ Chiffrement

    fun seal(key: ByteArray, plain: ByteArray, aad: String): ByteArray {
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad.toByteArray())
        return nonce + c.doFinal(plain)
    }

    fun open(key: ByteArray, box: ByteArray, aad: String): ByteArray {
        require(box.size > 28) { "message trop court" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, box, 0, 12))
        c.updateAAD(aad.toByteArray())
        return c.doFinal(box, 12, box.size - 12)
    }

    /** Décompresse un flux « deflate » brut (Compression d'Apple, COMPRESSION_ZLIB). */
    fun inflate(data: ByteArray, max: Long = MAX_BODY * 4): ByteArray {
        val inf = Inflater(true)
        inf.setInput(data)
        val out = ByteArrayOutputStream(data.size * 4)
        val buf = ByteArray(1 shl 16)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
            if (out.size() > max) error("trop volumineux")
        }
        inf.end()
        return out.toByteArray()
    }

    // ------------------------------------------------------------------ Serveur

    /** Écoute tant qu'au moins un « utilisateur » le demande (écran ouvert, appli au premier plan, service). */
    @Synchronized fun acquire(c: Context) {
        users++
        if (server == null) startServer(c.applicationContext)
    }

    @Synchronized fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) stopServer()
    }

    private fun startServer(c: Context) {
        val s = runCatching { ServerSocket(PORT) }.getOrElse { _state.value = _state.value.copy(error = "Port $PORT occupé : ${it.message}"); return }
        server = s
        _state.value = _state.value.copy(listening = true, error = null)
        thread(name = "monivie-iphone", isDaemon = true) {
            while (!s.isClosed) {
                val sock = runCatching { s.accept() }.getOrNull() ?: break
                if (!slots.tryAcquire()) { runCatching { sock.close() }; continue }
                thread(isDaemon = true) { try { runCatching { sock.use { handle(c, it) } } } finally { slots.release() } }
            }
        }
        register(c)
    }

    private fun stopServer() {
        runCatching { server?.close() }
        server = null
        _state.value = _state.value.copy(listening = false)
        nsdManager?.let { m -> nsd?.let { runCatching { m.unregisterService(it) } } }
        nsd = null
    }

    private var nsdManager: NsdManager? = null

    private fun register(c: Context) {
        val m = c.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = m
        val info = NsdServiceInfo().apply { serviceName = "${Edition.name} " + (Build.MODEL ?: "Android"); serviceType = SERVICE; port = PORT }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) = Unit
            override fun onServiceUnregistered(i: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) = Unit
        }
        nsd = l
        runCatching { m.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    /** Demande dont seul l'en-tête est lu ; [body] lit la suite, quand on sait que l'expéditeur y a droit. */
    private class Request(val method: String, val path: String, val headers: Map<String, String>, private val input: InputStream, val length: Long) {
        fun body(max: Long): ByteArray? {
            if (length > max) return null
            val body = ByteArray(length.toInt())
            var read = 0
            while (read < body.size) {
                val n = input.read(body, read, body.size - read)
                if (n < 0) return null
                read += n
            }
            return body
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val ins = BufferedInputStream(input, 1 shl 16)
        fun line(): String? {
            val b = ByteArrayOutputStream()
            while (true) {
                val ch = ins.read()
                if (ch < 0) return if (b.size() == 0) null else b.toString(Charsets.ISO_8859_1.name())
                if (ch == '\n'.code) return b.toString(Charsets.ISO_8859_1.name()).trimEnd('\r')
                b.write(ch)
                if (b.size() > 8192) return null
            }
        }
        val first = line() ?: return null
        val parts = first.split(" ")
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val h = line() ?: break
            if (h.isEmpty()) break
            if (headers.size > 60) return null
            val i = h.indexOf(':')
            if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        val len = headers["content-length"]?.toLongOrNull() ?: 0
        if (len < 0 || len > MAX_BODY) return null
        return Request(parts[0], parts[1], headers, ins, len)
    }

    private fun respond(out: OutputStream, code: Int, body: ByteArray, type: String = "application/octet-stream") {
        val reason = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 409 -> "Conflict"; else -> "Error" }
        out.write("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    private fun handle(c: Context, sock: Socket) {
        // Peu de temps pour se présenter ; plus une fois reconnu
        sock.soTimeout = 15_000
        val req = readRequest(sock.getInputStream()) ?: return
        val out = sock.getOutputStream()
        fun json(code: Int, o: JSONObject) = respond(out, code, o.toString().toByteArray(), "application/json")
        fun refuse(code: Int, why: String) = json(code, JSONObject().put("erreur", why))
        fun bytes(o: JSONObject, k: String) = runCatching { Base64.decode(o.getString(k), Base64.DEFAULT) }.getOrNull()
        fun read() = req.body(8192)?.let { runCatching { JSONObject(String(it)) }.getOrNull() }
        val parts = req.path.trim('/').split('/')
        when {
            req.method == "GET" && (req.path == "/v2/bonjour" || req.path == "/v1/bonjour") ->
                return json(200, JSONObject().put("appli", Edition.name).put("nom", Build.MODEL ?: "Android").put("jumelage", pairingOpen()))
            req.method == "POST" && req.path == "/v1/jumelage" -> return refuse(403, "Mettez d'abord à jour Moni-vie sur l'iPhone (1.6 ou plus récente).")
            req.method == "POST" && req.path == "/v2/jumelage" -> {
                if (!pairingOpen()) return refuse(403, "Sur le téléphone Android : ${Edition.name} › Réglages › iPhone et Apple Watch › « Relier un iPhone ».")
                // Un code déjà affiché n'est pas remplacé sous les yeux de la personne
                if (_state.value.request?.status == "attente") return refuse(403, "Un autre iPhone attend déjà une réponse sur Android.")
                val o = read() ?: return refuse(400, "demande illisible")
                val committed = bytes(o, "engagement")?.takeIf { it.size == 32 } ?: return refuse(400, "demande illisible")
                val s = LinkV2.Session(o.optString("nom").filterNot { it.isISOControl() }.trim().take(60).ifBlank { "iPhone" }, committed)
                session = s
                return json(200, JSONObject().put("id", s.id).put("pub", Base64.encodeToString(s.pub, Base64.NO_WRAP)).put("nom", Build.MODEL ?: "Android"))
            }
            req.method == "POST" && parts.size == 4 && parts[0] == "v2" && parts[1] == "jumelage" && parts[3] == "cle" -> {
                val o = read()
                val s = synchronized(oneAtATime) { session?.takeIf { it.id == parts[2] && pairingOpen() }?.also { session = null } } ?: return refuse(400, "demande inconnue")
                val k = o?.let { s.reveal(bytes(it, "pub") ?: ByteArray(0), bytes(it, "sel") ?: ByteArray(0)) } ?: return refuse(400, "clé différente de celle annoncée")
                _state.value = _state.value.copy(request = PairRequest(s.id, s.name, Pairing.code(k), k))
                return json(200, JSONObject().put("ok", true))
            }
            req.method == "GET" && parts.size == 3 && parts[0] == "v2" && parts[1] == "jumelage" -> {
                val r = _state.value.request?.takeIf { it.id == parts[2] } ?: return json(200, JSONObject().put("etat", "inconnu"))
                val reply = JSONObject().put("etat", r.status)
                // Preuve que c'est bien ce téléphone qui accepte : un message chiffré avec la clé commune
                if (r.status == "accepte") reply.put("preuve", Base64.encodeToString(seal(r.key, "accepte".toByteArray(), "/v2/jumelage"), Base64.NO_WRAP))
                return json(200, reply)
            }
        }
        if (req.method != "POST" || req.path != "/v2/etat" && req.path != "/v2/envoi") return respond(out, if (req.path.startsWith("/v1/")) 401 else 404, ByteArray(0))
        // Sceau et numéro vérifiés avant de lire le corps : un inconnu ne peut pas faire recevoir des mégaoctets
        val key = key(c) ?: return respond(out, 401, ByteArray(0))
        val head = LinkV2.Head.read(req.path, req.headers) ?: return respond(out, 401, ByteArray(0))
        if (!LinkV2.signed(key, head, runCatching { Base64.decode(req.headers["x-sceau"].orEmpty(), Base64.DEFAULT) }.getOrNull())) return respond(out, 401, ByteArray(0))
        sock.soTimeout = 120_000
        synchronized(oneAtATime) {
            if (head.counter <= prefs(c).getLong("compteur", 0)) return respond(out, 409, ByteArray(0))
            prefs(c).edit().putLong("compteur", head.counter).commit()
            val plain = req.body(MAX_BODY)?.let { b -> runCatching { open(key, b, head.text) }.getOrNull() } ?: return respond(out, 401, ByteArray(0))
            fun answer(o: JSONObject) = respond(out, 200, seal(key, o.toString().toByteArray(), "reponse\n" + head.text))
            if (req.path == "/v2/etat") {
                val app = c.applicationContext as MonivieApp
                val ids = app.db.workouts(0, Long.MAX_VALUE).filter { it.source == Sources.APPLE && it.trackId != null }.map { it.id }
                return answer(JSONObject().put("avecTrace", JSONArray(ids)))
            }
            _state.value = _state.value.copy(receiving = true, error = null)
            // « traces » : seulement des tracés à ajouter aux séances déjà reçues (envoyés par paquets)
            // Moni-vie ne garde pas de tracés GPS (ils vont dans Moni-sport)
            val summary = runCatching {
                val zip = inflate(plain)
                if (head.kind == "traces") { if (Edition.sport) importTracks(c, zip) else "Tracés GPS : envoyés à Moni-sport" }
                else importZip(c, zip, head.device, head.since.ifEmpty { null })
            }
            _state.value = _state.value.copy(receiving = false, lastReceived = System.currentTimeMillis(),
                lastSummary = summary.getOrNull() ?: _state.value.lastSummary, error = summary.exceptionOrNull()?.message)
            answer(JSONObject().put("ok", summary.isSuccess).put("message", summary.getOrElse { it.message ?: "erreur" }))
        }
    }

    /** Lit l'export reçu comme un export Apple Santé ; renvoie un résumé en clair. */
    private fun importZip(c: Context, zip: ByteArray, device: String?, since: String?): String {
        val app = c.applicationContext as MonivieApp
        val f = File(c.cacheDir, "iphone-envoi.zip")
        f.writeBytes(zip)
        try {
            val from = since?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            runBlocking { app.appleImport.import(Uri.fromFile(f), since = from) }
            val s = app.appleImport.state.value
            if (s is AppleHealthImport.State.Error) error(s.message)
            // Nom de l'iPhone : encodé par l'iPhone (accents, apostrophes), décodé ici
            device?.let { d -> runCatching { java.net.URLDecoder.decode(d, "UTF-8") }.getOrDefault(d) }?.takeIf { it.isNotBlank() }
                ?.let { prefs(c).edit().putString("nom", it.take(60)).apply() }
            val withTrack = app.db.workouts(0, Long.MAX_VALUE).count { it.source == Sources.APPLE }
            val days = (s as? AppleHealthImport.State.Done)?.days ?: 0
            val text = if (Edition.sport) "$withTrack séance${if (withTrack > 1) "s" else ""}"
                else "$days jour${if (days > 1) "s" else ""} de mesures, $withTrack séance${if (withTrack > 1) "s" else ""}"
            prefs(c).edit().putLong("recu", System.currentTimeMillis()).putString("resume", text).apply()
            return text
        } finally { f.delete() }
    }

    /** Ajoute les tracés d'un paquet aux séances Apple déjà connues. */
    fun importTracks(c: Context, zip: ByteArray): String {
        val app = c.applicationContext as MonivieApp
        val files = HashMap<String, ByteArray>()
        java.util.zip.ZipInputStream(zip.inputStream()).use { z ->
            while (true) { val e = z.nextEntry ?: break; if (!e.isDirectory) files[e.name.trimStart('/')] = z.readBytes() }
        }
        val xml = files.entries.firstOrNull { it.key.endsWith("export.xml") }?.value ?: error("export.xml absent")
        val parsed = AppleHealthImport.parse(xml.inputStream(), java.time.ZoneId.systemDefault())
        val known = app.db.workouts(0, Long.MAX_VALUE).filter { it.source == Sources.APPLE }.associateBy { it.id }
        var n = 0
        val updated = parsed.routes.mapNotNull { (id, path) ->
            val w = known[id] ?: parsed.workouts.firstOrNull { it.id == id } ?: return@mapNotNull null
            val bytes = files[path.trimStart('/')] ?: return@mapNotNull null
            val pts = runCatching { GeoFiles.parse(bytes, path).flatMap { it.points } }.getOrNull()?.takeIf { it.size >= 2 } ?: return@mapNotNull null
            app.db.putTrack(id, pts); n++
            // Dénivelé du baromètre de la montre s'il est connu, sinon celui de la trace ; mesures de la montre gardées
            val sent = parsed.workouts.firstOrNull { it.id == id }
            w.copy(trackId = id, ascentM = sent?.ascentM ?: Geo.climb(pts).first, distanceM = w.distanceM ?: Geo.length(pts),
                extras = w.extras + (sent?.extras ?: emptyMap()))
        }
        app.db.putWorkouts(updated)
        app.repo.changed()
        return "$n tracé${if (n > 1) "s" else ""}"
    }

    /** Dernier envoi reçu (gardé d'un lancement à l'autre). */
    fun lastReceived(c: Context): Pair<Long, String>? = prefs(c).getLong("recu", 0).takeIf { it > 0 }?.let { it to prefs(c).getString("resume", "").orEmpty() }
}
