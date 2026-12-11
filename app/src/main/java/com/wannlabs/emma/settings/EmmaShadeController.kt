package com.wannlabs.emma.settings

import com.wannlabs.emma.core.ControlCenterConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ShadeEdgeRuntimeState(
    val config: ControlCenterConfig = ControlCenterConfig(),
    val isShadeOpen: Boolean = false,
    val isSafeMode: Boolean = false,
    val hostRevision: Int = 0
) {
    fun shouldShowEdgeHandle(): Boolean {
        if (isSafeMode) return false
        if (!config.enabled || !config.edgeSwipeEnabled) return false
        if (isShadeOpen) return false
        return true
    }
}

/**
 * Process-wide controller for Emma's pull-down Quick Settings & Notification Shade
 * top-edge trigger strip.
 */
object EmmaShadeController {
    private val _state = MutableStateFlow(ShadeEdgeRuntimeState())
    val state: StateFlow<ShadeEdgeRuntimeState> = _state.asStateFlow()

    fun updateConfig(config: ControlCenterConfig) {
        _state.value = _state.value.copy(config = config)
    }

    fun setShadeOpen(open: Boolean) {
        if (_state.value.isShadeOpen != open) {
            _state.value = _state.value.copy(isShadeOpen = open)
        }
    }

    fun setSafeMode(safeMode: Boolean) {
        if (_state.value.isSafeMode != safeMode) {
            _state.value = _state.value.copy(isSafeMode = safeMode)
        }
    }

    fun bumpHostRevision() {
        _state.value = _state.value.copy(hostRevision = _state.value.hostRevision + 1)
    }
}
