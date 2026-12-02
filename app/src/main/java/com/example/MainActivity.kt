package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.WindroidViewModel
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VirtualMachineScreen
import com.example.ui.screens.WindowsDisplayScreen
import com.example.ui.theme.WindroidTheme
import kotlinx.coroutines.launch

enum class WindroidDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("dashboard", "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    VM("vm", "VM", Icons.Filled.Computer, Icons.Outlined.Computer, "nav_vm"),
    DISPLAY("display", "Display", Icons.Filled.Monitor, Icons.Outlined.Monitor, "nav_display"),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
    DIAGNOSTICS("diagnostics", "Diagnostics", Icons.Filled.BugReport, Icons.Outlined.BugReport, "nav_diagnostics")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: WindroidViewModel = viewModel(
                factory = WindroidViewModel.Factory(application)
            )
            WindroidCompanionApp(viewModel = viewModel)
        }
    }
}

@Composable
fun WindroidCompanionApp(viewModel: WindroidViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: WindroidDestination.DASHBOARD.route
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val isoPickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    )
                }
            }
        }
    ) { uri ->
        viewModel.onIsoSelected(uri)
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    WindroidTheme(themeMode = state.settings.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 720.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar {
                            WindroidDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            WindroidDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = WindroidDestination.DASHBOARD.route
                        ) {
                            composable(WindroidDestination.DASHBOARD.route) {
                                DashboardScreen(
                                    state = state,
                                    isWideScreen = useNavigationRail,
                                    onStartVm = {
                                        viewModel.startVm()
                                        navigateTo(WindroidDestination.VM.route)
                                    },
                                    onOpenVmControls = { navigateTo(WindroidDestination.VM.route) },
                                    onOpenSettings = { navigateTo(WindroidDestination.SETTINGS.route) },
                                    onOpenDiagnostics = { navigateTo(WindroidDestination.DIAGNOSTICS.route) },
                                    onRefreshTelemetry = {
                                        viewModel.refreshHostTelemetry()
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Host telemetry refreshed.")
                                        }
                                    }
                                )
                            }

                            composable(WindroidDestination.VM.route) {
                                VirtualMachineScreen(
                                    state = state,
                                    onPickIso = {
                                        isoPickerLauncher.launch(
                                            arrayOf(
                                                "application/x-iso9660-image",
                                                "application/octet-stream",
                                                "*/*"
                                            )
                                        )
                                    },
                                    onClearIso = viewModel::clearSelectedIso,
                                    onStartVm = viewModel::startVm,
                                    onPauseVm = viewModel::pauseVm,
                                    onResumeVm = viewModel::resumeVm,
                                    onRestartVm = viewModel::restartVm,
                                    onShutdownVm = { viewModel.shutdownVm(force = true) },
                                    onBootPriorityChange = viewModel::updateBootPriority
                                )
                            }

                            composable(WindroidDestination.DISPLAY.route) {
                                WindowsDisplayScreen(
                                    state = state,
                                    onToggleTouchMode = viewModel::updateTouchInputMode,
                                    onToggleFunctionKeys = viewModel::updateShowFunctionKeys,
                                    onToggleModifier = viewModel::toggleModifier,
                                    onSendKey = viewModel::dispatchVirtualKey,
                                    onSendCtrlAltDel = viewModel::sendCtrlAltDel,
                                    onPointerEvent = viewModel::dispatchPointer,
                                    onOpenVmSetup = { navigateTo(WindroidDestination.VM.route) }
                                )
                            }

                            composable(WindroidDestination.SETTINGS.route) {
                                SettingsScreen(
                                    state = state,
                                    onThemeChange = viewModel::updateThemeMode,
                                    onRamChange = viewModel::updateRamMb,
                                    onCpuCoresChange = viewModel::updateCpuCores,
                                    onDiskSizeChange = viewModel::updateDiskSizeGb,
                                    onResolutionChange = viewModel::updateResolution,
                                    onScalingChange = viewModel::updateScreenScaling,
                                    onShowFunctionKeysChange = viewModel::updateShowFunctionKeys,
                                    onStickyModifiersChange = viewModel::updateStickyModifiers,
                                    onKeyboardHapticsChange = viewModel::updateKeyboardHaptics,
                                    onTouchInputModeChange = viewModel::updateTouchInputMode,
                                    onTapToClickChange = viewModel::updateTapToClick,
                                    onPointerSensitivityChange = viewModel::updatePointerSensitivity,
                                    onBootPriorityChange = viewModel::updateBootPriority,
                                    onResetDefaults = {
                                        viewModel.resetSettingsToDefaults()
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Settings reset to safe defaults.")
                                        }
                                    }
                                )
                            }

                            composable(WindroidDestination.DIAGNOSTICS.route) {
                                DiagnosticsScreen(
                                    state = state,
                                    onSelectLogFilter = viewModel::setLogFilter,
                                    onCopyReport = {
                                        val report = viewModel.buildSanitizedDiagnosticReport()
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(
                                            ClipData.newPlainText("WINDROID-11 Diagnostic Report", report)
                                        )
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Diagnostic report copied to clipboard.")
                                        }
                                    },
                                    onClearLogs = viewModel::clearLogs
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
