package com.example.data

import android.content.Context
import com.example.model.DeviceCategory
import com.example.model.SmartDevice
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

interface DeviceRepository {
    fun observeDevices(userId: String): Flow<List<SmartDevice>>

    suspend fun claimDevice(
        rawDeviceCode: String,
        rawClaimCode: String,
        rawName: String,
        rawRoom: String,
        category: DeviceCategory,
        wattage: Long
    ): Result<String>

    suspend fun toggleDevicePower(deviceId: String, powerOn: Boolean): Result<Unit>

    suspend fun toggleMultipleDevices(devices: List<SmartDevice>, powerOn: Boolean): Result<Unit>

    suspend fun updateDeviceDetails(
        deviceId: String,
        rawName: String,
        rawRoom: String,
        category: DeviceCategory,
        wattage: Long
    ): Result<Unit>

    suspend fun updateOnlineStatus(deviceId: String, online: Boolean): Result<Unit>

    suspend fun unclaimDevice(deviceId: String): Result<Unit>

    suspend fun loadDemoSwitches(): Result<Int> = Result.success(0)
}

class VisitorSwitchRepository(context: Context) : DeviceRepository {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val mutex = Mutex()
    private val devicesFlow = MutableStateFlow(loadDevicesFromPrefs())

    override fun observeDevices(userId: String): Flow<List<SmartDevice>> {
        return devicesFlow.map { list -> list.sortedBy { it.name.lowercase() } }
    }

    override suspend fun claimDevice(
        rawDeviceCode: String,
        rawClaimCode: String,
        rawName: String,
        rawRoom: String,
        category: DeviceCategory,
        wattage: Long
    ): Result<String> = mutex.withLock {
        val normalizedDeviceId = rawDeviceCode.trim().uppercase()
        val normalizedClaimCode = rawClaimCode.trim().uppercase()

        if (normalizedDeviceId.length !in 6..32 || !DEVICE_ID_REGEX.matches(normalizedDeviceId)) {
            return Result.failure(
                IllegalArgumentException("Device ID must be 6-32 characters (letters, numbers, - or _).")
            )
        }
        if (normalizedClaimCode.length != 6 || !CLAIM_CODE_REGEX.matches(normalizedClaimCode)) {
            return Result.failure(
                IllegalArgumentException("Claim Code must be exactly 6 letters or numbers.")
            )
        }

        val current = devicesFlow.value
        if (current.any { it.id == normalizedDeviceId }) {
            return Result.failure(
                IllegalStateException("This Device ID is already added in Visit Mode.")
            )
        }

        val resolvedName = rawName.trim()
            .ifEmpty { "Switch ${normalizedDeviceId.takeLast(4)}" }
            .take(40)
        val resolvedRoom = rawRoom.trim()
            .ifEmpty { "Living Room" }
            .take(30)
        val safeWattage = wattage.coerceIn(0L, 5000L)
        val now = Timestamp(Date())

        val newDevice = SmartDevice(
            id = normalizedDeviceId,
            userId = VISITOR_USER_ID,
            deviceCode = normalizedDeviceId,
            claimCode = normalizedClaimCode,
            name = resolvedName,
            room = resolvedRoom,
            category = category.name,
            powerOn = false,
            online = true,
            wattage = safeWattage,
            claimedAt = now,
            updatedAt = now
        )

        val updated = current + newDevice
        persistAndEmit(updated)
        return Result.success(resolvedName)
    }

    override suspend fun toggleDevicePower(deviceId: String, powerOn: Boolean): Result<Unit> =
        mutex.withLock {
            val now = Timestamp(Date())
            val current = devicesFlow.value
            if (current.none { it.id == deviceId }) {
                return Result.failure(IllegalStateException("Switch not found."))
            }
            val updated = current.map { device ->
                if (device.id == deviceId) device.copy(powerOn = powerOn, updatedAt = now) else device
            }
            persistAndEmit(updated)
            return Result.success(Unit)
        }

    override suspend fun toggleMultipleDevices(
        devices: List<SmartDevice>,
        powerOn: Boolean
    ): Result<Unit> = mutex.withLock {
        val targetIds = devices.filter { it.online && it.powerOn != powerOn }.map { it.id }.toSet()
        if (targetIds.isEmpty()) return Result.success(Unit)

        val now = Timestamp(Date())
        val updated = devicesFlow.value.map { device ->
            if (device.id in targetIds) device.copy(powerOn = powerOn, updatedAt = now) else device
        }
        persistAndEmit(updated)
        return Result.success(Unit)
    }

    override suspend fun updateDeviceDetails(
        deviceId: String,
        rawName: String,
        rawRoom: String,
        category: DeviceCategory,
        wattage: Long
    ): Result<Unit> = mutex.withLock {
        val cleanName = rawName.trim()
        val cleanRoom = rawRoom.trim()
        if (cleanName.length !in 1..40) {
            return Result.failure(IllegalArgumentException("Device name must be 1-40 characters."))
        }
        if (cleanRoom.length !in 1..30) {
            return Result.failure(IllegalArgumentException("Room name must be 1-30 characters."))
        }
        val safeWattage = wattage.coerceIn(0L, 5000L)
        val now = Timestamp(Date())

        val updated = devicesFlow.value.map { device ->
            if (device.id == deviceId) {
                device.copy(
                    name = cleanName,
                    room = cleanRoom,
                    category = category.name,
                    wattage = safeWattage,
                    updatedAt = now
                )
            } else {
                device
            }
        }
        persistAndEmit(updated)
        return Result.success(Unit)
    }

    override suspend fun updateOnlineStatus(deviceId: String, online: Boolean): Result<Unit> =
        mutex.withLock {
            val now = Timestamp(Date())
            val updated = devicesFlow.value.map { device ->
                if (device.id == deviceId) device.copy(online = online, updatedAt = now) else device
            }
            persistAndEmit(updated)
            return Result.success(Unit)
        }

    override suspend fun unclaimDevice(deviceId: String): Result<Unit> = mutex.withLock {
        val updated = devicesFlow.value.filterNot { it.id == deviceId }
        persistAndEmit(updated)
        return Result.success(Unit)
    }

    override suspend fun loadDemoSwitches(): Result<Int> = mutex.withLock {
        val now = Timestamp(Date())
        val current = devicesFlow.value
        val existingIds = current.map { it.id }.toSet()
        val samples = listOf(
            SmartDevice(
                id = "SW-1042",
                userId = VISITOR_USER_ID,
                deviceCode = "SW-1042",
                claimCode = "V1S1T1",
                name = "Main Ceiling Light",
                room = "Living Room",
                category = DeviceCategory.LIGHT.name,
                powerOn = true,
                online = true,
                wattage = 24L,
                claimedAt = now,
                updatedAt = now
            ),
            SmartDevice(
                id = "SW-2088",
                userId = VISITOR_USER_ID,
                deviceCode = "SW-2088",
                claimCode = "V1S1T2",
                name = "Ceiling Fan",
                room = "Bedroom",
                category = DeviceCategory.FAN.name,
                powerOn = true,
                online = true,
                wattage = 60L,
                claimedAt = now,
                updatedAt = now
            ),
            SmartDevice(
                id = "SW-3095",
                userId = VISITOR_USER_ID,
                deviceCode = "SW-3095",
                claimCode = "V1S1T3",
                name = "Split AC Unit",
                room = "Drawing Room",
                category = DeviceCategory.AC.name,
                powerOn = false,
                online = true,
                wattage = 1400L,
                claimedAt = now,
                updatedAt = now
            )
        ).filter { it.id !in existingIds }

        if (samples.isNotEmpty()) {
            persistAndEmit(current + samples)
        }
        return Result.success(samples.size)
    }

    private fun persistAndEmit(devices: List<SmartDevice>) {
        val jsonArray = JSONArray()
        devices.forEach { d ->
            val obj = JSONObject().apply {
                put("id", d.id)
                put("userId", d.userId)
                put("deviceCode", d.deviceCode)
                put("claimCode", d.claimCode)
                put("name", d.name)
                put("room", d.room)
                put("category", d.category)
                put("powerOn", d.powerOn)
                put("online", d.online)
                put("wattage", d.wattage)
                put("claimedAtMillis", (d.claimedAt ?: Timestamp.now()).toDate().time)
                put("updatedAtMillis", (d.updatedAt ?: Timestamp.now()).toDate().time)
            }
            jsonArray.put(obj)
        }
        prefs.edit().putString(KEY_DEVICES_JSON, jsonArray.toString()).apply()
        devicesFlow.value = devices
    }

    private fun loadDevicesFromPrefs(): List<SmartDevice> {
        val raw = prefs.getString(KEY_DEVICES_JSON, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val claimedMillis = obj.optLong("claimedAtMillis", System.currentTimeMillis())
                    val updatedMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                    add(
                        SmartDevice(
                            id = obj.getString("id"),
                            userId = obj.optString("userId", VISITOR_USER_ID),
                            deviceCode = obj.getString("deviceCode"),
                            claimCode = obj.getString("claimCode"),
                            name = obj.getString("name"),
                            room = obj.optString("room", "Living Room"),
                            category = obj.optString("category", DeviceCategory.LIGHT.name),
                            powerOn = obj.optBoolean("powerOn", false),
                            online = obj.optBoolean("online", true),
                            wattage = obj.optLong("wattage", 18L),
                            claimedAt = Timestamp(Date(claimedMillis)),
                            updatedAt = Timestamp(Date(updatedMillis))
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val VISITOR_USER_ID = "visitor_local"
        private const val PREFS_NAME = "visitor_smart_switches"
        private const val KEY_DEVICES_JSON = "devices_json"
        private val DEVICE_ID_REGEX = Regex("^[A-Z0-9_\\-]+$")
        private val CLAIM_CODE_REGEX = Regex("^[A-Z0-9]{6}$")
    }
}
