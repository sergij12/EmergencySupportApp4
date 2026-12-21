package com.example.emergencysupport.mesh

import com.example.emergencysupport.data.mesh.DemoAuthority
import com.example.emergencysupport.data.mesh.MeshCodec
import com.example.emergencysupport.data.mesh.MeshCrypto
import com.example.emergencysupport.data.mesh.MeshFrames
import com.example.emergencysupport.data.mesh.MeshIdentity
import com.example.emergencysupport.data.mesh.MeshMessageType
import com.example.emergencysupport.data.mesh.MeshRepository
import com.example.emergencysupport.data.mesh.MeshRouter
import com.example.emergencysupport.data.mesh.MeshRouterConfig
import com.example.emergencysupport.data.mesh.MeshSimulationConfig
import com.example.emergencysupport.data.mesh.MeshSimulator
import com.example.emergencysupport.data.mesh.MeshStrategy
import com.example.emergencysupport.data.mesh.MeshTransport
import com.example.emergencysupport.data.mesh.MeshTransportListener
import com.example.emergencysupport.data.mesh.ReceiveResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MeshCryptoTest {
    @Test
    fun signAndVerify() {
        val id = MeshIdentity.generate("A")
        val sig = MeshCrypto.sign("hello", id.keyPair.private)
        assertTrue(MeshCrypto.verify("hello", sig, id.publicKeyHex))
        assertFalse(MeshCrypto.verify("hello!", sig, id.publicKeyHex))
        assertFalse(MeshCrypto.verify("hello", sig, MeshIdentity.generate("B").publicKeyHex))
    }

    @Test
    fun verifyNeverThrowsOnGarbage() {
        assertFalse(MeshCrypto.verify("x", "zz", "00"))
        assertFalse(MeshCrypto.verify("x", "", ""))
    }

    @Test
    fun hexRoundTrip() {
        val bytes = byteArrayOf(0, 1, 127, -128, -1)
        with(MeshCrypto) { assertArrayEquals(bytes, bytes.toHex().hexToBytes()) }
    }

    @Test
    fun identityRestoresFromHex() {
        val id = MeshIdentity.generate("A")
        val restored = MeshIdentity.restore(id.publicKeyHex, id.exportPrivateHex(), "A")
        assertEquals(id.nodeId, restored.nodeId)
        val sig = MeshCrypto.sign("p", restored.keyPair.private)
        assertTrue(MeshCrypto.verify("p", sig, id.publicKeyHex))
    }

    @Test
    fun demoAuthorityKeysMatch() {
        val auth = DemoAuthority.identity()
        assertTrue(MeshCrypto.verify("x", MeshCrypto.sign("x", auth.keyPair.private), DemoAuthority.PUBLIC_KEY_HEX))
        assertEquals(16, auth.nodeId.length)
    }
}

class MeshRouterTest {
    private var now = 1_000_000L
    private val clock = { now }
    private fun router(name: String, config: MeshRouterConfig = MeshRouterConfig()) =
        MeshRouter(MeshIdentity.generate(name), config = config, clock = clock)

    @Test
    fun codecRoundTripKeepsSignatureValid() {
        val a = router("A")
        val m = a.createLocal(MeshMessageType.SHELTER_STATUS, "Укриття №5 переповнене", 50.1, 30.2, "S5", 100)
        val decoded = MeshCodec.decode(MeshCodec.encode(m))!!
        assertEquals(m, decoded)
        assertEquals(ReceiveResult.ACCEPTED, router("B").receive(decoded, "a"))
    }

    @Test
    fun codecRejectsGarbageAndOversized() {
        assertNull(MeshCodec.decode("not json".toByteArray()))
        assertNull(MeshCodec.decode(ByteArray(MeshCodec.MAX_PAYLOAD_BYTES + 1)))
    }

    @Test
    fun duplicatesAreDropped() {
        val a = router("A")
        val b = router("B")
        val m = a.createLocal(MeshMessageType.INFO, "test")
        assertEquals(ReceiveResult.ACCEPTED, b.receive(m.forwarded(), "a"))
        assertEquals(ReceiveResult.DUPLICATE, b.receive(m.forwarded(), "c"))
        assertEquals(1, b.messages().size)
        assertEquals(1, b.stats.duplicates)
    }

    @Test
    fun tamperedTextIsRejected() {
        val m = router("A").createLocal(MeshMessageType.INFO, "вулиця вільна")
        val fake = m.copy(text = "вулиця перекрита")
        assertEquals(ReceiveResult.INVALID_SIGNATURE, router("B").receive(fake, "x"))
    }

    @Test
    fun impersonationIsRejected() {
        val victim = router("Victim")
        val attacker = MeshIdentity.generate("Attacker")
        val original = victim.createLocal(MeshMessageType.INFO, "hi")
        // Атакувальник підписує своїм ключем, але видає себе за жертву.
        val forged = original.copy(id = "forged", publicKeyHex = attacker.publicKeyHex).let {
            it.copy(signatureHex = MeshCrypto.sign(it.signingPayload(), attacker.keyPair.private))
        }
        assertEquals(ReceiveResult.IDENTITY_MISMATCH, router("B").receive(forged, "x"))
    }

    @Test
    fun officialAlertRequiresTrustedKey() {
        val citizen = router("Citizen")
        val fakeOfficial = citizen.createLocal(MeshMessageType.OFFICIAL_ALERT, "Евакуація! (фейк)")
        assertEquals(ReceiveResult.UNTRUSTED_OFFICIAL, router("B").receive(fakeOfficial, "x"))

        val real = citizen.createLocal(MeshMessageType.OFFICIAL_ALERT, "Офіційне сповіщення", signer = DemoAuthority.identity())
        assertEquals(ReceiveResult.ACCEPTED, router("C").receive(real, "x"))
    }

    @Test
    fun ttlDecrementsAndStopsAtZero() {
        val a = router("A")
        val m = a.createLocal(MeshMessageType.INFO, "ttl")
        val out = a.messagesFor("b")
        assertEquals(m.ttlHops - 1, out.single().ttlHops)
        assertEquals(1, out.single().hopCount)

        val c = router("C")
        assertEquals(ReceiveResult.ACCEPTED, c.receive(m.copy(ttlHops = 0), "x"))
        assertTrue("TTL=0: зберігаємо, але не пересилаємо", c.messagesFor("d").isEmpty())
        assertEquals(ReceiveResult.TTL_EXHAUSTED, router("D").receive(m.copy(ttlHops = -1), "x"))
    }

    @Test
    fun expiredMessagesAreRejectedAndPurged() {
        val a = router("A")
        val m = a.createLocal(MeshMessageType.INFO, "old")
        now += MeshMessageType.INFO.lifetimeMinutes * 60_000 + 1
        assertEquals(ReceiveResult.EXPIRED, router("B").receive(m, "x"))
        assertTrue(a.messagesFor("b").isEmpty())
        assertTrue(a.messages().isEmpty())
    }

    @Test
    fun sosIsForwardedBeforeInfo() {
        val a = router("A")
        repeat(5) { a.createLocal(MeshMessageType.INFO, "info $it"); now += 10 }
        a.createLocal(MeshMessageType.SOS, "SOS!")
        a.createLocal(MeshMessageType.SHELTER_STATUS, "укриття", shelterId = "S1", shelterOccupancyPercent = 90)
        val out = a.messagesFor("b", maxCount = 2)
        assertEquals(MeshMessageType.SOS, out[0].type)
        assertEquals(MeshMessageType.SHELTER_STATUS, out[1].type)
    }

    @Test
    fun summaryVectorPreventsResendingKnownMessages() {
        val a = router("A")
        val m1 = a.createLocal(MeshMessageType.INFO, "1")
        a.createLocal(MeshMessageType.INFO, "2")
        val out = a.messagesFor("b", peerHas = setOf(m1.id))
        assertEquals(listOf("2"), out.map { it.text })
        assertTrue("Вдруге тому самому сусіду не надсилаємо", a.messagesFor("b").isEmpty())
    }

    @Test
    fun messageIsNotSentBackToSender() {
        val a = router("A")
        val b = router("B")
        b.receive(a.createLocal(MeshMessageType.INFO, "x"), "a")
        assertTrue(b.messagesFor("a").isEmpty())
        assertEquals(1, b.messagesFor("c").size)
    }

    @Test
    fun bufferEvictsLowPriorityFirst() {
        val a = router("A", MeshRouterConfig(bufferCapacity = 3))
        a.createLocal(MeshMessageType.SOS, "sos")
        repeat(5) { a.createLocal(MeshMessageType.INFO, "i$it"); now++ }
        val types = a.messages().map { it.type }
        assertEquals(3, types.size)
        assertTrue(MeshMessageType.SOS in types)
        assertEquals(3, a.stats.evicted)
    }

    @Test
    fun floodFromOneOriginIsRateLimited() {
        val spammer = router("Spam")
        val b = router("B", MeshRouterConfig(maxMessagesPerOriginPerWindow = 3))
        val results = (1..5).map { b.receive(spammer.createLocal(MeshMessageType.INFO, "spam $it"), "s") }
        assertEquals(3, results.count { it == ReceiveResult.ACCEPTED })
        assertEquals(2, results.count { it == ReceiveResult.RATE_LIMITED })
        now += 61_000
        assertEquals(ReceiveResult.ACCEPTED, b.receive(spammer.createLocal(MeshMessageType.INFO, "later"), "s"))
    }

    @Test
    fun criticalBatteryForwardsOnlySos() {
        val a = router("A")
        a.createLocal(MeshMessageType.INFO, "info")
        a.createLocal(MeshMessageType.SOS, "sos")
        val out = a.messagesFor("b", batteryLevel = 0.1f)
        assertEquals(listOf(MeshMessageType.SOS), out.map { it.type })
    }

    @Test
    fun lowBatteryLimitsMessagesPerContact() {
        val a = router("A")
        repeat(20) { a.createLocal(MeshMessageType.INFO, "i$it") }
        assertEquals(5, a.messagesFor("b", batteryLevel = 0.25f).size)
        assertEquals(20, router("X").let { x -> repeat(20) { x.createLocal(MeshMessageType.INFO, "j$it") }; x.messagesFor("b").size })
    }

    @Test
    fun independentReportsConfirmShelterStatus() {
        val b = router("B")
        val r1 = router("R1").createLocal(MeshMessageType.SHELTER_STATUS, "S5 повне", shelterId = "S5", shelterOccupancyPercent = 100)
        b.receive(r1, "r1")
        assertFalse(b.isConfirmed(r1))
        val r2 = router("R2").createLocal(MeshMessageType.SHELTER_STATUS, "S5 переповнене", shelterId = "S5", shelterOccupancyPercent = 95)
        b.receive(r2, "r2")
        assertEquals(2, b.confirmations(r1))
        assertTrue(b.isConfirmed(r1))
    }

    @Test
    fun longTextIsTruncatedOnCreate() {
        val m = router("A").createLocal(MeshMessageType.INFO, "x".repeat(2000))
        assertEquals(MeshCodec.MAX_TEXT_LENGTH, m.text.length)
    }

    @Test
    fun framesRoundTrip() {
        val m = router("A").createLocal(MeshMessageType.SOS, "help")
        val sv = MeshFrames.parse(MeshFrames.summary(setOf("a", "b"))) as MeshFrames.Frame.Summary
        assertEquals(setOf("a", "b"), sv.ids)
        val msg = MeshFrames.parse(MeshFrames.message(m)) as MeshFrames.Frame.Message
        assertEquals(m, msg.message)
        assertNull(MeshFrames.parse("{\"k\":\"zzz\"}".toByteArray()))
    }
}

/** Мережа з кількох репозиторіїв, з'єднаних «у пам'яті» — перевірка ланцюжкової доставки A → B → C. */
class MeshChainTest {
    @get:Rule val tmp = TemporaryFolder()

    private class LoopbackHub {
        val listeners = HashMap<String, MeshTransportListener>()
        val links = HashMap<String, MutableSet<String>>()
        fun link(a: String, b: String) {
            links.getOrPut(a) { mutableSetOf() } += b
            links.getOrPut(b) { mutableSetOf() } += a
            listeners.getValue(a).onPeerConnected(b)
            listeners.getValue(b).onPeerConnected(a)
        }
    }

    private class LoopbackTransport(val self: String, val hub: LoopbackHub) : MeshTransport {
        override fun start() = Unit
        override fun stop() = Unit
        override fun send(peerId: String, bytes: ByteArray) {
            hub.listeners.getValue(peerId).onBytesReceived(self, bytes)
        }
        override val connectedPeers: Set<String> get() = hub.links[self].orEmpty()
    }

    private fun node(name: String, hub: LoopbackHub): MeshRepository {
        lateinit var repo: MeshRepository
        repo = MeshRepository(tmp.newFolder(name), name, transportFactory = { l ->
            hub.listeners[name] = l
            LoopbackTransport(name, hub)
        })
        repo.start()
        return repo
    }

    @Test
    fun messageTravelsAlongChainWithoutDirectLink() {
        val hub = LoopbackHub()
        val a = node("A", hub)
        val b = node("B", hub)
        val c = node("C", hub)
        hub.link("A", "B")
        hub.link("B", "C")
        val sos = a.send(MeshMessageType.SOS, "Потрібна допомога, вул. Х")
        val atC = c.messages.value.map { it.message }.single { it.id == sos.id }
        assertEquals(2, atC.hopCount)
        assertEquals(sos.ttlHops - 2, atC.ttlHops)
        assertTrue(b.messages.value.any { it.message.id == sos.id })
    }

    @Test
    fun lateJoinerGetsStoredMessages() {
        val hub = LoopbackHub()
        val a = node("A", hub)
        val b = node("B", hub)
        a.send(MeshMessageType.SHELTER_STATUS, "Укриття №5 переповнене", shelterId = "S5", occupancy = 100)
        // B з'являється поруч пізніше: store-and-forward.
        hub.link("A", "B")
        assertEquals(1, b.messages.value.size)
    }

    @Test
    fun messagesAndIdentitySurviveRestart() {
        val dir = tmp.newFolder("persist")
        val first = MeshRepository(dir, "P")
        first.send(MeshMessageType.INFO, "збережи мене")
        val second = MeshRepository(dir, "P")
        assertEquals(first.identity.nodeId, second.identity.nodeId)
        assertEquals("збережи мене", second.messages.value.single().message.text)
        assertTrue(second.messages.value.single().isOwn)
    }

    @Test
    fun corruptedStorageDoesNotCrash() {
        val dir = tmp.newFolder("corrupt")
        java.io.File(dir, "mesh_store.json").writeText("{{{")
        java.io.File(dir, "mesh_identity.json").writeText("nonsense")
        val repo = MeshRepository(dir, "X")
        assertNotNull(repo.identity)
        assertTrue(repo.messages.value.isEmpty())
    }
}

class MeshSimulatorTest {
    private val config = MeshSimulationConfig(nodes = 30, durationMinutes = 45)

    @Test
    fun simulationIsDeterministic() {
        val a = MeshSimulator(config).run(MeshStrategy.PRIORITY_EPIDEMIC)
        val b = MeshSimulator(config).run(MeshStrategy.PRIORITY_EPIDEMIC)
        assertEquals(a.deliveryRatio, b.deliveryRatio, 1e-12)
        assertEquals(a.transmissions, b.transmissions)
    }

    @Test
    fun proposedProtocolBeatsNaiveFlooding() {
        val naive = MeshSimulator(config).run(MeshStrategy.NAIVE_FLOODING)
        val ours = MeshSimulator(config).run(MeshStrategy.PRIORITY_EPIDEMIC)
        println(naive.summary())
        println(ours.summary())
        assertTrue("дублікатів менше", ours.duplicates < naive.duplicates)
        assertTrue("доставка не гірша", ours.deliveryRatio >= naive.deliveryRatio)
        assertTrue("SOS доставляється не гірше", ours.sosDeliveryRatio >= naive.sosDeliveryRatio)
    }

    @Test
    fun sosIsDeliveredFasterThanInfoUnderLimitedBandwidth() {
        val r = MeshSimulator(config).run(MeshStrategy.PRIORITY_EPIDEMIC)
        assertTrue("SOS ${r.sosAvgLatencySec} < INFO ${r.infoAvgLatencySec}", r.sosAvgLatencySec < r.infoAvgLatencySec)
    }

    @Test
    fun deliveryGrowsWithNodeDensity() {
        val sparse = MeshSimulator(config.copy(nodes = 10)).run(MeshStrategy.PRIORITY_EPIDEMIC)
        val dense = MeshSimulator(config.copy(nodes = 50)).run(MeshStrategy.PRIORITY_EPIDEMIC)
        println(sparse.summary()); println(dense.summary())
        assertTrue(dense.deliveryRatio > sparse.deliveryRatio)
    }

    @Test
    fun metricsAreWithinValidRanges() {
        MeshStrategy.entries.forEach { s ->
            val r = MeshSimulator(config.copy(nodes = 15, durationMinutes = 20)).run(s)
            assertTrue(r.deliveryRatio in 0.0..1.0)
            assertTrue(r.sosDeliveryRatio in 0.0..1.0)
            assertTrue(r.avgEnergyUsed >= 0.0)
            assertTrue(r.transmissions >= 0)
        }
    }
}

class NearbyPermissionsTest {
    @org.junit.Test
    fun fineLocationRequestedOnEveryApiLevel() {
        for (sdk in listOf(26, 30, 31, 33, 36, 37)) {
            val perms = com.example.emergencysupport.data.mesh.NearbyMeshTransport.requiredPermissions(sdk).toList()
            org.junit.Assert.assertTrue("API $sdk", perms.contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    @org.junit.Test
    fun errorCodesTranslatedToUkrainian() {
        val text = com.example.emergencysupport.data.mesh.NearbyMeshTransport.describeError(
            RuntimeException("8036: MISSING_PERMISSION_ACCESS_FINE_LOCATION")
        )
        org.junit.Assert.assertTrue(text.contains("геолокац"))
    }
}
