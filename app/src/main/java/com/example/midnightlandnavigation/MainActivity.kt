package com.example.midnightlandnavigation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
    PACE_COUNT(R.string.pace_tab),
}

internal enum class GpsState {
    UNAVAILABLE, NEEDS_PERMISSION, DISABLED, ENABLED,
}

/** Connects Android services and saved preferences to the observable state that drives Compose. */
class MainActivity : ComponentActivity() {
    private val preferences by lazy { getSharedPreferences("navigation", MODE_PRIVATE) }
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private var tab by mutableStateOf(NavigationTab.COMPASS)
    private var declinationMode by mutableStateOf(DeclinationMode.MAGNETIC)
    private var manualDeclination by mutableStateOf(0f)
    private var coordinateFormat by mutableStateOf(CoordinateFormat.DECIMAL_DEGREES)
    private var accuracyInFeet by mutableStateOf(false)
    private var invertColors by mutableStateOf(false)
    private var savedPaceSteps by mutableStateOf<Int?>(null)
    private var stepPermission by mutableStateOf(false)
    private var paceStartFailed by mutableStateOf(false)
    private val paceTracker by lazy { PaceTracker(getSystemService(SensorManager::class.java), ::savePaceSteps) }

    // Keep live sensor readings separate from settings. A fresh activity starts without a fix.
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
            // Re-read the actual grant because Android can return approximate access only.
            updateGpsSubscription()
        }

    private val activityPermissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            stepPermission = hasStepPermission()
        }

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // Both timestamps use elapsed time since boot. Ignore late fixes that would move us backward.
            val previousTime = fix?.elapsedRealtimeNanos ?: 0
            if (listeningForGps && gpsState == GpsState.ENABLED &&
                location.elapsedRealtimeNanos >= previousTime
            ) {
                fix = location
                if (paceTracker.active) paceTracker.onFix(location)
            }
        }

        override fun onProviderEnabled(provider: String) = refreshGpsState()

        override fun onProviderDisabled(provider: String) = refreshGpsState()

        @Deprecated("Needed by Android 9 and older")
        override fun onStatusChanged(provider: String, status: Int, extras: Bundle?) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The current tab survives activity recreation. Preferences also survive a full app restart.
        val previousTab = savedInstanceState?.getString("tab")
        tab = NavigationTab.entries.firstOrNull { it.name == previousTab } ?: NavigationTab.COMPASS
        declinationMode = preferences.getEnum("declinationMode", DeclinationMode.MAGNETIC)
        manualDeclination = preferences.getFloat("manualDeclination", 0f)
        coordinateFormat = preferences.getEnum("coordinateFormat", CoordinateFormat.DECIMAL_DEGREES)
        accuracyInFeet = preferences.getBoolean("accuracyInFeet", false)
        invertColors = preferences.getBoolean("invertColors", false)
        savedPaceSteps = preferences.getInt("paceSteps100m", -1).takeIf { it >= 0 }
        refreshGpsState()
        updateSystemBars()
        // Pass readings down and receive user actions through callbacks. The activity owns writes to preferences.
        setContent {
            MidnightLandNavigationTheme(invertColors) {
                NavigationScreen(
                    tab = tab,
                    onTabChanged = {
                        if (it != NavigationTab.PACE_COUNT) paceTracker.stop()
                        tab = it
                        updateCompassSubscription()
                        updateGpsSubscription()
                    },
                    invertColors = invertColors,
                    onInvertColors = {
                        invertColors = !invertColors
                        preferences.edit { putBoolean("invertColors", invertColors) }
                        updateSystemBars()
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
                    paceContent = { gpsReady ->
                        PacePage(
                            tracker = paceTracker,
                            savedSteps = savedPaceSteps,
                            stepPermission = stepPermission,
                            gpsState = gpsState,
                            gpsReady = gpsReady,
                            gpsAccuracy = fix?.takeIf { it.hasAccuracy() }?.accuracy,
                            startFailed = paceStartFailed,
                            onGpsAction = ::enableGps,
                            onStepPermission = ::requestStepPermission,
                            onStart = ::startPaceTrial,
                            onSave = ::savePaceSteps,
                        )
                    },
                )
            }
        }
    }

    private fun updateSystemBars() {
        // Match the status and navigation bar icon colors to the background drawn behind them.
        val style = if (invertColors) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.BLACK)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("tab", tab.name)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        stepPermission = hasStepPermission()
        updateCompassSubscription()
        updateGpsSubscription()
    }

    override fun onPause() {
        // Stop foreground sensor collection before handing control to another activity or system dialog.
        foreground = false
        paceTracker.stop()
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
            compassReading = CompassReading() // Wait for a new heading the next time the Compass tab opens.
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
        // Discard the previous position when precise access is lost. With GPS off, the UI can still label it as a last fix.
        if (gpsState == GpsState.NEEDS_PERMISSION) fix = null
    }

    @SuppressLint("MissingPermission")
    private fun updateGpsSubscription() {
        refreshGpsState()
        val needsGps = foreground && (tab == NavigationTab.GPS || tab == NavigationTab.PACE_COUNT ||
            declinationMode == DeclinationMode.GPS)
        val canListen = needsGps && hasPreciseLocation() && gpsState != GpsState.UNAVAILABLE
        if (canListen && !listeningForGps) {
            try {
                // Use satellite fixes directly. Subscribing also lets the app observe when the provider is toggled.
                locations.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 1000L, 0f, gpsListener, Looper.getMainLooper(),
                )
                listeningForGps = true
            } catch (_: SecurityException) {
                // Permission can change between the explicit check and registration.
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
                    // The user can restore precise access from the system's app settings.
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                    )
                } else {
                    // Request both permissions together so Android can offer the precise/approximate choice.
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
        updateGpsSubscription() // Automatic declination can need GPS while the Compass tab is open.
    }

    private fun hasStepPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestStepPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val permission = Manifest.permission.ACTIVITY_RECOGNITION
        if (preferences.getBoolean("requestedStepPermission", false) && !shouldShowRequestPermissionRationale(permission)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        } else {
            preferences.edit { putBoolean("requestedStepPermission", true) }
            activityPermissionRequest.launch(permission)
        }
    }

    private fun startPaceTrial() {
        val start = fix ?: return
        val age = SystemClock.elapsedRealtimeNanos() - start.elapsedRealtimeNanos
        if (!foreground || tab != NavigationTab.PACE_COUNT || gpsState != GpsState.ENABLED ||
            age >= PACE_FRESH_FIX_SECONDS * 1_000_000_000L
        ) return
        stepPermission = hasStepPermission()
        if (!stepPermission) return
        paceStartFailed = try {
            !paceTracker.start(start)
        } catch (_: SecurityException) {
            stepPermission = hasStepPermission()
            true
        }
    }

    private fun savePaceSteps(steps: Int) {
        savedPaceSteps = steps
        preferences.edit { putInt("paceSteps100m", steps) }
    }

    private inline fun <reified T : Enum<T>> SharedPreferences.getEnum(key: String, default: T): T {
        val value = getString(key, null)
        return enumValues<T>().firstOrNull { it.name == value } ?: default
    }
}
