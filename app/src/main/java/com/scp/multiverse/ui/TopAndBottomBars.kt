package com.scp.multiverse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scp.multiverse.camera.CameraMode
import com.scp.multiverse.entities.TeamId

/**
 * Top tactical command strip:
 * - Camera modes (FREE / FOLLOW / OVERVIEW / CINEMATIC)
 * - Cycle SCP targets (< / >) and Zoom (- / +)
 * - Scenario Picker & Live World Conditions / Team Diplomacy
 * - Physics/AI Debug Overlay toggle
 * - Hide All Panels button to view 100% of the game world!
 */
@Composable
fun TopControlBar(
    hud: SandboxHudSnapshot,
    leftPanelVisible: Boolean,
    rightPanelVisible: Boolean,
    onToggleLeftPanel: () -> Unit,
    onToggleRightPanel: () -> Unit,
    onSelectCameraMode: (CameraMode) -> Unit,
    onCycleFollowTarget: (Int) -> Unit,
    onZoomStep: (Float) -> Unit,
    onOpenScenarios: () -> Unit,
    onOpenConditions: () -> Unit,
    onToggleDebug: () -> Unit,
    onHideAllPanels: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(TacticalPalette.PanelBg)
            .border(1.dp, TacticalPalette.Border, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Toggle Left Catalog
        TopChipButton(
            label = "КАТАЛОГ",
            active = leftPanelVisible,
            accent = TacticalPalette.AccentCyan,
            onClick = onToggleLeftPanel
        )

        DividerDot()

        // 4 Camera Modes: FREE, FOLLOW, OVERVIEW, CINEMATIC
        CameraMode.entries.forEach { mode ->
            val active = hud.cameraMode == mode
            val accent = when (mode) {
                CameraMode.FREE -> TacticalPalette.AccentCyan
                CameraMode.FOLLOW -> TacticalPalette.AccentGreen
                CameraMode.OVERVIEW -> TacticalPalette.AccentAmber
                CameraMode.CINEMATIC -> TacticalPalette.AccentPurple
            }
            TopChipButton(
                label = mode.shortLabel,
                active = active,
                accent = accent,
                onClick = { onSelectCameraMode(mode) }
            )
        }

        // Prev / Next SCP Switcher (works in any mode to jump & follow any SCP!)
        IconPillButton(Icons.Default.ChevronLeft, "Предыдущий SCP") { onCycleFollowTarget(-1) }
        IconPillButton(Icons.Default.ChevronRight, "Следующий SCP") { onCycleFollowTarget(1) }

        // Zoom - / +
        IconPillButton(Icons.Default.Remove, "Отдалить") { onZoomStep(0.8f) }
        Text(
            text = "${(hud.cameraZoom * 100).toInt()}%",
            color = TacticalPalette.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        IconPillButton(Icons.Default.Add, "Приблизить") { onZoomStep(1.25f) }

        DividerDot()

        // Scenarios picker
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(TacticalPalette.AccentAmber.copy(alpha = 0.2f))
                .border(1.dp, TacticalPalette.AccentAmber, RoundedCornerShape(8.dp))
                .clickable { onOpenScenarios() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Public, contentDescription = null, tint = TacticalPalette.AccentAmber, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = hud.currentScenario.tag,
                color = TacticalPalette.AccentAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // World Conditions & Diplomacy Matrix
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(TacticalPalette.CardBg)
                .border(1.dp, TacticalPalette.Border, RoundedCornerShape(8.dp))
                .clickable { onOpenConditions() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = TacticalPalette.AccentCyan, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text("МИР / КОМАНДЫ", color = TacticalPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        // Physics & AI Debug Overlay toggle
        IconPillButton(
            icon = Icons.Default.BugReport,
            contentDescription = "Физика и ИИ (Debug)",
            active = hud.showDebugPhysics,
            accent = TacticalPalette.AccentGreen,
            onClick = onToggleDebug
        )

        // Toggle Right Inspector
        TopChipButton(
            label = "ОБЪЕКТ",
            active = rightPanelVisible,
            accent = TacticalPalette.AccentAmber,
            onClick = onToggleRightPanel
        )

        // Hide ALL panels for pure unobstructed sandbox view!
        IconPillButton(
            icon = Icons.Default.VisibilityOff,
            contentDescription = "Скрыть все панели",
            active = false,
            accent = TacticalPalette.AccentRed,
            onClick = onHideAllPanels
        )
    }
}

/**
 * Bottom Simulation Control Panel:
 * START / PAUSE / RESUME, STEP BY STEP (+1), RESET, CLEAR, SLOW MOTION (0.2x/0.5x), NORMAL (1x), FAST FORWARD (2x/4x),
 * plus live entity/team/clock/FPS telemetry.
 */
@Composable
fun BottomSimulationBar(
    hud: SandboxHudSnapshot,
    onTogglePlayPause: () -> Unit,
    onStepFrame: () -> Unit,
    onReset: () -> Unit,
    onClearMap: () -> Unit,
    onSetTimeScale: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(TacticalPalette.PanelBg)
            .border(1.dp, TacticalPalette.Border, RoundedCornerShape(14.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Primary START / PAUSE / RESUME button
        val playColor = if (hud.isRunning) TacticalPalette.AccentAmber else TacticalPalette.AccentGreen
        val playLabel = when {
            hud.isRunning -> "ПАУЗА"
            hud.simTime > 0.01f -> "ПРОДОЛЖИТЬ"
            else -> "СТАРТ"
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(playColor)
                .clickable { onTogglePlayPause() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (hud.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = playLabel,
                tint = Color(0xFF071019),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(playLabel, color = Color(0xFF071019), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }

        // STEP BY STEP (+1 physics & AI frame)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(TacticalPalette.CardBg)
                .border(1.dp, TacticalPalette.Border, RoundedCornerShape(8.dp))
                .clickable { onStepFrame() }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.SkipNext, contentDescription = "Шаг", tint = TacticalPalette.AccentCyan, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text("ШАГ", color = TacticalPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        // RESET to battle snapshot
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(TacticalPalette.CardBg)
                .border(1.dp, TacticalPalette.Border, RoundedCornerShape(8.dp))
                .clickable { onReset() }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.RestartAlt, contentDescription = "Сброс", tint = TacticalPalette.AccentAmber, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text("СБРОС", color = TacticalPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        // CLEAR entire sandbox
        IconPillButton(
            icon = Icons.Default.DeleteSweep,
            contentDescription = "Очистить карту",
            accent = TacticalPalette.AccentRed,
            onClick = onClearMap
        )

        DividerDot()

        // Speed Controls: SLOW-MO (0.2x, 0.5x), NORMAL (1x), FAST-FORWARD (2x, 4x)
        listOf(
            0.2f to "0.2x",
            0.5f to "0.5x",
            1.0f to "1x",
            2.0f to "2x",
            4.0f to "4x"
        ).forEach { (speed, label) ->
            val active = kotlin.math.abs(hud.timeScale - speed) < 0.05f
            val accent = when {
                speed < 1f -> TacticalPalette.AccentCyan
                speed > 1f -> TacticalPalette.AccentPurple
                else -> TacticalPalette.AccentGreen
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (active) accent else TacticalPalette.CardBg)
                    .clickable { onSetTimeScale(speed) }
                    .padding(horizontal = 7.dp, vertical = 5.dp)
            ) {
                Text(
                    text = label,
                    color = if (active) Color(0xFF071019) else TacticalPalette.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        DividerDot()

        // Live Telemetry: Clock, Alive count, Team dots, FPS
        val mins = (hud.simTime / 60f).toInt()
        val secs = hud.simTime % 60f
        Text(
            text = String.format("%02d:%04.1f", mins, secs),
            color = TacticalPalette.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "SCP:${hud.aliveCount}",
            color = TacticalPalette.AccentCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        // Per-team living counters
        TeamId.entries.forEach { team ->
            val cnt = hud.teamCounts[team] ?: 0
            if (cnt > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(team.colorInt))
                    )
                    Spacer(Modifier.width(2.dp))
                    Text("$cnt", color = Color(team.colorInt), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(
            text = "${hud.fps} FPS",
            color = TacticalPalette.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TopChipButton(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent else TacticalPalette.CardBg)
            .border(1.dp, if (active) accent else TacticalPalette.Border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color(0xFF071019) else TacticalPalette.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun IconPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    accent: Color = TacticalPalette.TextPrimary,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent.copy(alpha = 0.25f) else TacticalPalette.CardBg)
            .border(1.dp, if (active) accent else TacticalPalette.Border, RoundedCornerShape(7.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = if (active) accent else TacticalPalette.TextPrimary, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun DividerDot() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(16.dp)
            .background(TacticalPalette.Border)
    )
}
