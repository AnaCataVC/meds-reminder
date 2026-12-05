package com.medsreminder.ui.screens

import com.medsreminder.utils.TimeFormat
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medsreminder.R
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.data.local.entity.PersonEntity
import com.medsreminder.ui.dialogs.AddEditMedicationSheet
import com.medsreminder.ui.dialogs.AddEditPersonSheet
import com.medsreminder.ui.components.rememberRingtonePicker
import com.medsreminder.ui.components.ringtoneTitle
import com.medsreminder.ui.main.MainUiIntent
import com.medsreminder.ui.main.MainUiState
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditGroupScreen(
    groupId: Long?,
    state: MainUiState,
    onIntent: (MainUiIntent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val existingGroup = remember(groupId, state.groupsWithMedications) {
        groupId?.let { id -> state.groupsWithMedications.find { it.group.id == id } }
    }

    var name by remember(existingGroup) {
        mutableStateOf(existingGroup?.group?.name ?: "")
    }
    var selectedPersonId by remember(existingGroup, state.persons) {
        mutableStateOf(
            existingGroup?.group?.personId
                ?: state.selectedPersonId
                ?: state.persons.firstOrNull()?.id
                ?: 0L
        )
    }
    var scheduledTime by remember(existingGroup) {
        mutableStateOf(existingGroup?.group?.scheduledTime ?: LocalTime.of(8, 0))
    }
    var ringtoneUriString by remember(existingGroup) {
        mutableStateOf(existingGroup?.group?.ringtoneUriString)
    }
    val ringtoneTitle = remember(ringtoneUriString) {
        ringtoneTitle(context, ringtoneUriString, nullLabel = context.getString(R.string.forms_group_ringtone_inherit))
    }
    var advanceNoticeMinutes by remember(existingGroup) {
        mutableStateOf(existingGroup?.group?.advanceNoticeMinutes ?: 15)
    }
    var selectedMedicationIds by remember(existingGroup) {
        mutableStateOf(existingGroup?.medications?.map { it.id }?.toSet() ?: emptySet())
    }

    var showTimePicker by remember { mutableStateOf(false) }
    var showInlinePersonSheet by remember { mutableStateOf(false) }
    var showInlineMedSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Auto-select person if none selected yet and persons become available
    LaunchedEffect(state.persons) {
        if (selectedPersonId == 0L && state.persons.isNotEmpty()) {
            selectedPersonId = state.selectedPersonId ?: state.persons.first().id
        }
    }

    val launchRingtonePicker = rememberRingtonePicker { ringtoneUriString = it }

    if (showInlinePersonSheet) {
        AddEditPersonSheet(
            onDismiss = { showInlinePersonSheet = false },
            onSave = { _, pName, colorHex, personRingtone ->
                onIntent(MainUiIntent.SavePerson(name = pName, colorHex = colorHex, ringtoneUriString = personRingtone))
            }
        )
    }

    if (showInlineMedSheet) {
        AddEditMedicationSheet(
            onDismiss = { showInlineMedSheet = false },
            onSave = { _, mName, dosage, desc, daysMask, cycleActive, cycleRest, cycleStart ->
                onIntent(
                    MainUiIntent.SaveMedication(
                        name = mName,
                        dosage = dosage,
                        description = desc,
                        daysOfWeekMask = daysMask,
                        cycleActiveDays = cycleActive,
                        cycleRestDays = cycleRest,
                        cycleStartDate = cycleStart
                    )
                )
            }
        )
    }

    if (showDeleteConfirm && groupId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.forms_group_delete_title)) },
            text = { Text(stringResource(R.string.forms_group_delete_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        onIntent(MainUiIntent.DeleteGroup(groupId))
                        showDeleteConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.forms_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.forms_action_cancel))
                }
            }
        )
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = scheduledTime.hour,
            initialMinute = scheduledTime.minute,
            is24Hour = TimeFormat.is24Hour(context)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(stringResource(R.string.forms_group_time_picker_title)) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scheduledTime = LocalTime.of(timePickerState.hour, timePickerState.minute)
                        showTimePicker = false
                    }
                ) {
                    Text(stringResource(R.string.forms_action_accept))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.forms_action_cancel))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (groupId == null) stringResource(R.string.forms_group_title_new) else stringResource(R.string.forms_group_title_edit),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.forms_action_back))
                    }
                },
                actions = {
                    if (groupId != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.forms_group_delete_title),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Selector de Persona
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.forms_group_step1_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showInlinePersonSheet = true }) {
                        Text(stringResource(R.string.forms_group_new_person))
                    }
                }

                if (state.persons.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.forms_group_no_profiles),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { showInlinePersonSheet = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.forms_group_create_first_person), fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.persons.forEach { person ->
                            val isSelected = selectedPersonId == person.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedPersonId = person.id },
                                label = { Text(person.name) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(
                                                runCatching {
                                                    Color(android.graphics.Color.parseColor(person.colorHex))
                                                }.getOrDefault(Color.Gray)
                                            )
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 2. Nombre del Horario
            Column {
                Text(
                    text = stringResource(R.string.forms_group_step2_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text(stringResource(R.string.forms_group_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    supportingText = {
                        if (name.isBlank()) {
                            Text(stringResource(R.string.forms_group_name_required), color = MaterialTheme.colorScheme.outline)
                        }
                    }
                )
            }

            // 3. Hora Exacta
            Column {
                Text(
                    text = stringResource(R.string.forms_group_step3_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTimePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = TimeFormat.format(context, scheduledTime),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(onClick = { showTimePicker = true }) {
                            Text(stringResource(R.string.forms_group_change_time))
                        }
                    }
                }
            }

            // 4. Selección de Medicamentos
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.forms_group_step4_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showInlineMedSheet = true }) {
                        Text(stringResource(R.string.forms_group_new_medication))
                    }
                }

                if (state.catalogMedications.isEmpty()) {
                    Text(
                        text = stringResource(R.string.forms_group_no_catalog_medications),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.catalogMedications.forEach { med ->
                            val isSelected = selectedMedicationIds.contains(med.id)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedMedicationIds = if (isSelected) {
                                        selectedMedicationIds - med.id
                                    } else {
                                        selectedMedicationIds + med.id
                                    }
                                },
                                label = {
                                    Text("${med.name}${med.dosage?.let { " ($it)" } ?: ""}")
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.Check else Icons.Default.Medication,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 5. Tono de Alarma
            Column {
                Text(
                    text = stringResource(R.string.forms_group_step5_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { launchRingtonePicker(ringtoneUriString) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = ringtoneTitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.forms_group_ringtone_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                if (ringtoneUriString != null) {
                    TextButton(onClick = { ringtoneUriString = null }) {
                        Text(stringResource(R.string.forms_group_ringtone_inherit))
                    }
                }
            }

            // 6. Aviso Previo Silencioso
            Column {
                Text(
                    text = stringResource(R.string.forms_group_step6_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.forms_group_advance_notice_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        0 to stringResource(R.string.forms_group_advance_none),
                        15 to stringResource(R.string.forms_group_advance_15),
                        30 to stringResource(R.string.forms_group_advance_30)
                    ).forEach { (mins, label) ->
                        val isSelected = advanceNoticeMinutes == mins
                        FilterChip(
                            selected = isSelected,
                            onClick = { advanceNoticeMinutes = mins },
                            label = { Text(label) },
                            leadingIcon = {
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Save Button
            val isNameMissing = name.isBlank()
            val isPersonMissing = selectedPersonId == 0L
            val canSave = !isNameMissing && !isPersonMissing

            // Soft warning only: saving without medications is allowed
            if (selectedMedicationIds.isEmpty()) {
                Text(
                    text = stringResource(R.string.forms_group_no_medications_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            Button(
                onClick = {
                    onIntent(
                        MainUiIntent.SaveGroup(
                            groupId = groupId ?: 0L,
                            personId = selectedPersonId,
                            name = name,
                            scheduledTime = scheduledTime,
                            ringtoneUriString = ringtoneUriString,
                            medicationIds = selectedMedicationIds.toList(),
                            advanceNoticeMinutes = advanceNoticeMinutes
                        )
                    )
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (groupId == null) stringResource(R.string.forms_group_save_new) else stringResource(R.string.forms_group_save_edit),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            if (!canSave) {
                val missingList = mutableListOf<String>()
                if (isPersonMissing) missingList.add(stringResource(R.string.forms_group_missing_person))
                if (isNameMissing) missingList.add(stringResource(R.string.forms_group_missing_name))
                val missingText = if (missingList.size == 2) {
                    stringResource(R.string.forms_group_missing_both, missingList[0], missingList[1])
                } else {
                    missingList.joinToString()
                }

                Text(
                    text = stringResource(R.string.forms_group_missing_warning, missingText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}
