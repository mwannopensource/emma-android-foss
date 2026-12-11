package com.wannlabs.emma.launcher

import com.wannlabs.emma.core.TaskbarConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TaskbarRuntimeState(
    val config: TaskbarConfig = TaskbarConfig(),
    val isEmmaHomeVisible: Boolean = false,
    val isKeyboardVisible: Boolean = false,
    val recentSlotKeys: List<String> = DEFAULT_RECENT_SLOTS
) {
    fun shouldBeVisible(): Boolean {
        if (!config.enabled) return false
        if (config.hideOnHomeScreen && isEmmaHomeVisible) return false
        if (config.hideWhenKeyboardOpen && isKeyboardVisible) return false
        return true
    }

    /**
     * Computes up to [maxRecents] dynamic recent app keys that are not already pinned
     * in [config.slots] so the right side of the divider never duplicates pinned icons.
     */
    fun visibleRecentSlots(maxRecents: Int = 2): List<String> {
        if (!config.showRecentApps) return emptyList()
        val pinnedSet = config.slots.toSet()
        return recentSlotKeys.filterNot { it in pinnedSet }.distinct().take(maxRecents)
    }

    companion object {
        val DEFAULT_RECENT_SLOTS: List<String> = listOf("wl:calendar", "wl:drive", "wl:docs")
    }
}

/**
 * Process-wide reactive controller syncing Emma Floating Taskbar visibility,
 * configuration, keyboard awareness, Home-screen suppression, and recent app slots.
 */
object EmmaTaskbarController {
    private val _state = MutableStateFlow(TaskbarRuntimeState())
    val state: StateFlow<TaskbarRuntimeState> = _state.asStateFlow()

    fun updateConfig(config: TaskbarConfig) {
        _state.value = _state.value.copy(config = config)
    }

    fun setEmmaHomeVisible(visible: Boolean) {
        if (_state.value.isEmmaHomeVisible != visible) {
            _state.value = _state.value.copy(isEmmaHomeVisible = visible)
        }
    }

    fun setKeyboardVisible(visible: Boolean) {
        if (_state.value.isKeyboardVisible != visible) {
            _state.value = _state.value.copy(isKeyboardVisible = visible)
        }
    }

    fun recordRecentSlot(slotKey: String) {
        val clean = slotKey.trim()
        if (clean.isBlank() || clean == "builtin:apps") return
        val current = _state.value.recentSlotKeys
        val updated = (listOf(clean) + current.filterNot { it == clean }).take(8)
        _state.value = _state.value.copy(recentSlotKeys = updated)
    }
}
