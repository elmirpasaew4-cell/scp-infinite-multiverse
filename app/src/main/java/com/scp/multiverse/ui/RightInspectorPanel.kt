package com.scp.multiverse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scp.multiverse.entities.AiDirective
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.PhysicsMaterial2D
import kotlin.math.roundToInt

/**
 * Right Collapsible Inspector Panel:
 * Inspect and live-edit ANY selected SCP (even while simulation is PAUSED!):
 * HP, Damage, Speed, Scale, Team, AI Directive, Physics Material, Follow Cam, Ability trigger, Move, Heal, Clone, Delete.
 */
@Composable
fun RightInspectorPanel(
    selected: SelectedEntityUi?,
    moveMode: Boolean,
    onToggleMoveMode: () -> Unit,
    onToggleFollow: (Int) -> Unit,
    onUpdateMaxHp: (Int, Float) -> Unit,
    onUpdateDamageMult: (Int, Float) -> Unit,
    onUpdateSpeedMult: (Int, Float) -> Unit,
    onUpdateScale: (Int, Float) -> Unit,
    onUpdateTeam: (Int, TeamId) -> Unit,
    onUpdateDirective: (Int, AiDirective) -> Unit,
    onUpdateMaterial: (Int, PhysicsMaterial2D) -> Unit,
    onTriggerAbility: (Int) -> Unit,
    onHealFull: (Int) -> Unit,
    onClone: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(238.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(TacticalPalette.PanelBg)
            .border(1.dp, TacticalPalette.Border, RoundedCornerShape(14.dp))
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "ПАРАМЕТРЫ ОБЪЕКТА",
                color = TacticalPalette.AccentAmber,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            )
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Свернуть инспектор",
                tint = TacticalPalette.TextMuted,
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onCollapse() }
            )
        }

        Spacer(Modifier.height(6.dp))

        if (selected == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Нажмите на любого SCP на карте",
                        color = TacticalPalette.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Можно менять HP, урон, скорость, размер, команду, материал и ИИ даже во время паузы.",
                        color = TacticalPalette.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
            return
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Identity & live AI State Machine / Behaviour Tree badge
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(TacticalPalette.CardBg)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selected.code} • ${selected.name}",
                        color = TacticalPalette.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(selected.classColor).copy(alpha = 0.22f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(selected.classLabel, color = Color(selected.classColor), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "ИИ: ${selected.aiState.displayName} (${selected.btNodeName})",
                    color = TacticalPalette.AccentCyan,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Убийств: ${selected.kills} • Урон: ${selected.damageDealt.toInt()} • Масса: ${selected.mass.roundToInt()} кг",
                    color = TacticalPalette.TextMuted,
                    fontSize = 9.sp
                )
                if (selected.isObserved) {
                    Text("👁 ПОД ВЗГЛЯДОМ — ЗАФИКСИРОВАН", color = TacticalPalette.AccentCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                if (selected.rageStage == 2) {
                    Text("🔥 РЕЖИМ ЯРОСТИ АКТИВЕН", color = TacticalPalette.AccentRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Primary action buttons (Follow, Move, Ability)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                InspectorActionButton(
                    icon = Icons.Default.CenterFocusStrong,
                    label = if (selected.isFollowed) "Отвязать" else "Следить",
                    tint = if (selected.isFollowed) TacticalPalette.AccentCyan else TacticalPalette.TextPrimary,
                    highlighted = selected.isFollowed,
                    onClick = { onToggleFollow(selected.id) },
                    modifier = Modifier.weight(1f)
                )
                InspectorActionButton(
                    icon = Icons.Default.OpenWith,
                    label = if (moveMode) "Двиг: ВКЛ" else "Двигать",
                    tint = if (moveMode) TacticalPalette.AccentAmber else TacticalPalette.TextPrimary,
                    highlighted = moveMode,
                    onClick = onToggleMoveMode,
                    modifier = Modifier.weight(1f)
                )
                InspectorActionButton(
                    icon = Icons.Default.Bolt,
                    label = "Ульта",
                    tint = TacticalPalette.AccentPurple,
                    highlighted = false,
                    onClick = { onTriggerAbility(selected.id) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Real-time sliders
            InspectorSlider(
                label = "HP: ${selected.hp.toInt()} / ${selected.maxHp.toInt()}",
                value = selected.maxHp.coerceIn(100f, 10000f),
                range = 100f..10000f,
                accent = TacticalPalette.AccentGreen,
                onValueChange = { onUpdateMaxHp(selected.id, it) }
            )
            InspectorSlider(
                label = "Сила урона: x${String.format("%.1f", selected.damageMultiplier)}",
                value = selected.damageMultiplier.coerceIn(0.2f, 4.0f),
                range = 0.2f..4.0f,
                accent = TacticalPalette.AccentRed,
                onValueChange = { onUpdateDamageMult(selected.id, it) }
            )
            InspectorSlider(
                label = "Скорость: x${String.format("%.1f", selected.speedMultiplier)}",
                value = selected.speedMultiplier.coerceIn(0.2f, 3.0f),
                range = 0.2f..3.0f,
                accent = TacticalPalette.AccentCyan,
                onValueChange = { onUpdateSpeedMult(selected.id, it) }
            )
            InspectorSlider(
                label = "Размер (Коллайдер): x${String.format("%.2f", selected.scale)}",
                value = selected.scale.coerceIn(0.6f, 2.5f),
                range = 0.6f..2.5f,
                accent = TacticalPalette.AccentAmber,
                onValueChange = { onUpdateScale(selected.id, it) }
            )

            // Team switcher
            Text("Команда:", color = TacticalPalette.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TeamId.entries.forEach { t ->
                    val active = t == selected.team
                    val tc = Color(t.colorInt)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) tc.copy(alpha = 0.28f) else TacticalPalette.CardBg)
                            .border(1.dp, if (active) tc else TacticalPalette.Border, RoundedCornerShape(6.dp))
                            .clickable { onUpdateTeam(selected.id, t) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(t.shortName, color = if (active) tc else TacticalPalette.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // AI Directive switcher
            Text("Поведение ИИ:", color = TacticalPalette.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AiDirective.entries.forEach { dir ->
                    val active = dir == selected.directive
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) TacticalPalette.AccentCyan else TacticalPalette.CardBg)
                            .clickable { onUpdateDirective(selected.id, dir) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = dir.displayName,
                            color = if (active) Color(0xFF071019) else TacticalPalette.TextPrimary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Physics Material switcher
            Text("Физ. материал:", color = TacticalPalette.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PhysicsMaterial2D.entries.forEach { mat ->
                    val active = mat == selected.material
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) TacticalPalette.AccentAmber else TacticalPalette.CardBg)
                            .clickable { onUpdateMaterial(selected.id, mat) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = mat.displayName,
                            color = if (active) Color(0xFF0B0F17) else TacticalPalette.TextPrimary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Bottom quick utilities: Heal, Clone, Delete
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                InspectorActionButton(
                    icon = Icons.Default.Favorite,
                    label = "Лечить",
                    tint = TacticalPalette.AccentGreen,
                    highlighted = false,
                    onClick = { onHealFull(selected.id) },
                    modifier = Modifier.weight(1f)
                )
                InspectorActionButton(
                    icon = Icons.Default.ContentCopy,
                    label = "Клон",
                    tint = TacticalPalette.AccentCyan,
                    highlighted = false,
                    onClick = { onClone(selected.id) },
                    modifier = Modifier.weight(1f)
                )
                InspectorActionButton(
                    icon = Icons.Default.Delete,
                    label = "Удалить",
                    tint = TacticalPalette.AccentRed,
                    highlighted = false,
                    onClick = { onDelete(selected.id) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun InspectorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = TacticalPalette.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = TacticalPalette.CardBg
            ),
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun InspectorActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) tint.copy(alpha = 0.22f) else TacticalPalette.CardBg)
            .border(1.dp, if (highlighted) tint else TacticalPalette.Border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Text(label, color = tint, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
