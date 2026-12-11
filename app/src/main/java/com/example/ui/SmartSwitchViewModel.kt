package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceRepository
import com.example.model.DeviceCategory
import com.example.model.SmartDevice
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ClaimStatusState(
    val isSubmitting: Boolean = false,
    val statusText: String? = null,
    val errorText: String? = null
)

class SmartSwitchViewModel(
    private val repository: DeviceRepository,
    private val currentUserId: String,
    val isVisitMode: Boolean = false
) : ViewModel() {

    val devicesState: StateFlow<UiState<List<SmartDevice>>> = repository.observeDevices(currentUserId)
        .map<List<SmartDevice>, UiState<List<SmartDevice>>> { devices -> UiState.Success(devices) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing smart switches", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to sync your switches."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _selectedRoom = MutableStateFlow<String?>(null)
    val selectedRoom: StateFlow<String?> = _selectedRoom.asStateFlow()

    private val _claimState = MutableStateFlow(ClaimStatusState())
    val claimState: StateFlow<ClaimStatusState> = _claimState.asStateFlow()

    private val _busyDeviceIds = MutableStateFlow<Set<String>>(emptySet())
    val busyDeviceIds: StateFlow<Set<String>> = _busyDeviceIds.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun selectRoom(room: String?) {
        _selectedRoom.value = room
    }

    fun resetClaimState() {
        _claimState.value = ClaimStatusState()
    }

    fun claimDevice(
        deviceCode: String,
        claimCode: String,
        deviceName: String,
        room: String,
        category: DeviceCategory,
        wattage: Long,
        onSuccess: (String) -> Unit
    ) {
        viewModelScope.launch {
            _claimState.value = ClaimStatusState(
                isSubmitting = true,
                statusText = if (isVisitMode) {
                    "Pairing switch locally in Visit Mode..."
                } else {
                    "Claiming switch on cloud... (device must be powered ON and connected to Wi-Fi)"
                },
                errorText = null
            )
            val result = repository.claimDevice(
                rawDeviceCode = deviceCode,
                rawClaimCode = claimCode,
                rawName = deviceName,
                rawRoom = room,
                category = category,
                wattage = wattage
            )
            result.onSuccess { claimedName ->
                _claimState.value = ClaimStatusState(
                    isSubmitting = false,
                    statusText = "Device added: $claimedName",
                    errorText = null
                )
                _events.tryEmit("Switch claimed: $claimedName")
                onSuccess(claimedName)
            }.onFailure { err ->
                _claimState.value = ClaimStatusState(
                    isSubmitting = false,
                    statusText = null,
                    errorText = err.message ?: "Claim failed. Verify Device ID and 6-character Claim Code."
                )
            }
        }
    }

    fun toggleDevicePower(device: SmartDevice) {
        if (!device.online) {
            _events.tryEmit("${device.name} is offline. Reconnect Wi-Fi first.")
            return
        }
        viewModelScope.launch {
            _busyDeviceIds.value = _busyDeviceIds.value + device.id
            val result = repository.toggleDevicePower(device.id, !device.powerOn)
            _busyDeviceIds.value = _busyDeviceIds.value - device.id
            result.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not toggle ${device.name}")
            }
        }
    }

    fun toggleAllDevices(devices: List<SmartDevice>, powerOn: Boolean) {
        viewModelScope.launch {
            val result = repository.toggleMultipleDevices(devices, powerOn)
            result.onSuccess {
                val label = if (powerOn) "All online switches turned ON" else "All online switches turned OFF"
                _events.tryEmit(label)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Failed to update switches")
            }
        }
    }

    fun updateDeviceDetails(
        deviceId: String,
        name: String,
        room: String,
        category: DeviceCategory,
        wattage: Long,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _busyDeviceIds.value = _busyDeviceIds.value + deviceId
            val result = repository.updateDeviceDetails(deviceId, name, room, category, wattage)
            _busyDeviceIds.value = _busyDeviceIds.value - deviceId
            result.onSuccess {
                _events.tryEmit("Saved changes to $name")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not update switch")
            }
        }
    }

    fun toggleOnlineStatus(device: SmartDevice) {
        viewModelScope.launch {
            _busyDeviceIds.value = _busyDeviceIds.value + device.id
            val result = repository.updateOnlineStatus(device.id, !device.online)
            _busyDeviceIds.value = _busyDeviceIds.value - device.id
            result.onSuccess {
                _events.tryEmit(if (!device.online) "${device.name} is now Online" else "${device.name} marked Offline")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not update connectivity state")
            }
        }
    }

    fun unclaimDevice(device: SmartDevice, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _busyDeviceIds.value = _busyDeviceIds.value + device.id
            val result = repository.unclaimDevice(device.id)
            _busyDeviceIds.value = _busyDeviceIds.value - device.id
            result.onSuccess {
                _events.tryEmit("Unclaimed ${device.name}")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not remove ${device.name}")
            }
        }
    }

    fun loadDemoSwitches() {
        if (!isVisitMode) return
        viewModelScope.launch {
            val result = repository.loadDemoSwitches()
            result.onSuccess { addedCount ->
                if (addedCount > 0) {
                    _events.tryEmit("Loaded $addedCount demo switches in Visit Mode")
                }
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not load demo switches")
            }
        }
    }

    private companion object {
        const val TAG = "SmartSwitchVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
