package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import com.example.service.TripRecordingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Shared real-sensor telemetry hub used by both the phone Compose UI and Android Auto CarAppService.
 * Detects real slope (uphill/downhill), acceleration, braking, and stop-and-go traffic patterns.
 */
class DriveTelemetryRepository private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val _telemetry = MutableStateFlow(DriveTelemetry())
    val telemetry: StateFlow<DriveTelemetry> = _telemetry.asStateFlow()

    private val _drivingEvents = MutableSharedFlow<DrivingEvent>(extraBufferCapacity = 16)
    val drivingEvents: SharedFlow<DrivingEvent> = _drivingEvents.asSharedFlow()

    private val _latestAssistantMessage = MutableStateFlow<CoPilotMessage?>(null)
    val latestAssistantMessage: StateFlow<CoPilotMessage?> = _latestAssistantMessage.asStateFlow()

    private val _autoSavedNotifications = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val autoSavedNotifications: SharedFlow<String> = _autoSavedNotifications.asSharedFlow()

    private var lastFixLocation: Location? = null
    private var lastRoutePointLocation: Location? = null
    private var slopeAnchorLocation: Location? = null
    private var lastSpeedMps: Float = 0f
    private var lastSpeedTimeMs: Long = 0L
    private var wasMovingSlowly = false
    private val stopTimestamps = ArrayDeque<Long>()
    private val eventCooldowns = mutableMapOf<DrivingEventType, Long>()
    private var cruisingStartTimeMs: Long = 0L
    private val routeBuffer = ArrayList<RoutePoint>()
    private val tripHistoryRepo by lazy { TripHistoryRepository.getInstance(appContext) }

    private var locationActive = false
    private var sensorsActive = false
    private var carObserverActive = false
    private var timerJob: Job? = null
    private var disconnectSaveJob: Job? = null

    private var gravityValues: FloatArray? = null
    private var geomagneticValues: FloatArray? = null
    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var smoothedCompass: Float? = null
    private var smoothedLatG: Float = 0f
    private var smoothedLonG: Float = 0f
    private var hasLinearAccelSensor = false
    private var zeroToHundredStartRealtimeMs: Long = 0L
    private var zeroToHundredState: ZeroToHundredState = ZeroToHundredState.READY
    private var zeroToHundredLastMs: Long? = null
    private var breakReminderDismissed = false
    private var weatherJob: Job? = null

    private val settingsRepo by lazy { SettingsRepository.getInstance(appContext) }
    private var carConnection: CarConnection? = null
    private val carConnectionObserver = Observer<Int> { state ->
        val previous = _telemetry.value.carConnectionStatus
        val mapped = when (state) {
            CarConnection.CONNECTION_TYPE_PROJECTION -> CarConnectionStatus.ANDROID_AUTO_PROJECTION
            CarConnection.CONNECTION_TYPE_NATIVE -> CarConnectionStatus.AUTOMOTIVE_OS
            else -> CarConnectionStatus.NOT_CONNECTED
        }
        _telemetry.update { it.copy(carConnectionStatus = mapped) }
        if (previous == CarConnectionStatus.NOT_CONNECTED && mapped != CarConnectionStatus.NOT_CONNECTED) {
            handleBackgroundCarConnectionDetected(mapped)
        } else if (previous != CarConnectionStatus.NOT_CONNECTED && mapped == CarConnectionStatus.NOT_CONNECTED) {
            handleBackgroundCarDisconnected()
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleNewLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) {
            refreshGpsStatus()
        }

        override fun onProviderDisabled(provider: String) {
            refreshGpsStatus()
        }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
                hasLinearAccelSensor = true
                // Convert m/s^2 to G with smooth low-pass filter
                val rawLat = (event.values[0] / 9.81f).coerceIn(-1.5f, 1.5f)
                val rawLon = (event.values[1] / 9.81f).coerceIn(-1.5f, 1.5f)
                smoothedLatG += (rawLat - smoothedLatG) * 0.22f
                smoothedLonG += (rawLon - smoothedLonG) * 0.22f
                _telemetry.update { it.copy(lateralG = smoothedLatG, longitudinalG = smoothedLonG) }
                return
            }
            val azimuthDeg: Float = when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    SensorManager.getOrientation(rotationMatrix, orientationAngles)
                    Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    gravityValues = event.values.clone()
                    computeCompassFromAccelMag() ?: return
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    geomagneticValues = event.values.clone()
                    computeCompassFromAccelMag() ?: return
                }
                else -> return
            }
            val normalized = ((azimuthDeg % 360f) + 360f) % 360f
            val prev = smoothedCompass
            val next = if (prev == null) {
                normalized
            } else {
                var delta = normalized - prev
                if (delta > 180f) delta -= 360f
                if (delta < -180f) delta += 360f
                ((prev + delta * 0.18f) % 360f + 360f) % 360f
            }
            smoothedCompass = next
            _telemetry.update { it.copy(compassDegrees = next) }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun computeCompassFromAccelMag(): Float? {
        val g = gravityValues ?: return null
        val m = geomagneticValues ?: return null
        val ok = SensorManager.getRotationMatrix(rotationMatrix, null, g, m)
        if (!ok) return null
        SensorManager.getOrientation(rotationMatrix, orientationAngles)
        return Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
    }

    fun updateLatestAssistantMessage(message: CoPilotMessage?) {
        _latestAssistantMessage.value = message
    }

    fun emitManualEvent(type: DrivingEventType) {
        _drivingEvents.tryEmit(DrivingEvent(type = type, isManualPreview = true))
    }

    private fun emitAutoEventWithCooldown(type: DrivingEventType, cooldownMs: Long = AUTO_EVENT_COOLDOWN_MS) {
        val now = System.currentTimeMillis()
        val last = eventCooldowns[type] ?: 0L
        if (now - last < cooldownMs) return
        eventCooldowns[type] = now
        _drivingEvents.tryEmit(DrivingEvent(type = type, timestampMs = now, isManualPreview = false))
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun isCarConnectionProviderAvailable(): Boolean {
        val pm = appContext.packageManager
        val isAutomotive = pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
        if (isAutomotive) return true
        return runCatching {
            pm.resolveContentProvider(CAR_CONNECTION_AUTHORITY, 0) != null
        }.getOrDefault(false)
    }

    fun startCarConnectionObserver() {
        if (carObserverActive) return
        if (!isCarConnectionProviderAvailable()) {
            _telemetry.update { it.copy(carConnectionStatus = CarConnectionStatus.NOT_CONNECTED) }
            return
        }
        carObserverActive = true
        runCatching {
            val connection = carConnection ?: CarConnection(appContext).also { carConnection = it }
            connection.type.observeForever(carConnectionObserver)
        }.onFailure {
            carObserverActive = false
            _telemetry.update { it.copy(carConnectionStatus = CarConnectionStatus.NOT_CONNECTED) }
        }
    }

    fun stopCarConnectionObserver() {
        if (!carObserverActive) return
        carObserverActive = false
        runCatching {
            carConnection?.type?.removeObserver(carConnectionObserver)
        }
    }

    @SuppressLint("MissingPermission")
    fun startTracking() {
        startCarConnectionObserver()
        startCompass()

        if (!hasLocationPermission()) {
            _telemetry.update { it.copy(gpsStatus = GpsStatus.NO_PERMISSION) }
            return
        }

        refreshGpsStatus()
        if (locationActive) return

        val gpsEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        val networkEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)

        if (!gpsEnabled && !networkEnabled) {
            _telemetry.update { it.copy(gpsStatus = GpsStatus.DISABLED) }
            return
        }

        runCatching {
            if (gpsEnabled) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    500L,
                    0.5f,
                    locationListener,
                    Looper.getMainLooper()
                )
            }
            if (networkEnabled) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2500L,
                    5f,
                    locationListener,
                    Looper.getMainLooper()
                )
            }
            locationActive = true

            val lastKnown = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (lastKnown != null) {
                _telemetry.update {
                    it.copy(
                        latitude = lastKnown.latitude,
                        longitude = lastKnown.longitude,
                        altitudeMeters = if (lastKnown.hasAltitude()) lastKnown.altitude else it.altitudeMeters,
                        accuracyMeters = if (lastKnown.hasAccuracy()) lastKnown.accuracy else it.accuracyMeters,
                        gpsStatus = GpsStatus.SEARCHING
                    )
                }
            }
        }
    }

    fun stopTracking() {
        stopCompass()
        val keepRecordingGps = _telemetry.value.tripState == TripState.RUNNING ||
            _telemetry.value.carConnectionStatus != CarConnectionStatus.NOT_CONNECTED
        if (locationActive && !keepRecordingGps) {
            runCatching {
                locationManager.removeUpdates(locationListener)
            }
            locationActive = false
        }
    }

    private fun startCompass() {
        if (sensorsActive) return
        val rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotationVector != null) {
            sensorsActive = sensorManager.registerListener(
                sensorListener,
                rotationVector,
                SensorManager.SENSOR_DELAY_UI
            )
        } else {
            val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val mag = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (accel != null && mag != null) {
                val aOk = sensorManager.registerListener(sensorListener, accel, SensorManager.SENSOR_DELAY_UI)
                val mOk = sensorManager.registerListener(sensorListener, mag, SensorManager.SENSOR_DELAY_UI)
                sensorsActive = aOk && mOk
            }
        }
        val linearAccel = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (linearAccel != null) {
            sensorManager.registerListener(
                sensorListener,
                linearAccel,
                SensorManager.SENSOR_DELAY_GAME
            )
            sensorsActive = true
        }
    }

    private fun stopCompass() {
        if (!sensorsActive) return
        sensorManager.unregisterListener(sensorListener)
        sensorsActive = false
    }

    private fun refreshGpsStatus() {
        if (!hasLocationPermission()) {
            _telemetry.update { it.copy(gpsStatus = GpsStatus.NO_PERMISSION) }
            return
        }
        val gpsEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        val networkEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
        if (!gpsEnabled && !networkEnabled) {
            _telemetry.update { it.copy(gpsStatus = GpsStatus.DISABLED) }
        } else if (_telemetry.value.gpsStatus == GpsStatus.NO_PERMISSION || _telemetry.value.gpsStatus == GpsStatus.DISABLED) {
            _telemetry.update { it.copy(gpsStatus = GpsStatus.SEARCHING) }
        }
    }

    private fun handleNewLocation(location: Location) {
        val nowMs = System.currentTimeMillis()
        val current = _telemetry.value
        val speedMps = if (location.hasSpeed() && location.speed >= 0.4f) location.speed else 0f
        var updatedDistance = current.distanceMeters
        var updatedMaxSpeed = current.maxSpeedMps
        var updatedSlope = current.slopePercent
        var updatedAccel = current.accelerationMps2

        var updatedHardAccel = current.hardAccelCount
        var updatedHardBrake = current.hardBrakeCount
        var updatedElevationGain = current.elevationGainMeters
        var updatedMaxSlope = current.maxSlopePercent
        var updatedRoutePoints = current.activeRoutePoints

        // Acceleration / braking detection from GPS speed derivative
        if (lastSpeedTimeMs > 0L) {
            val dtSec = (nowMs - lastSpeedTimeMs) / 1000f
            if (dtSec in 0.4f..5.0f) {
                val rawAccel = (speedMps - lastSpeedMps) / dtSec
                updatedAccel = rawAccel
                if (rawAccel >= HARD_ACCEL_THRESHOLD_MPS2 && speedMps >= 4.0f) {
                    if (current.tripState == TripState.RUNNING) updatedHardAccel++
                    emitAutoEventWithCooldown(DrivingEventType.HARD_ACCELERATION, 25_000L)
                } else if (rawAccel <= HARD_BRAKE_THRESHOLD_MPS2 && lastSpeedMps >= 4.0f) {
                    if (current.tripState == TripState.RUNNING) updatedHardBrake++
                    emitAutoEventWithCooldown(DrivingEventType.HARD_BRAKING, 25_000L)
                }
            }
        }
        val prevSpeedForLaunch = lastSpeedMps
        lastSpeedMps = speedMps
        lastSpeedTimeMs = nowMs

        // Stop-and-go traffic window (last 5 minutes)
        while (stopTimestamps.isNotEmpty() && nowMs - stopTimestamps.first() > STOP_GO_WINDOW_MS) {
            stopTimestamps.removeFirst()
        }
        if (speedMps < 1.2f && !wasMovingSlowly && current.distanceMeters > 20.0) {
            wasMovingSlowly = true
            stopTimestamps.addLast(nowMs)
            if (stopTimestamps.size >= 3) {
                emitAutoEventWithCooldown(DrivingEventType.STOP_AND_GO_TRAFFIC, 90_000L)
            }
        } else if (speedMps >= 4.5f) {
            wasMovingSlowly = false
        }

        // Smooth highway cruising detection
        if (speedMps >= 16.5f && kotlin.math.abs(updatedAccel) < 0.8f) {
            if (cruisingStartTimeMs == 0L) {
                cruisingStartTimeMs = nowMs
            } else if (nowMs - cruisingStartTimeMs >= 45_000L) {
                emitAutoEventWithCooldown(DrivingEventType.CRUISING, 180_000L)
                cruisingStartTimeMs = nowMs
            }
        } else {
            cruisingStartTimeMs = 0L
        }

        // Distance, route breadcrumb recording & max speed
        val prev = lastFixLocation
        if (current.tripState == TripState.RUNNING) {
            if (prev != null && (!location.hasAccuracy() || location.accuracy <= 50f)) {
                val delta = prev.distanceTo(location).toDouble()
                if (delta in 3.0..1500.0) {
                    updatedDistance += delta
                }
                if (location.hasAltitude() && prev.hasAltitude()) {
                    val altDiff = location.altitude - prev.altitude
                    if (altDiff in 0.8..80.0) {
                        updatedElevationGain += altDiff
                    }
                }
            }
            if (speedMps > updatedMaxSpeed) {
                updatedMaxSpeed = speedMps
            }
            // Record GPS route point if first point or moved >= 8m from last stored point
            val lastRouteLoc = lastRoutePointLocation
            val accurate = !location.hasAccuracy() || location.accuracy <= 45f
            if (accurate && (lastRouteLoc == null || lastRouteLoc.distanceTo(location) >= ROUTE_POINT_MIN_METERS)) {
                routeBuffer.add(
                    RoutePoint(
                        lat = location.latitude,
                        lng = location.longitude,
                        speedMps = speedMps,
                        altitudeM = if (location.hasAltitude()) location.altitude else 0.0,
                        timestampMs = nowMs
                    )
                )
                lastRoutePointLocation = location
                if (routeBuffer.size > MAX_IN_MEMORY_ROUTE_POINTS) {
                    val compacted = RouteCodec.downsample(routeBuffer, maxPoints = MAX_IN_MEMORY_ROUTE_POINTS / 2)
                    routeBuffer.clear()
                    routeBuffer.addAll(compacted)
                }
                updatedRoutePoints = routeBuffer.toList()
            }
        }

        // Slope detection (uphill/downhill) using >= 25m horizontal anchor for noise rejection
        if (location.hasAltitude() && (!location.hasAccuracy() || location.accuracy <= 35f)) {
            val anchor = slopeAnchorLocation
            if (anchor == null) {
                slopeAnchorLocation = location
            } else {
                val horizMeters = anchor.distanceTo(location)
                if (horizMeters >= SLOPE_MIN_HORIZONTAL_METERS) {
                    val altDelta = location.altitude - anchor.altitude
                    val slope = ((altDelta / horizMeters) * 100.0).toFloat().coerceIn(-30f, 30f)
                    updatedSlope = slope
                    if (current.tripState == TripState.RUNNING && kotlin.math.abs(slope) > kotlin.math.abs(updatedMaxSlope)) {
                        updatedMaxSlope = slope
                    }
                    slopeAnchorLocation = location
                    if (slope >= SLOPE_TRIGGER_PERCENT && speedMps >= 2.0f) {
                        emitAutoEventWithCooldown(DrivingEventType.UPHILL_CLIMB, 45_000L)
                    } else if (slope <= -SLOPE_TRIGGER_PERCENT && speedMps >= 2.0f) {
                        emitAutoEventWithCooldown(DrivingEventType.DOWNHILL_DESCENT, 45_000L)
                    }
                }
            }
        }

        if (!location.hasAccuracy() || location.accuracy <= 50f) {
            lastFixLocation = location
        }

        // Fallback longitudinal G from GPS speed derivative when no linear accel sensor
        if (!hasLinearAccelSensor) {
            val gpsLonG = (updatedAccel / 9.81f).coerceIn(-1.5f, 1.5f)
            smoothedLonG += (gpsLonG - smoothedLonG) * 0.35f
        }

        // Automatic 0–100 km/s stopwatch state machine (arms while stopped < 0.7 m/s)
        val realtimeNow = android.os.SystemClock.elapsedRealtime()
        var zElapsedMs = current.zeroToHundredElapsedMs
        val targetMps = 27.78f // 100 km/h
        when (zeroToHundredState) {
            ZeroToHundredState.READY -> {
                if (speedMps >= 1.1f && prevSpeedForLaunch < 1.1f) {
                    zeroToHundredState = ZeroToHundredState.TIMING
                    zeroToHundredStartRealtimeMs = realtimeNow
                    zElapsedMs = 0L
                }
            }
            ZeroToHundredState.TIMING -> {
                zElapsedMs = (realtimeNow - zeroToHundredStartRealtimeMs).coerceAtLeast(0L)
                if (speedMps >= targetMps) {
                    zeroToHundredState = ZeroToHundredState.DONE
                    zeroToHundredLastMs = zElapsedMs
                    val recordMs = zElapsedMs
                    scope.launch {
                        settingsRepo.updateBestZeroToHundredIfFaster(recordMs)
                    }
                } else if (speedMps < 0.5f && zElapsedMs > 2000L) {
                    // Aborted run — re-arm automatically
                    zeroToHundredState = ZeroToHundredState.READY
                    zElapsedMs = 0L
                } else if (zElapsedMs > 45_000L) {
                    zeroToHundredState = ZeroToHundredState.READY
                    zElapsedMs = 0L
                }
            }
            ZeroToHundredState.DONE -> {
                if (speedMps < 0.7f) {
                    zeroToHundredState = ZeroToHundredState.READY
                    zElapsedMs = 0L
                }
            }
        }

        // Live Eco / Driving Score (0..100)
        val smoothBonus = (updatedDistance / 1000.0).toInt().coerceAtMost(10)
        val penalty = updatedHardBrake * 7 + updatedHardAccel * 5
        val computedScore = (92 + smoothBonus - penalty).coerceIn(0, 100)

        // All-time top speed persistence
        if (speedMps >= 5f) {
            scope.launch {
                settingsRepo.updateAllTimeTopSpeedIfHigher(speedMps)
            }
        }

        // Real Open-Meteo weather fetch (cached 15 min / 5 km)
        if (weatherJob?.isActive != true) {
            val wLat = location.latitude
            val wLng = location.longitude
            weatherJob = scope.launch {
                val fresh = WeatherRepository.fetchIfNeeded(wLat, wLng)
                if (fresh != null) {
                    _telemetry.update { it.copy(weather = fresh) }
                }
            }
        }

        _telemetry.update {
            it.copy(
                currentSpeedMps = speedMps,
                maxSpeedMps = updatedMaxSpeed,
                distanceMeters = updatedDistance,
                altitudeMeters = if (location.hasAltitude()) location.altitude else it.altitudeMeters,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else it.accuracyMeters,
                bearingDegrees = if (location.hasBearing()) location.bearing else it.bearingDegrees,
                latitude = location.latitude,
                longitude = location.longitude,
                slopePercent = updatedSlope,
                accelerationMps2 = updatedAccel,
                recentStopGoCount = stopTimestamps.size,
                gpsStatus = GpsStatus.ACTIVE,
                activeRoutePoints = updatedRoutePoints,
                hardAccelCount = updatedHardAccel,
                hardBrakeCount = updatedHardBrake,
                elevationGainMeters = updatedElevationGain,
                maxSlopePercent = updatedMaxSlope,
                longitudinalG = smoothedLonG,
                zeroToHundredState = zeroToHundredState,
                zeroToHundredElapsedMs = zElapsedMs,
                zeroToHundredLastMs = zeroToHundredLastMs,
                drivingScore = computedScore,
                weather = WeatherRepository.cached() ?: it.weather
            )
        }
    }

    fun startOrToggleTrip() {
        val current = _telemetry.value
        when (current.tripState) {
            TripState.IDLE -> {
                val startMs = System.currentTimeMillis()
                // Seed the first route point immediately if we already have a real GPS fix
                val seedPoints = if (current.latitude != null && current.longitude != null && routeBuffer.isEmpty()) {
                    val pt = RoutePoint(
                        lat = current.latitude,
                        lng = current.longitude,
                        speedMps = current.currentSpeedMps,
                        altitudeM = current.altitudeMeters ?: 0.0,
                        timestampMs = startMs
                    )
                    routeBuffer.add(pt)
                    routeBuffer.toList()
                } else {
                    current.activeRoutePoints
                }
                _telemetry.update {
                    it.copy(
                        tripState = TripState.RUNNING,
                        tripStartTimeMs = startMs,
                        activeRoutePoints = seedPoints
                    )
                }
                startTimerIfNeeded()
                TripRecordingService.startServiceSafely(
                    appContext,
                    TripRecordingService.ACTION_ENSURE_MONITORING
                )
            }
            TripState.PAUSED -> {
                _telemetry.update { it.copy(tripState = TripState.RUNNING) }
                startTimerIfNeeded()
                TripRecordingService.startServiceSafely(
                    appContext,
                    TripRecordingService.ACTION_ENSURE_MONITORING
                )
            }
            TripState.RUNNING -> {
                _telemetry.update { it.copy(tripState = TripState.PAUSED) }
                stopTimer()
            }
        }
    }

    fun onCarSessionConnected() {
        disconnectSaveJob?.cancel()
        disconnectSaveJob = null
        scope.launch {
            val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
            announceWelcomeIfNeeded(settings)
        }
    }

    fun onCarSessionDisconnected() {
        scheduleAutoSaveAfterDisconnect()
    }

    fun handleBackgroundCarConnectionDetected(status: CarConnectionStatus) {
        disconnectSaveJob?.cancel()
        disconnectSaveJob = null
        _telemetry.update { it.copy(carConnectionStatus = status) }
        scope.launch {
            val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
            if (settings.autoRecordOnCarConnect) {
                if (!hasLocationPermission()) {
                    TripRecordingService.postConnectPromptNotification(appContext)
                } else {
                    // Start the location foreground service so Android keeps GPS recording alive
                    // even if the user never opens YolKokpit on Android Auto or on the phone.
                    val fgsStarted = TripRecordingService.startServiceSafely(
                        appContext,
                        TripRecordingService.ACTION_START_RECORDING
                    )
                    startTracking()
                    startAutoRecordingIfIdle()
                    if (!fgsStarted && !TripRecordingService.hasBackgroundLocationPermission(appContext)) {
                        TripRecordingService.postConnectPromptNotification(appContext)
                    }
                }
            }
            announceWelcomeIfNeeded(settings)
        }
    }

    private fun announceWelcomeIfNeeded(settings: AppSettings) {
        val announcer = com.example.ai.DriveAnnouncer.getInstance(appContext)
        if (!announcer.shouldAnnounceWelcome()) return
        val parts = announcer.buildWelcomeParts(
            driverName = settings.driverName,
            customMessage = settings.welcomeMessage,
            weather = _telemetry.value.weather,
            includeWeather = settings.welcomeIncludeWeather
        )
        val combinedText = parts.joinToString(" ")
        updateLatestAssistantMessage(
            CoPilotMessage(
                id = System.currentTimeMillis(),
                eventType = DrivingEventType.WELCOME,
                text = combinedText
            )
        )
        announcer.speakPartsIfEnabled(parts, settings.assistantVoiceEnabled)
    }

    fun handleBackgroundCarDisconnected() {
        _telemetry.update { it.copy(carConnectionStatus = CarConnectionStatus.NOT_CONNECTED) }
        scheduleAutoSaveAfterDisconnect()
    }

    private fun scheduleAutoSaveAfterDisconnect() {
        disconnectSaveJob?.cancel()
        disconnectSaveJob = scope.launch {
            delay(DISCONNECT_SAVE_GRACE_MS)
            val snap = _telemetry.value
            if (snap.carConnectionStatus != CarConnectionStatus.NOT_CONNECTED) return@launch
            if (snap.tripState == TripState.IDLE) return@launch

            val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrDefault(AppSettings())
            if (!settings.autoRecordOnCarConnect) return@launch

            val meaningful = snap.distanceMeters >= AUTO_SAVE_MIN_METERS ||
                (snap.elapsedSeconds >= AUTO_SAVE_MIN_SECONDS && snap.activeRoutePoints.size >= 2)
            val announcer = com.example.ai.DriveAnnouncer.getInstance(appContext)
            if (meaningful) {
                val savedDist = NavigationHelper.formatDistance(snap.distanceMeters, settings.speedUnit)
                val savedDur = NavigationHelper.formatDurationMinutesTr(snap.elapsedSeconds)
                val id = finishAndSaveTrip(settings.gaugeStyle, customTitle = null)
                if (id != null) {
                    val summary = "Yolculuk kaydedildi: $savedDist · $savedDur"
                    _autoSavedNotifications.tryEmit(summary)
                    TripRecordingService.postAutoSavedNotification(appContext, summary)
                    val farewell = announcer.buildFarewellMessage(
                        driverName = settings.driverName,
                        distanceMeters = snap.distanceMeters,
                        elapsedSeconds = snap.elapsedSeconds,
                        unit = settings.speedUnit
                    )
                    updateLatestAssistantMessage(
                        CoPilotMessage(
                            id = System.currentTimeMillis(),
                            eventType = DrivingEventType.FAREWELL,
                            text = farewell
                        )
                    )
                    announcer.speakIfEnabled(farewell, settings.assistantVoiceEnabled)
                }
            } else {
                if (snap.tripState == TripState.RUNNING) {
                    // Avoid cluttering history with very short parked tests; pause instead.
                    _telemetry.update { it.copy(tripState = TripState.PAUSED) }
                    stopTimer()
                }
                val farewell = announcer.buildFarewellMessage(
                    driverName = settings.driverName,
                    distanceMeters = 0.0,
                    elapsedSeconds = 0L,
                    unit = settings.speedUnit
                )
                updateLatestAssistantMessage(
                    CoPilotMessage(
                        id = System.currentTimeMillis(),
                        eventType = DrivingEventType.FAREWELL,
                        text = farewell
                    )
                )
                announcer.speakIfEnabled(farewell, settings.assistantVoiceEnabled)
            }
            if (_telemetry.value.tripState == TripState.IDLE &&
                _telemetry.value.carConnectionStatus == CarConnectionStatus.NOT_CONNECTED
            ) {
                TripRecordingService.stopServiceSafely(appContext)
            }
        }
    }

    fun startAutoRecordingIfIdle(): Boolean {
        disconnectSaveJob?.cancel()
        disconnectSaveJob = null
        if (_telemetry.value.tripState == TripState.IDLE) {
            startOrToggleTrip()
            return true
        } else if (_telemetry.value.tripState == TripState.PAUSED) {
            startOrToggleTrip()
            return true
        }
        return false
    }

    suspend fun finishAndSaveTrip(gaugeStyle: GaugeStyle, customTitle: String? = null): Long? {
        val snap = _telemetry.value
        if (snap.elapsedSeconds <= 0L && snap.distanceMeters < 1.0 && snap.activeRoutePoints.isEmpty()) {
            return null
        }
        val id = tripHistoryRepo.saveRecordedTrip(
            telemetry = snap,
            gaugeStyle = gaugeStyle,
            customTitle = customTitle
        )
        resetTrip()
        return id
    }

    fun resetZeroToHundred() {
        zeroToHundredState = ZeroToHundredState.READY
        zeroToHundredStartRealtimeMs = 0L
        zeroToHundredLastMs = null
        _telemetry.update {
            it.copy(
                zeroToHundredState = ZeroToHundredState.READY,
                zeroToHundredElapsedMs = 0L,
                zeroToHundredLastMs = null
            )
        }
    }

    fun dismissBreakReminder() {
        breakReminderDismissed = true
        _telemetry.update { it.copy(breakReminderActive = false) }
    }

    fun resetTrip() {
        stopTimer()
        lastFixLocation = null
        lastRoutePointLocation = null
        slopeAnchorLocation = null
        stopTimestamps.clear()
        routeBuffer.clear()
        cruisingStartTimeMs = 0L
        breakReminderDismissed = false
        _telemetry.update {
            it.copy(
                maxSpeedMps = 0f,
                distanceMeters = 0.0,
                elapsedSeconds = 0L,
                slopePercent = 0f,
                accelerationMps2 = 0f,
                recentStopGoCount = 0,
                tripState = TripState.IDLE,
                tripStartTimeMs = 0L,
                activeRoutePoints = emptyList(),
                hardAccelCount = 0,
                hardBrakeCount = 0,
                elevationGainMeters = 0.0,
                maxSlopePercent = 0f,
                drivingScore = 100,
                breakReminderActive = false
            )
        }
        if (_telemetry.value.carConnectionStatus == CarConnectionStatus.NOT_CONNECTED) {
            TripRecordingService.stopServiceSafely(appContext)
        }
    }

    private fun startTimerIfNeeded() {
        if (timerJob?.isActive == true) return
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                if (_telemetry.value.tripState == TripState.RUNNING) {
                    _telemetry.update {
                        val nextSec = it.elapsedSeconds + 1L
                        val zElapsed = if (zeroToHundredState == ZeroToHundredState.TIMING) {
                            (android.os.SystemClock.elapsedRealtime() - zeroToHundredStartRealtimeMs).coerceAtLeast(0L)
                        } else {
                            it.zeroToHundredElapsedMs
                        }
                        val reminder = !breakReminderDismissed && nextSec >= BREAK_REMINDER_SECONDS
                        it.copy(
                            elapsedSeconds = nextSec,
                            zeroToHundredElapsedMs = zElapsed,
                            breakReminderActive = reminder
                        )
                    }
                }
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    companion object {
        private const val CAR_CONNECTION_AUTHORITY = "androidx.car.app.connection"
        private const val AUTO_EVENT_COOLDOWN_MS = 30_000L
        private const val HARD_ACCEL_THRESHOLD_MPS2 = 2.6f
        private const val HARD_BRAKE_THRESHOLD_MPS2 = -3.0f
        private const val SLOPE_MIN_HORIZONTAL_METERS = 25f
        private const val SLOPE_TRIGGER_PERCENT = 4.5f
        private const val STOP_GO_WINDOW_MS = 5 * 60 * 1000L
        private const val ROUTE_POINT_MIN_METERS = 8f
        private const val MAX_IN_MEMORY_ROUTE_POINTS = 800
        private const val DISCONNECT_SAVE_GRACE_MS = 8_000L
        private const val AUTO_SAVE_MIN_METERS = 50.0
        private const val AUTO_SAVE_MIN_SECONDS = 30L
        private const val BREAK_REMINDER_SECONDS = 90 * 60L // 90 minutes continuous drive

        @Volatile
        private var INSTANCE: DriveTelemetryRepository? = null

        fun getInstance(context: Context): DriveTelemetryRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: DriveTelemetryRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
