package com.example.midnightlandnavigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
internal fun PacePage(
    tracker: PaceTracker,
    savedSteps: Int?,
    stepPermission: Boolean,
    gpsState: GpsState,
    gpsReady: Boolean,
    gpsAccuracy: Float?,
    startFailed: Boolean,
    onGpsAction: () -> Unit,
    onStepPermission: () -> Unit,
    onStart: () -> Unit,
    onSave: (Int) -> Unit,
) {
    val progress = tracker.progress
    val view = LocalView.current
    var editing by rememberSaveable { mutableStateOf(false) }

    // A trial is foreground-only, so prevent normal screen timeout while collecting it.
    DisposableEffect(view, tracker.active) {
        val previous = view.keepScreenOn
        if (tracker.active) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.pace_title), style = MaterialTheme.typography.headlineMedium)
        if (savedSteps != null) {
            Text(stringResource(R.string.pace_steps, savedSteps), style = MaterialTheme.typography.headlineSmall)
        }
        Text(stringResource(R.string.pace_instructions))
        if (progress != null) {
            if (!progress.reached) {
                Text(
                    text = stringResource(R.string.pace_meters, progress.meters.toInt()),
                    style = MaterialTheme.typography.displayLarge,
                )
            }

            val notice = when {
                progress.reached -> R.string.pace_reached
                progress.nearFinish -> R.string.pace_near_finish
                else -> null
            }
            if (notice != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(stringResource(notice), Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
                }
            }
        }

        if (!tracker.available) {
            Text(stringResource(R.string.pace_no_sensor))
        } else if (!stepPermission) {
            Button(onClick = onStepPermission) { Text(stringResource(R.string.pace_enable_activity)) }
        } else if (!gpsReady && progress?.reached != true) {
            GpsStatus(gpsState, hasFix = gpsAccuracy != null, onGpsAction)
        }
        if (gpsReady && gpsAccuracy != null) {
            Text(stringResource(R.string.pace_accuracy, gpsAccuracy))
        }
        if (startFailed) Text(stringResource(R.string.pace_start_failed))

        if (!tracker.active) {
            Button(onClick = onStart, enabled = tracker.available && stepPermission && gpsReady) {
                Text(stringResource(R.string.pace_start))
            }
        } else if (progress?.reached != true) {
            OutlinedButton(onClick = tracker::stop) { Text(stringResource(R.string.pace_cancel_trial)) }
        }

        OutlinedButton(onClick = { editing = true }, enabled = !tracker.active) {
            Text(stringResource(R.string.pace_enter_manually))
        }
    }

    if (editing) {
        var input by rememberSaveable { mutableStateOf(savedSteps?.toString().orEmpty()) }
        val steps = input.trim().toIntOrNull()?.takeIf { it > 0 }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.pace_saved_count)) },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(stringResource(R.string.pace_step_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = input.isNotBlank() && steps == null,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = steps != null,
                    onClick = {
                        if (steps != null) onSave(steps)
                        editing = false
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
