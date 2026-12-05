package com.medsreminder.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import com.medsreminder.R
import com.medsreminder.utils.TimeFormat
import java.time.LocalTime

/**
 * Modal bottom sheet allowing the user to select quick snooze durations,
 * enter custom minutes, or cancel an active snooze.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnoozeOptionsSheet(
    title: String = stringResource(R.string.forms_snooze_default_title),
    currentSnoozeFormatted: String? = null,
    /** Time each option would ring at; must apply the same rule as the handler of [onSnoozeSelected]. */
    previewTarget: (minutes: Long) -> LocalTime = { LocalTime.now().plusMinutes(it) },
    onDismissRequest: () -> Unit,
    onSnoozeSelected: (minutes: Long) -> Unit,
    onCancelSnooze: (() -> Unit)? = null
) {
    var showCustomDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Six options plus header don't fit a short screen (Z Flip cover screen).
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (currentSnoozeFormatted != null) {
                    stringResource(R.string.forms_snooze_currently_snoozed, currentSnoozeFormatted)
                } else {
                    stringResource(R.string.forms_snooze_choose_time)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            val options = listOf(
                5L to stringResource(R.string.forms_snooze_option_5_min),
                10L to stringResource(R.string.forms_snooze_option_10_min),
                15L to stringResource(R.string.forms_snooze_option_15_min),
                30L to stringResource(R.string.forms_snooze_option_30_min),
                60L to stringResource(R.string.forms_snooze_option_1_hour),
                120L to stringResource(R.string.forms_snooze_option_2_hours)
            )

            options.forEach { (mins, label) ->
                val timeFormatted = remember(mins) {
                    TimeFormat.format(context, previewTarget(mins))
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    onClick = {
                        onDismissRequest()
                        onSnoozeSelected(mins)
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Snooze,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = timeFormatted,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { showCustomDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.forms_snooze_custom_time))
            }

            if (onCancelSnooze != null && currentSnoozeFormatted != null) {
                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = {
                        onDismissRequest()
                        onCancelSnooze()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.forms_snooze_reset_original))
                }
            }
        }
    }

    if (showCustomDialog) {
        var customMinutesText by remember { mutableStateOf("45") }
        val customMinutes = customMinutesText.toLongOrNull()?.takeIf { it > 0 }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text(stringResource(R.string.forms_snooze_dialog_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.forms_snooze_dialog_prompt),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = customMinutesText,
                        onValueChange = { customMinutesText = it.filter { char -> char.isDigit() }.take(4) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.forms_snooze_dialog_minutes_label)) },
                        isError = customMinutes == null,
                        supportingText = if (customMinutes == null) {
                            { Text(stringResource(R.string.forms_snooze_dialog_invalid)) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    // Blank or 0 must not silently turn into some other duration.
                    enabled = customMinutes != null,
                    onClick = {
                        val mins = customMinutes ?: return@TextButton
                        showCustomDialog = false
                        onDismissRequest()
                        onSnoozeSelected(mins)
                    }
                ) {
                    Text(stringResource(R.string.forms_snooze_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) {
                    Text(stringResource(R.string.forms_action_cancel))
                }
            }
        )
    }
}
