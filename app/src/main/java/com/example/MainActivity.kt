package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.WindroidViewModel
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VirtualMachineScreen
import com.example.ui.screens.WindowsDisplayScreen
import com.example.ui.theme.LocalWindroidColors
import com.example.ui.theme.WindroidTheme
import kotlinx.coroutines.launch

enum class WindroidDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("dashboard", "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    VM("vm", "VM", Icons.Filled.Computer, Icons.Outlined.Computer, "nav_vm"),
    DISPLAY("display", "Display", Icons.Filled.Monitor, Icons.Outlined.Monitor, "nav_display"),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
    DIAGNOSTICS("diagnostics", "Logs", Icons.Filled.BugReport, Icons.Outlined.BugReport, "nav_diagnostics")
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

    val isoFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocumentTree() {
            override fun createIntent(context: Context, input: Uri?): Intent {
                return super.createIntent(context, input).apply {
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                    )
                }
            }
        }
    ) { treeUri ->
        viewModel.onIsoFolderSelected(treeUri)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (treeUri != null) "Scanned selected folder for Windows ISO images."
                else "Folder selection cancelled."
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshNotificationPermission(justRequested = true)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Notification alerts enabled."
                else "Notification permission denied. You can enable it anytime in Settings."
            )
        }
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshNotificationPermission(justRequested = true)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !state.notificationPermissionGranted
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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

            Box(modifier = Modifier.fillMaxSize()) {
                LiquidGlassBackdrop()

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useNavigationRail) {
                            LiquidGlassBottomDock(
                                currentRoute = currentRoute,
                                onSelect = ::navigateTo
                            )
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(innerPadding)
                    ) {
                        if (useNavigationRail) {
                            LiquidGlassSideRail(
                                currentRoute = currentRoute,
                                onSelect = ::navigateTo,
                                modifier = Modifier
                                    .navigationBarsPadding()
                                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                            )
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
                                        },
                                        onRequestNotificationPermission = requestNotificationPermission,
                                        onGrantIsoFolder = { isoFolderPickerLauncher.launch(null) },
                                        onRescanIsoFolder = viewModel::rescanIsoFolder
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
                                        onGrantIsoFolder = { isoFolderPickerLauncher.launch(null) },
                                        onRescanIsoFolder = viewModel::rescanIsoFolder,
                                        onSelectDiscoveredIso = viewModel::selectDiscoveredIso,
                                        onDownloadFirmware = { viewModel.downloadOfflineFirmware(autoTriggered = false) },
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
                                        onNotificationsEnabledChange = viewModel::updateNotificationsEnabled,
                                        onAutoScanIsoChange = viewModel::updateAutoScanIso,
                                        onRequestNotificationPermission = requestNotificationPermission,
                                        onGrantIsoFolder = { isoFolderPickerLauncher.launch(null) },
                                        onRescanIsoFolder = viewModel::rescanIsoFolder,
                                        onClearIsoFolder = viewModel::clearIsoFolder,
                                        onSendTestNotification = {
                                            viewModel.sendTestNotificationAlert()
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Test notification triggered.")
                                            }
                                        },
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
}

@Composable
private fun LiquidGlassBottomDock(
    currentRoute: String,
    onSelect: (String) -> Unit
) {
    val semantic = LocalWindroidColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(28.dp),
            color = semantic.cardElevated,
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(listOf(semantic.glassRimTopLeft, semantic.glassRimBottomRight))
            ),
            shadowElevation = 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(semantic.glassSheenTop, semantic.glassSheenBottom))
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WindroidDestination.entries.forEach { dest ->
                    val selected = currentRoute == dest.route
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = spring(),
                        label = "dock_pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = spring(),
                        label = "dock_tint"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(20.dp))
                            .background(pillColor)
                            .clickable { onSelect(dest.route) }
                            .padding(vertical = 7.dp, horizontal = 4.dp)
                            .testTag(dest.testTag),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                            contentDescription = dest.label,
                            tint = contentColor,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassSideRail(
    currentRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    Surface(
        modifier = modifier.fillMaxHeight(),
        shape = RoundedCornerShape(28.dp),
        color = semantic.cardElevated,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(semantic.glassRimTopLeft, semantic.glassRimBottomRight))
        ),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(listOf(semantic.glassSheenTop, semantic.glassSheenBottom))
                )
                .padding(horizontal = 10.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            WindroidDestination.entries.forEach { dest ->
                val selected = currentRoute == dest.route
                val pillColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = spring(),
                    label = "rail_pill"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(),
                    label = "rail_tint"
                )

                Column(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(18.dp))
                        .background(pillColor)
                        .clickable { onSelect(dest.route) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag(dest.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
