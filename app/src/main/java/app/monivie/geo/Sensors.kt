package app.monivie.geo

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Types de capteurs Bluetooth standard (profils GATT publics, sans appli du fabricant). */
enum class SensorKind(val key: String, val label: String, val service: UUID, val measurement: UUID) {
    HEART("cardio", "Ceinture ou brassard cardio", uuid16(0x180D), uuid16(0x2A37)),
    CYCLING("velo", "Capteur de cadence / vitesse vélo", uuid16(0x1816), uuid16(0x2A5B)),
    POWER("puissance", "Capteur de puissance", uuid16(0x1818), uuid16(0x2A63)),
    RUNNING("foulee", "Capteur de foulée (course)", uuid16(0x1814), uuid16(0x2A53));

    companion object {
        fun of(k: String?) = entries.firstOrNull { it.key == k }
        fun ofService(u: UUID) = entries.firstOrNull { it.service == u }
    }
}

fun uuid16(v: Int): UUID = UUID.fromString("0000%04x-0000-1000-8000-00805f9b34fb".format(v))
private val CCCD = uuid16(0x2902)

/** Un capteur associé (gardé dans les réglages). */
data class PairedSensor(val address: String, val name: String, val kind: SensorKind)

/** Dernières valeurs reçues des capteurs (null si rien de récent). */
data class SensorValues(
    val hr: Double? = null,
    val cadence: Double? = null,
    val power: Double? = null,
    val speed: Double? = null,
    val connected: Set<String> = emptySet(),
)

/**
 * Décodage des mesures (spécifications Bluetooth SIG), sans Android : testable.
 * Cadence en tours ou pas par minute, puissance en watts, vitesse en m/s.
 */
object SensorParse {
    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun u16(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)
    private fun s16(b: ByteArray, i: Int) = u16(b, i).toShort().toInt()
    private fun u32(b: ByteArray, i: Int) = u16(b, i).toLong() or (u16(b, i + 2).toLong() shl 16)

    /** Fréquence cardiaque (0x2A37). */
    fun heartRate(b: ByteArray): Int? {
        if (b.isEmpty()) return null
        val wide = u8(b, 0) and 1 != 0
        return if (wide) b.takeIf { it.size >= 3 }?.let { u16(it, 1) } else b.takeIf { it.size >= 2 }?.let { u8(it, 1) }
    }

    /** Compteurs de tours de pédalier et de roue (cumuls + heure de l'événement en 1/1024 s). */
    data class Revs(val wheel: Long? = null, val wheelTime: Int? = null, val crank: Int? = null, val crankTime: Int? = null)

    /** Cadence / vitesse vélo (0x2A5B). */
    fun cycling(b: ByteArray): Revs {
        if (b.isEmpty()) return Revs()
        val f = u8(b, 0); var i = 1
        var r = Revs()
        if (f and 1 != 0 && b.size >= i + 6) { r = r.copy(wheel = u32(b, i), wheelTime = u16(b, i + 4)); i += 6 }
        if (f and 2 != 0 && b.size >= i + 4) r = r.copy(crank = u16(b, i), crankTime = u16(b, i + 2))
        return r
    }

    /** Puissance (0x2A63) : watts, et tours de pédalier s'ils sont transmis. */
    fun power(b: ByteArray): Pair<Int?, Revs> {
        if (b.size < 4) return null to Revs()
        val f = u16(b, 0)
        val watts = s16(b, 2)
        var i = 4
        if (f and 0x01 != 0) i += 1          // équilibre des pédales
        if (f and 0x04 != 0) i += 2          // couple cumulé
        var r = Revs()
        if (f and 0x10 != 0) { if (b.size >= i + 6) r = r.copy(wheel = u32(b, i), wheelTime = u16(b, i + 4)); i += 6 }
        if (f and 0x20 != 0 && b.size >= i + 4) r = r.copy(crank = u16(b, i), crankTime = u16(b, i + 2))
        return watts to r
    }

    /** Foulée (0x2A53) : vitesse (m/s) et cadence (pas par minute). */
    fun running(b: ByteArray): Pair<Double, Int>? {
        if (b.size < 4) return null
        // La norme donne la cadence en foulées (un pied) par minute : ×2 pour les pas
        return u16(b, 1) / 256.0 to u8(b, 3) * 2
    }

    /** Tours par minute entre deux lectures de compteurs (débordements gérés), ou null. */
    fun rpm(prevCount: Int, prevTime: Int, count: Int, time: Int, modCount: Int = 65536): Double? {
        val dc = (count - prevCount + modCount) % modCount
        val dt = (time - prevTime + 65536) % 65536
        if (dt == 0) return null
        val v = dc * 60.0 * 1024 / dt
        return v.takeIf { it in 0.0..250.0 }
    }
}

/** Associer, retrouver et écouter les capteurs. Le scan ne sert qu'à l'écran de réglage. */
object Sensors {

    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun granted(c: Context) = permissions().all { ContextCompat.checkSelfPermission(c, it) == PackageManager.PERMISSION_GRANTED }

    fun available(c: Context) = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null
    fun enabled(c: Context) = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true

    private fun prefs(c: Context) = c.getSharedPreferences("capteurs", Context.MODE_PRIVATE)

    fun paired(c: Context): List<PairedSensor> = runCatching {
        val a = JSONArray(prefs(c).getString("liste", "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            SensorKind.of(o.optString("type"))?.let { PairedSensor(o.getString("adresse"), o.optString("nom"), it) }
        }
    }.getOrDefault(emptyList())

    private fun save(c: Context, list: List<PairedSensor>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("adresse", it.address).put("nom", it.name).put("type", it.kind.key)) }
        prefs(c).edit().putString("liste", a.toString()).apply()
    }

    fun pair(c: Context, s: PairedSensor) = save(c, paired(c).filter { it.address != s.address || it.kind != s.kind } + s)
    fun forget(c: Context, s: PairedSensor) = save(c, paired(c).filter { it != s })

    // ------------------------------------------------------------------ Recherche

    data class Found(val address: String, val name: String, val kinds: Set<SensorKind>, val rssi: Int)

    private val _found = MutableStateFlow<List<Found>>(emptyList())
    val found: StateFlow<List<Found>> = _found.asStateFlow()
    private var scanCb: ScanCallback? = null

    @SuppressLint("MissingPermission")
    fun startScan(c: Context): Boolean {
        val bt = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return false
        if (!bt.isEnabled || !granted(c)) return false
        stopScan(c)
        _found.value = emptyList()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val uuids = r.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
                val kinds = uuids.mapNotNull { SensorKind.ofService(it) }.toSet()
                if (kinds.isEmpty()) return
                val name = r.scanRecord?.deviceName ?: runCatching { r.device.name }.getOrNull() ?: "Capteur"
                val f = Found(r.device.address, name, kinds, r.rssi)
                _found.value = (_found.value.filter { it.address != f.address } + f).sortedByDescending { it.rssi }
            }
        }
        scanCb = cb
        val filters = SensorKind.entries.map { ScanFilter.Builder().setServiceUuid(ParcelUuid(it.service)).build() }
        return runCatching {
            bt.bluetoothLeScanner?.startScan(filters, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun stopScan(c: Context) {
        val cb = scanCb ?: return
        scanCb = null
        runCatching { (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.bluetoothLeScanner?.stopScan(cb) }
    }
}

/**
 * Connexion aux capteurs associés pendant un enregistrement : valeurs « fraîches » (moins de 5 s)
 * seulement, pour ne jamais garder un pouls figé si la ceinture décroche.
 */
class SensorHub(private val context: Context) {
    private val _values = MutableStateFlow(SensorValues())
    val values: StateFlow<SensorValues> = _values.asStateFlow()
    private val gatts = mutableListOf<BluetoothGatt>()
    private val connected = mutableSetOf<String>()
    private var hr: Pair<Long, Double>? = null
    private var cadence: Pair<Long, Double>? = null
    private var power: Pair<Long, Double>? = null
    private var speed: Pair<Long, Double>? = null
    private val lastCrank = HashMap<String, Pair<Int, Int>>()

    private fun fresh(v: Pair<Long, Double>?) = v?.takeIf { System.currentTimeMillis() - it.first < 5000 }?.second

    /** Valeurs utilisables maintenant. */
    fun now() = SensorValues(fresh(hr), fresh(cadence), fresh(power), fresh(speed), connected.toSet())

    private fun publish() { _values.value = now() }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!Sensors.granted(context)) return
        val bt = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
        val list = Sensors.paired(context)
        for (address in list.map { it.address }.distinct()) {
            val device: BluetoothDevice = runCatching { bt.getRemoteDevice(address) }.getOrNull() ?: continue
            val kinds = list.filter { it.address == address }.map { it.kind }.toSet()
            runCatching { device.connectGatt(context, true, callback(address, kinds), BluetoothDevice.TRANSPORT_LE) }.getOrNull()?.let { gatts += it }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        gatts.forEach { runCatching { it.disconnect(); it.close() } }
        gatts.clear(); connected.clear()
        publish()
    }

    @SuppressLint("MissingPermission")
    private fun callback(address: String, kinds: Set<SensorKind>) = object : BluetoothGattCallback() {
        private val pending = ArrayDeque<BluetoothGattCharacteristic>()

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) { connected += address; g.discoverServices() }
            else if (newState == BluetoothProfile.STATE_DISCONNECTED) connected -= address
            publish()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            pending.clear()
            for (k in kinds) g.getService(k.service)?.getCharacteristic(k.measurement)?.let { pending += it }
            next(g)
        }

        /** Une seule écriture GATT à la fois : abonnements l'un après l'autre. */
        private fun next(g: BluetoothGatt) {
            val ch = pending.removeFirstOrNull() ?: return
            g.setCharacteristicNotification(ch, true)
            val d = ch.getDescriptor(CCCD) ?: return next(g)
            if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            else { @Suppress("DEPRECATION") run { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(d) } }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = next(g)

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) = handle(ch.uuid, value)

        @Deprecated("Android 12 et avant")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) handle(ch.uuid, ch.value ?: return)
        }

        private fun handle(uuid: UUID, v: ByteArray) {
            val t = System.currentTimeMillis()
            when (uuid) {
                SensorKind.HEART.measurement -> SensorParse.heartRate(v)?.takeIf { it in 25..240 }?.let { hr = t to it.toDouble() }
                SensorKind.CYCLING.measurement -> crank(SensorParse.cycling(v), t)
                SensorKind.POWER.measurement -> {
                    val (w, r) = SensorParse.power(v)
                    w?.takeIf { it in 0..2500 }?.let { power = t to it.toDouble() }
                    crank(r, t)
                }
                SensorKind.RUNNING.measurement -> SensorParse.running(v)?.let { (s, c) ->
                    speed = t to s; if (c in 1..260) cadence = t to c.toDouble()
                }
            }
            publish()
        }

        private fun crank(r: SensorParse.Revs, t: Long) {
            val c = r.crank ?: return; val ct = r.crankTime ?: return
            val prev = lastCrank[address]
            lastCrank[address] = c to ct
            if (prev == null) return
            if (prev.second == ct) {
                // Pas de nouveau tour depuis plus de 3 s : on ne pédale plus
                if (t - (cadence?.first ?: 0) > 3000) cadence = t to 0.0
                return
            }
            SensorParse.rpm(prev.first, prev.second, c, ct)?.let { cadence = t to it }
        }
    }
}
