package com.example.midnightlandnavigation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.example.midnightlandnavigation.ui.theme.MidnightLandNavigationTheme

internal enum class NavigationTab(val label: Int) {
    COMPASS(R.string.compass_tab),
    GPS(R.string.gps_tab),
}

internal enum class GpsState {
    UNAVAILABLE, NEEDS_PERMISSION, DISABLED, ENABLED,
}

class MainActivity : ComponentActivity() {
    private val preferences by lazy { getSharedPreferences("navigation", MODE_PRIVATE) }
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private var tab by mutableStateOf(NavigationTab.COMPASS)
    private var declinationMode by mutableStateOf(DeclinationMode.MAGNETIC)
    private var manualDeclination by mutableStateOf(0f)
    private var coordinateFormat by mutableStateOf(CoordinateFormat.DECIMAL_DEGREES)
    private var accuracyInFeet by mutableStateOf(false)

    private var compassReading by mutableStateOf(CompassReading())
    private var hasCompass by mutableStateOf(true)
    private val compass by lazy {
        CompassSensor(getSystemService(SensorManager::class.java), ::screenRotation) {
            compassReading = it
        }
    }
    private var listeningForCompass = false

    private var gpsState by mutableStateOf(GpsState.NEEDS_PERMISSION)
    private var fix by mutableStateOf<Location?>(null)
    private var listeningForGps = false
    private var foreground = false

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            updateGpsSubscription()
        }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val previousTime = fix?.elapsedRealtimeNanos ?: 0
            if (listeningForGps && gpsState == GpsState.ENABLED &&
                location.elapsedRealtimeNanos >= previousTime
            ) {
                fix = location
            }
        }

        override fun onProviderEnabled(provider: String) = refreshGpsState()

        override fun onProviderDisabled(provider: String) = refreshGpsState()

        @Deprecated("Needed by Android 9 and older")
        override fun onStatusChanged(provider: String, status: Int, extras: Bundle?) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val previousTab = savedInstanceState?.getString("tab")
        tab = NavigationTab.entries.firstOrNull { it.name == previousTab } ?: NavigationTab.COMPASS
        declinationMode = preferences.getEnum("declinationMode", DeclinationMode.MAGNETIC)
        manualDeclination = preferences.getFloat("manualDeclination", 0f)
        coordinateFormat = preferences.getEnum("coordinateFormat", CoordinateFormat.DECIMAL_DEGREES)
        accuracyInFeet = preferences.getBoolean("accuracyInFeet", false)
        refreshGpsState()
        enableEdgeToEdge()
        setContent {
            MidnightLandNavigationTheme {
                NavigationScreen(
                    tab = tab,
                    onTabChanged = {
                        tab = it
                        updateCompassSubscription()
                        updateGpsSubscription()
                    },
                    compassReading = compassReading,
                    hasCompass = hasCompass,
                    declinationMode = declinationMode,
                    manualDeclination = manualDeclination,
                    onDeclinationChanged = ::saveDeclination,
                    gpsState = gpsState,
                    fix = fix,
                    onGpsAction = ::enableGps,
                    coordinateFormat = coordinateFormat,
                    onCoordinateFormatChanged = {
                        coordinateFormat = it
                        preferences.edit { putString("coordinateFormat", it.name) }
                    },
                    accuracyInFeet = accuracyInFeet,
                    onAccuracyUnitChanged = {
                        accuracyInFeet = it
                        preferences.edit { putBoolean("accuracyInFeet", it) }
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("tab", tab.name)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        updateCompassSubscription()
        updateGpsSubscription()
    }

    override fun onPause() {
        foreground = false
        updateCompassSubscription()
        updateGpsSubscription()
        super.onPause()
    }

    @Suppress("DEPRECATION")
    private fun screenRotation(): Int = windowManager.defaultDisplay.rotation

    private fun updateCompassSubscription() {
        val needsCompass = foreground && tab == NavigationTab.COMPASS
        if (needsCompass && !listeningForCompass) {
            hasCompass = compass.start()
            listeningForCompass = hasCompass
        } else if (!needsCompass && listeningForCompass) {
            compass.stop()
            listeningForCompass = false
            compassReading = CompassReading()
        }
    }

    private fun hasPreciseLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun refreshGpsState() {
        gpsState = when {
            LocationManager.GPS_PROVIDER !in locations.allProviders -> GpsState.UNAVAILABLE
            !hasPreciseLocation() -> GpsState.NEEDS_PERMISSION
            !locations.isProviderEnabled(LocationManager.GPS_PROVIDER) -> GpsState.DISABLED
            else -> GpsState.ENABLED
        }
        if (gpsState == GpsState.NEEDS_PERMISSION) fix = null
    }

    @SuppressLint("MissingPermission")
    private fun updateGpsSubscription() {
        refreshGpsState()
        val needsGps = foreground && (tab == NavigationTab.GPS || declinationMode == DeclinationMode.GPS)
        val canListen = needsGps && hasPreciseLocation() && gpsState != GpsState.UNAVAILABLE
        if (canListen && !listeningForGps) {
            try {
                locations.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 1000L, 0f, gpsListener, Looper.getMainLooper(),
                )
                listeningForGps = true
            } catch (_: SecurityException) {
                refreshGpsState()
            }
        } else if (!canListen && listeningForGps) {
            listeningForGps = false
            locations.removeUpdates(gpsListener)
        }
    }

    private fun enableGps() {
        when (gpsState) {
            GpsState.NEEDS_PERMISSION -> {
                val previouslyRequested = preferences.getBoolean("requestedLocation", false)
                if (previouslyRequested &&
                    !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                ) {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                    )
                } else {
                    preferences.edit { putBoolean("requestedLocation", true) }
                    permissionRequest.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    )
                }
            }
            GpsState.DISABLED -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            else -> Unit
        }
    }

    private fun saveDeclination(mode: DeclinationMode, degrees: Float) {
        declinationMode = mode
        manualDeclination = degrees
        preferences.edit {
            putString("declinationMode", mode.name)
            putFloat("manualDeclination", degrees)
        }
        updateGpsSubscription()
    }

    private inline fun <reified T : Enum<T>> SharedPreferences.getEnum(key: String, default: T): T {
        val value = getString(key, null)
        return enumValues<T>().firstOrNull { it.name == value } ?: default
    }
}
