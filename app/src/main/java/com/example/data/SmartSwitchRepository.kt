package com.example.data

import android.content.Context
import com.example.R
import com.example.model.DeviceCategory
import com.example.model.SmartDevice
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SmartSwitchRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : DeviceRepository {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before managing switches.")
    }

    override fun observeDevices(userId: String): Flow<List<SmartDevice>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/devices"
        emitAll(
            db.collection("users").document(userId).collection("devices")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SmartDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun claimDevice(
        rawDeviceCode: String,
        rawClaimCode: String,
        rawName: String,
        rawRoom: String,
        category: DeviceCategory,
        wattage: Long
    ): Result<String> {
        val normalizedDeviceId = rawDeviceCode.trim().uppercase()
        val normalizedClaimCode = rawClaimCode.trim().uppercase()
        var targetPath = "devices/$normalizedDeviceId"

        return try {
            val uid = requireUserId()
            require(normalizedDeviceId.length in 6..32 && DEVICE_ID_REGEX.matches(normalizedDeviceId)) {
                "Device ID must be 6-32 characters (letters, numbers, - or _)."
            }
            require(normalizedClaimCode.length == 6 && CLAIM_CODE_REGEX.matches(normalizedClaimCode)) {
                "Claim Code must be exactly 6 letters or numbers."
            }

            val resolvedName = rawName.trim()
                .ifEmpty { "Switch ${normalizedDeviceId.takeLast(4)}" }
                .take(40)
            val resolvedRoom = rawRoom.trim()
                .ifEmpty { "Living Room" }
                .take(30)
            val safeWattage = wattage.coerceIn(0L, 5000L)

            val hardwareRef = db.collection("devices").document(normalizedDeviceId)
            val userDeviceRef = db.collection("users").document(uid)
                .collection("devices").document(normalizedDeviceId)
            targetPath = userDeviceRef.path

            val batch = db.batch()
            batch.set(
                hardwareRef,
                mapOf(
                    "ownerId" to uid,
                    "deviceCode" to normalizedDeviceId,
                    "claimCode" to normalizedClaimCode,
                    "powerOn" to false,
                    "online" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                userDeviceRef,
                mapOf(
                    "userId" to uid,
                    "deviceCode" to normalizedDeviceId,
                    "claimCode" to normalizedClaimCode,
                    "name" to resolvedName,
                    "room" to resolvedRoom,
                    "category" to category.name,
                    "powerOn" to false,
                    "online" to true,
                    "wattage" to safeWattage,
                    "claimedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(resolvedName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, targetPath)
            val friendly = when {
                e is FirebaseFirestoreException &&
                    (e.code == FirebaseFirestoreException.Code.ALREADY_EXISTS ||
                        e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) ->
                    "Claim failed: this Device ID may already be claimed by another account or the Claim Code format is invalid."
                else -> e.localizedMessage ?: "Failed to claim device. Check Wi-Fi and try again."
            }
            Result.failure(IllegalStateException(friendly, e))
        }
    }

    override suspend fun toggleDevicePower(deviceId: String, powerOn: Boolean): Result<Unit> {
        var targetPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/devices/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.length in 6..64) { "Invalid Device ID" }

            val hardwareRef = db.collection("devices").document(deviceId)
            val userDeviceRef = db.collection("users").document(uid).collection("devices").document(deviceId)
            targetPath = userDeviceRef.path

            val batch = db.batch()
            batch.update(
                hardwareRef,
                mapOf(
                    "powerOn" to powerOn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userDeviceRef,
                mapOf(
                    "powerOn" to powerOn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetPath)
            Result.failure(e)
        }
    }

    override suspend fun toggleMultipleDevices(devices: List<SmartDevice>, powerOn: Boolean): Result<Unit> {
        val onlineTargets = devices.filter { it.online && it.powerOn != powerOn }
        if (onlineTargets.isEmpty()) return Result.success(Unit)

        var targetPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/devices"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            onlineTargets.take(200).forEach { device ->
                val hardwareRef = db.collection("devices").document(device.id)
                val userDeviceRef = db.collection("users").document(uid)
                    .collection("devices").document(device.id)
                targetPath = userDeviceRef.path
                batch.update(
                    hardwareRef,
                    mapOf("powerOn" to powerOn, "updatedAt" to FieldValue.serverTimestamp())
                )
                batch.update(
                    userDeviceRef,
                    mapOf("powerOn" to powerOn, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetPath)
            Result.failure(e)
        }
    }

    override suspend fun updateDeviceDetails(
        deviceId: String,
        rawName: String,
        rawRoom: String,
        category: DeviceCategory,
        wattage: Long
    ): Result<Unit> {
        var targetPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val cleanName = rawName.trim()
            val cleanRoom = rawRoom.trim()
            require(cleanName.length in 1..40) { "Device name must be 1-40 characters." }
            require(cleanRoom.length in 1..30) { "Room name must be 1-30 characters." }
            val safeWattage = wattage.coerceIn(0L, 5000L)

            val userDeviceRef = db.collection("users").document(uid)
                .collection("devices").document(deviceId)
            targetPath = userDeviceRef.path

            userDeviceRef.update(
                mapOf(
                    "name" to cleanName,
                    "room" to cleanRoom,
                    "category" to category.name,
                    "wattage" to safeWattage,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetPath)
            Result.failure(e)
        }
    }

    override suspend fun updateOnlineStatus(deviceId: String, online: Boolean): Result<Unit> {
        var targetPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val hardwareRef = db.collection("devices").document(deviceId)
            val userDeviceRef = db.collection("users").document(uid).collection("devices").document(deviceId)
            targetPath = userDeviceRef.path

            val batch = db.batch()
            batch.update(
                hardwareRef,
                mapOf("online" to online, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                userDeviceRef,
                mapOf("online" to online, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetPath)
            Result.failure(e)
        }
    }

    override suspend fun unclaimDevice(deviceId: String): Result<Unit> {
        var targetPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/devices/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.isNotBlank()) { "Device ID must not be blank" }

            val hardwareRef = db.collection("devices").document(deviceId)
            val userDeviceRef = db.collection("users").document(uid).collection("devices").document(deviceId)
            targetPath = userDeviceRef.path

            val batch = db.batch()
            batch.delete(userDeviceRef)
            batch.delete(hardwareRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, targetPath)
            Result.failure(e)
        }
    }

    companion object {
        private val DEVICE_ID_REGEX = Regex("^[A-Z0-9_\\-]+$")
        private val CLAIM_CODE_REGEX = Regex("^[A-Z0-9]{6}$")
    }
}
