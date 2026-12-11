package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.AuthScreen
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.SmartSwitchRepository
import com.example.data.VisitorSwitchRepository
import com.example.ui.AddDeviceScreen
import com.example.ui.DashboardScreen
import com.example.ui.DeviceDetailScreen
import com.example.ui.SmartSwitchViewModel
import com.example.ui.theme.SmartSwitchTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_DASHBOARD = "dashboard"
private const val ROUTE_ADD_DEVICE = "add_device"
private const val ROUTE_DEVICE_DETAIL = "device_detail/{deviceId}"
private const val PREFS_APP_MODE = "smart_switch_mode_prefs"
private const val KEY_VISIT_MODE = "visit_mode_enabled"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmartSwitchTheme {
                SmartSwitchApp()
            }
        }
    }
}

@Composable
fun SmartSwitchApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val modePrefs = remember(context) {
        context.applicationContext.getSharedPreferences(PREFS_APP_MODE, Context.MODE_PRIVATE)
    }
    var isVisitMode by remember {
        mutableStateOf(modePrefs.getBoolean(KEY_VISIT_MODE, false))
    }

    LaunchedEffect(isVisitMode) {
        if (!isVisitMode) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    when {
        user != null -> {
            key(user.uid) {
                SmartSwitchFlow(
                    currentUserId = user.uid,
                    userDisplayName = user.displayName ?: user.email.orEmpty(),
                    isVisitMode = false,
                    onSignOut = {
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope
                        )
                    }
                )
            }
        }

        isVisitMode -> {
            key(VisitorSwitchRepository.VISITOR_USER_ID) {
                SmartSwitchFlow(
                    currentUserId = VisitorSwitchRepository.VISITOR_USER_ID,
                    userDisplayName = context.getString(R.string.visit_mode_badge),
                    isVisitMode = true,
                    onSignOut = {
                        modePrefs.edit().putBoolean(KEY_VISIT_MODE, false).apply()
                        isVisitMode = false
                    }
                )
            }
        }

        else -> {
            AuthScreen(
                onAuthSuccess = {
                    modePrefs.edit().putBoolean(KEY_VISIT_MODE, false).apply()
                    isVisitMode = false
                },
                onVisitModeClick = {
                    modePrefs.edit().putBoolean(KEY_VISIT_MODE, true).apply()
                    isVisitMode = true
                }
            )
        }
    }
}

@Composable
private fun SmartSwitchFlow(
    currentUserId: String,
    userDisplayName: String,
    isVisitMode: Boolean,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val viewModel: SmartSwitchViewModel = viewModel(
        key = "$currentUserId:$isVisitMode",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repository = if (isVisitMode) {
                    VisitorSwitchRepository(app)
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    SmartSwitchRepository(db)
                }
                SmartSwitchViewModel(
                    repository = repository,
                    currentUserId = currentUserId,
                    isVisitMode = isVisitMode
                )
            }
        }
    )

    NavHost(
        navController = navController,
        startDestination = ROUTE_DASHBOARD
    ) {
        composable(ROUTE_DASHBOARD) {
            DashboardScreen(
                viewModel = viewModel,
                userDisplayName = userDisplayName,
                onAddDeviceClick = { navController.navigate(ROUTE_ADD_DEVICE) },
                onDeviceClick = { device ->
                    navController.navigate("device_detail/${device.id}")
                },
                onSignOutClick = onSignOut
            )
        }

        composable(ROUTE_ADD_DEVICE) {
            AddDeviceScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = ROUTE_DEVICE_DETAIL,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType })
        ) { backStackEntry ->
            val deviceId = backStackEntry.arguments?.getString("deviceId").orEmpty()
            DeviceDetailScreen(
                deviceId = deviceId,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
