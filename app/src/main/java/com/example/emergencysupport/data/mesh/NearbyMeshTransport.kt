package com.example.emergencysupport.data.mesh

import android.Manifest
import android.content.Context
import android.os.Build
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import org.json.JSONArray
import org.json.JSONObject

/** Абстракція транспорту, щоб протокол не залежав від Nearby (і тестувався без пристроїв). */
interface MeshTransport {
    fun start()
    fun stop()
    fun send(peerId: String, bytes: ByteArray)
    val connectedPeers: Set<String>
}

interface MeshTransportListener {
    fun onPeerConnected(peerId: String)
    fun onPeerDisconnected(peerId: String)
    fun onBytesReceived(peerId: String, bytes: ByteArray)
    fun onStatus(text: String)
}

/** Кадри протоколу поверх транспорту. */
object MeshFrames {
    fun summary(ids: Set<String>): ByteArray =
        JSONObject().put("k", "sv").put("ids", JSONArray(ids.toList())).toString().toByteArray(Charsets.UTF_8)

    fun message(m: MeshMessage): ByteArray =
        JSONObject().put("k", "m").put("m", MeshCodec.toJson(m)).toString().toByteArray(Charsets.UTF_8)

    sealed interface Frame {
        data class Summary(val ids: Set<String>) : Frame
        data class Message(val message: MeshMessage) : Frame
    }

    fun parse(bytes: ByteArray): Frame? = runCatching {
        if (bytes.size > MeshCodec.MAX_PAYLOAD_BYTES * 2) return null
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        when (o.getString("k")) {
            "sv" -> {
                val arr = o.getJSONArray("ids")
                Frame.Summary((0 until arr.length()).map { arr.getString(it) }.toSet())
            }
            "m" -> Frame.Message(MeshCodec.fromJson(o.getJSONObject("m")))
            else -> null
        }
    }.getOrNull()
}

/**
 * Транспорт на Google Nearby Connections API зі стратегією P2P_CLUSTER:
 * Bluetooth / BLE / Wi-Fi між телефонами без інтернету та мобільного зв'язку.
 * Кожен вузол одночасно рекламує себе і шукає сусідів; з'єднання приймаються автоматично,
 * а довіра забезпечується підписами повідомлень, а не самим з'єднанням.
 */
class NearbyMeshTransport(
    context: Context,
    private val localName: String,
    private val listener: MeshTransportListener
) : MeshTransport {

    private val client: ConnectionsClient = Nearby.getConnectionsClient(context.applicationContext)
    private val connected = linkedSetOf<String>()
    private val pending = mutableSetOf<String>()
    override val connectedPeers: Set<String> get() = synchronized(connected) { connected.toSet() }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            payload.asBytes()?.let { listener.onBytesReceived(endpointId, it) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            synchronized(connected) { pending -= endpointId }
            if (resolution.status.isSuccess) {
                synchronized(connected) { connected += endpointId }
                listener.onPeerConnected(endpointId)
            } else {
                listener.onStatus("Не вдалося з'єднатися з $endpointId: ${resolution.status.statusCode}")
            }
        }

        override fun onDisconnected(endpointId: String) {
            synchronized(connected) { connected -= endpointId }
            listener.onPeerDisconnected(endpointId)
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val shouldConnect = synchronized(connected) {
                endpointId !in connected && pending.add(endpointId)
            }
            if (!shouldConnect) return
            client.requestConnection(localName, endpointId, lifecycleCallback)
                .addOnFailureListener {
                    synchronized(connected) { pending -= endpointId }
                    Log.w(TAG, "requestConnection failed: ${it.message}")
                }
        }

        override fun onEndpointLost(endpointId: String) {
            synchronized(connected) { pending -= endpointId }
        }
    }

    override fun start() {
        val strategy = Strategy.P2P_CLUSTER
        client.startAdvertising(localName, SERVICE_ID, lifecycleCallback, AdvertisingOptions.Builder().setStrategy(strategy).build())
            .addOnSuccessListener { listener.onStatus("Рекламування активне") }
            .addOnFailureListener { listener.onStatus("Помилка рекламування: ${describeError(it)}") }
        client.startDiscovery(SERVICE_ID, discoveryCallback, DiscoveryOptions.Builder().setStrategy(strategy).build())
            .addOnSuccessListener { listener.onStatus("Пошук сусідів активний") }
            .addOnFailureListener { listener.onStatus("Помилка пошуку: ${describeError(it)}") }
    }

    override fun stop() {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        synchronized(connected) {
            connected.clear()
            pending.clear()
        }
    }

    override fun send(peerId: String, bytes: ByteArray) {
        client.sendPayload(peerId, Payload.fromBytes(bytes))
            .addOnFailureListener { Log.w(TAG, "sendPayload failed: ${it.message}") }
    }

    companion object {
        const val SERVICE_ID = "com.example.emergencysupport.mesh"
        private const val TAG = "NearbyMesh"

        /** Дозволи, потрібні Nearby Connections на поточній версії Android. */
        /** Зрозумілий текст замість кодів Nearby (8036 MISSING_PERMISSION_ACCESS_FINE_LOCATION тощо). */
        fun describeError(error: Throwable): String {
            val msg = error.message.orEmpty()
            return when {
                "LOCATION" in msg -> "немає дозволу на точну геолокацію (потрібен Nearby для пошуку телефонів)"
                "BLUETOOTH" in msg -> "немає дозволу Bluetooth або Bluetooth вимкнено"
                "NEARBY_WIFI" in msg -> "немає дозволу на пошук пристроїв поруч (Wi-Fi)"
                "8002" in msg || "ALREADY" in msg -> "вже працює"
                else -> msg.ifBlank { "невідома помилка" }
            }
        }

        fun requiredPermissions(sdk: Int = Build.VERSION.SDK_INT): Array<String> = buildList {
            if (sdk >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (sdk >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            // Nearby Connections перевіряє ТОЧНУ геолокацію на всіх версіях (помилка 8036 без неї);
            // з Android 12 FINE можна запитати лише разом із COARSE.
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (sdk >= Build.VERSION_CODES.S) add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }.toTypedArray()
    }
}
