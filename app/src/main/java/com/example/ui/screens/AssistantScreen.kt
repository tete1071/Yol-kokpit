package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.VoiceChatPhase
import com.example.ai.VoiceChatUiState
import com.example.data.CoPilotMessage
import com.example.data.DrivingEventType
import com.example.data.HumorLevel
import com.example.ui.MainUiState
import com.example.ui.theme.LocalCockpitAccents
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    uiState: MainUiState,
    voiceState: VoiceChatUiState,
    onToggleVoiceChat: () -> Unit,
    onStartVoiceListening: () -> Unit,
    onSetContinuousVoice: (Boolean) -> Unit,
    onClearVoiceChat: () -> Unit,
    onTriggerEvent: (DrivingEventType) -> Unit,
    onEvaluateTraffic: () -> Unit,
    onHumorChange: (HumorLevel) -> Unit,
    onSaveDriverName: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalCockpitAccents.current
    val context = LocalContext.current
    val assistant = uiState.assistant
    val settings = uiState.settings
    val scrollState = rememberScrollState()
    var showNameDialog by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartVoiceListening()
        }
    }

    val handleVoiceOrbTap: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted || voiceState.phase == VoiceChatPhase.LISTENING || voiceState.phase == VoiceChatPhase.SPEAKING) {
            onToggleVoiceChat()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val displayName = settings.driverName.trim().ifBlank { "Sürücü" }
    val activeText = when {
        assistant.streamingText.isNotBlank() -> assistant.streamingText
        assistant.latestMessage != null -> assistant.latestMessage.text
        else -> "Merhaba $displayName! Hoş geldin selamı alabilir, anlık trafiği sorabilir ya da yokuş/fren yorumlarımı deneyebilirsin."
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header + Driver Name Chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.assistant_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.assistant_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    onClick = { showNameDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("assistant_name_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.action_edit),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Voice-Only Hands-Free Conversation Orb Card (no text input box)
            VoiceChatOrbCard(
                voiceState = voiceState,
                onOrbClick = handleVoiceOrbTap,
                onSetContinuousVoice = onSetContinuousVoice,
                onClearConversation = onClearVoiceChat
            )

            // Hero AI Co-Pilot Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("assistant_hero_card"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f))
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (assistant.isSpeaking) {
                                        Icons.Rounded.GraphicEq
                                    } else {
                                        Icons.Rounded.AutoAwesome
                                    },
                                    contentDescription = null,
                                    tint = if (assistant.isSpeaking) accents.connectedGreen else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = assistant.activeEvent?.titleTr
                                        ?: assistant.latestMessage?.eventType?.titleTr
                                        ?: "YolKokpit Asistan",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        assistant.isGenerating -> stringResource(R.string.assistant_thinking)
                                        assistant.isSpeaking -> stringResource(R.string.assistant_speaking)
                                        else -> settings.humorLevel.displayName
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        assistant.isGenerating -> accents.warningAmber
                                        assistant.isSpeaking -> accents.connectedGreen
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                        }

                        if (assistant.isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            IconButton(
                                onClick = {
                                    if (assistant.isSpeaking) {
                                        onStopSpeaking()
                                    } else {
                                        onSpeakText(activeText)
                                    }
                                },
                                modifier = Modifier.testTag("assistant_speak_button")
                            ) {
                                Icon(
                                    imageVector = if (assistant.isSpeaking) {
                                        Icons.Rounded.Stop
                                    } else {
                                        Icons.Rounded.VolumeUp
                                    },
                                    contentDescription = if (assistant.isSpeaking) {
                                        stringResource(R.string.assistant_voice_stop)
                                    } else {
                                        stringResource(R.string.assistant_voice_speak)
                                    },
                                    tint = if (assistant.isSpeaking) accents.alertRed else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Text(
                        text = activeText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    AnimatedVisibility(visible = assistant.errorMessage != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(accents.alertContainer)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = accents.alertRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = assistant.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = accents.alertRed
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onTriggerEvent(DrivingEventType.WELCOME) },
                            enabled = !assistant.isGenerating,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("assistant_greet_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WavingHand,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.assistant_greet_btn))
                        }
                    }
                }
            }

            // Humor Style Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.assistant_humor_label).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HumorLevel.entries.forEach { level ->
                        FilterChip(
                            selected = settings.humorLevel == level,
                            onClick = { onHumorChange(level) },
                            label = { Text(level.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("humor_chip_${level.name.lowercase()}")
                        )
                    }
                }
            }

            // Traffic Evaluation Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("traffic_eval_card"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Traffic,
                                contentDescription = null,
                                tint = accents.warningAmber,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(R.string.assistant_traffic_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        assistant.trafficEvaluation?.let { eval ->
                            val badgeColor = when (eval.density) {
                                "Akıcı" -> accents.connectedGreen
                                "Orta" -> accents.warningAmber
                                else -> accents.alertRed
                            }
                            Text(
                                text = "${eval.density} · ${eval.score}/10",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(badgeColor.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                                    .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.assistant_traffic_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    assistant.trafficEvaluation?.let { eval ->
                        val barColor = when {
                            eval.score >= 7 -> accents.connectedGreen
                            eval.score >= 4 -> accents.warningAmber
                            else -> accents.alertRed
                        }
                        LinearProgressIndicator(
                            progress = { (eval.score / 10f).coerceIn(0f, 1f) },
                            color = barColor,
                            trackColor = accents.gaugeTrack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                        Text(
                            text = eval.summary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (eval.tip.isNotBlank()) {
                            Text(
                                text = "Öneri: ${eval.tip}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    assistant.trafficError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = accents.alertRed
                        )
                    }

                    OutlinedButton(
                        onClick = onEvaluateTraffic,
                        enabled = !assistant.isTrafficLoading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("evaluate_traffic_button")
                    ) {
                        if (assistant.isTrafficLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(stringResource(R.string.assistant_traffic_btn))
                    }
                }
            }

            // Driving Events Trigger Chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.assistant_events_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.assistant_events_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val eventButtons: List<Triple<DrivingEventType, ImageVector, Color>> = listOf(
                    Triple(DrivingEventType.UPHILL_CLIMB, Icons.Rounded.Terrain, accents.warningAmber),
                    Triple(DrivingEventType.DOWNHILL_DESCENT, Icons.Rounded.TrendingDown, accents.connectedGreen),
                    Triple(DrivingEventType.HARD_ACCELERATION, Icons.Rounded.RocketLaunch, MaterialTheme.colorScheme.primary),
                    Triple(DrivingEventType.HARD_BRAKING, Icons.Rounded.PanTool, accents.alertRed),
                    Triple(DrivingEventType.OVER_SPEED, Icons.Rounded.Speed, accents.alertRed),
                    Triple(DrivingEventType.STOP_AND_GO_TRAFFIC, Icons.Rounded.Traffic, accents.warningAmber)
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    eventButtons.forEach { (type, icon, tint) ->
                        Surface(
                            onClick = { onTriggerEvent(type) },
                            enabled = !assistant.isGenerating,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("event_chip_${type.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = type.titleTr,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Recent History
            Text(
                text = stringResource(R.string.assistant_history_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            if (assistant.history.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, accents.cardBorder)
                ) {
                    Text(
                        text = stringResource(R.string.assistant_empty_history),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    assistant.history.forEach { msg ->
                        HistoryMessageCard(
                            message = msg,
                            onReplay = { onSpeakText(msg.text) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showNameDialog) {
        var editValue by remember(settings.driverName) { mutableStateOf(settings.driverName) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text(stringResource(R.string.settings_driver_name)) },
            text = {
                OutlinedTextField(
                    value = editValue,
                    onValueChange = { editValue = it },
                    label = { Text(stringResource(R.string.welcome_name_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_driver_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveDriverName(editValue.trim())
                        showNameDialog = false
                    },
                    modifier = Modifier.testTag("save_driver_name_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun HistoryMessageCard(
    message: CoPilotMessage,
    onReplay: () -> Unit
) {
    val accents = LocalCockpitAccents.current
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeText = timeFormatter.format(Date(message.timestampMs))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accents.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message.eventType.titleTr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onReplay) {
                Icon(
                    imageVector = Icons.Rounded.VolumeUp,
                    contentDescription = stringResource(R.string.assistant_voice_speak),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceChatOrbCard(
    voiceState: VoiceChatUiState,
    onOrbClick: () -> Unit,
    onSetContinuousVoice: (Boolean) -> Unit,
    onClearConversation: () -> Unit
) {
    val accents = LocalCockpitAccents.current
    val phase = voiceState.phase

    val orbColor = when (phase) {
        VoiceChatPhase.LISTENING -> accents.alertRed
        VoiceChatPhase.THINKING -> accents.warningAmber
        VoiceChatPhase.SPEAKING -> accents.connectedGreen
        VoiceChatPhase.ERROR -> accents.alertRed
        VoiceChatPhase.IDLE -> MaterialTheme.colorScheme.primary
    }

    val statusTitle = when (phase) {
        VoiceChatPhase.IDLE -> "Konuşmak için dokun"
        VoiceChatPhase.LISTENING -> "Dinliyorum…"
        VoiceChatPhase.THINKING -> "Düşünüyorum…"
        VoiceChatPhase.SPEAKING -> "Yanıtlıyorum…"
        VoiceChatPhase.ERROR -> "Tekrar dokunup konuş"
    }

    val statusSubtitle = when {
        phase == VoiceChatPhase.ERROR && !voiceState.errorText.isNullOrBlank() -> voiceState.errorText
        phase == VoiceChatPhase.LISTENING && voiceState.heardText.isNotBlank() -> "\"${voiceState.heardText}\""
        phase == VoiceChatPhase.THINKING && voiceState.heardText.isNotBlank() -> "\"${voiceState.heardText}\""
        phase == VoiceChatPhase.SPEAKING && voiceState.lastReply.isNotBlank() -> voiceState.lastReply
        phase == VoiceChatPhase.IDLE -> "Yazmaya gerek yok · Sadece konuş, sesli yanıtlayayım"
        else -> "Türkçe sesli sohbet hazır"
    }

    val infiniteTransition = rememberInfiniteTransition(label = "voice_orb_pulse")
    val idleBreath by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_breath"
    )
    val activeActive = phase == VoiceChatPhase.LISTENING || phase == VoiceChatPhase.SPEAKING || phase == VoiceChatPhase.THINKING
    val targetRmsScale = if (activeActive) {
        1.08f + (voiceState.rmsLevel.coerceIn(0f, 1f) * 0.32f)
    } else {
        1.0f
    }
    val outerScale by animateFloatAsState(
        targetValue = if (activeActive) targetRmsScale else idleBreath,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "rms_scale"
    )
    val innerRingScale by animateFloatAsState(
        targetValue = if (activeActive) 1.04f + (voiceState.rmsLevel.coerceIn(0f, 1f) * 0.18f) else 1.0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 300f),
        label = "inner_ring_scale"
    )

    val orbIcon = when (phase) {
        VoiceChatPhase.LISTENING -> Icons.Rounded.GraphicEq
        VoiceChatPhase.SPEAKING -> Icons.Rounded.VolumeUp
        VoiceChatPhase.THINKING -> Icons.Rounded.AutoAwesome
        else -> Icons.Rounded.Mic
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_chat_orb_card"),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (activeActive) 1.5.dp else 1.dp,
            color = orbColor.copy(alpha = if (activeActive) 0.7f else 0.42f)
        )
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            orbColor.copy(alpha = if (activeActive) 0.24f else 0.12f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar: label + clear memory action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(orbColor, CircleShape)
                    )
                    Text(
                        text = "SESLİ SOHBET",
                        style = MaterialTheme.typography.labelSmall,
                        color = orbColor,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(
                    onClick = onClearConversation,
                    modifier = Modifier.testTag("voice_chat_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Sohbet hafızasını temizle",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Concentric Pulsing Microphone Orb
            Box(
                modifier = Modifier
                    .size(136.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .scale(outerScale)
                        .background(orbColor.copy(alpha = if (activeActive) 0.20f else 0.08f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .scale(innerRingScale)
                        .border(1.5.dp, orbColor.copy(alpha = if (activeActive) 0.6f else 0.28f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    orbColor,
                                    orbColor.copy(alpha = 0.78f)
                                )
                            )
                        )
                        .clickable(onClick = onOrbClick)
                        .testTag("voice_chat_orb_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (phase == VoiceChatPhase.THINKING) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(34.dp)
                        )
                    } else {
                        Icon(
                            imageVector = orbIcon,
                            contentDescription = statusTitle,
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = statusSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (phase == VoiceChatPhase.ERROR) accents.alertRed else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontStyle = if (phase == VoiceChatPhase.LISTENING || phase == VoiceChatPhase.THINKING) FontStyle.Italic else FontStyle.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Hands-free continuous conversation toggle chip
            FilterChip(
                selected = voiceState.continuousMode,
                onClick = { onSetContinuousVoice(!voiceState.continuousMode) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AllInclusive,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Sürekli Dinle (Eller Serbest)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = orbColor.copy(alpha = 0.22f),
                    selectedLabelColor = orbColor,
                    selectedLeadingIconColor = orbColor
                ),
                modifier = Modifier.testTag("voice_chat_continuous_chip")
            )
        }
    }
}
