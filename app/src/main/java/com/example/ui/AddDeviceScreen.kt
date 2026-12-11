package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.DeviceCategory
import com.example.ui.components.PRESET_ROOMS
import com.example.ui.components.categoryIcon
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddDeviceScreen(
    viewModel: SmartSwitchViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val claimState by viewModel.claimState.collectAsStateWithLifecycle()

    var deviceId by remember { mutableStateOf("") }
    var claimCode by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("") }
    var room by remember { mutableStateOf(PRESET_ROOMS.first()) }
    var category by remember { mutableStateOf(DeviceCategory.LIGHT) }
    var wattageSlider by remember { mutableFloatStateOf(DeviceCategory.LIGHT.defaultWattage.toFloat()) }

    var deviceIdError by remember { mutableStateOf<String?>(null) }
    var claimCodeError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { viewModel.resetClaimState() }
    }

    fun submitClaim() {
        val cleanId = deviceId.trim().uppercase()
        val cleanCode = claimCode.trim().uppercase()

        deviceIdError = when {
            cleanId.length < 6 -> "Enter full Device ID from sticker (min 6 characters)"
            !cleanId.matches(Regex("^[A-Z0-9_\\-]+$")) -> "Use only letters, numbers, - or _"
            else -> null
        }
        claimCodeError = when {
            cleanCode.length != 6 -> "Claim Code must be exactly 6 characters"
            !cleanCode.matches(Regex("^[A-Z0-9]{6}$")) -> "Use only letters and numbers (A-Z, 0-9)"
            else -> null
        }

        if (deviceIdError != null || claimCodeError != null) return

        viewModel.claimDevice(
            deviceCode = cleanId,
            claimCode = cleanCode,
            deviceName = deviceName,
            room = room,
            category = category,
            wattage = wattageSlider.roundToLong(),
            onSuccess = { onNavigateBack() }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.add_device_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_device_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Router,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (viewModel.isVisitMode) {
                                    "Pair Switch in Visit Mode"
                                } else {
                                    "Pair Hardware Sticker"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (viewModel.isVisitMode) {
                                    "Switches added in Visit Mode are saved locally on your device so you can test and control everything without signing in."
                                } else {
                                    "Make sure your SmartSwitch is plugged in, powered ON, and connected to Wi-Fi before claiming."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HARDWARE CREDENTIALS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    OutlinedButton(
                        onClick = {
                            val suffix = (1000..9999).random().toString()
                            val pool = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                            val randomClaim = (1..6).map { pool.random() }.joinToString("")
                            deviceId = "SW-$suffix"
                            claimCode = randomClaim
                            if (deviceName.isBlank()) deviceName = "Switch $suffix"
                            deviceIdError = null
                            claimCodeError = null
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fill_sample_sticker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sample Sticker", style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedTextField(
                    value = deviceId,
                    onValueChange = { input ->
                        deviceId = input.uppercase().filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(32)
                        deviceIdError = null
                    },
                    label = { Text("Device ID (Serial)") },
                    placeholder = { Text("e.g. SW-8842A1") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.QrCode2, contentDescription = null)
                    },
                    supportingText = {
                        Text(deviceIdError ?: "Printed on the sticker or box of your smart switch")
                    },
                    isError = deviceIdError != null,
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_device_id")
                )

                OutlinedTextField(
                    value = claimCode,
                    onValueChange = { input ->
                        claimCode = input.uppercase().filter { it.isLetterOrDigit() }.take(6)
                        claimCodeError = null
                    },
                    label = { Text("Claim Code (6 characters)") },
                    placeholder = { Text("e.g. K9X4M2") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Key, contentDescription = null)
                    },
                    trailingIcon = {
                        Text(
                            text = "${claimCode.length}/6",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (claimCode.length == 6) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    },
                    supportingText = {
                        Text(claimCodeError ?: "6-character security code next to the QR / serial sticker")
                    },
                    isError = claimCodeError != null,
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_claim_code")
                )

                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it.take(40) },
                    label = { Text("Device Name (Optional)") },
                    placeholder = {
                        val fallback = if (deviceId.length >= 4) "Switch ${deviceId.takeLast(4)}" else "Drawing Room Switch"
                        Text("e.g. $fallback")
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_device_name")
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ROOM ASSIGNMENT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PRESET_ROOMS.forEach { preset ->
                            FilterChip(
                                selected = room == preset,
                                onClick = { room = preset },
                                label = { Text(preset) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it.take(30) },
                        label = { Text("Room Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_room_name")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "LOAD CATEGORY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeviceCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = {
                                    category = cat
                                    wattageSlider = cat.defaultWattage.toFloat()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = categoryIcon(cat),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Connected Load Rating",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "${wattageSlider.roundToLong()} W",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = wattageSlider,
                            onValueChange = { wattageSlider = it },
                            valueRange = 5f..2500f
                        )
                    }
                }

                AnimatedVisibility(visible = claimState.statusText != null || claimState.errorText != null) {
                    val isError = claimState.errorText != null
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = claimState.errorText ?: claimState.statusText.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                Button(
                    onClick = { submitClaim() },
                    enabled = !claimState.isSubmitting,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("claim_device_button")
                ) {
                    if (claimState.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (viewModel.isVisitMode) "Adding Switch..." else "Claiming on Cloud...",
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.claim_device_cta),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
