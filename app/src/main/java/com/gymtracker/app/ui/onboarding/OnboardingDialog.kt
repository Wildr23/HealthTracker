package com.gymtracker.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gymtracker.app.R
import com.gymtracker.app.data.health.HealthConnectDataSource
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.ui.common.detectInstalledWatchApps
import com.gymtracker.app.ui.theme.ElectricBlue

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileOnboardingDialog(
    onComplete: (
        isMale: Boolean,
        birthYear: Int,
        heightCm: Int,
        weightKg: Double?,
        watchSourcePackage: String?,
        scaleSourceMode: ScaleSourceMode
    ) -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    val installedWatchApps = remember(context) { detectInstalledWatchApps(context) }

    val defaultWatchPkg = remember(installedWatchApps) {
        installedWatchApps.firstOrNull()?.packageName
    }
    val defaultScaleMode = remember(installedWatchApps) {
        val hasOHealth = installedWatchApps.any { HealthConnectDataSource.isLikelyOHealth(it.packageName) }
        val hasGarminOrSamsung = installedWatchApps.any {
            it.packageName == HealthConnectDataSource.GARMIN_CONNECT_PACKAGE ||
                it.packageName == HealthConnectDataSource.SAMSUNG_HEALTH_PACKAGE
        }
        if (hasGarminOrSamsung && !hasOHealth) ScaleSourceMode.HEALTH_CONNECT else ScaleSourceMode.XIAOMI_BLE
    }

    var isMale by rememberSaveable { mutableStateOf(true) }
    var birthYearText by rememberSaveable { mutableStateOf("1995") }
    var heightText by rememberSaveable { mutableStateOf("170") }
    var weightText by rememberSaveable { mutableStateOf("") }
    var selectedWatchPkg by rememberSaveable { mutableStateOf(defaultWatchPkg) }
    var selectedScaleMode by rememberSaveable { mutableStateOf(defaultScaleMode) }

    Dialog(
        onDismissRequest = onSkip,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.onboarding_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Sex
                Text(
                    text = stringResource(R.string.onboarding_sex_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isMale,
                        onClick = { isMale = true },
                        label = { Text(stringResource(R.string.scale_gender_male)) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isMale,
                        onClick = { isMale = false },
                        label = { Text(stringResource(R.string.scale_gender_female)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Birth year, Height, Weight
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = birthYearText,
                        onValueChange = { birthYearText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(stringResource(R.string.scale_profile_birth_year)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text(stringResource(R.string.scale_profile_height)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it },
                    label = { Text(stringResource(R.string.onboarding_weight_label)) },
                    placeholder = { Text("65.0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Watch source
                Text(
                    text = stringResource(R.string.onboarding_watch_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedWatchPkg == null,
                        onClick = { selectedWatchPkg = null },
                        leadingIcon = { Icon(Icons.Default.Watch, contentDescription = null) },
                        label = { Text(stringResource(R.string.devices_watch_auto_chip)) }
                    )
                    installedWatchApps.forEach { app ->
                        FilterChip(
                            selected = selectedWatchPkg == app.packageName,
                            onClick = { selectedWatchPkg = app.packageName },
                            leadingIcon = { Icon(Icons.Default.Watch, contentDescription = null) },
                            label = { Text(app.displayName) }
                        )
                    }
                }

                // Scale source
                Text(
                    text = stringResource(R.string.devices_scale_source_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedScaleMode == ScaleSourceMode.HEALTH_CONNECT,
                        onClick = { selectedScaleMode = ScaleSourceMode.HEALTH_CONNECT },
                        label = { Text(stringResource(R.string.devices_scale_mode_hc), maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedScaleMode == ScaleSourceMode.XIAOMI_BLE,
                        onClick = { selectedScaleMode = ScaleSourceMode.XIAOMI_BLE },
                        label = { Text(stringResource(R.string.devices_scale_mode_xiaomi), maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = stringResource(R.string.onboarding_settings_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlue
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.onboarding_skip))
                    }
                    Button(
                        onClick = {
                            val birthYear = birthYearText.toIntOrNull()?.coerceIn(1920, 2020) ?: 1995
                            val heightCm = heightText.toIntOrNull()?.coerceIn(100, 240) ?: 170
                            val weightKg = weightText.replace(',', '.').toDoubleOrNull()
                                ?.takeIf { it.isFinite() && it in 25.0..300.0 }
                            onComplete(
                                isMale,
                                birthYear,
                                heightCm,
                                weightKg,
                                selectedWatchPkg,
                                selectedScaleMode
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1.5f)
                    ) {
                        Text(stringResource(R.string.onboarding_continue))
                    }
                }
            }
        }
    }
}
