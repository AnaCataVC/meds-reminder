package com.medsreminder.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.medsreminder.core.notification.NotificationHelper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medsreminder.R
import com.medsreminder.core.alarm.AlarmSettings
import com.medsreminder.data.update.GitHubUpdateChecker
import com.medsreminder.data.update.UpdateCheckResult
import com.medsreminder.data.update.UpdateInfo
import com.medsreminder.ui.components.UpdateAvailableDialog
import com.medsreminder.ui.dialogs.BatteryOptimizationDialog
import com.medsreminder.ui.main.MainUiIntent
import com.medsreminder.ui.main.MainUiState
import com.medsreminder.ui.theme.SuccessGreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AjustesScreen(
    state: MainUiState,
    onIntent: (MainUiIntent) -> Unit,
    onRequestAlarmPermission: () -> Unit
) {
    val context = LocalContext.current
    var showBatteryDialog by remember { mutableStateOf(false) }
    var showRingTimeoutDialog by remember { mutableStateOf(false) }
    var showSnoozeIntervalDialog by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    val scope = rememberCoroutineScope()

    availableUpdate?.let { info ->
        UpdateAvailableDialog(
            info = info,
            onDismissLater = {
                GitHubUpdateChecker.dismissVersion(context, info.latestVersion)
                availableUpdate = null
            },
            onDownloaded = { availableUpdate = null }
        )
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { onIntent(MainUiIntent.ExportBackup(it)) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { onIntent(MainUiIntent.ImportBackup(it)) }
    }

    if (showBatteryDialog) {
        BatteryOptimizationDialog(onDismiss = { showBatteryDialog = false })
    }

    if (showRingTimeoutDialog) {
        val options = listOf(
            0 to stringResource(R.string.settings_ring_until_answered),
            1 to stringResource(R.string.settings_option_one_minute),
            3 to stringResource(R.string.settings_option_minutes, 3),
            5 to stringResource(R.string.settings_option_minutes, 5),
            10 to stringResource(R.string.settings_option_minutes, 10),
            15 to stringResource(R.string.settings_option_minutes, 15)
        )
        AlertDialog(
            onDismissRequest = { showRingTimeoutDialog = false },
            title = { Text(stringResource(R.string.settings_ring_timeout_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.settings_ring_timeout_dialog_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    options.forEach { (mins, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onIntent(MainUiIntent.SetRingTimeout(mins))
                                    showRingTimeoutDialog = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            RadioButton(
                                selected = state.ringTimeoutMinutes == mins,
                                onClick = {
                                    onIntent(MainUiIntent.SetRingTimeout(mins))
                                    showRingTimeoutDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRingTimeoutDialog = false }) {
                    Text(stringResource(R.string.settings_close))
                }
            }
        )
    }

    if (showSnoozeIntervalDialog) {
        val snoozeOptions = listOf(
            5 to stringResource(R.string.settings_option_minutes, 5),
            10 to stringResource(R.string.settings_option_minutes_default, 10),
            15 to stringResource(R.string.settings_option_minutes, 15),
            20 to stringResource(R.string.settings_option_minutes, 20),
            30 to stringResource(R.string.settings_option_minutes, 30)
        )
        AlertDialog(
            onDismissRequest = { showSnoozeIntervalDialog = false },
            title = { Text(stringResource(R.string.settings_snooze_interval_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.settings_snooze_interval_dialog_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    snoozeOptions.forEach { (mins, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onIntent(MainUiIntent.SetDefaultSnoozeMinutes(mins))
                                    showSnoozeIntervalDialog = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            RadioButton(
                                selected = state.defaultSnoozeMinutes == mins,
                                onClick = {
                                    onIntent(MainUiIntent.SetDefaultSnoozeMinutes(mins))
                                    showSnoozeIntervalDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSnoozeIntervalDialog = false }) {
                    Text(stringResource(R.string.settings_close))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_top_bar_title), fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Confiabilidad y Permisos
            SectionHeader(title = stringResource(R.string.settings_section_reliability))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    SettingsRow(
                        icon = Icons.Outlined.Alarm,
                        title = stringResource(R.string.settings_exact_alarm_title),
                        subtitle = if (state.hasExactAlarmPermission) stringResource(R.string.settings_exact_alarm_granted) else stringResource(R.string.settings_exact_alarm_restricted),
                        statusColor = if (state.hasExactAlarmPermission) SuccessGreen else MaterialTheme.colorScheme.error,
                        onClick = onRequestAlarmPermission
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    SettingsRow(
                        icon = Icons.Outlined.Timer,
                        title = stringResource(R.string.settings_ring_timeout_title),
                        subtitle = stringResource(R.string.settings_ring_timeout_subtitle, ringTimeoutLabel(state.ringTimeoutMinutes)),
                        onClick = { showRingTimeoutDialog = true }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    SettingsRow(
                        icon = Icons.Outlined.Snooze,
                        title = stringResource(R.string.settings_snooze_interval_title),
                        subtitle = stringResource(R.string.settings_snooze_interval_subtitle, state.defaultSnoozeMinutes),
                        onClick = { showSnoozeIntervalDialog = true }
                    )
                    if (!state.canUseFullScreenIntent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        SettingsRow(
                            icon = Icons.Outlined.Fullscreen,
                            title = stringResource(R.string.settings_full_screen_title),
                            subtitle = stringResource(R.string.settings_full_screen_subtitle),
                            statusColor = MaterialTheme.colorScheme.error,
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    SettingsRow(
                        icon = Icons.Outlined.BatteryAlert,
                        title = stringResource(R.string.settings_battery_title),
                        subtitle = stringResource(R.string.settings_battery_subtitle),
                        onClick = { showBatteryDialog = true }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    SettingsRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(R.string.settings_notifications_title),
                        subtitle = if (state.hasNotificationPermission) {
                            stringResource(R.string.settings_notifications_enabled)
                        } else {
                            stringResource(R.string.settings_notifications_disabled)
                        },
                        statusColor = if (state.hasNotificationPermission) SuccessGreen else MaterialTheme.colorScheme.error,
                        onClick = { context.startActivity(NotificationHelper.appNotificationSettingsIntent(context)) }
                    )
                }
            }

            // Section 2: Experiencia y Alarma Avanzada
            SectionHeader(title = stringResource(R.string.settings_section_experience))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    SettingsSwitchRow(
                        icon = Icons.Outlined.Checklist,
                        title = stringResource(R.string.settings_individual_confirmation_title),
                        subtitle = stringResource(R.string.settings_individual_confirmation_subtitle),
                        checked = state.isIndividualMedConfirmationEnabled,
                        onCheckedChange = { onIntent(MainUiIntent.ToggleIndividualMedConfirmation(it)) }
                    )
                }
            }

            // Section 3: Copia de Seguridad (SAF)
            SectionHeader(title = stringResource(R.string.settings_section_backup))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    SettingsRow(
                        icon = Icons.Outlined.CloudUpload,
                        title = stringResource(R.string.settings_export_title),
                        subtitle = stringResource(R.string.settings_export_subtitle),
                        onClick = {
                            val filename = "meds_backup_${System.currentTimeMillis()}.json"
                            exportLauncher.launch(filename)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    SettingsRow(
                        icon = Icons.Outlined.CloudDownload,
                        title = stringResource(R.string.settings_import_title),
                        subtitle = stringResource(R.string.settings_import_subtitle),
                        onClick = {
                            importLauncher.launch(arrayOf("application/json", "text/*"))
                        }
                    )
                }
            }

            // Section 3: Acerca de la App
            SectionHeader(title = stringResource(R.string.settings_section_info))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_app_version, com.medsreminder.BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_app_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = updateStatusMessage ?: stringResource(R.string.update_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        enabled = !isCheckingUpdate,
                        onClick = {
                            scope.launch {
                                isCheckingUpdate = true
                                updateStatusMessage = null
                                when (
                                    val result = GitHubUpdateChecker.checkForUpdate(
                                        context = context,
                                        owner = "AnaCataVC",
                                        repo = "meds-reminder",
                                        force = true
                                    )
                                ) {
                                    is UpdateCheckResult.Available -> availableUpdate = result.info
                                    is UpdateCheckResult.UpToDate -> {
                                        updateStatusMessage = context.getString(R.string.update_up_to_date)
                                    }
                                    is UpdateCheckResult.Error -> {
                                        updateStatusMessage = context.getString(R.string.update_check_failed)
                                    }
                                    is UpdateCheckResult.SkippedCooldown -> Unit
                                }
                                isCheckingUpdate = false
                            }
                        }
                    ) {
                        Text(
                            text = if (isCheckingUpdate) {
                                stringResource(R.string.update_checking)
                            } else {
                                stringResource(R.string.update_check_button)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(80.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun ringTimeoutLabel(minutes: Int): String =
    if (minutes == 0) {
        stringResource(R.string.settings_ring_label_until_answered)
    } else {
        stringResource(R.string.settings_ring_label_minutes, minutes)
    }

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusColor: Color? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = statusColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor ?: MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
