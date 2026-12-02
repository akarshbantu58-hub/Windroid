package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.KeyboardBackspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.automirrored.outlined.KeyboardTab
import androidx.compose.material.icons.outlined.DesktopAccessDisabled
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ScreenScalingMode
import com.example.domain.model.TouchInputMode
import com.example.engine.PointerAction
import com.example.ui.ModifierStates
import com.example.ui.WindroidUiState
import com.example.ui.components.EngineConnectionBadge
import com.example.ui.components.FluentCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalWindroidColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WindowsDisplayScreen(
    state: WindroidUiState,
    onToggleTouchMode: (TouchInputMode) -> Unit,
    onToggleFunctionKeys: (Boolean) -> Unit,
    onToggleModifier: (String) -> Unit,
    onSendKey: (label: String, linuxKeyCode: Int) -> Unit,
    onSendCtrlAltDel: () -> Unit,
    onPointerEvent: (normX: Float, normY: Float, action: PointerAction) -> Unit,
    onOpenVmSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val haptics = LocalHapticFeedback.current
    var showVirtualKeyboard by remember { mutableStateOf(true) }
    var showQwertyPad by remember { mutableStateOf(false) }

    val res = state.settings.displayResolution
    val aspectRatio = res.widthPx.toFloat() / res.heightPx.toFloat()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EngineConnectionBadge(connectionState = state.connectionState)
            StatusPill(
                label = "${res.widthPx}×${res.heightPx} • ${state.settings.screenScaling.label}",
                accent = MaterialTheme.colorScheme.primary
            )
            FilterChip(
                selected = state.settings.touchInputMode == TouchInputMode.DIRECT_TOUCH,
                onClick = {
                    val next = if (state.settings.touchInputMode == TouchInputMode.DIRECT_TOUCH) {
                        TouchInputMode.TRACKPAD
                    } else {
                        TouchInputMode.DIRECT_TOUCH
                    }
                    onToggleTouchMode(next)
                },
                label = { Text(state.settings.touchInputMode.label) },
                leadingIcon = {
                    Icon(
                        imageVector = if (state.settings.touchInputMode == TouchInputMode.DIRECT_TOUCH) {
                            Icons.Outlined.TouchApp
                        } else {
                            Icons.Outlined.Mouse
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("display_touch_mode_chip")
            )
            FilterChip(
                selected = showVirtualKeyboard,
                onClick = { showVirtualKeyboard = !showVirtualKeyboard },
                label = { Text(if (showVirtualKeyboard) "Keyboard On" else "Keyboard Off") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Keyboard,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("display_toggle_keyboard_chip")
            )
        }

        // Responsive guest display viewport
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 220.dp, max = 420.dp),
            contentAlignment = Alignment.Center
        ) {
            val viewportModifier = when (state.settings.screenScaling) {
                ScreenScalingMode.FIT -> Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio, matchHeightConstraintsFirst = maxWidth > maxHeight)
                ScreenScalingMode.FILL -> Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                ScreenScalingMode.PIXEL_1_TO_1 -> Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
            }

            Surface(
                modifier = viewportModifier
                    .clip(MaterialTheme.shapes.medium)
                    .pointerInput(state.settings.touchInputMode) {
                        detectTapGestures(
                            onTap = { offset ->
                                val nx = if (size.width > 0) offset.x / size.width else 0.5f
                                val ny = if (size.height > 0) offset.y / size.height else 0.5f
                                onPointerEvent(nx, ny, PointerAction.CLICK)
                            },
                            onLongPress = { offset ->
                                val nx = if (size.width > 0) offset.x / size.width else 0.5f
                                val ny = if (size.height > 0) offset.y / size.height else 0.5f
                                onPointerEvent(nx, ny, PointerAction.RIGHT_CLICK)
                            }
                        )
                    }
                    .pointerInput(state.settings.touchInputMode) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val nx = if (size.width > 0) change.position.x / size.width else 0.5f
                            val ny = if (size.height > 0) change.position.y / size.height else 0.5f
                            onPointerEvent(nx, ny, PointerAction.MOVE)
                        }
                    }
                    .testTag("guest_display_viewport"),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, semantic.cardBorder),
                color = Color(0xFF070B14)
            ) {
                val activeBitmap = state.framebuffer
                if (state.framebufferConnected && activeBitmap != null) {
                    Image(
                        bitmap = activeBitmap,
                        contentDescription = "Windows guest display framebuffer",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = when (state.settings.screenScaling) {
                            ScreenScalingMode.FIT -> ContentScale.Fit
                            ScreenScalingMode.FILL -> ContentScale.FillBounds
                            ScreenScalingMode.PIXEL_1_TO_1 -> ContentScale.Inside
                        }
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_fluent_bloom_1796187283300),
                            contentDescription = stringResource(id = R.string.cd_fluent_backdrop),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alpha = 0.28f
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xBB070B14), Color(0xE6070B14))
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DesktopAccessDisabled,
                                contentDescription = "Guest display disconnected",
                                tint = semantic.warning,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Guest Display Disconnected",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color(0xFFF8FAFC),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "No QEMU VNC/SPICE or Surface framebuffer is attached yet. Touch and keyboard inputs are captured and verified against VmEngineBridge, but Windows video output requires linking the native QEMU engine.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 480.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = onOpenVmSetup,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("display_open_vm_setup_button")
                            ) {
                                Icon(Icons.Outlined.SettingsEthernet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check VM & Engine Status")
                            }
                        }
                    }
                }
            }
        }

        // Input telemetry line
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = semantic.cardSurface,
            border = BorderStroke(1.dp, semantic.cardBorder)
        ) {
            Text(
                text = "Input Bridge: ${state.lastInputSummary}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        // Virtual Keyboard Deck
        AnimatedVisibility(visible = showVirtualKeyboard) {
            VirtualKeyboardDeck(
                showFunctionKeys = state.settings.showFunctionKeys,
                showQwertyPad = showQwertyPad,
                modifiers = state.modifierStates,
                onToggleFunctionKeys = { onToggleFunctionKeys(!state.settings.showFunctionKeys) },
                onToggleQwertyPad = { showQwertyPad = !showQwertyPad },
                onToggleModifier = { mod ->
                    if (state.settings.keyboardHaptics) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onToggleModifier(mod)
                },
                onPressKey = { label, code ->
                    if (state.settings.keyboardHaptics) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSendKey(label, code)
                },
                onSendCtrlAltDel = {
                    if (state.settings.keyboardHaptics) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onSendCtrlAltDel()
                },
                onRightClick = {
                    onPointerEvent(0.5f, 0.5f, PointerAction.RIGHT_CLICK)
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VirtualKeyboardDeck(
    showFunctionKeys: Boolean,
    showQwertyPad: Boolean,
    modifiers: ModifierStates,
    onToggleFunctionKeys: () -> Unit,
    onToggleQwertyPad: () -> Unit,
    onToggleModifier: (String) -> Unit,
    onPressKey: (String, Int) -> Unit,
    onSendCtrlAltDel: () -> Unit,
    onRightClick: () -> Unit
) {
    FluentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Virtual HID Keyboard",
                style = MaterialTheme.typography.titleMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = showFunctionKeys,
                    onClick = onToggleFunctionKeys,
                    label = { Text("F1–F12") },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                FilterChip(
                    selected = showQwertyPad,
                    onClick = onToggleQwertyPad,
                    label = { Text("A–Z") },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Function Keys Row (scrollable on compact phones)
        AnimatedVisibility(visible = showFunctionKeys) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val fnKeys = listOf(
                        "F1" to 59, "F2" to 60, "F3" to 61, "F4" to 62,
                        "F5" to 63, "F6" to 64, "F7" to 65, "F8" to 66,
                        "F9" to 67, "F10" to 68, "F11" to 87, "F12" to 88
                    )
                    fnKeys.forEach { (label, code) ->
                        KeyCapButton(
                            label = label,
                            onClick = { onPressKey(label, code) },
                            testTag = "key_$label"
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // System / Modifier / Navigation Cluster (UEFI & Windows ready)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyCapButton("Esc", onClick = { onPressKey("Esc", 1) }, testTag = "key_esc")
            KeyCapButton(
                label = "Tab",
                icon = Icons.AutoMirrored.Outlined.KeyboardTab,
                onClick = { onPressKey("Tab", 15) },
                testTag = "key_tab"
            )
            ModifierKeyCap(
                label = "Ctrl",
                active = modifiers.ctrl,
                onClick = { onToggleModifier("Ctrl") },
                testTag = "key_ctrl"
            )
            ModifierKeyCap(
                label = "Alt",
                active = modifiers.alt,
                onClick = { onToggleModifier("Alt") },
                testTag = "key_alt"
            )
            ModifierKeyCap(
                label = "Shift",
                active = modifiers.shift,
                onClick = { onToggleModifier("Shift") },
                testTag = "key_shift"
            )
            ModifierKeyCap(
                label = "Win",
                icon = Icons.Outlined.Window,
                active = modifiers.win,
                onClick = { onToggleModifier("Win") },
                testTag = "key_win"
            )
            KeyCapButton(
                label = "Bksp",
                icon = Icons.AutoMirrored.Outlined.KeyboardBackspace,
                onClick = { onPressKey("Backspace", 14) },
                testTag = "key_backspace"
            )
            KeyCapButton(
                label = "Enter",
                icon = Icons.AutoMirrored.Outlined.KeyboardReturn,
                emphasized = true,
                onClick = { onPressKey("Enter", 28) },
                testTag = "key_enter"
            )
            KeyCapButton("Del", onClick = { onPressKey("Del", 111) }, testTag = "key_del")
            KeyCapButton("Space", onClick = { onPressKey("Space", 57) }, testTag = "key_space")
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Arrow Keys & Quick Actions
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyCapButton(
                label = "Left",
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                onClick = { onPressKey("Left", 105) },
                testTag = "key_left"
            )
            KeyCapButton(
                label = "Up",
                icon = Icons.Outlined.KeyboardArrowUp,
                onClick = { onPressKey("Up", 103) },
                testTag = "key_up"
            )
            KeyCapButton(
                label = "Down",
                icon = Icons.Outlined.KeyboardArrowDown,
                onClick = { onPressKey("Down", 108) },
                testTag = "key_down"
            )
            KeyCapButton(
                label = "Right",
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                onClick = { onPressKey("Right", 106) },
                testTag = "key_right"
            )
            OutlinedButton(
                onClick = onSendCtrlAltDel,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("key_ctrl_alt_del"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("Ctrl+Alt+Del", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onRightClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("display_right_click_button"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("Right Click", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Optional compact QWERTY / EFI Shell character pad
        AnimatedVisibility(visible = showQwertyPad) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val rows = listOf(
                    listOf("1" to 2, "2" to 3, "3" to 4, "4" to 5, "5" to 6, "6" to 7, "7" to 8, "8" to 9, "9" to 10, "0" to 11),
                    listOf("Q" to 16, "W" to 17, "E" to 18, "R" to 19, "T" to 20, "Y" to 21, "U" to 22, "I" to 23, "O" to 24, "P" to 25),
                    listOf("A" to 30, "S" to 31, "D" to 32, "F" to 33, "G" to 34, "H" to 35, "J" to 36, "K" to 37, "L" to 38, ":" to 39),
                    listOf("Z" to 44, "X" to 45, "C" to 46, "V" to 47, "B" to 48, "N" to 49, "M" to 50, "." to 52, "/" to 53, "-" to 12)
                )
                rows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        row.forEach { (ch, code) ->
                            KeyCapButton(
                                label = ch,
                                onClick = { onPressKey(ch, code) },
                                testTag = "key_char_$ch"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyCapButton(
    label: String,
    icon: ImageVector? = null,
    emphasized: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = LocalWindroidColors.current
    val borderBrush = Brush.linearGradient(
        listOf(
            if (emphasized) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else semantic.glassRimTopLeft,
            semantic.glassRimBottomRight
        )
    )
    Surface(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer else semantic.cardElevated,
        border = BorderStroke(1.dp, borderBrush)
    ) {
        Row(
            modifier = Modifier
                .background(Brush.verticalGradient(listOf(semantic.glassSheenTop, semantic.glassSheenBottom)))
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(16.dp),
                    tint = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ModifierKeyCap(
    label: String,
    icon: ImageVector? = null,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = LocalWindroidColors.current
    val borderBrush = Brush.linearGradient(
        listOf(
            if (active) Color.White.copy(alpha = 0.75f) else semantic.glassRimTopLeft,
            if (active) MaterialTheme.colorScheme.primary else semantic.glassRimBottomRight
        )
    )
    Surface(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 54.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.primary else semantic.cardElevated,
        border = BorderStroke(1.dp, borderBrush)
    ) {
        Row(
            modifier = Modifier
                .background(Brush.verticalGradient(listOf(semantic.glassSheenTop, semantic.glassSheenBottom)))
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(16.dp),
                    tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
