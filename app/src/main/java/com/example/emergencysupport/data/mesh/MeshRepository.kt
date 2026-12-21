package com.example.emergencysupport.data.mesh

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class MeshUiState(
    val isRunning: Boolean = false,
    val connectedPeers: Int = 0,
    val status: String = "Mesh вимкнено",
    val nodeId: String = "",
    val stats: MeshRouter.Stats = MeshRouter.Stats()
)

/** Повідомлення з додатковими ознаками для UI. */
data class MeshMessageView(
    val message: MeshMessage,
    val isOwn: Boolean,
    val confirmations: Int,
    val confirmed: Boolean
)

/**
 * Зберігає ідентичність вузла і буфер повідомлень у файлах застосунку (переживає перезапуск),
 * поєднує протокол [MeshRouter] з транспортом [NearbyMeshTransport].
 */
class MeshRepository(
    private val storageDir: File,
    displayName: String,
    private val batteryProvider: () -> Float = { 1f },
    private val transportFactory: ((MeshTransportListener) -> MeshTransport)? = null
) : MeshTransportListener {

    private val identityFile = File(storageDir, "mesh_identity.json")
    private val storeFile = File(storageDir, "mesh_store.json")

    val identity: MeshIdentity = loadOrCreateIdentity(displayName)
    val router = MeshRouter(identity)

    private val _messages = MutableStateFlow<List<MeshMessageView>>(emptyList())
    val messages: StateFlow<List<MeshMessageView>> = _messages

    private val _state = MutableStateFlow(MeshUiState(nodeId = identity.nodeId))
    val state: StateFlow<MeshUiState> = _state

    private var transport: MeshTransport? = null
    private val lastPeerSummary = HashMap<String, Set<String>>()

    init {
        router.restore(loadStoredMessages())
        publish()
    }

    fun start() {
        if (transport != null) return
        val factory = transportFactory ?: return
        transport = factory(this).also { it.start() }
        _state.value = _state.value.copy(isRunning = true, status = "Пошук телефонів поруч…")
    }

    fun stop() {
        transport?.stop()
        transport = null
        lastPeerSummary.clear()
        _state.value = _state.value.copy(isRunning = false, connectedPeers = 0, status = "Mesh вимкнено")
    }

    fun send(
        type: MeshMessageType,
        text: String,
        latitude: Double? = null,
        longitude: Double? = null,
        shelterId: String? = null,
        occupancy: Int? = null,
        asDemoAuthority: Boolean = false
    ): MeshMessage {
        val message = router.createLocal(
            type, text, latitude, longitude, shelterId, occupancy,
            signer = if (asDemoAuthority) DemoAuthority.identity() else identity
        )
        persistAndPublish()
        pushToAllPeers()
        return message
    }

    /** Обробка вхідного повідомлення (з транспорту або з тестів). */
    fun receive(message: MeshMessage, fromPeer: String): ReceiveResult {
        val result = router.receive(message, fromPeer)
        if (result == ReceiveResult.ACCEPTED) {
            persistAndPublish()
            pushToAllPeers(except = fromPeer)
        } else {
            publish()
        }
        return result
    }

    // --- MeshTransportListener ---
    override fun onPeerConnected(peerId: String) {
        transport?.send(peerId, MeshFrames.summary(router.summaryVector()))
        updatePeers("Підключено сусіда $peerId")
    }

    override fun onPeerDisconnected(peerId: String) {
        lastPeerSummary.remove(peerId)
        updatePeers("Сусід $peerId відключився")
    }

    override fun onBytesReceived(peerId: String, bytes: ByteArray) {
        when (val frame = MeshFrames.parse(bytes)) {
            is MeshFrames.Frame.Summary -> {
                lastPeerSummary[peerId] = frame.ids
                router.messagesFor(peerId, frame.ids, batteryProvider())
                    .forEach { transport?.send(peerId, MeshFrames.message(it)) }
                publish()
            }
            is MeshFrames.Frame.Message -> receive(frame.message, peerId)
            null -> Unit
        }
    }

    override fun onStatus(text: String) {
        _state.value = _state.value.copy(status = text)
    }

    private fun pushToAllPeers(except: String? = null) {
        val t = transport ?: return
        t.connectedPeers.filter { it != except }.forEach { peer ->
            router.messagesFor(peer, lastPeerSummary[peer].orEmpty(), batteryProvider())
                .forEach { t.send(peer, MeshFrames.message(it)) }
        }
        publish()
    }

    private fun updatePeers(status: String) {
        _state.value = _state.value.copy(connectedPeers = transport?.connectedPeers?.size ?: 0, status = status)
    }

    private fun publish() {
        _messages.value = router.messages().map {
            MeshMessageView(it, it.originId == identity.nodeId, router.confirmations(it), router.isConfirmed(it))
        }
        _state.value = _state.value.copy(stats = router.stats)
    }

    private fun persistAndPublish() {
        runCatching {
            storageDir.mkdirs()
            val arr = JSONArray()
            router.messages().forEach { arr.put(MeshCodec.toJson(it)) }
            storeFile.writeText(arr.toString())
        }
        publish()
    }

    private fun loadStoredMessages(): List<MeshMessage> = runCatching {
        if (!storeFile.exists()) return emptyList()
        val arr = JSONArray(storeFile.readText())
        (0 until arr.length()).mapNotNull { runCatching { MeshCodec.fromJson(arr.getJSONObject(it)) }.getOrNull() }
    }.getOrDefault(emptyList())

    private fun loadOrCreateIdentity(displayName: String): MeshIdentity {
        runCatching {
            if (identityFile.exists()) {
                val o = JSONObject(identityFile.readText())
                return MeshIdentity.restore(o.getString("pub"), o.getString("priv"), displayName)
            }
        }
        val created = MeshIdentity.generate(displayName)
        runCatching {
            storageDir.mkdirs()
            identityFile.writeText(JSONObject().put("pub", created.publicKeyHex).put("priv", created.exportPrivateHex()).toString())
        }
        return created
    }

    companion object {
        fun batteryLevel(context: Context): Float {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return 1f
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            return if (level < 0 || scale <= 0) 1f else level.toFloat() / scale
        }
    }
}
