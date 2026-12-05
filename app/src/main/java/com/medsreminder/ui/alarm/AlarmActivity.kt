package com.medsreminder.ui.alarm

import com.medsreminder.utils.TimeFormat
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.medsreminder.R
import com.medsreminder.data.local.entity.MedicationGroupWithMedications
import com.medsreminder.data.local.entity.PersonEntity
import com.medsreminder.ui.dialogs.SnoozeOptionsSheet
import com.medsreminder.ui.theme.MedsReminderTheme
import com.medsreminder.ui.theme.PrimaryBlue
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Fullscreen / Popup Alert Activity presented directly over lockscreen when alarm triggers.
 */
class AlarmActivity : ComponentActivity() {

    private val viewModel: AlarmViewModel by viewModel()

    companion object {
        const val EXTRA_GROUP_ID = "extra_group_id"

        @Suppress("DEPRECATION")
        /** Below this content height the alarm uses its compact layout. */
        val COMPACT_ALARM_HEIGHT = 560.dp

        const val LOCK_SCREEN_WINDOW_FLAGS: Int =
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenDisplay()

        val groupId = intent.getLongExtra(EXTRA_GROUP_ID, -1L)
        viewModel.loadAlarm(groupId)

        setContent {
            MedsReminderTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(uiState.isFinished) {
                    if (uiState.isFinished) {
                        finish()
                    }
                }

                if (uiState.isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (uiState.groupWithMeds != null) {
                    val shownGroup = uiState.groupWithMeds!!
                    // Fresh per-dose UI state (selection, open dialogs) when the next queued dose is shown.
                    key(shownGroup.group.id) {
                        AlarmPopupContent(
                            groupWithMeds = shownGroup,
                            person = uiState.person,
                            isIndividualConfirmationEnabled = uiState.isIndividualConfirmationEnabled,
                            queuedAlarmCount = uiState.queuedAlarmCount,
                            onConfirmTaken = { viewModel.confirmTaken() },
                            onConfirmPartial = { taken, skipped -> viewModel.confirmPartial(taken, skipped) },
                            onSnooze = { minutes -> viewModel.snooze(minutes) },
                            onCancelToday = { viewModel.cancelToday() }
                        )
                    }
                }
            }
        }
    }

    // singleTask: a second alarm arriving while this screen is up is queued behind the shown group.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.loadAlarm(intent.getLongExtra(EXTRA_GROUP_ID, -1L))
    }

    private fun configureLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(LOCK_SCREEN_WINDOW_FLAGS)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmPopupContent(
    groupWithMeds: MedicationGroupWithMedications,
    person: PersonEntity?,
    isIndividualConfirmationEnabled: Boolean = false,
    queuedAlarmCount: Int = 0,
    onConfirmTaken: () -> Unit,
    onConfirmPartial: (takenMedicationIds: List<Long>, skippedMedicationIds: List<Long>) -> Unit,
    onSnooze: (minutes: Long) -> Unit,
    onCancelToday: () -> Unit
) {
    val context = LocalContext.current
    var showSnoozeSheet by remember { mutableStateOf(false) }

    val handleSnooze: (Long) -> Unit = { minutes ->
        val targetTime = TimeFormat.format(context, LocalTime.now().plusMinutes(minutes))
        Toast.makeText(context, context.getString(R.string.alarm_snoozed_toast, targetTime), Toast.LENGTH_SHORT).show()
        onSnooze(minutes)
    }

    // Skipping sits next to "Posponer..." on a screen used half-asleep and has no undo here,
    // so it always asks first.
    var showSkipConfirm by remember { mutableStateOf(false) }
    val handleCancel: () -> Unit = { showSkipConfirm = true }

    val group = groupWithMeds.group
    val personName = person?.name ?: stringResource(R.string.alarm_default_person_name)
    val personColor = remember(person?.colorHex) {
        runCatching { Color(AndroidColor.parseColor(person?.colorHex ?: "#0061A4")) }
            .getOrDefault(PrimaryBlue)
    }

    val doseDate = remember(groupWithMeds) {
        com.medsreminder.core.alarm.AndroidAlarmScheduler.currentDoseDate(groupWithMeds.group, groupWithMeds.medications)
    }
    val activeMeds = remember(groupWithMeds, doseDate) {
        groupWithMeds.activeMedicationsForDate(doseDate)
    }

    val showIndividualSelection = isIndividualConfirmationEnabled && activeMeds.size >= 2
    val selectedMedicationIds = remember(activeMeds) {
        mutableStateMapOf<Long, Boolean>().apply {
            activeMeds.forEach { put(it.id, true) }
        }
    }

    val totalMeds = activeMeds.size
    val takenCount = if (showIndividualSelection) selectedMedicationIds.count { it.value } else totalMeds

    val handleConfirm = {
        if (!showIndividualSelection || takenCount == totalMeds) {
            onConfirmTaken()
        } else if (takenCount == 0) {
            handleCancel()
        } else {
            val takenIds = selectedMedicationIds.filter { it.value }.keys.toList()
            val skippedIds = selectedMedicationIds.filter { !it.value }.keys.toList()
            Toast.makeText(context, context.getString(R.string.alarm_partial_toast, takenCount, totalMeds), Toast.LENGTH_SHORT).show()
            onConfirmPartial(takenIds, skippedIds)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val medsScrollState = rememberScrollState()

    val fullHeader: @Composable () -> Unit = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .scale(pulseScale)
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(personColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Alarm,
                    contentDescription = stringResource(R.string.alarm_content_description),
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = personColor.copy(alpha = 0.15f)
            ) {
                Text(
                    text = stringResource(R.string.alarm_for_person, personName),
                    color = personColor,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = TimeFormat.format(context, group.scheduledTime),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = group.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    // Low screens (Galaxy Z Flip cover screen, landscape): no pulsing badge, one compact block.
    val compactHeader: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.alarm_for_person, personName),
                color = personColor,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Alarm,
                    contentDescription = stringResource(R.string.alarm_content_description),
                    tint = personColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = TimeFormat.format(context, group.scheduledTime),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                text = group.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    val medsCard: @Composable (modifier: Modifier, compact: Boolean, scrollInside: Boolean) -> Unit =
        { modifier, compact, scrollInside ->
            Card(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = if (compact) 6.dp else 12.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.padding(if (compact) 12.dp else 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showIndividualSelection) {
                                stringResource(R.string.alarm_select_taken_header)
                            } else {
                                stringResource(R.string.alarm_meds_to_take_header)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (showIndividualSelection) {
                            Text(
                                text = stringResource(R.string.alarm_taken_fraction, takenCount, totalMeds),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = personColor
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (scrollInside) Modifier.verticalScroll(medsScrollState) else Modifier)
                    ) {
                        if (activeMeds.isEmpty()) {
                            Text(
                                text = stringResource(R.string.alarm_no_meds),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.outline
                            )
                        } else if (showIndividualSelection) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                activeMeds.forEach { med ->
                                    val isChecked = selectedMedicationIds[med.id] ?: true
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isChecked) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedMedicationIds[med.id] = !isChecked }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isChecked,
                                                onCheckedChange = { selectedMedicationIds[med.id] = it },
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = personColor,
                                                    checkmarkColor = Color.White
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = med.name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isChecked) {
                                                        MaterialTheme.colorScheme.onSurface
                                                    } else {
                                                        MaterialTheme.colorScheme.outline
                                                    }
                                                )
                                                med.dosage?.let {
                                                    Text(
                                                        text = it,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeMeds.forEach { med ->
                                    SuggestionChip(
                                        onClick = {},
                                        label = {
                                            Text(
                                                text = "${med.name}${med.dosage?.let { " ($it)" } ?: ""}",
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Default.Medication,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = personColor
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

    val actionButtons: @Composable (compact: Boolean) -> Unit = { compact ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            if (queuedAlarmCount > 0) {
                Text(
                    text = if (queuedAlarmCount == 1) {
                        stringResource(R.string.alarm_queued_one)
                    } else {
                        stringResource(R.string.alarm_queued_many, queuedAlarmCount)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            if (showIndividualSelection && takenCount in 1 until totalMeds) {
                Text(
                    text = stringResource(R.string.alarm_unmarked_skipped_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            Button(
                onClick = handleConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compact) 48.dp else 58.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                val buttonText = when {
                    !showIndividualSelection || takenCount == totalMeds -> stringResource(R.string.alarm_confirm_taken_button)
                    takenCount == 0 -> stringResource(R.string.alarm_skip_all_button)
                    else -> stringResource(R.string.alarm_confirm_partial_button, takenCount, totalMeds)
                }
                Text(buttonText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showSnoozeSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Snooze, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.alarm_snooze_button), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = handleCancel,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.alarm_skip_today_button), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            personColor.copy(alpha = 0.25f),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .safeDrawingPadding()
        ) {
            // The full layout needs about 380dp for header and buttons alone; below this the
            // medication card got no height left and showed only its top edge.
            val compact = maxHeight < AlarmActivity.COMPACT_ALARM_HEIGHT
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (compact) 12.dp else 24.dp,
                        vertical = if (compact) 8.dp else 16.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                if (compact) {
                    // Header and medications scroll together so the list is always reachable;
                    // the buttons stay pinned below.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        compactHeader()
                        medsCard(Modifier, true, false)
                    }
                } else {
                    fullHeader()
                    // Bounded and scrollable so the action buttons are never pushed off-screen.
                    medsCard(Modifier.weight(1f, fill = false), false, true)
                }
                actionButtons(compact)
            }
        }
    }

    if (showSkipConfirm) {
        AlertDialog(
            onDismissRequest = { showSkipConfirm = false },
            title = { Text(stringResource(R.string.alarm_skip_dialog_title)) },
            text = { Text(stringResource(R.string.alarm_skip_dialog_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showSkipConfirm = false
                    Toast.makeText(context, context.getString(R.string.alarm_skipped_toast), Toast.LENGTH_SHORT).show()
                    onCancelToday()
                }) { Text(stringResource(R.string.alarm_skip_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showSkipConfirm = false }) { Text(stringResource(R.string.alarm_skip_back)) }
            }
        )
    }

    if (showSnoozeSheet) {
        // The dose is ringing, so the sheet's default "now + N" preview is what gets scheduled.
        SnoozeOptionsSheet(
            onDismissRequest = { showSnoozeSheet = false },
            onSnoozeSelected = { minutes -> handleSnooze(minutes) }
        )
    }
}
