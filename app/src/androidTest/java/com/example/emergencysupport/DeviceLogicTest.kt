package com.example.emergencysupport

import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.emergencysupport.data.local.AppDatabase
import com.example.emergencysupport.data.local.entity.ChecklistItemEntity
import com.example.emergencysupport.data.mesh.DemoAuthority
import com.example.emergencysupport.data.mesh.MeshCrypto
import com.example.emergencysupport.data.mesh.MeshIdentity
import com.example.emergencysupport.data.mesh.MeshMessageType
import com.example.emergencysupport.data.mesh.MeshRepository
import com.example.emergencysupport.data.mesh.MeshRouter
import com.example.emergencysupport.data.mesh.NearbyMeshTransport
import com.example.emergencysupport.data.mesh.ReceiveResult
import com.example.emergencysupport.data.rag.AnswerMode
import com.example.emergencysupport.data.rag.EmergencyRagAssistant
import com.example.emergencysupport.data.rag.RagEvalDataset
import com.example.emergencysupport.data.repository.EmergencyRepository
import com.example.emergencysupport.data.research.ResearchRunner
import com.example.emergencysupport.data.routing.CostModel
import com.example.emergencysupport.data.routing.DemoCityMap
import com.example.emergencysupport.data.routing.OsmGraphParser
import com.example.emergencysupport.data.routing.PathFinders
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Перевірки на реальному Android-рантаймі (криптопровайдер, Room, файли, XML-парсер, швидкодія). */
@RunWith(AndroidJUnit4::class)
class DeviceLogicTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var db: AppDatabase
    private lateinit var repo: EmergencyRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = EmergencyRepository(db.resourceDao(), db.emergencyPlanDao(), db.checklistItemDao(), db.customEmergencyDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun room_seedAndToggleChecklist() = runBlocking {
        repo.seedIfNeeded()
        val items = repo.getChecklist().first()
        assertTrue(items.isNotEmpty())
        repo.toggleChecklistItem(items.first())
        assertTrue(repo.getChecklist().first().first().isChecked)
        repo.seedIfNeeded() // повторне заповнення не дублює
        assertEquals(items.size, repo.getChecklist().first().size)
    }

    @Test
    fun room_addEditDeleteChecklistItem() = runBlocking {
        repo.addChecklistItem("Перевірити павербанк", "Енергія")
        val item = repo.getChecklist().first().single()
        repo.updateChecklistItem(item, "Зарядити павербанк", "Енергія")
        assertEquals("Зарядити павербанк", repo.getChecklist().first().single().title)
        repo.deleteChecklistItem(repo.getChecklist().first().single())
        assertTrue(repo.getChecklist().first().isEmpty())
    }

    @Test
    fun room_customEmergencyCreatesPlanSteps() = runBlocking {
        val saved = repo.addCustomEmergency("Землетрус", "опис", listOf("Крок 1", " ", "Крок 2"))
        val steps = repo.getPlanByType(saved.planKey).first()
        assertEquals(2, steps.size)
        repo.deleteCustomEmergency(saved)
        assertTrue(repo.getPlanByType(saved.planKey).first().isEmpty())
    }

    @Test
    fun room_resourcesToggle() = runBlocking {
        repo.seedIfNeeded()
        val r = repo.getResources().first().first()
        repo.toggleResource(r)
        assertEquals(!r.isAvailable, repo.getResources().first().first().isAvailable)
    }

    @Test
    fun crypto_worksWithAndroidSecurityProvider() {
        val id = MeshIdentity.generate("device")
        val sig = MeshCrypto.sign("payload", id.keyPair.private)
        assertTrue(MeshCrypto.verify("payload", sig, id.publicKeyHex))
        assertFalse(MeshCrypto.verify("payload2", sig, id.publicKeyHex))
        // Ключ, згенерований на JVM (демо-ДСНС), читається на Android.
        val auth = DemoAuthority.identity()
        assertTrue(MeshCrypto.verify("x", MeshCrypto.sign("x", auth.keyPair.private), DemoAuthority.PUBLIC_KEY_HEX))
    }

    @Test
    fun mesh_repositoryPersistsInAppStorage() {
        val dir = File(context.cacheDir, "mesh-test-${System.nanoTime()}")
        val a = MeshRepository(dir, "A")
        val sent = a.send(MeshMessageType.SOS, "SOS тест")
        val b = MeshRepository(dir, "A")
        assertEquals(sent.id, b.messages.value.single().message.id)
        assertEquals(a.identity.nodeId, b.identity.nodeId)
        dir.deleteRecursively()
    }

    @Test
    fun mesh_officialAlertTrustOnDevice() {
        val router = MeshRouter(MeshIdentity.generate("r"))
        val fake = MeshRouter(MeshIdentity.generate("f")).createLocal(MeshMessageType.OFFICIAL_ALERT, "фейк")
        assertEquals(ReceiveResult.UNTRUSTED_OFFICIAL, router.receive(fake, "p"))
    }

    @Test
    fun mesh_requiredPermissionsMatchApiLevel() {
        val perms = NearbyMeshTransport.requiredPermissions().toList()
        if (Build.VERSION.SDK_INT >= 33) assertTrue(perms.contains(android.Manifest.permission.NEARBY_WIFI_DEVICES))
        if (Build.VERSION.SDK_INT >= 31) assertTrue(perms.contains(android.Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(perms.contains(android.Manifest.permission.ACCESS_FINE_LOCATION)) // інакше Nearby: 8036
        assertEquals(listOf(android.Manifest.permission.ACCESS_FINE_LOCATION), NearbyMeshTransport.requiredPermissions(30).toList())
    }

    @Test
    fun rag_answersOnDeviceFastAndWithSource() = runBlocking {
        val assistant = EmergencyRagAssistant()
        val start = System.nanoTime()
        val answer = assistant.answer("пахне газом у під'їзді")
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(AnswerMode.OFFLINE_EXTRACTIVE, answer.mode)
        assertTrue(answer.text.contains("Джерело"))
        assertTrue("Відповідь за $ms мс", ms < 2_000)
    }

    @Test
    fun rag_allDatasetQuestionsAnsweredOrRefusedOnDevice() = runBlocking {
        val assistant = EmergencyRagAssistant()
        val refused = RagEvalDataset.questions.count { assistant.answer(it.query).mode == AnswerMode.REFUSED }
        assertTrue(refused <= 3)
        RagEvalDataset.outOfDomain.forEach { assertEquals(AnswerMode.REFUSED, assistant.answer(it).mode) }
    }

    @Test
    fun routing_osmParsedWithAndroidXmlParser() {
        val osm = """<?xml version="1.0"?><osm>
            <node id="1" lat="50.45" lon="30.52"/><node id="2" lat="50.451" lon="30.52"/>
            <node id="3" lat="50.452" lon="30.52"><tag k="amenity" v="shelter"/></node>
            <way id="9"><nd ref="1"/><nd ref="2"/><nd ref="3"/><tag k="highway" v="footway"/></way></osm>"""
        val map = OsmGraphParser.parse(osm.byteInputStream())
        assertEquals(3, map.graph.nodeCount)
        assertEquals(1, map.shelters.size)
    }

    @Test
    fun routing_isFastEnoughOnPhone() {
        val map = DemoCityMap.build()
        val bench = ResearchRunner.routingBenchmark(map, pairs = 100)
        bench.forEach { assertTrue("${it.algorithm}: ${it.avgMicros} мкс", it.avgMicros < 50_000) }
        val r = PathFinders.find(RoutingAlgorithm.BIDIRECTIONAL_A_STAR, map.graph, 0, map.graph.nodeCount - 1, CostModel(hazards = map.defaultHazards))
        assertTrue(r != null && r.nodes.size > 10)
    }
}
