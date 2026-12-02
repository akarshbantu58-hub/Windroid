package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.BootPriority
import com.example.domain.model.DisplayResolution
import com.example.domain.model.ScreenScalingMode
import com.example.domain.model.ThemeMode
import com.example.domain.model.TouchInputMode
import com.example.domain.model.WindroidSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.windroidDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "windroid11_settings"
)

class WindroidSettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val RAM_MB = intPreferencesKey("ram_mb")
        val CPU_CORES = intPreferencesKey("cpu_cores")
        val DISK_SIZE_GB = intPreferencesKey("disk_size_gb")
        val DISK_PATH = stringPreferencesKey("disk_path")
        val DISPLAY_RESOLUTION = stringPreferencesKey("display_resolution")
        val SCREEN_SCALING = stringPreferencesKey("screen_scaling")
        val SHOW_FUNCTION_KEYS = booleanPreferencesKey("show_function_keys")
        val STICKY_MODIFIERS = booleanPreferencesKey("sticky_modifiers")
        val KEYBOARD_HAPTICS = booleanPreferencesKey("keyboard_haptics")
        val TOUCH_INPUT_MODE = stringPreferencesKey("touch_input_mode")
        val TAP_TO_CLICK = booleanPreferencesKey("tap_to_click")
        val POINTER_SENSITIVITY = floatPreferencesKey("pointer_sensitivity")
        val BOOT_PRIORITY = stringPreferencesKey("boot_priority")
        val SELECTED_ISO_URI = stringPreferencesKey("selected_iso_uri")
        val SELECTED_ISO_NAME = stringPreferencesKey("selected_iso_name")
        val SELECTED_ISO_SIZE_BYTES = longPreferencesKey("selected_iso_size_bytes")
    }

    val settingsFlow: Flow<WindroidSettings> = context.windroidDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            WindroidSettings(
                themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.DARK),
                ramMb = (prefs[Keys.RAM_MB] ?: 1024).coerceIn(512, 8192),
                cpuCores = (prefs[Keys.CPU_CORES] ?: 2).coerceIn(1, 16),
                virtualDiskSizeGb = (prefs[Keys.DISK_SIZE_GB] ?: 32).coerceIn(8, 256),
                virtualDiskPath = prefs[Keys.DISK_PATH] ?: "vm/windows11_x64.qcow2",
                displayResolution = enumOrDefault(
                    prefs[Keys.DISPLAY_RESOLUTION],
                    DisplayResolution.WXGA_1280x800
                ),
                screenScaling = enumOrDefault(
                    prefs[Keys.SCREEN_SCALING],
                    ScreenScalingMode.FIT
                ),
                showFunctionKeys = prefs[Keys.SHOW_FUNCTION_KEYS] ?: true,
                stickyModifiers = prefs[Keys.STICKY_MODIFIERS] ?: true,
                keyboardHaptics = prefs[Keys.KEYBOARD_HAPTICS] ?: true,
                touchInputMode = enumOrDefault(
                    prefs[Keys.TOUCH_INPUT_MODE],
                    TouchInputMode.DIRECT_TOUCH
                ),
                tapToClick = prefs[Keys.TAP_TO_CLICK] ?: true,
                pointerSensitivity = (prefs[Keys.POINTER_SENSITIVITY] ?: 1.0f).coerceIn(0.4f, 2.5f),
                bootPriority = enumOrDefault(prefs[Keys.BOOT_PRIORITY], BootPriority.ISO_FIRST),
                selectedIsoUri = prefs[Keys.SELECTED_ISO_URI] ?: "",
                selectedIsoName = prefs[Keys.SELECTED_ISO_NAME] ?: "",
                selectedIsoSizeBytes = prefs[Keys.SELECTED_ISO_SIZE_BYTES] ?: 0L
            )
        }

    suspend fun updateSettings(transform: (WindroidSettings) -> WindroidSettings) {
        context.windroidDataStore.edit { prefs ->
            val current = WindroidSettings(
                themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.DARK),
                ramMb = (prefs[Keys.RAM_MB] ?: 1024).coerceIn(512, 8192),
                cpuCores = (prefs[Keys.CPU_CORES] ?: 2).coerceIn(1, 16),
                virtualDiskSizeGb = (prefs[Keys.DISK_SIZE_GB] ?: 32).coerceIn(8, 256),
                virtualDiskPath = prefs[Keys.DISK_PATH] ?: "vm/windows11_x64.qcow2",
                displayResolution = enumOrDefault(
                    prefs[Keys.DISPLAY_RESOLUTION],
                    DisplayResolution.WXGA_1280x800
                ),
                screenScaling = enumOrDefault(
                    prefs[Keys.SCREEN_SCALING],
                    ScreenScalingMode.FIT
                ),
                showFunctionKeys = prefs[Keys.SHOW_FUNCTION_KEYS] ?: true,
                stickyModifiers = prefs[Keys.STICKY_MODIFIERS] ?: true,
                keyboardHaptics = prefs[Keys.KEYBOARD_HAPTICS] ?: true,
                touchInputMode = enumOrDefault(
                    prefs[Keys.TOUCH_INPUT_MODE],
                    TouchInputMode.DIRECT_TOUCH
                ),
                tapToClick = prefs[Keys.TAP_TO_CLICK] ?: true,
                pointerSensitivity = (prefs[Keys.POINTER_SENSITIVITY] ?: 1.0f).coerceIn(0.4f, 2.5f),
                bootPriority = enumOrDefault(prefs[Keys.BOOT_PRIORITY], BootPriority.ISO_FIRST),
                selectedIsoUri = prefs[Keys.SELECTED_ISO_URI] ?: "",
                selectedIsoName = prefs[Keys.SELECTED_ISO_NAME] ?: "",
                selectedIsoSizeBytes = prefs[Keys.SELECTED_ISO_SIZE_BYTES] ?: 0L
            )
            val updated = transform(current)
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.RAM_MB] = updated.ramMb.coerceIn(512, 8192)
            prefs[Keys.CPU_CORES] = updated.cpuCores.coerceIn(1, 16)
            prefs[Keys.DISK_SIZE_GB] = updated.virtualDiskSizeGb.coerceIn(8, 256)
            prefs[Keys.DISK_PATH] = updated.virtualDiskPath
            prefs[Keys.DISPLAY_RESOLUTION] = updated.displayResolution.name
            prefs[Keys.SCREEN_SCALING] = updated.screenScaling.name
            prefs[Keys.SHOW_FUNCTION_KEYS] = updated.showFunctionKeys
            prefs[Keys.STICKY_MODIFIERS] = updated.stickyModifiers
            prefs[Keys.KEYBOARD_HAPTICS] = updated.keyboardHaptics
            prefs[Keys.TOUCH_INPUT_MODE] = updated.touchInputMode.name
            prefs[Keys.TAP_TO_CLICK] = updated.tapToClick
            prefs[Keys.POINTER_SENSITIVITY] = updated.pointerSensitivity.coerceIn(0.4f, 2.5f)
            prefs[Keys.BOOT_PRIORITY] = updated.bootPriority.name
            prefs[Keys.SELECTED_ISO_URI] = updated.selectedIsoUri
            prefs[Keys.SELECTED_ISO_NAME] = updated.selectedIsoName
            prefs[Keys.SELECTED_ISO_SIZE_BYTES] = updated.selectedIsoSizeBytes
        }
    }

    suspend fun resetDefaultsPreservingDiskAndIso() {
        updateSettings { current ->
            WindroidSettings(
                virtualDiskPath = current.virtualDiskPath,
                selectedIsoUri = current.selectedIsoUri,
                selectedIsoName = current.selectedIsoName,
                selectedIsoSizeBytes = current.selectedIsoSizeBytes
            )
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }
}
