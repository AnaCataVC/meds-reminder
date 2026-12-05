package com.medsreminder.ui.dialogs

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medsreminder.R
import com.medsreminder.data.local.entity.MedicationEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditMedicationSheet(
    medicationToEdit: MedicationEntity? = null,
    onDismiss: () -> Unit,
    onSave: (
        id: Long,
        name: String,
        dosage: String?,
        description: String?,
        daysOfWeekMask: Int,
        cycleActiveDays: Int,
        cycleRestDays: Int,
        cycleStartDate: LocalDate?
    ) -> Unit
) {
    var name by remember(medicationToEdit) { mutableStateOf(medicationToEdit?.name ?: "") }
    var dosage by remember(medicationToEdit) { mutableStateOf(medicationToEdit?.dosage ?: "") }
    var description by remember(medicationToEdit) { mutableStateOf(medicationToEdit?.description ?: "") }
    var daysOfWeekMask by remember(medicationToEdit) { mutableStateOf(medicationToEdit?.daysOfWeekMask ?: 127) }
    var cycleEnabled by remember(medicationToEdit) { mutableStateOf((medicationToEdit?.cycleActiveDays ?: 0) > 0) }
    var cycleActiveDaysText by remember(medicationToEdit) {
        mutableStateOf(medicationToEdit?.cycleActiveDays?.takeIf { it > 0 }?.toString() ?: "21")
    }
    var cycleRestDaysText by remember(medicationToEdit) {
        mutableStateOf(medicationToEdit?.cycleRestDays?.takeIf { it > 0 }?.toString() ?: "7")
    }
    var cycleStartDate by remember(medicationToEdit) {
        mutableStateOf(medicationToEdit?.cycleStartDate ?: LocalDate.now())
    }
    var showCycleDatePicker by remember { mutableStateOf(false) }

    val cycleActiveDays = cycleActiveDaysText.toIntOrNull() ?: 0
    val cycleRestDays = cycleRestDaysText.toIntOrNull() ?: 0
    val isCycleInvalid = cycleEnabled && (cycleActiveDays <= 0 || cycleRestDays <= 0)
    val hasNoDays = daysOfWeekMask == 0
    val canSave = name.isNotBlank() && !isCycleInvalid && !hasNoDays

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = if (medicationToEdit == null) stringResource(R.string.forms_med_sheet_title_new) else stringResource(R.string.forms_med_sheet_title_edit),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.forms_med_sheet_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(20.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.forms_med_sheet_name_label)) },
                placeholder = { Text(stringResource(R.string.forms_med_sheet_name_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Medication, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = dosage,
                onValueChange = { dosage = it },
                label = { Text(stringResource(R.string.forms_med_sheet_dosage_label)) },
                placeholder = { Text(stringResource(R.string.forms_med_sheet_dosage_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Numbers, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.forms_med_sheet_notes_label)) },
                placeholder = { Text(stringResource(R.string.forms_med_sheet_notes_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Días de la Semana
            Text(
                text = stringResource(R.string.forms_med_sheet_repeat_days),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            val days = listOf(
                Triple(stringResource(R.string.forms_med_sheet_day_mon), DayOfWeek.MONDAY, 1),
                Triple(stringResource(R.string.forms_med_sheet_day_tue), DayOfWeek.TUESDAY, 2),
                Triple(stringResource(R.string.forms_med_sheet_day_wed), DayOfWeek.WEDNESDAY, 4),
                Triple(stringResource(R.string.forms_med_sheet_day_thu), DayOfWeek.THURSDAY, 8),
                Triple(stringResource(R.string.forms_med_sheet_day_fri), DayOfWeek.FRIDAY, 16),
                Triple(stringResource(R.string.forms_med_sheet_day_sat), DayOfWeek.SATURDAY, 32),
                Triple(stringResource(R.string.forms_med_sheet_day_sun), DayOfWeek.SUNDAY, 64)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                days.forEach { (label, dayOfWeek, bit) ->
                    val isEnabled = (daysOfWeekMask and bit) != 0
                    val dayName = dayOfWeek
                        .getDisplayName(TextStyle.FULL, Locale("es"))
                        .replaceFirstChar { it.uppercase() }
                    Surface(
                        shape = CircleShape,
                        color = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(40.dp)
                            .semantics { contentDescription = dayName }
                            .toggleable(
                                value = isEnabled,
                                role = Role.Checkbox,
                                onValueChange = {
                                    daysOfWeekMask = if (isEnabled) {
                                        daysOfWeekMask and bit.inv()
                                    } else {
                                        daysOfWeekMask or bit
                                    }
                                }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                color = if (isEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            if (hasNoDays) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.forms_med_sheet_select_one_day),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick preset chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = daysOfWeekMask == 127,
                    onClick = { daysOfWeekMask = 127 },
                    label = { Text(stringResource(R.string.forms_med_sheet_preset_daily), fontSize = 12.sp) }
                )
                FilterChip(
                    selected = daysOfWeekMask == 31,
                    onClick = { daysOfWeekMask = 31 },
                    label = { Text(stringResource(R.string.forms_med_sheet_preset_weekdays), fontSize = 12.sp) }
                )
                FilterChip(
                    selected = daysOfWeekMask == 96,
                    onClick = { daysOfWeekMask = 96 },
                    label = { Text(stringResource(R.string.forms_med_sheet_preset_weekends), fontSize = 12.sp) }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Ciclo de Descanso
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.forms_med_sheet_cycle_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.forms_med_sheet_cycle_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Switch(checked = cycleEnabled, onCheckedChange = { cycleEnabled = it })
            }

            if (cycleEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cycleActiveDaysText,
                        onValueChange = { cycleActiveDaysText = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.forms_med_sheet_cycle_active_days)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cycleRestDaysText,
                        onValueChange = { cycleRestDaysText = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.forms_med_sheet_cycle_rest_days)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { showCycleDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.forms_med_sheet_cycle_start, cycleStartDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))))
                }
            }

            if (showCycleDatePicker) {
                val datePickerState = rememberDatePickerState(
                    initialSelectedDateMillis = cycleStartDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                )
                DatePickerDialog(
                    onDismissRequest = { showCycleDatePicker = false },
                    confirmButton = {
                        TextButton(onClick = {
                            datePickerState.selectedDateMillis?.let {
                                cycleStartDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                            }
                            showCycleDatePicker = false
                        }) { Text(stringResource(R.string.forms_action_accept)) }
                    },
                    dismissButton = { TextButton(onClick = { showCycleDatePicker = false }) { Text(stringResource(R.string.forms_action_cancel)) } }
                ) { DatePicker(state = datePickerState) }
            }

            Spacer(modifier = Modifier.height(26.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(stringResource(R.string.forms_action_cancel))
                }
                Button(
                    onClick = {
                        if (canSave) {
                            onSave(
                                medicationToEdit?.id ?: 0L,
                                name,
                                dosage.takeIf { it.isNotBlank() },
                                description.takeIf { it.isNotBlank() },
                                daysOfWeekMask,
                                if (cycleEnabled) cycleActiveDays else 0,
                                if (cycleEnabled) cycleRestDays else 0,
                                if (cycleEnabled) cycleStartDate else null
                            )
                            onDismiss()
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(stringResource(R.string.forms_med_sheet_save), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
