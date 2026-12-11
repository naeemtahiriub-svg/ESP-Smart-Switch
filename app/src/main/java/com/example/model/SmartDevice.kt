package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class DeviceCategory(
    val label: String,
    val defaultWattage: Long
) {
    LIGHT("Light", 18L),
    FAN("Fan", 55L),
    OUTLET("Outlet", 150L),
    AC("AC Unit", 1400L),
    APPLIANCE("Appliance", 450L);

    companion object {
        fun fromRaw(raw: String?): DeviceCategory {
            return entries.firstOrNull { it.name == raw } ?: LIGHT
        }
    }
}

@Keep
@IgnoreExtraProperties
data class SmartDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceCode: String = "",
    val claimCode: String = "",
    val name: String = "",
    val room: String = "Living Room",
    val category: String = DeviceCategory.LIGHT.name,
    val powerOn: Boolean = false,
    val online: Boolean = true,
    val wattage: Long = 18L,
    @ServerTimestamp val claimedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): DeviceCategory = DeviceCategory.fromRaw(category)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
