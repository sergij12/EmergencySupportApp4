package com.example.emergencysupport.data.mesh

import org.json.JSONObject

/**
 * Тип повідомлення визначає пріоритет (0 — найвищий), стандартний TTL у хопах і час життя.
 */
enum class MeshMessageType(
    val title: String,
    val priority: Int,
    val defaultTtlHops: Int,
    val lifetimeMinutes: Long,
    val requiresTrustedSigner: Boolean = false
) {
    SOS("SOS", 0, 12, 6 * 60),
    OFFICIAL_ALERT("Офіційне сповіщення", 0, 12, 12 * 60, requiresTrustedSigner = true),
    HELP_NEEDED("Потрібна допомога", 1, 10, 4 * 60),
    SHELTER_STATUS("Стан укриття", 2, 8, 3 * 60),
    ROAD_STATUS("Дорога / небезпека", 2, 8, 3 * 60),
    INFO("Інформація", 3, 5, 2 * 60)
}

/**
 * Повідомлення mesh-мережі. Поля, що змінюються під час ретрансляції (ttlHops, hopCount),
 * НЕ входять у підпис; усе інше підписано автором, тож ретранслятор не може підмінити зміст.
 */
data class MeshMessage(
    val id: String,
    val type: MeshMessageType,
    val originId: String,
    val originName: String,
    val text: String,
    val createdAt: Long,
    val expiresAt: Long,
    val ttlHops: Int,
    val hopCount: Int = 0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val shelterId: String? = null,
    /** Заповненість укриття 0..100 % (для SHELTER_STATUS). */
    val shelterOccupancyPercent: Int? = null,
    val publicKeyHex: String = "",
    val signatureHex: String = ""
) {
    val priority: Int get() = type.priority

    fun isExpired(now: Long): Boolean = now >= expiresAt

    /** Канонічний рядок для підпису. */
    fun signingPayload(): String = listOf(
        id, type.name, originId, originName, text, createdAt.toString(), expiresAt.toString(),
        latitude?.toString().orEmpty(), longitude?.toString().orEmpty(), shelterId.orEmpty(),
        shelterOccupancyPercent?.toString().orEmpty(), publicKeyHex
    ).joinToString("\u001F")

    /** Копія для пересилання наступному вузлу. */
    fun forwarded(): MeshMessage = copy(ttlHops = ttlHops - 1, hopCount = hopCount + 1)
}

object MeshCodec {
    const val MAX_PAYLOAD_BYTES = 16 * 1024
    const val MAX_TEXT_LENGTH = 500

    fun toJson(m: MeshMessage): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("type", m.type.name)
        put("origin", m.originId)
        put("name", m.originName)
        put("text", m.text)
        put("created", m.createdAt)
        put("expires", m.expiresAt)
        put("ttl", m.ttlHops)
        put("hops", m.hopCount)
        m.latitude?.let { put("lat", it) }
        m.longitude?.let { put("lon", it) }
        m.shelterId?.let { put("shelter", it) }
        m.shelterOccupancyPercent?.let { put("occ", it) }
        put("pk", m.publicKeyHex)
        put("sig", m.signatureHex)
    }

    fun encode(m: MeshMessage): ByteArray = toJson(m).toString().toByteArray(Charsets.UTF_8)

    fun fromJson(o: JSONObject): MeshMessage = MeshMessage(
        id = o.getString("id"),
        type = MeshMessageType.valueOf(o.getString("type")),
        originId = o.getString("origin"),
        originName = o.optString("name"),
        text = o.getString("text"),
        createdAt = o.getLong("created"),
        expiresAt = o.getLong("expires"),
        ttlHops = o.getInt("ttl"),
        hopCount = o.optInt("hops", 0),
        latitude = if (o.has("lat")) o.getDouble("lat") else null,
        longitude = if (o.has("lon")) o.getDouble("lon") else null,
        shelterId = if (o.has("shelter")) o.getString("shelter") else null,
        shelterOccupancyPercent = if (o.has("occ")) o.getInt("occ") else null,
        publicKeyHex = o.optString("pk"),
        signatureHex = o.optString("sig")
    )

    /** null, якщо байти пошкоджені чи завеликі. */
    fun decode(bytes: ByteArray): MeshMessage? {
        if (bytes.size > MAX_PAYLOAD_BYTES) return null
        return runCatching { fromJson(JSONObject(String(bytes, Charsets.UTF_8))) }.getOrNull()
    }
}
