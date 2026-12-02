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
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.HostSystemInspector
import com.example.data.remote.OnlineUpdatesRepository
import com.example.engine.AndroidQemuEngineBridge
import com.example.engine.FirmwareDownloadManager
import com.example.ui.OnlineUpdatesViewModel
import com.example.ui.WindroidViewModel
import com.example.ui.components.FluentCard
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassIndeterminateBar
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.formatBytesHuman
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.OnlineUpdatesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VirtualMachineScreen
import com.example.ui.screens.WindowsDisplayScreen
import com.example.ui.screens.signOutFromWindroid
import com.example.ui.theme.LocalWindroidColors
import com.example.ui.theme.WindroidTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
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
    UPDATES("updates", "Updates", Icons.Filled.SystemUpdate, Icons.Outlined.SystemUpdate, "nav_updates"),
    DISPLAY("display", "Display", Icons.Filled.Monitor, Icons.Outlined.Monitor, "nav_display"),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
    DIAGNOSTICS("diagnostics", "Logs", Icons.Filled.BugReport, Icons.Outlined.BugReport, "nav_diagnostics")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppNavigation()
        }
    }
}

@Composable
fun AppNavigation() {
    val auth = remember { Firebase.auth }
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("windroid_prefs", Context.MODE_PRIVATE)
    }
    var skipSignIn by remember {
        mutableStateOf(prefs.getBoolean("skip_sign_in", false))
    }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    WindroidTheme {
        val user = currentUser
        if (user == null && !skipSignIn) {
            AuthScreen(
                onAuthSuccess = {
                    prefs.edit().putBoolean("skip_sign_in", false).apply()
                    skipSignIn = false
                    currentUser = auth.currentUser
                },
                onSkipSignIn = {
                    prefs.edit().putBoolean("skip_sign_in", true).apply()
                    skipSignIn = true
                }
            )
        } else if (user != null) {
            key(user.uid) {
                AuthenticatedWindroidShell(user = user)
            }
        } else {
            GuestWindroidShell(
                onSwitchToSignIn = {
                    prefs.edit().putBoolean("skip_sign_in", false).apply()
                    skipSignIn = false
                }
            )
        }
    }
}

@Composable
private fun GuestWindroidShell(onSwitchToSignIn: () -> Unit) {
    val context = LocalContext.current
    val application = context.applicationContext as android.app.Application
    val windroidViewModel: WindroidViewModel = viewModel(
        factory = WindroidViewModel.Factory(application)
    )

    WindroidCompanionApp(
        viewModel = windroidViewModel,
        updatesViewModel = null,
        isGuestMode = true,
        onSwitchToSignIn = onSwitchToSignIn
    )
}

@Composable
private fun AuthenticatedWindroidShell(user: FirebaseUser) {
    val context = LocalContext.current
    val application = context.applicationContext as android.app.Application
    val uid = user.uid

    val windroidViewModel: WindroidViewModel = viewModel(
        factory = WindroidViewModel.Factory(application)
    )

    val updatesViewModel: OnlineUpdatesViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                OnlineUpdatesViewModel(
                    repository = OnlineUpdatesRepository(db, Firebase.auth),
                    firmwareDownloader = FirmwareDownloadManager(app),
                    hostInspector = HostSystemInspector(app),
                    engineBridge = AndroidQemuEngineBridge(app),
                    currentUserId = uid,
                    currentUserEmail = user.email,
                    isEmailVerified = user.isEmailVerified,
                    displayName = user.displayName
                )
            }
        }
    )

    WindroidCompanionApp(
        viewModel = windroidViewModel,
        updatesViewModel = updatesViewModel
    )
}

@Composable
fun WindroidCompanionApp(
    viewModel: WindroidViewModel,
    updatesViewModel: OnlineUpdatesViewModel? = null,
    isGuestMode: Boolean = false,
    onSwitchToSignIn: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updatesState by updatesViewModel?.updatesState?.collectAsStateWithLifecycle()
        ?: remember { androidx.compose.runtime.mutableStateOf(com.example.data.remote.CloudUiState.Success(emptyList())) }
    val userSyncState by updatesViewModel?.userSyncState?.collectAsStateWithLifecycle()
        ?: remember { androidx.compose.runtime.mutableStateOf(com.example.data.remote.CloudUiState.Success(null)) }
    val downloadLogsState by updatesViewModel?.downloadLogsState?.collectAsStateWithLifecycle()
        ?: remember { androidx.compose.runtime.mutableStateOf(com.example.data.remote.CloudUiState.Success(emptyList())) }
    val onlineActionState by updatesViewModel?.actionState?.collectAsStateWithLifecycle()
        ?: remember { androidx.compose.runtime.mutableStateOf(com.example.ui.OnlineDownloadUiState()) }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: WindroidDestination.DASHBOARD.route
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    LaunchedEffect(onlineActionState.lastCompletedMessage) {
        if (onlineActionState.lastCompletedMessage != null) {
            viewModel.refreshHostTelemetry()
        }
    }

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

                        Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                            // Global animated Liquid Glass progress bar strip when downloading assets
                            AnimatedVisibility(
                                visible = onlineActionState.isDownloading && currentRoute != WindroidDestination.UPDATES.route
                            ) {
                                FluentCard(
                                    elevated = true,
                                    borderColor = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    val frac = onlineActionState.fraction
                                    val detail = if (onlineActionState.downloadedBytes > 0L) {
                                        buildString {
                                            append(formatBytesHuman(onlineActionState.downloadedBytes))
                                            if (onlineActionState.totalBytes > 0L) {
                                                append(" / ")
                                                append(formatBytesHuman(onlineActionState.totalBytes))
                                            }
                                        }
                                    } else null
                                    if (frac != null) {
                                        LiquidGlassProgressBar(
                                            label = onlineActionState.stageLabel,
                                            progress = frac,
                                            detailText = detail
                                        )
                                    } else {
                                        LiquidGlassIndeterminateBar(
                                            label = onlineActionState.stageLabel,
                                            detailText = detail
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                            onRescanIsoFolder = viewModel::rescanIsoFolder,
                                            onOpenUpdates = { navigateTo(WindroidDestination.UPDATES.route) }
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
                                            onOpenOnlineUpdates = { navigateTo(WindroidDestination.UPDATES.route) },
                                            onStartVm = viewModel::startVm,
                                            onPauseVm = viewModel::pauseVm,
                                            onResumeVm = viewModel::resumeVm,
                                            onRestartVm = viewModel::restartVm,
                                            onShutdownVm = { viewModel.shutdownVm(force = true) },
                                            onBootPriorityChange = viewModel::updateBootPriority
                                        )
                                    }

                                    composable(WindroidDestination.UPDATES.route) {
                                        if (updatesViewModel != null) {
                                            OnlineUpdatesScreen(
                                                userEmail = updatesViewModel.currentUserEmail,
                                                displayName = updatesViewModel.displayName,
                                                isAdminUser = updatesViewModel.isAdminUser,
                                                qemuNativeBundled = state.engineProbe.qemuBinaryPath != null,
                                                firmwareCachedOffline = state.firmwareCachedOffline,
                                                updatesState = updatesState,
                                                userSyncState = userSyncState,
                                                downloadLogsState = downloadLogsState,
                                                actionState = onlineActionState,
                                                onDownloadFirmware = { update ->
                                                    updatesViewModel.downloadFirmwareFromOnline(update)
                                                },
                                                onDownloadQemuPackage = { update ->
                                                    updatesViewModel.downloadQemuReleasePackage(update)
                                                },
                                                onSyncProfile = {
                                                    updatesViewModel.syncDeviceTelemetryToCloud()
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("Synced device telemetry to Firestore.")
                                                    }
                                                },
                                                onPublishUpdate = updatesViewModel::publishOnlineUpdate,
                                                onArchiveUpdate = updatesViewModel::archiveOnlineUpdate,
                                                onDeleteLog = updatesViewModel::deleteDownloadLog,
                                                onSignOut = {
                                                    signOutFromWindroid(
                                                        credentialManager = credentialManager,
                                                        scope = scope
                                                    )
                                                },
                                                onDismissBanner = updatesViewModel::dismissBanner
                                            )
                                        }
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
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp),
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
                    .padding(horizontal = 6.dp, vertical = 6.dp),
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
                            .padding(vertical = 7.dp, horizontal = 2.dp)
                            .testTag(dest.testTag),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                            contentDescription = dest.label,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.labelSmall,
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag(dest.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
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
