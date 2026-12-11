package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Toys
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.DeviceCategory
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

fun categoryIcon(category: DeviceCategory): ImageVector {
    return when (category) {
        DeviceCategory.LIGHT -> Icons.Rounded.Lightbulb
        DeviceCategory.FAN -> Icons.Rounded.Toys
        DeviceCategory.OUTLET -> Icons.Rounded.Power
        DeviceCategory.AC -> Icons.Rounded.AcUnit
        DeviceCategory.APPLIANCE -> Icons.Rounded.ElectricalServices
    }
}

fun formatTimestamp(timestamp: Timestamp?): String {
    val safeDate = (timestamp ?: Timestamp.now()).toDate()
    val formatter = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
    return formatter.format(safeDate)
}

val PRESET_ROOMS = listOf("Drawing Room", "Living Room", "Bedroom", "Kitchen", "Office", "Hallway")
