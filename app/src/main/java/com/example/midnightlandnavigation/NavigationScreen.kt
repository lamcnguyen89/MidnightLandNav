package com.example.midnightlandnavigation

import android.location.Location
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val STALE_FIX_SECONDS = 15L

@Composable
internal fun NavigationScreen(
    tab: NavigationTab,
    onTabChanged: (NavigationTab) -> Unit,
    compassReading: CompassReading,
    hasCompass: Boolean,
    declinationMode: DeclinationMode,
    manualDeclination: Float,
    onDeclinationChanged: (DeclinationMode, Float) -> Unit,
    gpsState: GpsState,
    fix: Location?,
    onGpsAction: () -> Unit,
    coordinateFormat: CoordinateFormat,
    onCoordinateFormatChanged: (CoordinateFormat) -> Unit,
    accuracyInFeet: Boolean,
    onAccuracyUnitChanged: (Boolean) -> Unit,
) {
    val fixAge = fix?.let { fixAgeSeconds(it) }
    val hasFreshFix = gpsState == GpsState.ENABLED && fixAge != null && fixAge < STALE_FIX_SECONDS

    Scaffold { contentPadding ->
        Column(Modifier.fillMaxSize().padding(contentPadding)) {
            PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                NavigationTab.entries.forEach { page ->
                    Tab(
                        selected = tab == page,
                        onClick = { onTabChanged(page) },
                        text = { Text(stringResource(page.label)) },
                    )
                }
            }
            when (tab) {
                NavigationTab.COMPASS -> {
                    val gpsCorrection = if (declinationMode == DeclinationMode.GPS && hasFreshFix) {
                        remember(fix) {
                            gpsDeclination(
                                fix.latitude, fix.longitude, if (fix.hasAltitude()) fix.altitude else 0.0, fix.time,
                            )
                        }
                    } else {
                        null
                    }
                    CompassPage(
                        compassReading, hasCompass, declinationMode, manualDeclination,
                        gpsCorrection, onDeclinationChanged, gpsState, hasFreshFix, onGpsAction,
                    )
                }
                NavigationTab.GPS -> GpsPage(
                    coordinateFormat, onCoordinateFormatChanged, accuracyInFeet, onAccuracyUnitChanged,
                    gpsState, fix, fixAge, hasFreshFix, onGpsAction,
                )
            }
        }
    }
}

@Composable
private fun fixAgeSeconds(fix: Location): Long {
    val elapsedNanos = fix.elapsedRealtimeNanos
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(elapsedNanos) { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    LaunchedEffect(lifecycle, elapsedNanos) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = SystemClock.elapsedRealtimeNanos()
                delay(1000)
            }
        }
    }
    return (now - elapsedNanos).coerceAtLeast(0) / 1_000_000_000
}

@Composable
private fun CompassPage(
    reading: CompassReading,
    hasCompass: Boolean,
    mode: DeclinationMode,
    manualDeclination: Float,
    gpsCorrection: Float?,
    onDeclinationChanged: (DeclinationMode, Float) -> Unit,
    gpsState: GpsState,
    hasFreshFix: Boolean,
    onGpsAction: () -> Unit,
) {
    var showDeclination by rememberSaveable { mutableStateOf(false) }
    val correction = when (mode) {
        DeclinationMode.MAGNETIC -> null
        DeclinationMode.MANUAL -> manualDeclination
        DeclinationMode.GPS -> gpsCorrection
    }
    val heading = reading.degrees?.let { heading(it, correction) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (heading != null) {
                Text(stringResource(heading.direction.label), style = MaterialTheme.typography.headlineLarge)
            }
            Text(
                text = if (heading != null) stringResource(R.string.compass_degrees, heading.degrees)
                    else stringResource(R.string.compass_no_heading),
                style = MaterialTheme.typography.displayLarge,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
            )
            if (heading != null) {
                val reference = if (correction == null) stringResource(R.string.magnetic_north)
                    else stringResource(R.string.true_north, declinationLabel(correction))
                Text(reference, style = MaterialTheme.typography.bodyMedium)
            } else {
                val message = when {
                    !hasCompass -> R.string.no_compass
                    reading.needsLeveling -> R.string.level_compass
                    else -> R.string.waiting_for_compass
                }
                Text(stringResource(message), textAlign = TextAlign.Center)
            }
        }

        OutlinedButton(onClick = { showDeclination = true }) {
            Text(stringResource(R.string.declination_setting))
        }
        if (reading.needsCalibration) {
            Text(stringResource(R.string.compass_calibration), textAlign = TextAlign.Center)
        }
        if (mode == DeclinationMode.GPS && gpsCorrection == null) {
            if (hasFreshFix) {
                Text(stringResource(R.string.wmm_unavailable), textAlign = TextAlign.Center)
            } else {
                GpsStatus(gpsState, hasFix = false, onGpsAction)
            }
        }
    }

    if (showDeclination) {
        DeclinationDialog(mode, manualDeclination, onDismiss = { showDeclination = false }) { selection, degrees ->
            onDeclinationChanged(selection, degrees)
            showDeclination = false
        }
    }
}

@Composable
private fun declinationLabel(degrees: Float): String =
    stringResource(if (degrees < 0) R.string.declination_west else R.string.declination_east, abs(degrees))

@Composable
private fun DeclinationDialog(
    mode: DeclinationMode,
    manualDeclination: Float,
    onDismiss: () -> Unit,
    onSave: (DeclinationMode, Float) -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf(mode) }
    var input by rememberSaveable { mutableStateOf(abs(manualDeclination).toString()) }
    var west by rememberSaveable { mutableStateOf(manualDeclination < 0) }
    val magnitude = input.trim().replace(',', '.').toFloatOrNull()?.takeIf { it in 0f..180f }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.declination_setting)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                DeclinationMode.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = selection == option,
                            role = Role.RadioButton,
                            onClick = { selection = option },
                        ).padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selection == option, onClick = null)
                        Text(stringResource(option.label))
                    }
                }
                if (selection == DeclinationMode.MANUAL) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text(stringResource(R.string.declination_degrees)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = input.isNotBlank() && magnitude == null,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !west, onClick = { west = false }, label = { Text(stringResource(R.string.east)) })
                        FilterChip(selected = west, onClick = { west = true }, label = { Text(stringResource(R.string.west)) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selection != DeclinationMode.MANUAL || magnitude != null,
                onClick = {
                    val degrees = if (selection == DeclinationMode.MANUAL && magnitude != null) {
                        if (west) -magnitude else magnitude
                    } else {
                        manualDeclination
                    }
                    onSave(selection, degrees)
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun GpsPage(
    format: CoordinateFormat,
    onFormatChanged: (CoordinateFormat) -> Unit,
    accuracyInFeet: Boolean,
    onAccuracyUnitChanged: (Boolean) -> Unit,
    gpsState: GpsState,
    fix: Location?,
    fixAge: Long?,
    hasFreshFix: Boolean,
    onGpsAction: () -> Unit,
) {
    var chooseFormat by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(stringResource(R.string.gps_coordinates), style = MaterialTheme.typography.headlineMedium)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.coordinate_format), style = MaterialTheme.typography.labelLarge)
            Box {
                OutlinedButton(onClick = { chooseFormat = true }) {
                    Text(stringResource(R.string.format_option, stringResource(format.label)))
                }
                DropdownMenu(expanded = chooseFormat, onDismissRequest = { chooseFormat = false }) {
                    CoordinateFormat.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.label)) },
                            onClick = {
                                onFormatChanged(option)
                                chooseFormat = false
                            },
                        )
                    }
                }
            }
        }

        if (!hasFreshFix) {
            GpsStatus(gpsState, hasFix = fix != null, onGpsAction)
        }
        if (fix != null && fixAge != null && gpsState != GpsState.NEEDS_PERMISSION) {
            Text(
                stringResource(if (hasFreshFix) R.string.fix_age else R.string.last_fix_age, fixAge),
                style = MaterialTheme.typography.labelLarge,
            )
            val coordinate = remember(fix, format) { format.format(fix.latitude, fix.longitude) }
            if (coordinate != null) {
                SelectionContainer {
                    Text(
                        text = coordinate,
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                Text(stringResource(R.string.outside_grid))
            }
            if (fix.hasAccuracy()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.horizontal_accuracy), style = MaterialTheme.typography.labelLarge)
                    val accuracy = if (accuracyInFeet) fix.accuracy / 0.3048f else fix.accuracy
                    Text(
                        stringResource(if (accuracyInFeet) R.string.accuracy_feet else R.string.accuracy_meters, accuracy),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !accuracyInFeet, onClick = { onAccuracyUnitChanged(false) },
                            label = { Text(stringResource(R.string.meters)) },
                        )
                        FilterChip(
                            selected = accuracyInFeet, onClick = { onAccuracyUnitChanged(true) },
                            label = { Text(stringResource(R.string.feet)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GpsStatus(state: GpsState, hasFix: Boolean, onGpsAction: () -> Unit) {
    val message = when (state) {
        GpsState.UNAVAILABLE -> R.string.no_gps
        GpsState.NEEDS_PERMISSION -> R.string.precise_location_needed
        GpsState.DISABLED -> R.string.location_off
        GpsState.ENABLED -> if (hasFix) R.string.waiting_for_fresh_fix else R.string.waiting_for_fix
    }
    val action = when (state) {
        GpsState.NEEDS_PERMISSION -> R.string.enable_precise
        GpsState.DISABLED -> R.string.location_settings
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
        if (action != null) {
            Button(onClick = onGpsAction) { Text(stringResource(action)) }
        }
    }
}
