package com.example.emergencysupport.data.mesh

import java.util.UUID

enum class ReceiveResult {
    ACCEPTED,
    DUPLICATE,
    EXPIRED,
    TTL_EXHAUSTED,
    INVALID_SIGNATURE,
    IDENTITY_MISMATCH,
    UNTRUSTED_OFFICIAL,
    RATE_LIMITED,
    MALFORMED
}

data class MeshRouterConfig(
    val bufferCapacity: Int = 300,
    val seenIdsCapacity: Int = 5_000,
    /** Скільки повідомлень одного автора приймаємо за вікно (захист від флуду). */
    val maxMessagesPerOriginPerWindow: Int = 10,
    val rateWindowMillis: Long = 60_000,
    /** Нижче цього заряду пересилаємо лише SOS та офіційні сповіщення. */
    val criticalBatteryLevel: Float = 0.15f,
    /** Нижче цього заряду обмежуємо кількість повідомлень на один контакт. */
    val lowBatteryLevel: Float = 0.30f,
    val lowBatteryMaxPerContact: Int = 5,
    val maxPerContact: Int = 50,
    val verifySignatures: Boolean = true,
    /** Скільки різних авторів мають повідомити одне й те саме, щоб вважати це підтвердженим. */
    val confirmationThreshold: Int = 2
)

/**
 * Протокол store-and-forward з пріоритетами (наукова частина варіанту 2):
 *  - дедуплікація за id (множина вже бачених повідомлень);
 *  - TTL у хопах + абсолютний час життя;
 *  - пріоритетна черга (SOS / офіційні першими) і витіснення найменш пріоритетних при переповненні буфера;
 *  - обмін «вектором підсумку» (summary vector): сусіду надсилаємо лише те, чого в нього немає;
 *  - перевірка підпису, прив'язка originId до ключа, довірені ключі для офіційних сповіщень;
 *  - обмеження частоти від одного автора (анти-флуд);
 *  - енергозбереження: при низькому заряді пересилаємо менше і лише важливе.
 */
class MeshRouter(
    val identity: MeshIdentity,
    private val trustStore: TrustStore = TrustStore(),
    private val config: MeshRouterConfig = MeshRouterConfig(),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val buffer = LinkedHashMap<String, MeshMessage>()
    private val seen = object : LinkedHashMap<String, Boolean>(256, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > config.seenIdsCapacity
    }
    /** id повідомлення -> вузли, які його вже мають (від них отримали або їм надіслали). */
    private val knownBy = HashMap<String, MutableSet<String>>()
    private val originHistory = HashMap<String, ArrayDeque<Long>>()

    var stats = Stats()
        private set

    data class Stats(
        val received: Int = 0,
        val accepted: Int = 0,
        val duplicates: Int = 0,
        val rejected: Int = 0,
        val forwarded: Int = 0,
        val evicted: Int = 0
    )

    @Synchronized
    fun messages(): List<MeshMessage> = buffer.values.sortedWith(PRIORITY_ORDER)

    @Synchronized
    fun summaryVector(): Set<String> = buffer.keys.toSet()

    @Synchronized
    fun hasSeen(id: String) = seen.containsKey(id)

    /** Створити, підписати і покласти в буфер власне повідомлення. */
    @Synchronized
    fun createLocal(
        type: MeshMessageType,
        text: String,
        latitude: Double? = null,
        longitude: Double? = null,
        shelterId: String? = null,
        shelterOccupancyPercent: Int? = null,
        signer: MeshIdentity = identity
    ): MeshMessage {
        val now = clock()
        val unsigned = MeshMessage(
            id = UUID.randomUUID().toString(),
            type = type,
            originId = signer.nodeId,
            originName = signer.displayName,
            text = text.trim().take(MeshCodec.MAX_TEXT_LENGTH),
            createdAt = now,
            expiresAt = now + type.lifetimeMinutes * 60_000,
            ttlHops = type.defaultTtlHops,
            latitude = latitude,
            longitude = longitude,
            shelterId = shelterId,
            shelterOccupancyPercent = shelterOccupancyPercent?.coerceIn(0, 100),
            publicKeyHex = signer.publicKeyHex
        )
        val signed = unsigned.copy(signatureHex = MeshCrypto.sign(unsigned.signingPayload(), signer.keyPair.private))
        store(signed)
        return signed
    }

    @Synchronized
    fun validate(message: MeshMessage, now: Long = clock()): ReceiveResult {
        if (message.text.length > MeshCodec.MAX_TEXT_LENGTH || message.id.isBlank()) return ReceiveResult.MALFORMED
        if (message.isExpired(now)) return ReceiveResult.EXPIRED
        if (message.ttlHops < 0) return ReceiveResult.TTL_EXHAUSTED
        if (config.verifySignatures) {
            if (MeshCrypto.fingerprint(message.publicKeyHex.ifBlank { "00" }) != message.originId) return ReceiveResult.IDENTITY_MISMATCH
            if (!MeshCrypto.verify(message.signingPayload(), message.signatureHex, message.publicKeyHex)) return ReceiveResult.INVALID_SIGNATURE
        }
        if (message.type.requiresTrustedSigner && !trustStore.isTrusted(message.publicKeyHex)) return ReceiveResult.UNTRUSTED_OFFICIAL
        return ReceiveResult.ACCEPTED
    }

    /** Обробити повідомлення, отримане від сусіда [fromPeer]. */
    @Synchronized
    fun receive(message: MeshMessage, fromPeer: String): ReceiveResult {
        val now = clock()
        stats = stats.copy(received = stats.received + 1)
        if (seen.containsKey(message.id)) {
            knownBy.getOrPut(message.id) { mutableSetOf() } += fromPeer
            stats = stats.copy(duplicates = stats.duplicates + 1)
            return ReceiveResult.DUPLICATE
        }
        val verdict = validate(message, now)
        if (verdict != ReceiveResult.ACCEPTED) {
            // Невалідні теж запам'ятовуємо, щоб не перевіряти підпис повторно (крім прострочених/флуду).
            if (verdict == ReceiveResult.INVALID_SIGNATURE || verdict == ReceiveResult.IDENTITY_MISMATCH ||
                verdict == ReceiveResult.UNTRUSTED_OFFICIAL
            ) seen[message.id] = true
            stats = stats.copy(rejected = stats.rejected + 1)
            return verdict
        }
        if (isRateLimited(message, now)) {
            stats = stats.copy(rejected = stats.rejected + 1)
            return ReceiveResult.RATE_LIMITED
        }
        store(message)
        knownBy.getOrPut(message.id) { mutableSetOf() } += fromPeer
        stats = stats.copy(accepted = stats.accepted + 1)
        return ReceiveResult.ACCEPTED
    }

    /**
     * Що надіслати сусіду [peerId], який повідомив свій вектор підсумку [peerHas].
     * Повертає вже «переслані» копії (TTL-1, hop+1) у порядку пріоритету.
     */
    @Synchronized
    fun messagesFor(
        peerId: String,
        peerHas: Set<String> = emptySet(),
        batteryLevel: Float = 1f,
        maxCount: Int = Int.MAX_VALUE
    ): List<MeshMessage> {
        val now = clock()
        purgeExpired(now)
        // Сусід уже має ці повідомлення — запам'ятовуємо, щоб не надсилати їх і надалі.
        peerHas.forEach { id -> if (id in buffer) knownBy.getOrPut(id) { mutableSetOf() } += peerId }
        val limit = minOf(
            maxCount,
            if (batteryLevel < config.lowBatteryLevel) config.lowBatteryMaxPerContact else config.maxPerContact
        )
        val result = buffer.values
            .asSequence()
            .filter { it.ttlHops > 0 }
            .filter { it.id !in peerHas && peerId !in (knownBy[it.id] ?: emptySet<String>()) }
            .filter { batteryLevel >= config.criticalBatteryLevel || it.priority == 0 }
            .sortedWith(PRIORITY_ORDER)
            .take(limit)
            .map { it.forwarded() }
            .toList()
        result.forEach { knownBy.getOrPut(it.id) { mutableSetOf() } += peerId }
        stats = stats.copy(forwarded = stats.forwarded + result.size)
        return result
    }

    /**
     * Скільки РІЗНИХ авторів повідомили про той самий стан укриття / дороги.
     * Одне повідомлення може бути фейком; кілька незалежних — значно надійніші.
     */
    @Synchronized
    fun confirmations(message: MeshMessage): Int {
        val key = topicKey(message) ?: return 1
        return buffer.values.filter { topicKey(it) == key }.map { it.originId }.toSet().size
    }

    fun isConfirmed(message: MeshMessage): Boolean =
        message.type == MeshMessageType.OFFICIAL_ALERT || confirmations(message) >= config.confirmationThreshold

    @Synchronized
    fun purgeExpired(now: Long = clock()) {
        buffer.values.removeAll { it.isExpired(now) }
    }

    @Synchronized
    fun restore(messages: Collection<MeshMessage>) {
        messages.forEach { if (!it.isExpired(clock())) store(it) }
    }

    private fun topicKey(m: MeshMessage): String? = when (m.type) {
        MeshMessageType.SHELTER_STATUS -> m.shelterId?.let { id ->
            val level = when (m.shelterOccupancyPercent ?: 0) {
                in 90..100 -> "full"
                in 60..89 -> "busy"
                else -> "free"
            }
            "shelter:$id:$level"
        }
        MeshMessageType.ROAD_STATUS -> if (m.latitude != null && m.longitude != null) {
            "road:${"%.3f".format(java.util.Locale.US, m.latitude)}:${"%.3f".format(java.util.Locale.US, m.longitude)}"
        } else null
        else -> null
    }

    private fun isRateLimited(message: MeshMessage, now: Long): Boolean {
        if (message.type.requiresTrustedSigner || message.type == MeshMessageType.SOS && message.originId == identity.nodeId) return false
        val history = originHistory.getOrPut(message.originId) { ArrayDeque() }
        while (history.isNotEmpty() && now - history.first() > config.rateWindowMillis) history.removeFirst()
        if (history.size >= config.maxMessagesPerOriginPerWindow) return true
        history.addLast(now)
        return false
    }

    private fun store(message: MeshMessage) {
        seen[message.id] = true
        buffer[message.id] = message
        while (buffer.size > config.bufferCapacity) {
            // Витісняємо найменш пріоритетне і найстаріше.
            val victim = buffer.values.sortedWith(PRIORITY_ORDER).last()
            buffer.remove(victim.id)
            knownBy.remove(victim.id)
            stats = stats.copy(evicted = stats.evicted + 1)
        }
    }

    companion object {
        val PRIORITY_ORDER: Comparator<MeshMessage> =
            compareBy<MeshMessage> { it.priority }.thenByDescending { it.createdAt }
    }
}
