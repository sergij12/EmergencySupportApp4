package com.example.emergencysupport

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.emergencysupport.data.routing.CostModel
import com.example.emergencysupport.data.routing.GeoPoint
import com.example.emergencysupport.data.routing.PathFinders
import com.example.emergencysupport.data.routing.RoutingAlgorithm
import com.example.emergencysupport.data.routing.ShelterSelector
import com.example.emergencysupport.data.routing.UkrainianCities
import com.example.emergencysupport.data.routing.haversineMeters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Справжня офлайн-карта України з APK: міста, укриття, маршрути, швидкодія на телефоні. */
@RunWith(AndroidJUnit4::class)
class UkraineMapTest {

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as EmergencySupportApp
    private val store get() = assertNotNull("Карта України має бути в APK", app.ukraineMap).let { app.ukraineMap!! }

    @Test
    fun mapIsBundledAndCoversUkraine() {
        assertTrue("вузлів ${store.nodeCount}", store.nodeCount > 1_000_000)
        assertTrue("укриттів ${store.shelterCount}", store.shelterCount > 2_000)
        // Межі: від Ужгорода до Луганська, від Криму до Чернігова.
        listOf("Київ", "Львів", "Ужгород", "Одеса", "Харків", "Чернігів").forEach { name ->
            val city = UkrainianCities.all.first { it.name == name }
            assertTrue("$name має бути на карті", store.covers(city.point))
        }
        assertFalse("Варшава — поза картою", store.covers(GeoPoint(52.23, 21.01)))
        assertFalse("Чорне море — немає доріг", store.covers(GeoPoint(45.5, 31.5)))
    }

    @Test
    fun routesToSheltersInRegionalCentres() {
        val report = StringBuilder()
        var withShelters = 0
        // Тимчасово окуповані міста теж є на карті, але там перевіряємо лише дороги.
        val checked = UkrainianCities.all.filter { it.name !in setOf("Донецьк", "Луганськ", "Сімферополь") }
        for (city in checked) {
            val t0 = System.nanoTime()
            val area = store.loadArea(city.point, name = city.name)
            val loadMs = (System.nanoTime() - t0) / 1_000_000
            assertNotNull("${city.name}: район не відкрився", area)
            area!!
            assertTrue("${city.name}: замало доріг (${area.graph.nodeCount})", area.graph.nodeCount > 2_000)
            val start = area.graph.nearestNode(city.point)
            assertTrue("${city.name}: старт далеко від дороги",
                haversineMeters(area.graph.points[start], city.point) < 300)
            val t1 = System.nanoTime()
            val options = ShelterSelector.rank(area.graph, start, area.shelters, CostModel())
            val rankMs = (System.nanoTime() - t1) / 1_000_000
            if (options.isNotEmpty()) {
                withShelters++
                val best = options.first()
                // Маршрут реалістичний: не коротший за пряму і не втричі довший за неї.
                val straight = haversineMeters(area.graph.points[start], best.shelter.point)
                assertTrue("${city.name}: маршрут ${best.route.lengthMeters} при прямій $straight",
                    best.route.lengthMeters >= straight - 60 && best.route.lengthMeters <= straight * 3 + 400)
            }
            report.append("${city.name}: вузлів ${area.graph.nodeCount}, укриттів ${area.shelters.size}, " +
                "найкраще ${options.firstOrNull()?.let { "${it.shelter.name} ≈${it.route.lengthMeters.toInt()} м" } ?: "—"}, " +
                "відкриття $loadMs мс, вибір укриття $rankMs мс\n")
            assertTrue("${city.name}: район відкривався $loadMs мс", loadMs < 8_000)
        }
        Log.i("UkraineMapTest", report.toString())
        println(report)
        assertTrue("Укриття мають знаходитись у більшості обласних центрів ($withShelters з ${checked.size})", withShelters >= checked.size * 2 / 3)
    }

    @Test
    fun allAlgorithmsAgreeOnRealStreets() {
        val kyiv = store.loadArea(UkrainianCities.all.first { it.name == "Київ" }.point, name = "Київ")!!
        val a = kyiv.graph.nearestNode(GeoPoint(50.4501, 30.5234))   // Майдан
        val b = kyiv.graph.nearestNode(GeoPoint(50.4410, 30.5420))   // Печерськ
        val lengths = RoutingAlgorithm.entries.map { alg ->
            val r = PathFinders.find(alg, kyiv.graph, a, b, CostModel(riskWeight = 0.0))
            assertNotNull("$alg не знайшов маршрут", r)
            r!!.lengthMeters
        }
        // Оптимальні алгоритми дають ту саму довжину (до 1 м).
        assertTrue("$lengths", lengths.max() - lengths.min() < 1.0)
        val straight = haversineMeters(kyiv.graph.points[a], kyiv.graph.points[b])
        assertTrue("маршрут ${lengths[0]} / пряма $straight", lengths[0] in straight..straight * 2.0)
    }

    @Test
    fun routeViewModelSwitchesToChosenCity() {
        val factory = com.example.emergencysupport.ui.viewmodel.MainViewModelFactory(app)
        val vm = factory.create(com.example.emergencysupport.ui.viewmodel.RouteViewModel::class.java)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm.chooseCity(UkrainianCities.all.first { it.name == "Львів" })
        }
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline && (vm.state.value.map.name != "Львів" || vm.state.value.loading)) Thread.sleep(100)
        assertEquals("Львів", vm.state.value.map.name)
        assertFalse(vm.state.value.isDemo)
        while (System.currentTimeMillis() < deadline && vm.state.value.route == null) Thread.sleep(100)
        assertNotNull("Маршрут у Львові має бути побудований", vm.state.value.route)
    }
}
