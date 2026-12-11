package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.VisitorSwitchRepository
import com.example.model.DeviceCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VisitorSwitchRepositoryTest {

    private lateinit var context: Context
    private lateinit var repository: VisitorSwitchRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("visitor_smart_switches", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        repository = VisitorSwitchRepository(context)
    }

    @Test
    fun `claim, toggle, edit, and unclaim work locally in Visit Mode`() = runTest {
        val claimResult = repository.claimDevice(
            rawDeviceCode = "SW-4455",
            rawClaimCode = "AB12CD",
            rawName = "Porch Light",
            rawRoom = "Hallway",
            category = DeviceCategory.LIGHT,
            wattage = 20L
        )
        assertTrue(claimResult.isSuccess)

        var devices = repository.observeDevices(VisitorSwitchRepository.VISITOR_USER_ID).first()
        assertEquals(1, devices.size)
        assertEquals("Porch Light", devices.first().name)
        assertFalse(devices.first().powerOn)

        assertTrue(repository.toggleDevicePower("SW-4455", true).isSuccess)
        devices = repository.observeDevices(VisitorSwitchRepository.VISITOR_USER_ID).first()
        assertTrue(devices.first().powerOn)

        assertTrue(
            repository.updateDeviceDetails(
                deviceId = "SW-4455",
                rawName = "Main Porch",
                rawRoom = "Living Room",
                category = DeviceCategory.OUTLET,
                wattage = 150L
            ).isSuccess
        )
        devices = repository.observeDevices(VisitorSwitchRepository.VISITOR_USER_ID).first()
        assertEquals("Main Porch", devices.first().name)
        assertEquals("Living Room", devices.first().room)
        assertEquals(150L, devices.first().wattage)

        assertTrue(repository.unclaimDevice("SW-4455").isSuccess)
        devices = repository.observeDevices(VisitorSwitchRepository.VISITOR_USER_ID).first()
        assertTrue(devices.isEmpty())
    }

    @Test
    fun `loadDemoSwitches populates switches and persists across repository instances`() = runTest {
        val loadResult = repository.loadDemoSwitches()
        assertEquals(3, loadResult.getOrNull())

        val reloadedRepo = VisitorSwitchRepository(context)
        val devices = reloadedRepo.observeDevices(VisitorSwitchRepository.VISITOR_USER_ID).first()
        assertEquals(3, devices.size)
    }
}
