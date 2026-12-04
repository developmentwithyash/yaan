package com.yaan.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AlarmAdd
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaan.app.ai.YaanAssistantEngine
import com.yaan.app.desktop.dismissOnEscape
import com.yaan.app.desktop.modalFocusTrap
import com.yaan.app.ui.components.ActionProposalCard
import com.yaan.app.ui.components.YaanCard
import com.yaan.app.ui.components.YaanChip
import com.yaan.app.ui.components.YaanPrimaryButton
import com.yaan.app.ui.state.ProposedActionUi
import com.yaan.app.ui.theme.YaanTheme
import com.yaan.app.ui.voice.TranscriptScrollCoordinator
import com.yaan.app.voice.PlatformVoiceSpeaker
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import com.yaan.core.domain.repository.MemoryRepository
import com.yaan.core.domain.repository.NoteRepository
import com.yaan.core.domain.repository.TaskRepository
import com.yaan.feature.voice.VoiceSessionState
import com.yaan.feature.voice.VoiceViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LiveVoiceModal(
    onDismiss: () -> Unit,
    noteRepository: NoteRepository? = null,
    taskRepository: TaskRepository? = null,
    memoryRepository: MemoryRepository? = null,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val assistantEngine = remember {
        YaanAssistantEngine(noteRepository, taskRepository, memoryRepository)
    }
    val voiceSpeaker = remember { PlatformVoiceSpeaker() }

    DisposableEffect(Unit) {
        onDispose {
            voiceSpeaker.stop()
        }
    }

    var sessionState by remember { mutableStateOf(VoiceSessionState.IDLE) }
    var userUtterance by remember { mutableStateOf("Hold to talk or tap a voice prompt below...") }
    var typedPrompt by remember { mutableStateOf("") }
    var yaanResponse by remember { mutableStateOf("YAAN Live Voice Assistant is active. Speak any command, request a briefing, or search your encrypted vault.") }
    var proposedAction by remember {
        mutableStateOf<ProposedActionUi?>(
            ProposedActionUi(
                id = "voice_action_01",
                title = "Schedule 45m Focus Block",
                subtitle = "Today · 2:45 PM – 3:30 PM · Locked to local calendar",
                actionType = "CALENDAR_RESCHEDULE",
                isConfirmed = false
            )
        )
    }

    var speedIndex by remember { mutableStateOf(0) }
    val speeds = listOf(1.0f, 1.2f, 1.5f)
    val speedLabels = listOf("1.0x", "1.2x", "1.5x")

    // Voice Selection (British Refined, American Studio, Australian Warm)
    var voiceIndex by remember { mutableStateOf(0) }
    val voiceLangs = listOf("en-GB", "en-US", "en-AU")
    val voiceLabels = listOf("Voice: British", "Voice: American", "Voice: Australian")

    var isMuted by remember { mutableStateOf(false) }
    var durationLimitNotice by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    val scrollCoordinator = remember { TranscriptScrollCoordinator() }
    val scrollUiState by scrollCoordinator.state.collectAsState()

    LaunchedEffect(scrollState.value, scrollState.maxValue, scrollState.isScrollInProgress) {
        scrollCoordinator.onScrollChanged(
            scrollOffset = scrollState.value,
            maxScrollOffset = scrollState.maxValue,
            isUserDragging = scrollState.isScrollInProgress,
        )
    }

    LaunchedEffect(yaanResponse, userUtterance, scrollState.maxValue) {
        val targetOffset = scrollCoordinator.onContentAppended(scrollState.maxValue)
        if (targetOffset != null && targetOffset != scrollState.value) {
            scrollState.animateScrollTo(targetOffset)
        }
    }

    fun executeVoiceCommand(command: String) {
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty()) return
        userUtterance = "“$cleanCmd”"
        sessionState = VoiceSessionState.THINKING
        voiceSpeaker.stop()

        coroutineScope.launch {
            val result = assistantEngine.processQuery(cleanCmd)
            yaanResponse = result.replyText
            proposedAction = result.proposedAction
            sessionState = VoiceSessionState.SPEAKING

            if (!isMuted) {
                voiceSpeaker.speak(result.replyText, speeds[speedIndex], voiceLangs[voiceIndex])
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(sessionState) {
        if (sessionState == VoiceSessionState.LISTENING) {
            durationLimitNotice = null
            delay(VoiceViewModel.MAX_RECORDING_DURATION_MS)
            durationLimitNotice = VoiceViewModel.MAX_DURATION_REACHED_MESSAGE
            val captured = typedPrompt.trim()
            typedPrompt = ""
            if (captured.isNotEmpty()) {
                executeVoiceCommand(captured)
            } else {
                sessionState = VoiceSessionState.THINKING
                yaanResponse = VoiceViewModel.MAX_DURATION_REACHED_MESSAGE
            }
        }
    }

    // Dynamic Orb Animations
    val infiniteTransition = rememberInfiniteTransition()
    val rotationSpeed = when (sessionState) {
        VoiceSessionState.THINKING -> 3000
        VoiceSessionState.SPEAKING -> 6000
        VoiceSessionState.LISTENING -> 8000
        else -> 14000
    }
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(rotationSpeed, easing = LinearEasing), RepeatMode.Restart)
    )
    val counterRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(rotationSpeed / 2 + 2000, easing = LinearEasing), RepeatMode.Restart)
    )
    val pulseMax = if (sessionState == VoiceSessionState.LISTENING || sessionState == VoiceSessionState.SPEAKING) 1.08f else 1.03f
    val orbPulse by infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = pulseMax,
        animationSpec = infiniteRepeatable(tween(if (sessionState == VoiceSessionState.LISTENING) 800 else 1600), RepeatMode.Reverse)
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .modalFocusTrap()
            .dismissOnEscape(onDismissRequest = onDismiss)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── 1. Top Header & Shield Subtext ─────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(YaanTheme.extendedColors.sandSurface)
                        .border(1.dp, YaanTheme.extendedColors.delicateBorder, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when (sessionState) {
                                    VoiceSessionState.LISTENING -> Color(0xFFEF4444)
                                    VoiceSessionState.THINKING -> Color(0xFF3B82F6)
                                    VoiceSessionState.SPEAKING -> Color(0xFF10B981)
                                    else -> YaanTheme.extendedColors.bronzeAccent
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "YAAN LIVE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Text(
                        text = when (sessionState) {
                            VoiceSessionState.LISTENING -> " · Listening"
                            VoiceSessionState.THINKING -> " · Loading AI (0ms)"
                            VoiceSessionState.SPEAKING -> " · Speaking"
                            else -> " · Ready"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = {
                            isMuted = !isMuted
                            if (isMuted) voiceSpeaker.stop()
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(YaanTheme.extendedColors.surfaceContainerLow)
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Mute",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            voiceSpeaker.stop()
                            onDismiss()
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(YaanTheme.extendedColors.surfaceContainerLow)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Shield subtext
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = YaanTheme.extendedColors.bronzeAccent,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Zero-cloud private audio stream · 100% On-device executive core",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }

            AnimatedVisibility(visible = durationLimitNotice != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = durationLimitNotice.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 11.sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.clickable { durationLimitNotice = null }
                    )
                }
            }

            // ── 2. Kinetic 3D Golden Orb ──────────────────────────────────────
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                // Orbital Track Outer
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .rotate(rotationAngle)
                        .border(
                            1.dp,
                            YaanTheme.extendedColors.bronzeAccent.copy(alpha = 0.35f),
                            CircleShape
                        )
                )

                // Orbital Track Mid
                Box(
                    modifier = Modifier
                        .size(175.dp)
                        .rotate(counterRotation)
                        .border(
                            1.dp,
                            YaanTheme.extendedColors.amberGold.copy(alpha = 0.45f),
                            CircleShape
                        )
                )

                // Outer ambient glow
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    YaanTheme.extendedColors.champagneTint,
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Core 3D Luminous Golden Orb
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .scale(orbPulse)
                        .shadow(elevation = 14.dp, shape = CircleShape, spotColor = YaanTheme.extendedColors.bronzeAccent)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFBE48A),
                                    Color(0xFFD4AF37),
                                    Color(0xFF8A6511)
                                )
                            )
                        )
                        .border(2.dp, Color(0xFFFFF2B2).copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.35f))
                    )
                }
            }

            // Speaking status pill
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(YaanTheme.extendedColors.champagneTint)
                    .border(1.dp, YaanTheme.extendedColors.delicateBorder.copy(alpha = 0.7f), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when (sessionState) {
                                VoiceSessionState.LISTENING -> Color(0xFFEF4444)
                                VoiceSessionState.THINKING -> Color(0xFF3B82F6)
                                VoiceSessionState.SPEAKING -> Color(0xFF10B981)
                                else -> YaanTheme.extendedColors.bronzeAccent
                            }
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when (sessionState) {
                        VoiceSessionState.LISTENING -> "Listening to audio..."
                        VoiceSessionState.THINKING -> "Loading AI response on-device..."
                        VoiceSessionState.SPEAKING -> "Speaking aloud (${voiceLangs[voiceIndex]})..."
                        else -> "Tap Hold to Talk below"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = YaanTheme.extendedColors.bronzeAccent
                    )
                )
            }

            // ── 3. Interactive Prompt Bar ─────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(YaanTheme.extendedColors.sandSurface)
                    .border(1.dp, YaanTheme.extendedColors.delicateBorder.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = YaanTheme.extendedColors.bronzeAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicTextField(
                    value = typedPrompt,
                    onValueChange = { typedPrompt = it },
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true,
                    decorationBox = { innerTextField ->
                        if (typedPrompt.isEmpty()) {
                            Text(
                                text = userUtterance,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                        innerTextField()
                    }
                )
                if (typedPrompt.isNotBlank()) {
                    IconButton(
                        onClick = {
                            val p = typedPrompt
                            typedPrompt = ""
                            executeVoiceCommand(p)
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = YaanTheme.extendedColors.bronzeAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // ── 4. YAAN Intelligence Response Card ────────────────────────────
            YaanCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = YaanTheme.extendedColors.surfaceContainerLowest,
                elevation = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = YaanTheme.extendedColors.bronzeAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "YAAN Intelligence",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }

                        Text(
                            text = if (sessionState == VoiceSessionState.THINKING) "Loading AI..." else "0ms on-device",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                color = if (sessionState == VoiceSessionState.THINKING) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }

                    Text(
                        text = yaanResponse,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 21.sp
                        )
                    )

                    if (scrollUiState.hasUnreadContent) {
                        YaanChip(
                            text = "Jump to latest",
                            leadingIcon = Icons.Default.KeyboardArrowDown,
                            onClick = {
                                coroutineScope.launch {
                                    val target = scrollCoordinator.resumeAutoScroll(scrollState.maxValue)
                                    scrollState.animateScrollTo(target)
                                }
                            }
                        )
                    }

                    // Grounded Action Proposal Card with Two-Phase Confirmation & Rollback
                    proposedAction?.let { action ->
                        ActionProposalCard(
                            proposal = action,
                            onConfirm = {
                                if (!action.isConfirmed && taskRepository != null) {
                                    coroutineScope.launch {
                                        val scheduleNote = action.subtitle.substringBefore(" ·").trim()
                                        taskRepository.upsertTask(
                                            Task(
                                                id = "task_voice_${action.id}",
                                                title = action.title.removePrefix("Proposed: ").removePrefix("Action: "),
                                                notes = scheduleNote,
                                                priority = TaskPriority.HIGH
                                            )
                                        )
                                        proposedAction = action.copy(isConfirmed = true, isDismissed = false, isUndone = false)
                                        if (!isMuted) {
                                            voiceSpeaker.speak("Action confirmed and locked to your vault.", speeds[speedIndex], voiceLangs[voiceIndex])
                                        }
                                    }
                                } else {
                                    proposedAction = action.copy(isConfirmed = true)
                                }
                            },
                            onDismiss = {
                                proposedAction = action.copy(isDismissed = true)
                            },
                            onUndo = {
                                coroutineScope.launch {
                                    taskRepository?.deleteTask("task_voice_${action.id}")
                                    proposedAction = action.copy(isUndone = true, isConfirmed = false)
                                }
                            }
                        )
                    }
                }
            }

            // ── 5. Quick Voice Accelerator Pills (Direct Execution) ───────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                YaanChip(
                    text = "Remind me for doctor tomorrow 2pm",
                    leadingIcon = Icons.Default.AlarmAdd,
                    onClick = { executeVoiceCommand("can you set a reminder for tommoroww 2pm for doctor") }
                )
                YaanChip(
                    text = "Note: WiFi password is Orion99",
                    leadingIcon = Icons.Default.EditNote,
                    onClick = { executeVoiceCommand("Note: WiFi password is Orion99") }
                )
                YaanChip(
                    text = "What are my tasks?",
                    leadingIcon = Icons.Default.AutoAwesome,
                    onClick = { executeVoiceCommand("What are my tasks?") }
                )
                YaanChip(
                    text = "Review my commitments",
                    leadingIcon = Icons.Default.CalendarToday,
                    onClick = { executeVoiceCommand("Review my commitments and prepare daily plan") }
                )
                YaanChip(
                    text = "What's my day look like?",
                    leadingIcon = Icons.Default.AutoAwesome,
                    onClick = { executeVoiceCommand("What's my day look like?") }
                )
            }

            // ── 6. Mode Switcher & Voice Accent Chooser ───────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Text chat mode
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(YaanTheme.extendedColors.sandSurface)
                        .border(1.dp, YaanTheme.extendedColors.delicateBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clickable {
                            voiceSpeaker.stop()
                            onDismiss()
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Text chat",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Voice Accent Toggle (British / American / Australian)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(YaanTheme.extendedColors.sandSurface)
                        .border(1.dp, YaanTheme.extendedColors.delicateBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clickable {
                            voiceIndex = (voiceIndex + 1) % voiceLangs.size
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = null,
                        tint = YaanTheme.extendedColors.bronzeAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = voiceLabels[voiceIndex],
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Speech Speed Toggle (1.0x, 1.2x, 1.5x)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(YaanTheme.extendedColors.sandSurface)
                        .border(1.dp, YaanTheme.extendedColors.delicateBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clickable {
                            speedIndex = (speedIndex + 1) % speeds.size
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = speedLabels[speedIndex],
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // ── 7. Bottom Floating Voice Controller Dock ──────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(elevation = 8.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(YaanTheme.extendedColors.surfaceContainerLowest)
                    .border(1.dp, YaanTheme.extendedColors.delicateBorder, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Mic Button
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (sessionState == VoiceSessionState.LISTENING) Color(0xFFEF4444)
                            else YaanTheme.extendedColors.surfaceContainerLow
                        )
                        .clickable {
                            if (sessionState == VoiceSessionState.IDLE) {
                                if (typedPrompt.isNotBlank()) {
                                    val p = typedPrompt
                                    typedPrompt = ""
                                    executeVoiceCommand(p)
                                } else {
                                    sessionState = VoiceSessionState.LISTENING
                                    userUtterance = "Listening... Speak or tap any prompt above"
                                }
                            } else if (sessionState == VoiceSessionState.LISTENING) {
                                val p = if (typedPrompt.isNotBlank()) typedPrompt else "can you set a reminder for tommoroww 2pm for doctor"
                                typedPrompt = ""
                                executeVoiceCommand(p)
                            } else if (sessionState == VoiceSessionState.SPEAKING) {
                                voiceSpeaker.stop()
                                sessionState = VoiceSessionState.IDLE
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Mic",
                        tint = if (sessionState == VoiceSessionState.LISTENING) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Wide Gold "Hold to talk" pill
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFBBF24),
                                    Color(0xFFD97706)
                                )
                            )
                        )
                        .clickable {
                            if (sessionState == VoiceSessionState.IDLE) {
                                if (typedPrompt.isNotBlank()) {
                                    val p = typedPrompt
                                    typedPrompt = ""
                                    executeVoiceCommand(p)
                                } else {
                                    sessionState = VoiceSessionState.LISTENING
                                    userUtterance = "Listening... Speak or tap any prompt above"
                                }
                            } else if (sessionState == VoiceSessionState.LISTENING) {
                                val p = if (typedPrompt.isNotBlank()) typedPrompt else "can you set a reminder for tommoroww 2pm for doctor"
                                typedPrompt = ""
                                executeVoiceCommand(p)
                            } else if (sessionState == VoiceSessionState.SPEAKING) {
                                voiceSpeaker.stop()
                                sessionState = VoiceSessionState.IDLE
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = Color(0xFF141311),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (sessionState) {
                            VoiceSessionState.LISTENING -> "Tap to Process"
                            VoiceSessionState.THINKING -> "Loading AI..."
                            VoiceSessionState.SPEAKING -> "Tap to Stop"
                            else -> "Tap to Speak"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF141311),
                            fontSize = 13.sp
                        )
                    )
                }

                // Hang Up Button (Red)
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFDC2626))
                        .clickable {
                            voiceSpeaker.stop()
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = "End Call",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
