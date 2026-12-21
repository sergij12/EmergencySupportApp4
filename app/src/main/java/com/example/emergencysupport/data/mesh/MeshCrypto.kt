package com.example.emergencysupport.data.mesh

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * Цифровий підпис повідомлень ECDSA P-256 / SHA-256 (стандартний JCA, працює з Android 24 і на JVM).
 * Ідентифікатор автора = відбиток публічного ключа, тож видати себе за іншого неможливо без його ключа.
 */
object MeshCrypto {
    private const val ALGORITHM = "SHA256withECDSA"

    fun generateKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    fun sign(payload: String, privateKey: PrivateKey): String = Signature.getInstance(ALGORITHM).run {
        initSign(privateKey)
        update(payload.toByteArray(Charsets.UTF_8))
        sign().toHex()
    }

    fun verify(payload: String, signatureHex: String, publicKeyHex: String): Boolean = runCatching {
        Signature.getInstance(ALGORITHM).run {
            initVerify(publicKeyFromHex(publicKeyHex))
            update(payload.toByteArray(Charsets.UTF_8))
            verify(signatureHex.hexToBytes())
        }
    }.getOrDefault(false)

    fun publicKeyFromHex(hex: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(hex.hexToBytes()))

    fun privateKeyFromHex(hex: String): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(hex.hexToBytes()))

    /** Короткий відбиток публічного ключа (16 hex-символів SHA-256). */
    fun fingerprint(publicKeyHex: String): String =
        MessageDigest.getInstance("SHA-256").digest(publicKeyHex.hexToBytes()).toHex().take(16)

    fun ByteArray.toHex(): String {
        val chars = "0123456789abcdef"
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xff
            sb.append(chars[v ushr 4]).append(chars[v and 0x0f])
        }
        return sb.toString()
    }

    fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0) { "Некоректний hex" }
        return ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}

/** Особа вузла: пара ключів + ідентифікатор. */
class MeshIdentity(val keyPair: KeyPair, val displayName: String) {
    val publicKeyHex: String = with(MeshCrypto) { keyPair.public.encoded.toHex() }
    val nodeId: String = MeshCrypto.fingerprint(publicKeyHex)

    fun exportPrivateHex(): String = with(MeshCrypto) { keyPair.private.encoded.toHex() }

    companion object {
        fun generate(displayName: String) = MeshIdentity(MeshCrypto.generateKeyPair(), displayName)

        fun restore(publicHex: String, privateHex: String, displayName: String) = MeshIdentity(
            KeyPair(MeshCrypto.publicKeyFromHex(publicHex), MeshCrypto.privateKeyFromHex(privateHex)),
            displayName
        )
    }
}

/**
 * Довірені ключі для офіційних сповіщень (ДСНС / ОВА). У реальній системі публічні ключі
 * вшиваються в застосунок або оновлюються підписаним пакетом.
 */
class TrustStore(trustedKeysHex: Collection<String> = listOf(DemoAuthority.PUBLIC_KEY_HEX)) {
    private val trusted = trustedKeysHex.toMutableSet()
    fun isTrusted(publicKeyHex: String) = publicKeyHex in trusted
    fun add(publicKeyHex: String) { trusted += publicKeyHex }
}

/**
 * ЛИШЕ ДЛЯ ДЕМОНСТРАЦІЇ на захисті: тестовий «офіційний» ключ, щоб показати, що
 * підписане ним сповіщення приймається, а підроблене — ні. У продакшні приватного ключа в застосунку немає.
 */
object DemoAuthority {
    const val NAME = "ДСНС (демо-ключ)"
    const val PUBLIC_KEY_HEX =
        "3059301306072a8648ce3d020106082a8648ce3d030107034200045a2c00ab0518fa9acbb538417be6f258be1eda1e93cde307c28c1deae154aa0b1e29a73557fbb5a593f08c0d00ac2b3099e556d42d1a16718c3816ee6ed054b4"
    const val PRIVATE_KEY_HEX =
        "3041020100301306072a8648ce3d020106082a8648ce3d0301070427302502010104206d9c143fcc6dde40653939889c7db8f5867d167a3a4b0b22871516049105f7d5"

    fun identity(): MeshIdentity = MeshIdentity.restore(PUBLIC_KEY_HEX, PRIVATE_KEY_HEX, NAME)
}
