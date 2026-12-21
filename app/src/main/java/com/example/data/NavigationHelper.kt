package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.car.app.CarContext

object NavigationHelper {

    fun launchPhoneNavigation(context: Context, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val encoded = Uri.encode(clean)
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(geoIntent)
            true
        }.getOrElse {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(webIntent)
                true
            }.getOrDefault(false)
        }
    }

    fun launchCarNavigation(carContext: CarContext, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val encoded = Uri.encode(clean)
        val intent = Intent(CarContext.ACTION_NAVIGATE, Uri.parse("geo:0,0?q=$encoded"))
        return runCatching {
            carContext.startCarApp(intent)
            true
        }.getOrDefault(false)
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun formatDuration(elapsedSeconds: Long): String {
        val hours = elapsedSeconds / 3600L
        val minutes = (elapsedSeconds % 3600L) / 60L
        val seconds = elapsedSeconds % 60L
        return if (hours > 0L) {
            String.format(java.util.Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatDurationMinutesTr(elapsedSeconds: Long): String {
        if (elapsedSeconds < 60L) {
            return if (elapsedSeconds <= 0L) "0 dk" else "$elapsedSeconds sn"
        }
        val totalMinutes = (elapsedSeconds + 30L) / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours sa $minutes dk"
            hours > 0L -> "$hours sa"
            else -> "$totalMinutes dk"
        }
    }

    fun formatDistance(distanceMeters: Double, unit: SpeedUnit): String {
        val converted = distanceMeters * unit.distanceFactorFromMeters
        return String.format(java.util.Locale("tr", "TR"), "%.2f %s", converted, unit.distanceLabel)
    }

    fun formatSpeedInt(speedMps: Float, unit: SpeedUnit): Int {
        return (speedMps * unit.factorFromMps).toInt()
    }

    fun formatSpeedDecimal(speedMps: Double, unit: SpeedUnit): String {
        val converted = speedMps * unit.factorFromMps
        return String.format("%.0f %s", converted, unit.label)
    }
}
