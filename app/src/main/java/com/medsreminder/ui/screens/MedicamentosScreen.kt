package com.medsreminder.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medsreminder.R
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.ui.dialogs.AddEditMedicationSheet
import com.medsreminder.ui.main.MainUiIntent
import com.medsreminder.ui.main.MainUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicamentosScreen(
    state: MainUiState,
    onIntent: (MainUiIntent) -> Unit
) {
    val context = LocalContext.current
    var showAddMedSheet by remember { mutableStateOf(false) }
    var medicationToEdit by remember { mutableStateOf<MedicationEntity?>(null) }
    var medicationToDelete by remember { mutableStateOf<MedicationEntity?>(null) }

    if (showAddMedSheet || medicationToEdit != null) {
        AddEditMedicationSheet(
            medicationToEdit = medicationToEdit,
            onDismiss = {
                showAddMedSheet = false
                medicationToEdit = null
            },
            onSave = { id, name, dosage, description, daysMask, cycleActive, cycleRest, cycleStart ->
                onIntent(
                    MainUiIntent.SaveMedication(
                        id = id,
                        name = name,
                        dosage = dosage,
                        description = description,
                        daysOfWeekMask = daysMask,
                        cycleActiveDays = cycleActive,
                        cycleRestDays = cycleRest,
                        cycleStartDate = cycleStart
                    )
                )
            }
        )
    }

    if (medicationToDelete != null) {
        AlertDialog(
            onDismissRequest = { medicationToDelete = null },
            title = { Text(stringResource(R.string.forms_meds_delete_title)) },
            text = {
                Text(stringResource(R.string.forms_meds_delete_message, medicationToDelete?.name.orEmpty()))
            },
            confirmButton = {
                Button(
                    onClick = {
                        medicationToDelete?.let { onIntent(MainUiIntent.DeleteMedication(it)) }
                        medicationToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.forms_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { medicationToDelete = null }) {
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
                        text = stringResource(R.string.forms_meds_title),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddMedSheet = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.forms_meds_new)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            // Search Bar
            OutlinedTextField(
                value = state.medicationSearchQuery,
                onValueChange = { onIntent(MainUiIntent.SearchMedications(it)) },
                placeholder = { Text(stringResource(R.string.forms_meds_search_placeholder)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.medicationSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { onIntent(MainUiIntent.SearchMedications("")) }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.forms_action_clear))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            // Medication List
            if (state.catalogMedications.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Medication,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.outlineVariant
                        )
                        Text(
                            text = if (state.medicationSearchQuery.isNotBlank()) {
                                stringResource(R.string.forms_meds_search_empty, state.medicationSearchQuery)
                            } else {
                                stringResource(R.string.forms_meds_catalog_empty)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                        if (state.medicationSearchQuery.isBlank()) {
                            Button(onClick = { showAddMedSheet = true }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.forms_meds_register_first))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.catalogMedications, key = { it.id }) { med ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Medication,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column {
                                        Text(
                                            text = med.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (!med.dosage.isNullOrBlank()) {
                                            Text(
                                                text = stringResource(R.string.forms_meds_dosage, med.dosage),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!med.description.isNullOrBlank()) {
                                            Text(
                                                text = med.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                        val freqSummary = remember(med.daysOfWeekMask, med.cycleActiveDays, med.cycleRestDays) {
                                            formatMedicationSchedule(context, med)
                                        }
                                        if (freqSummary != null) {
                                            Text(
                                                text = freqSummary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }

                                Row {
                                    IconButton(onClick = { medicationToEdit = med }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = stringResource(R.string.forms_action_edit),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { medicationToDelete = med }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = stringResource(R.string.forms_action_delete),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatMedicationSchedule(context: Context, med: MedicationEntity): String? {
    val parts = mutableListOf<String>()
    if (med.cycleActiveDays > 0 && med.cycleRestDays > 0) {
        parts.add(context.getString(R.string.forms_meds_cycle_summary, med.cycleActiveDays, med.cycleRestDays))
    }
    if (med.daysOfWeekMask != 127) {
        val daysLabel = when (med.daysOfWeekMask) {
            31 -> context.getString(R.string.forms_med_sheet_preset_weekdays)
            96 -> context.getString(R.string.forms_meds_days_weekends)
            else -> {
                val names = listOf(
                    context.getString(R.string.forms_med_sheet_day_mon),
                    context.getString(R.string.forms_med_sheet_day_tue),
                    context.getString(R.string.forms_meds_day_wed_summary),
                    context.getString(R.string.forms_med_sheet_day_thu),
                    context.getString(R.string.forms_med_sheet_day_fri),
                    context.getString(R.string.forms_med_sheet_day_sat),
                    context.getString(R.string.forms_med_sheet_day_sun)
                )
                names.filterIndexed { i, _ -> (med.daysOfWeekMask and (1 shl i)) != 0 }.joinToString(", ")
            }
        }
        parts.add(daysLabel)
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
}
