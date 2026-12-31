package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.yokKokpitDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "yolkokpit_preferences"
)

class SettingsRepository private constructor(private val context: Context) {

    private object Keys {
        val SPEED_UNIT = stringPreferencesKey("speed_unit")
        val SPEED_LIMIT = intPreferencesKey("speed_limit")
        val HAPTIC_WARNING = booleanPreferencesKey("haptic_warning")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val DAY_MODE = booleanPreferencesKey("day_mode")
        val AUTO_RECORD_ON_CAR_CONNECT = booleanPreferencesKey("auto_record_on_car_connect")
        val GAUGE_STYLE = stringPreferencesKey("gauge_style")
        val CLUSTER_THEME = stringPreferencesKey("cluster_theme")
        val CLUSTER_LAYOUT = stringPreferencesKey("cluster_layout_mode")
        val DRIVE_PROFILE = stringPreferencesKey("drive_profile")
        val BEST_ZERO_TO_HUNDRED_MS = androidx.datastore.preferences.core.longPreferencesKey("best_zero_to_hundred_ms")
        val ALL_TIME_TOP_SPEED_MPS = androidx.datastore.preferences.core.floatPreferencesKey("all_time_top_speed_mps")

        val DRIVER_NAME = stringPreferencesKey("driver_name")
        val WELCOME_MESSAGE = stringPreferencesKey("welcome_message")
        val WELCOME_INCLUDE_WEATHER = booleanPreferencesKey("welcome_include_weather")
        val HAS_SEEN_WELCOME = booleanPreferencesKey("has_seen_welcome")
        val ASSISTANT_VOICE = booleanPreferencesKey("assistant_voice")
        val ASSISTANT_AUTO_COMMENT = booleanPreferencesKey("assistant_auto_comment")
        val HUMOR_LEVEL = stringPreferencesKey("humor_level")

        val HOME_LABEL = stringPreferencesKey("home_label")
        val HOME_ADDRESS = stringPreferencesKey("home_address")
        val WORK_LABEL = stringPreferencesKey("work_label")
        val WORK_ADDRESS = stringPreferencesKey("work_address")
        val FAV_LABEL = stringPreferencesKey("fav_label")
        val FAV_ADDRESS = stringPreferencesKey("fav_address")
    }

    val settingsFlow: Flow<AppSettings> = context.yokKokpitDataStore.data.map { prefs ->
        val unitName = prefs[Keys.SPEED_UNIT] ?: SpeedUnit.KMH.name
        val unit = runCatching { SpeedUnit.valueOf(unitName) }.getOrDefault(SpeedUnit.KMH)
        val humorName = prefs[Keys.HUMOR_LEVEL] ?: HumorLevel.WITTY.name
        val humor = runCatching { HumorLevel.valueOf(humorName) }.getOrDefault(HumorLevel.WITTY)
        val gaugeName = prefs[Keys.GAUGE_STYLE] ?: GaugeStyle.SPORT.name
        val gaugeStyle = runCatching { GaugeStyle.valueOf(gaugeName) }.getOrDefault(GaugeStyle.SPORT)
        val themeName = prefs[Keys.CLUSTER_THEME] ?: ClusterTheme.DYNAMIC.name
        val clusterTheme = runCatching { ClusterTheme.valueOf(themeName) }.getOrDefault(ClusterTheme.DYNAMIC)
        val layoutName = prefs[Keys.CLUSTER_LAYOUT] ?: ClusterLayoutMode.CLASSIC_CENTER.name
        val clusterLayout = runCatching { ClusterLayoutMode.valueOf(layoutName) }.getOrDefault(ClusterLayoutMode.CLASSIC_CENTER)
        val profileName = prefs[Keys.DRIVE_PROFILE] ?: DriveProfile.PERFORMANCE.name
        val driveProfile = runCatching { DriveProfile.valueOf(profileName) }.getOrDefault(DriveProfile.PERFORMANCE)
        AppSettings(
            speedUnit = unit,
            speedLimitValue = prefs[Keys.SPEED_LIMIT] ?: 120,
            hapticWarningEnabled = prefs[Keys.HAPTIC_WARNING] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            dayModeEnabled = prefs[Keys.DAY_MODE] ?: false,
            autoRecordOnCarConnect = prefs[Keys.AUTO_RECORD_ON_CAR_CONNECT] ?: true,
            gaugeStyle = gaugeStyle,
            clusterTheme = clusterTheme,
            clusterLayoutMode = clusterLayout,
            driveProfile = driveProfile,
            bestZeroToHundredMs = prefs[Keys.BEST_ZERO_TO_HUNDRED_MS] ?: 0L,
            allTimeTopSpeedMps = prefs[Keys.ALL_TIME_TOP_SPEED_MPS] ?: 0f,
            driverName = prefs[Keys.DRIVER_NAME] ?: "",
            welcomeMessage = prefs[Keys.WELCOME_MESSAGE] ?: "",
            welcomeIncludeWeather = prefs[Keys.WELCOME_INCLUDE_WEATHER] ?: true,
            hasSeenWelcomePrompt = prefs[Keys.HAS_SEEN_WELCOME] ?: false,
            assistantVoiceEnabled = prefs[Keys.ASSISTANT_VOICE] ?: true,
            assistantCommentaryEnabled = prefs[Keys.ASSISTANT_AUTO_COMMENT] ?: true,
            humorLevel = humor,
            homeShortcut = SavedShortcut(
                id = "home",
                defaultLabel = "Ev",
                label = prefs[Keys.HOME_LABEL]?.takeIf { it.isNotBlank() } ?: "Ev",
                address = prefs[Keys.HOME_ADDRESS] ?: ""
            ),
            workShortcut = SavedShortcut(
                id = "work",
                defaultLabel = "İş",
                label = prefs[Keys.WORK_LABEL]?.takeIf { it.isNotBlank() } ?: "İş",
                address = prefs[Keys.WORK_ADDRESS] ?: ""
            ),
            favoriteShortcut = SavedShortcut(
                id = "favorite",
                defaultLabel = "Favori",
                label = prefs[Keys.FAV_LABEL]?.takeIf { it.isNotBlank() } ?: "Favori",
                address = prefs[Keys.FAV_ADDRESS] ?: ""
            )
        )
    }

    suspend fun setSpeedUnit(unit: SpeedUnit) {
        context.yokKokpitDataStore.edit { it[Keys.SPEED_UNIT] = unit.name }
    }

    suspend fun setSpeedLimit(limit: Int) {
        context.yokKokpitDataStore.edit { it[Keys.SPEED_LIMIT] = limit.coerceIn(30, 220) }
    }

    suspend fun setHapticWarningEnabled(enabled: Boolean) {
        context.yokKokpitDataStore.edit { it[Keys.HAPTIC_WARNING] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.yokKokpitDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setDayModeEnabled(enabled: Boolean) {
        context.yokKokpitDataStore.edit { it[Keys.DAY_MODE] = enabled }
    }

    suspend fun setAutoRecordOnCarConnect(enabled: Boolean) {
        context.yokKokpitDataStore.edit { it[Keys.AUTO_RECORD_ON_CAR_CONNECT] = enabled }
    }

    suspend fun setGaugeStyle(style: GaugeStyle) {
        context.yokKokpitDataStore.edit { it[Keys.GAUGE_STYLE] = style.name }
    }

    suspend fun setClusterTheme(theme: ClusterTheme) {
        context.yokKokpitDataStore.edit { it[Keys.CLUSTER_THEME] = theme.name }
    }

    suspend fun setClusterLayoutMode(mode: ClusterLayoutMode) {
        context.yokKokpitDataStore.edit { it[Keys.CLUSTER_LAYOUT] = mode.name }
    }

    suspend fun applyDriveProfile(profile: DriveProfile) {
        context.yokKokpitDataStore.edit { prefs ->
            prefs[Keys.DRIVE_PROFILE] = profile.name
            prefs[Keys.CLUSTER_LAYOUT] = profile.layoutMode.name
            prefs[Keys.GAUGE_STYLE] = profile.gaugeStyle.name
            prefs[Keys.CLUSTER_THEME] = profile.theme.name
            prefs[Keys.HUMOR_LEVEL] = profile.humorLevel.name
        }
    }

    suspend fun updateBestZeroToHundredIfFaster(elapsedMs: Long) {
        if (elapsedMs < 1500L || elapsedMs > 60_000L) return
        context.yokKokpitDataStore.edit { prefs ->
            val prev = prefs[Keys.BEST_ZERO_TO_HUNDRED_MS] ?: 0L
            if (prev == 0L || elapsedMs < prev) {
                prefs[Keys.BEST_ZERO_TO_HUNDRED_MS] = elapsedMs
            }
        }
    }

    suspend fun applySyncedSettings(s: AppSettings) {
        context.yokKokpitDataStore.edit { prefs ->
            prefs[Keys.SPEED_UNIT] = s.speedUnit.name
            prefs[Keys.SPEED_LIMIT] = s.speedLimitValue.coerceIn(30, 220)
            prefs[Keys.HAPTIC_WARNING] = s.hapticWarningEnabled
            prefs[Keys.KEEP_SCREEN_ON] = s.keepScreenOn
            prefs[Keys.DAY_MODE] = s.dayModeEnabled
            prefs[Keys.AUTO_RECORD_ON_CAR_CONNECT] = s.autoRecordOnCarConnect
            prefs[Keys.GAUGE_STYLE] = s.gaugeStyle.name
            prefs[Keys.CLUSTER_THEME] = s.clusterTheme.name
            prefs[Keys.CLUSTER_LAYOUT] = s.clusterLayoutMode.name
            prefs[Keys.DRIVE_PROFILE] = s.driveProfile.name
            prefs[Keys.BEST_ZERO_TO_HUNDRED_MS] = s.bestZeroToHundredMs.coerceIn(0L, 60_000L)
            prefs[Keys.ALL_TIME_TOP_SPEED_MPS] = s.allTimeTopSpeedMps.coerceIn(0f, 200f)
            prefs[Keys.DRIVER_NAME] = s.driverName.trim()
            prefs[Keys.WELCOME_MESSAGE] = s.welcomeMessage.trim()
            prefs[Keys.WELCOME_INCLUDE_WEATHER] = s.welcomeIncludeWeather
            prefs[Keys.HAS_SEEN_WELCOME] = s.hasSeenWelcomePrompt
            prefs[Keys.ASSISTANT_VOICE] = s.assistantVoiceEnabled
            prefs[Keys.ASSISTANT_AUTO_COMMENT] = s.assistantCommentaryEnabled
            prefs[Keys.HUMOR_LEVEL] = s.humorLevel.name
            prefs[Keys.HOME_LABEL] = s.homeShortcut.label.ifBlank { "Ev" }
            prefs[Keys.HOME_ADDRESS] = s.homeShortcut.address
            prefs[Keys.WORK_LABEL] = s.workShortcut.label.ifBlank { "İş" }
            prefs[Keys.WORK_ADDRESS] = s.workShortcut.address
            prefs[Keys.FAV_LABEL] = s.favoriteShortcut.label.ifBlank { "Favori" }
            prefs[Keys.FAV_ADDRESS] = s.favoriteShortcut.address
        }
    }

    suspend fun updateAllTimeTopSpeedIfHigher(speedMps: Float) {
        if (speedMps < 1f) return
        context.yokKokpitDataStore.edit { prefs ->
            val prev = prefs[Keys.ALL_TIME_TOP_SPEED_MPS] ?: 0f
            if (speedMps > prev) {
                prefs[Keys.ALL_TIME_TOP_SPEED_MPS] = speedMps
            }
        }
    }

    suspend fun setDriverName(name: String, markWelcomeSeen: Boolean = true) {
        context.yokKokpitDataStore.edit {
            it[Keys.DRIVER_NAME] = name.trim()
            if (markWelcomeSeen) {
                it[Keys.HAS_SEEN_WELCOME] = true
            }
        }
    }

    suspend fun setWelcomeMessage(message: String) {
        context.yokKokpitDataStore.edit {
            it[Keys.WELCOME_MESSAGE] = message.trim().take(180)
        }
    }

    suspend fun setWelcomeIncludeWeather(enabled: Boolean) {
        context.yokKokpitDataStore.edit {
            it[Keys.WELCOME_INCLUDE_WEATHER] = enabled
        }
    }

    suspend fun markWelcomePromptSeen() {
        context.yokKokpitDataStore.edit { it[Keys.HAS_SEEN_WELCOME] = true }
    }

    suspend fun setAssistantVoiceEnabled(enabled: Boolean) {
        context.yokKokpitDataStore.edit { it[Keys.ASSISTANT_VOICE] = enabled }
    }

    suspend fun setAssistantCommentaryEnabled(enabled: Boolean) {
        context.yokKokpitDataStore.edit { it[Keys.ASSISTANT_AUTO_COMMENT] = enabled }
    }

    suspend fun setHumorLevel(level: HumorLevel) {
        context.yokKokpitDataStore.edit { it[Keys.HUMOR_LEVEL] = level.name }
    }

    suspend fun saveShortcut(id: String, label: String, address: String) {
        val cleanLabel = label.trim()
        val cleanAddress = address.trim()
        context.yokKokpitDataStore.edit { prefs ->
            when (id) {
                "home" -> {
                    prefs[Keys.HOME_LABEL] = cleanLabel.ifBlank { "Ev" }
                    prefs[Keys.HOME_ADDRESS] = cleanAddress
                }
                "work" -> {
                    prefs[Keys.WORK_LABEL] = cleanLabel.ifBlank { "İş" }
                    prefs[Keys.WORK_ADDRESS] = cleanAddress
                }
                "favorite" -> {
                    prefs[Keys.FAV_LABEL] = cleanLabel.ifBlank { "Favori" }
                    prefs[Keys.FAV_ADDRESS] = cleanAddress
                }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
