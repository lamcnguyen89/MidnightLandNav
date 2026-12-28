package com.example.midnightlandnavigation

import android.location.Location
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.NumberFormat
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val STALE_FIX_SECONDS = 15L

/** Renders the active tab from activity state and sends settings changes back through callbacks. */
@Composable
internal fun NavigationScreen(
    tab: NavigationTab,
    onTabChanged: (NavigationTab) -> Unit,
    invertColors: Boolean,
    onInvertColors: () -> Unit,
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
    paceContent: @Composable (gpsReady: Boolean) -> Unit,
) {
    val fixAge = fix?.let { fixAgeSeconds(it) }
    val hasFreshFix = gpsState == GpsState.ENABLED && fixAge != null && fixAge < STALE_FIX_SECONDS

    Scaffold(
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                FilterChip(
                    selected = invertColors,
                    onClick = onInvertColors,
                    label = { Text(stringResource(R.string.invert_colors)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        },
    ) { contentPadding ->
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
                    // Evaluate the model once per usable fix instead of on every compass event or clock tick.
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
                NavigationTab.PACE_COUNT -> paceContent(hasFreshFix && fixAge < PACE_FRESH_FIX_SECONDS)
            }
        }
    }
}

@Composable
private fun fixAgeSeconds(fix: Location): Long {
    // Use the same monotonic clock as Location so wall-clock changes cannot make a fix appear fresher.
    val elapsedNanos = fix.elapsedRealtimeNanos
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(elapsedNanos) { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    LaunchedEffect(lifecycle, elapsedNanos) {
        // A stationary receiver may stop sending updates. Keep the displayed age moving while resumed.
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
    // Use the same north reference for the heading, moving card, and reciprocal heading.
    val correction = when (mode) {
        DeclinationMode.MAGNETIC -> null
        DeclinationMode.MANUAL -> manualDeclination
        DeclinationMode.GPS -> gpsCorrection
    }
    val heading = reading.degrees?.let { heading(it, correction) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Leave headroom for the readouts and controls. Scrolling keeps them reachable on short displays.
        val dialLimit = (maxHeight - 230.dp).coerceIn(220.dp, 560.dp)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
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
                        else stringResource(R.string.true_north, declinationLabel(correction, mode))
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
            CompassDial(heading?.azimuth, Modifier.widthIn(max = dialLimit))
            if (heading != null) {
                Text(
                    stringResource(R.string.back_azimuth, heading.backAzimuth),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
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
    }

    if (showDeclination) {
        DeclinationDialog(mode, manualDeclination, onDismiss = { showDeclination = false }) { selection, degrees ->
            onDeclinationChanged(selection, degrees)
            showDeclination = false
        }
    }
}

@Composable
private fun declinationLabel(degrees: Float, mode: DeclinationMode): String {
    if (mode == DeclinationMode.MANUAL) {
        val parts = DeclinationParts.fromDecimalDegrees(degrees)
        val minutes = remember(parts.minutes) {
            NumberFormat.getNumberInstance().apply {
                minimumIntegerDigits = 2
                maximumFractionDigits = 3
            }.format(parts.minutes)
        }
        val label = if (degrees < 0) R.string.manual_declination_west else R.string.manual_declination_east
        return stringResource(label, parts.degrees, minutes)
    }
    val label = if (degrees < 0) R.string.declination_west else R.string.declination_east
    return stringResource(label, abs(degrees))
}

@Composable
private fun DeclinationDialog(
    mode: DeclinationMode,
    manualDeclination: Float,
    onDismiss: () -> Unit,
    onSave: (DeclinationMode, Float) -> Unit,
) {
    // Keep edits local to the dialog until Save. A recreated activity can restore the draft fields.
    var selection by rememberSaveable { mutableStateOf(mode) }
    val initial = remember(manualDeclination) { DeclinationParts.fromDecimalDegrees(manualDeclination) }
    var degreesInput by rememberSaveable { mutableStateOf(initial.degrees.toString()) }
    var minutesInput by rememberSaveable { mutableStateOf(initial.minutes.toString().removeSuffix(".0")) }
    var west by rememberSaveable { mutableStateOf(manualDeclination < 0) }
    val degrees = degreesInput.trim().toIntOrNull()
    val minutes = minutesInput.trim().replace(',', '.').toFloatOrNull()
    val parts = if (degrees != null && minutes != null) DeclinationParts(degrees, minutes) else null
    val manualValue = parts?.toDecimalDegrees(west)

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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !west, onClick = { west = false },
                            label = { Text(stringResource(R.string.declination_positive)) },
                        )
                        FilterChip(
                            selected = west, onClick = { west = true },
                            label = { Text(stringResource(R.string.declination_negative)) },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = degreesInput,
                            onValueChange = { degreesInput = it },
                            modifier = Modifier.weight(1f),
                            label = { Text(stringResource(R.string.declination_degrees)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            singleLine = true,
                            isError = degreesInput.isNotBlank() && (degrees == null || degrees !in 0..180),
                        )
                        OutlinedTextField(
                            value = minutesInput,
                            onValueChange = { minutesInput = it },
                            modifier = Modifier.weight(1f),
                            label = { Text(stringResource(R.string.declination_minutes)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                            singleLine = true,
                            isError = minutesInput.isNotBlank() &&
                                (minutes == null || minutes !in 0f..<60f || (degrees == 180 && minutes != 0f)),
                        )
                    }
                    if (degreesInput.isNotBlank() && minutesInput.isNotBlank() && manualValue == null) {
                        Text(
                            text = stringResource(R.string.declination_range),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selection != DeclinationMode.MANUAL || manualValue != null,
                onClick = {
                    val value = if (selection == DeclinationMode.MANUAL && manualValue != null) {
                        // Retain the original precision when the rounded fields and direction were left as shown.
                        if (parts == initial && west == (manualDeclination < 0)) manualDeclination else manualValue
                    } else {
                        manualDeclination
                    }
                    onSave(selection, value)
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
        // Keep showing the last fix with its age when updates stop. The activity clears it if access is revoked.
        if (fix != null && fixAge != null && gpsState != GpsState.NEEDS_PERMISSION) {
            Text(
                stringResource(if (hasFreshFix) R.string.fix_age else R.string.last_fix_age, fixAge),
                style = MaterialTheme.typography.labelLarge,
            )
            // A format change uses the same fix. Age updates alone do not need another grid conversion.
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
internal fun GpsStatus(state: GpsState, hasFix: Boolean, onGpsAction: () -> Unit) {
    // Only show an action when the user can resolve the state through permission or location settings.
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
