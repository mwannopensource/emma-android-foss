package com.wannlabs.emma.ar

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.WindowManager
import androidx.xr.projected.BatteryState
import androidx.xr.projected.ProjectedActivityCompat
import androidx.xr.projected.ProjectedContext
import androidx.xr.projected.ProjectedDeviceController
import androidx.xr.projected.ProjectedDisplayController
import androidx.xr.projected.ProjectedInputEvent
import androidx.xr.projected.experimental.ExperimentalProjectedApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Hardware abstraction bridging standard Android phones (Simulator + IMU head-tilt parallax)
 * and real Android XR Projected eyewear (Google/Samsung AI Glasses & Optical Display Glasses).
 */
@OptIn(ExperimentalProjectedApi::class)
class ArHardwareBridge(
    private val activity: Activity,
    private val scope: CoroutineScope,
    private val onTempleTrigger: () -> Unit
) {
    private val _hardwareStatus = MutableStateFlow(
        ArHardwareStatus(
            projectedApiAvailable = Build.VERSION.SDK_INT >= 35,
            runningOnProjectedDisplay = isProjectedContextSafe(activity)
        )
    )
    val hardwareStatus: StateFlow<ArHardwareStatus> = _hardwareStatus.asStateFlow()

    private val _headPose = MutableStateFlow(ArHeadPose())
    val headPose: StateFlow<ArHeadPose> = _headPose.asStateFlow()

    private var connectionJob: Job? = null
    private var inputJob: Job? = null
    private var deviceController: ProjectedDeviceController? = null
    private var displayController: ProjectedDisplayController? = null
    private var activityCompat: ProjectedActivityCompat? = null
    private var batteryListener: ((BatteryState) -> Unit)? = null

    private val sensorManager = activity.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private var baselineYaw: Float? = null
    private var baselinePitch: Float? = null
    private var sensorListener: SensorEventListener? = null

    fun start() {
        startHeadPoseSensors()
        startProjectedConnectionObserver()
        if (_hardwareStatus.value.runningOnProjectedDisplay) {
            bindProjectedActivityControllers()
        }
    }

    fun recenterHeadPose() {
        baselineYaw = null
        baselinePitch = null
        _headPose.value = ArHeadPose(0f, 0f)
    }

    fun launchOnConnectedGlasses(activeLensId: String): Boolean {
        return runCatching {
            val opts = ProjectedContext.createProjectedActivityOptions(activity)
            val intent = Intent(activity, EmmaProjectedGlassesActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EmmaArActivity.EXTRA_INITIAL_LENS_ID, activeLensId)
            }
            activity.startActivity(intent, opts.toBundle())
            true
        }.getOrDefault(false)
    }

    fun stop() {
        connectionJob?.cancel()
        connectionJob = null
        inputJob?.cancel()
        inputJob = null
        batteryListener?.let { listener ->
            runCatching { deviceController?.removeBatteryStateChangedListener(listener) }
        }
        batteryListener = null
        runCatching { deviceController?.close() }
        runCatching { displayController?.close() }
        runCatching { activityCompat?.close() }
        deviceController = null
        displayController = null
        activityCompat = null
        sensorListener?.let { runCatching { sensorManager?.unregisterListener(it) } }
        sensorListener = null
    }

    private fun startProjectedConnectionObserver() {
        if (Build.VERSION.SDK_INT < 35) return
        connectionJob?.cancel()
        connectionJob = scope.launch {
            runCatching {
                ProjectedContext.isProjectedDeviceConnected(activity, Dispatchers.Main)
                    .distinctUntilChanged()
                    .collectLatest { connected ->
                        if (connected) {
                            attachProjectedDeviceTelemetry()
                        } else {
                            _hardwareStatus.value = _hardwareStatus.value.copy(
                                glassesConnected = false,
                                hasVisualDisplay = false,
                                deviceName = "Phone AR Simulator",
                                batteryPercent = null,
                                isCharging = false
                            )
                        }
                    }
            }
        }
    }

    private suspend fun attachProjectedDeviceTelemetry() {
        val projectedCtx = runCatching {
            if (isProjectedContextSafe(activity)) activity else ProjectedContext.createProjectedDeviceContext(activity)
        }.getOrNull() ?: return

        val name = runCatching { ProjectedContext.getProjectedDeviceName(projectedCtx) }
            .getOrNull().orEmpty().ifBlank { "Android XR Glasses" }
        val controller = runCatching { ProjectedDeviceController.create(projectedCtx) }.getOrNull()
        deviceController = controller
        val hasVisual = controller?.capabilities?.contains(
            ProjectedDeviceController.Capability.CAPABILITY_VISUAL_UI
        ) ?: true

        _hardwareStatus.value = _hardwareStatus.value.copy(
            projectedApiAvailable = true,
            glassesConnected = true,
            hasVisualDisplay = hasVisual,
            deviceName = name
        )

        val listener: (BatteryState) -> Unit = { b ->
            _hardwareStatus.value = _hardwareStatus.value.copy(
                batteryPercent = b.batteryLevel.takeIf { it in 0..100 },
                isCharging = b.isCharging
            )
        }
        batteryListener = listener
        runCatching { controller?.addBatteryStateChangedListener(Dispatchers.Main, listener) }
    }

    private fun bindProjectedActivityControllers() {
        scope.launch {
            runCatching {
                val dc = ProjectedDisplayController.create(activity)
                displayController = dc
                dc.addLayoutParamsFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                dc.addPresentationModeChangedListener { flags ->
                    val visuals = flags.hasPresentationMode(ProjectedDisplayController.PresentationMode.VISUALS_ON)
                    _hardwareStatus.value = _hardwareStatus.value.copy(hasVisualDisplay = visuals)
                }
            }
            runCatching {
                val compat = ProjectedActivityCompat.create(activity)
                activityCompat = compat
                inputJob?.cancel()
                inputJob = scope.launch {
                    compat.projectedInputEvents.collect { ev ->
                        if (ev.inputAction == ProjectedInputEvent.ProjectedInputAction.TOGGLE_APP_CAMERA) {
                            onTempleTrigger()
                        }
                    }
                }
            }
        }
    }

    private fun startHeadPoseSensors() {
        val sm = sensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: return
        val rotMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val yaw = orientation[0]
                val pitch = orientation[1]
                if (baselineYaw == null || baselinePitch == null) {
                    baselineYaw = yaw
                    baselinePitch = pitch
                    return
                }
                val dy = normalizeAngleDelta(yaw - (baselineYaw ?: yaw))
                val dp = normalizeAngleDelta(pitch - (baselinePitch ?: pitch))
                val targetYaw = (dy * 1.4f).coerceIn(-1f, 1f)
                val targetPitch = (dp * 1.4f).coerceIn(-1f, 1f)
                val prev = _headPose.value
                _headPose.value = ArHeadPose(
                    yawOffset = prev.yawOffset * 0.82f + targetYaw * 0.18f,
                    pitchOffset = prev.pitchOffset * 0.82f + targetPitch * 0.18f
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorListener = listener
        runCatching { sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI) }
    }

    companion object {
        fun isProjectedContextSafe(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 35) return false
            return runCatching { ProjectedContext.isProjectedDeviceContext(context) }.getOrDefault(false)
        }

        fun normalizeAngleDelta(deltaRad: Float): Float {
            var d = deltaRad
            val pi = Math.PI.toFloat()
            while (d > pi) d -= 2f * pi
            while (d < -pi) d += 2f * pi
            return d
        }
    }
}
