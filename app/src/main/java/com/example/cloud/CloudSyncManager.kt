package com.example.cloud

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.example.data.AppSettings
import com.example.data.ClusterLayoutMode
import com.example.data.ClusterTheme
import com.example.data.DriveProfile
import com.example.data.GaugeStyle
import com.example.data.HumorLevel
import com.example.data.SavedShortcut
import com.example.data.SettingsRepository
import com.example.data.SpeedUnit
import com.example.data.TripHistoryRepository
import com.example.data.db.TripEntity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val TAG = "CloudSyncManager"
private const val SETTINGS_DOC_ID = "settings"
private const val MAX_INITIAL_UPLOAD_TRIPS = 50

data class CloudSyncUiState(
    val isSignedIn: Boolean = false,
    val uid: String? = null,
    val email: String? = null,
    val displayName: String? = null,
    val isSigningIn: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val syncedTripCount: Int = 0,
    val errorMessage: String? = null
)

@Keep
@IgnoreExtraProperties
data class CloudUserConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val speedUnit: String = SpeedUnit.KMH.name,
    val speedLimitValue: Long = 120L,
    val hapticWarningEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val dayModeEnabled: Boolean = false,
    val autoRecordOnCarConnect: Boolean = true,
    val gaugeStyle: String = GaugeStyle.SPORT.name,
    val clusterTheme: String = ClusterTheme.DYNAMIC.name,
    val clusterLayoutMode: String = ClusterLayoutMode.CLASSIC_CENTER.name,
    val driveProfile: String = DriveProfile.PERFORMANCE.name,
    val bestZeroToHundredMs: Long = 0L,
    val allTimeTopSpeedMps: Double = 0.0,
    val driverName: String = "",
    val hasSeenWelcomePrompt: Boolean = false,
    val assistantVoiceEnabled: Boolean = true,
    val assistantCommentaryEnabled: Boolean = true,
    val humorLevel: String = HumorLevel.WITTY.name,
    val homeLabel: String = "Ev",
    val homeAddress: String = "",
    val workLabel: String = "İş",
    val workAddress: String = "",
    val favLabel: String = "Favori",
    val favAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toAppSettings(local: AppSettings): AppSettings {
        val unit = enumValues<SpeedUnit>().firstOrNull { it.name == speedUnit } ?: SpeedUnit.KMH
        val gauge = enumValues<GaugeStyle>().firstOrNull { it.name == gaugeStyle } ?: GaugeStyle.SPORT
        val theme = enumValues<ClusterTheme>().firstOrNull { it.name == clusterTheme } ?: ClusterTheme.DYNAMIC
        val layout = enumValues<ClusterLayoutMode>().firstOrNull { it.name == clusterLayoutMode } ?: ClusterLayoutMode.CLASSIC_CENTER
        val profile = enumValues<DriveProfile>().firstOrNull { it.name == driveProfile } ?: DriveProfile.PERFORMANCE
        val humor = enumValues<HumorLevel>().firstOrNull { it.name == humorLevel } ?: HumorLevel.WITTY

        // Preserve fastest 0-100 and highest top speed across devices so records never regress
        val best0100 = when {
            bestZeroToHundredMs > 0L && local.bestZeroToHundredMs > 0L -> minOf(bestZeroToHundredMs, local.bestZeroToHundredMs)
            bestZeroToHundredMs > 0L -> bestZeroToHundredMs
            else -> local.bestZeroToHundredMs
        }
        val topSpeed = maxOf(allTimeTopSpeedMps.toFloat(), local.allTimeTopSpeedMps)

        return AppSettings(
            speedUnit = unit,
            speedLimitValue = speedLimitValue.toInt().coerceIn(30, 220),
            hapticWarningEnabled = hapticWarningEnabled,
            keepScreenOn = keepScreenOn,
            dayModeEnabled = dayModeEnabled,
            autoRecordOnCarConnect = autoRecordOnCarConnect,
            gaugeStyle = gauge,
            clusterTheme = theme,
            clusterLayoutMode = layout,
            driveProfile = profile,
            bestZeroToHundredMs = best0100,
            allTimeTopSpeedMps = topSpeed,
            driverName = driverName.ifBlank { local.driverName },
            welcomeMessage = local.welcomeMessage,
            welcomeIncludeWeather = local.welcomeIncludeWeather,
            hasSeenWelcomePrompt = hasSeenWelcomePrompt || local.hasSeenWelcomePrompt,
            assistantVoiceEnabled = assistantVoiceEnabled,
            assistantCommentaryEnabled = assistantCommentaryEnabled,
            humorLevel = humor,
            homeShortcut = SavedShortcut("home", "Ev", homeLabel.ifBlank { "Ev" }, homeAddress),
            workShortcut = SavedShortcut("work", "İş", workLabel.ifBlank { "İş" }, workAddress),
            favoriteShortcut = SavedShortcut("favorite", "Favori", favLabel.ifBlank { "Favori" }, favAddress)
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudTrip(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Sürüş",
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 0L,
    val durationSeconds: Long = 0L,
    val distanceMeters: Double = 0.0,
    val avgSpeedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val maxSlopePercent: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val hardBrakeCount: Long = 0L,
    val hardAccelCount: Long = 0L,
    val stopGoCount: Long = 0L,
    val startLat: Double? = null,
    val startLng: Double? = null,
    val endLat: Double? = null,
    val endLng: Double? = null,
    val routePointsCount: Long = 0L,
    val encodedRoute: String = "",
    val gaugeStyleName: String = GaugeStyle.SPORT.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toTripEntity(): TripEntity {
        return TripEntity(
            id = 0L,
            title = title.ifBlank { "Sürüş" }.take(120),
            startTimeMs = startTimeMs,
            endTimeMs = maxOf(endTimeMs, startTimeMs),
            durationSeconds = durationSeconds.coerceAtLeast(0L),
            distanceMeters = distanceMeters.coerceAtLeast(0.0),
            avgSpeedMps = avgSpeedMps.coerceAtLeast(0.0),
            maxSpeedMps = maxSpeedMps.toFloat().coerceAtLeast(0f),
            maxSlopePercent = maxSlopePercent.toFloat().coerceIn(-100f, 100f),
            elevationGainMeters = elevationGainMeters.coerceAtLeast(0.0),
            hardBrakeCount = hardBrakeCount.toInt().coerceAtLeast(0),
            hardAccelCount = hardAccelCount.toInt().coerceAtLeast(0),
            stopGoCount = stopGoCount.toInt().coerceAtLeast(0),
            startLat = startLat,
            startLng = startLng,
            endLat = endLat,
            endLng = endLng,
            routePointsCount = routePointsCount.toInt().coerceAtLeast(0),
            encodedRoute = encodedRoute,
            gaugeStyleName = gaugeStyleName.ifBlank { GaugeStyle.SPORT.name }.take(40)
        )
    }
}

/**
 * Bidirectional cloud backup & sync engine for YolKokpit.
 * Uses the provisioned named Firestore database (R.string.firestore_database_id) exclusively,
 * and gates every single Firestore operation behind authenticated Google Sign-In UID.
 */
class CloudSyncManager private constructor(private val appContext: Context) {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        appContext.getString(R.string.firestore_database_id)
    )
    private val auth: FirebaseAuth = Firebase.auth
    private val settingsRepo = SettingsRepository.getInstance(appContext)
    private val tripHistoryRepo = TripHistoryRepository.getInstance(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _syncState = MutableStateFlow(CloudSyncUiState())
    val syncState: StateFlow<CloudSyncUiState> = _syncState.asStateFlow()

    private var configListenerJob: Job? = null
    private var tripsListenerJob: Job? = null
    private var settingsPushJob: Job? = null
    @Volatile
    private var isApplyingRemoteSettings = false
    @Volatile
    private var hasSyncedConfigDoc = false

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user != null && user.uid.isNotBlank()) {
            val previousUid = _syncState.value.uid
            _syncState.update {
                it.copy(
                    isSignedIn = true,
                    uid = user.uid,
                    email = user.email,
                    displayName = user.displayName,
                    isSigningIn = false,
                    errorMessage = null
                )
            }
            if (previousUid != user.uid) {
                startSyncForUser(user.uid)
            }
        } else {
            detachListeners()
            hasSyncedConfigDoc = false
            _syncState.value = CloudSyncUiState()
        }
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Google hesabıyla giriş yapılmadı.")
        }
        return uid
    }

    private fun configDocRef(uid: String) =
        db.collection("users").document(uid).collection("config").document(SETTINGS_DOC_ID)

    private fun tripsColRef(uid: String) =
        db.collection("users").document(uid).collection("trips")

    private fun tripDocId(startTimeMs: Long): String = "trip_${startTimeMs.coerceAtLeast(1L)}"

    fun setSigningIn(active: Boolean) {
        _syncState.update { it.copy(isSigningIn = active, errorMessage = if (active) null else it.errorMessage) }
    }

    fun setAuthError(message: String) {
        _syncState.update { it.copy(isSigningIn = false, errorMessage = message) }
    }

    fun detachListeners() {
        configListenerJob?.cancel()
        configListenerJob = null
        tripsListenerJob?.cancel()
        tripsListenerJob = null
        settingsPushJob?.cancel()
        settingsPushJob = null
    }

    private fun startSyncForUser(uid: String) {
        detachListeners()
        scope.launch {
            syncAllNowInternal(uid)
            observeRemoteConfig(uid)
            observeRemoteTrips(uid)
        }
    }

    fun syncNow() {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        scope.launch {
            syncAllNowInternal(uid)
        }
    }

    private suspend fun syncAllNowInternal(uid: String) {
        _syncState.update { it.copy(isSyncing = true, errorMessage = null) }
        try {
            // 1. Sync settings/records/shortcuts
            val localSettings = settingsRepo.settingsFlow.first()
            val configSnap = configDocRef(uid).get().await()
            if (configSnap.exists()) {
                hasSyncedConfigDoc = true
                val cloudCfg = configSnap.toObject(CloudUserConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (cloudCfg != null) {
                    val merged = cloudCfg.toAppSettings(localSettings)
                    isApplyingRemoteSettings = true
                    try {
                        settingsRepo.applySyncedSettings(merged)
                    } finally {
                        delay(300L)
                        isApplyingRemoteSettings = false
                    }
                    // If local had better records or missing name filled, push back merged state
                    if (merged.bestZeroToHundredMs != cloudCfg.bestZeroToHundredMs ||
                        merged.allTimeTopSpeedMps != cloudCfg.allTimeTopSpeedMps.toFloat()
                    ) {
                        pushSettingsInternal(uid, merged)
                    }
                }
            } else {
                pushSettingsInternal(uid, localSettings)
            }

            // 2. Merge recorded trips bidirectionally by startTimeMs (zero duplicates)
            val localTrips = tripHistoryRepo.getAllTripsOnce()
            val cloudSnap = tripsColRef(uid).get().await()
            val cloudByStartMs = HashMap<Long, CloudTrip>()
            for (doc in cloudSnap.documents) {
                val trip = doc.toObject(CloudTrip::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (trip != null && trip.startTimeMs > 0L) {
                    cloudByStartMs[trip.startTimeMs] = trip
                }
            }

            // Pull missing or renamed cloud trips into local Room
            for (cloudTrip in cloudByStartMs.values) {
                tripHistoryRepo.syncCloudTrip(cloudTrip.toTripEntity())
            }
            // Upload missing local trips to cloud (capped for fast initial sync)
            val toUpload = localTrips.filter { it.startTimeMs > 0L && it.startTimeMs !in cloudByStartMs }
                .sortedByDescending { it.startTimeMs }
                .take(MAX_INITIAL_UPLOAD_TRIPS)
            for (trip in toUpload) {
                upsertTripInternal(uid, trip)
            }

            val totalCloudCount = cloudByStartMs.size + toUpload.size
            _syncState.update {
                it.copy(
                    isSyncing = false,
                    lastSyncedAtMs = System.currentTimeMillis(),
                    syncedTripCount = totalCloudCount,
                    errorMessage = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            _syncState.update {
                it.copy(
                    isSyncing = false,
                    errorMessage = "Eşitleme başarısız: internet bağlantını kontrol et."
                )
            }
        }
    }

    private fun observeRemoteConfig(uid: String) {
        val path = "users/$uid/config/$SETTINGS_DOC_ID"
        configListenerJob = scope.launch {
            configDocRef(uid)
                .snapshots()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, path)
                        _syncState.update { it.copy(errorMessage = "Ayarlar dinlenirken bağlantı kesildi.") }
                    }
                }
                .collect { snap ->
                    if (auth.currentUser?.uid != uid || !snap.exists()) return@collect
                    hasSyncedConfigDoc = true
                    if (snap.metadata.hasPendingWrites()) return@collect
                    val cloudCfg = snap.toObject(CloudUserConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: return@collect
                    val localSettings = settingsRepo.settingsFlow.first()
                    val merged = cloudCfg.toAppSettings(localSettings)
                    if (merged != localSettings) {
                        isApplyingRemoteSettings = true
                        try {
                            settingsRepo.applySyncedSettings(merged)
                            _syncState.update { it.copy(lastSyncedAtMs = System.currentTimeMillis()) }
                        } finally {
                            delay(300L)
                            isApplyingRemoteSettings = false
                        }
                    }
                }
        }
    }

    private fun observeRemoteTrips(uid: String) {
        val path = "users/$uid/trips"
        tripsListenerJob = scope.launch {
            tripsColRef(uid)
                .snapshots()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                }
                .collect { snap ->
                    if (auth.currentUser?.uid != uid) return@collect
                    val remoteTrips = snap.toObjects(CloudTrip::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    for (trip in remoteTrips) {
                        if (trip.startTimeMs > 0L) {
                            tripHistoryRepo.syncCloudTrip(trip.toTripEntity())
                        }
                    }
                    _syncState.update { it.copy(syncedTripCount = remoteTrips.size) }
                }
        }
    }

    /**
     * Debounced push whenever local settings change while signed in.
     */
    fun scheduleSettingsPush(settings: AppSettings) {
        if (isApplyingRemoteSettings) return
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        settingsPushJob?.cancel()
        settingsPushJob = scope.launch {
            delay(800L)
            if (isApplyingRemoteSettings || auth.currentUser?.uid != uid) return@launch
            val result = pushSettingsInternal(uid, settings)
            if (result.isSuccess) {
                _syncState.update { it.copy(lastSyncedAtMs = System.currentTimeMillis(), errorMessage = null) }
            }
        }
    }

    private suspend fun pushSettingsInternal(uid: String, settings: AppSettings): Result<Unit> {
        val docRef = configDocRef(uid)
        return try {
            requireUserId()
            val updateMap = buildSettingsMap(settings)
            if (hasSyncedConfigDoc) {
                docRef.update(updateMap).await()
            } else {
                val createMap = updateMap + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
                hasSyncedConfigDoc = true
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // If update failed because doc was deleted externally, retry create once
            if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                return try {
                    val createMap = buildSettingsMap(settings) + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    docRef.set(createMap).await()
                    hasSyncedConfigDoc = true
                    Result.success(Unit)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (retryErr: Exception) {
                    handleFirestoreError(retryErr, OperationType.CREATE, docRef.path)
                    Result.failure(retryErr)
                }
            }
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    private fun buildSettingsMap(s: AppSettings): Map<String, Any> = mapOf(
        "speedUnit" to s.speedUnit.name,
        "speedLimitValue" to s.speedLimitValue.coerceIn(30, 220),
        "hapticWarningEnabled" to s.hapticWarningEnabled,
        "keepScreenOn" to s.keepScreenOn,
        "dayModeEnabled" to s.dayModeEnabled,
        "autoRecordOnCarConnect" to s.autoRecordOnCarConnect,
        "gaugeStyle" to s.gaugeStyle.name.take(40),
        "clusterTheme" to s.clusterTheme.name.take(40),
        "clusterLayoutMode" to s.clusterLayoutMode.name.take(40),
        "driveProfile" to s.driveProfile.name.take(40),
        "bestZeroToHundredMs" to s.bestZeroToHundredMs.coerceIn(0L, 60_000L),
        "allTimeTopSpeedMps" to s.allTimeTopSpeedMps.toDouble().coerceIn(0.0, 200.0),
        "driverName" to s.driverName.trim().take(60),
        "hasSeenWelcomePrompt" to s.hasSeenWelcomePrompt,
        "assistantVoiceEnabled" to s.assistantVoiceEnabled,
        "assistantCommentaryEnabled" to s.assistantCommentaryEnabled,
        "humorLevel" to s.humorLevel.name.take(40),
        "homeLabel" to s.homeShortcut.label.trim().take(60),
        "homeAddress" to s.homeShortcut.address.trim().take(300),
        "workLabel" to s.workShortcut.label.trim().take(60),
        "workAddress" to s.workShortcut.address.trim().take(300),
        "favLabel" to s.favoriteShortcut.label.trim().take(60),
        "favAddress" to s.favoriteShortcut.address.trim().take(300),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun pushTripAsync(trip: TripEntity) {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        if (trip.startTimeMs <= 0L) return
        scope.launch {
            upsertTripInternal(uid, trip)
        }
    }

    private suspend fun upsertTripInternal(uid: String, trip: TripEntity): Result<Unit> {
        val id = tripDocId(trip.startTimeMs)
        val docRef = tripsColRef(uid).document(id)
        return try {
            requireUserId()
            val mutablePayload = linkedMapOf<String, Any?>(
                "title" to trip.title.trim().ifBlank { "Sürüş" }.take(120),
                "endTimeMs" to maxOf(trip.endTimeMs, trip.startTimeMs),
                "durationSeconds" to trip.durationSeconds.coerceIn(0L, 604_800L),
                "distanceMeters" to trip.distanceMeters.coerceIn(0.0, 10_000_000.0),
                "avgSpeedMps" to trip.avgSpeedMps.coerceIn(0.0, 200.0),
                "maxSpeedMps" to trip.maxSpeedMps.toDouble().coerceIn(0.0, 200.0),
                "maxSlopePercent" to trip.maxSlopePercent.toDouble().coerceIn(-100.0, 100.0),
                "elevationGainMeters" to trip.elevationGainMeters.coerceIn(0.0, 50_000.0),
                "hardBrakeCount" to trip.hardBrakeCount.coerceIn(0, 10_000),
                "hardAccelCount" to trip.hardAccelCount.coerceIn(0, 10_000),
                "stopGoCount" to trip.stopGoCount.coerceIn(0, 10_000),
                "startLat" to trip.startLat?.coerceIn(-90.0, 90.0),
                "startLng" to trip.startLng?.coerceIn(-180.0, 180.0),
                "endLat" to trip.endLat?.coerceIn(-90.0, 90.0),
                "endLng" to trip.endLng?.coerceIn(-180.0, 180.0),
                "routePointsCount" to trip.routePointsCount.coerceIn(0, 2_000),
                "encodedRoute" to trip.encodedRoute.take(200_000),
                "gaugeStyleName" to trip.gaugeStyleName.ifBlank { GaugeStyle.SPORT.name }.take(40),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            if (docRef.get().await().exists()) {
                docRef.update(mutablePayload).await()
            } else {
                val createPayload = mutablePayload + mapOf(
                    "userId" to uid,
                    "startTimeMs" to trip.startTimeMs,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    fun renameTripAsync(startTimeMs: Long, newTitle: String) {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty() || startTimeMs <= 0L) return
        val docRef = tripsColRef(uid).document(tripDocId(startTimeMs))
        scope.launch {
            try {
                requireUserId()
                docRef.update(
                    mapOf("title" to clean, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            }
        }
    }

    fun deleteTripAsync(startTimeMs: Long) {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        if (startTimeMs <= 0L) return
        val docRef = tripsColRef(uid).document(tripDocId(startTimeMs))
        scope.launch {
            try {
                requireUserId()
                docRef.delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, docRef.path)
            }
        }
    }

    fun clearAllTripsAsync() {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        scope.launch {
            try {
                requireUserId()
                val snap = tripsColRef(uid).get().await()
                for (doc in snap.documents) {
                    doc.reference.delete().await()
                }
                _syncState.update { it.copy(syncedTripCount = 0, lastSyncedAtMs = System.currentTimeMillis()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, "users/$uid/trips")
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: CloudSyncManager? = null

        fun getInstance(context: Context): CloudSyncManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CloudSyncManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
