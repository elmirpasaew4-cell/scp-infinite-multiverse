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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scp.multiverse.engine.RandomEventType
import com.scp.multiverse.entities.DiplomacyMatrix
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.scenarios.SavedCustomScenarioMeta
import com.scp.multiverse.scenarios.ScenarioId

/**
 * Full Scenario Picker Dialog:
 * - All 11 built-in sandbox scenarios (1 vs Many, 4-Team War, FFA, Facility Escape, Mass Clash, Lab Defense, Invasion, Experiment, Survival, Chaos, Empty Sandbox)
 * - Custom Scenarios tab: Save current battle setup & load/delete saved custom scenarios!
 */
@Composable
fun ScenarioPickerDialog(
    currentScenario: ScenarioId,
    savedCustoms: List<SavedCustomScenarioMeta>,
    onSelectScenario: (ScenarioId) -> Unit,
    onSaveCustom: (String) -> Unit,
    onLoadCustom: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showCustomTab by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("Мой сценарий") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .heightIn(max = 360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(TacticalPalette.PanelSurface)
                .border(1.5.dp, TacticalPalette.Border, RoundedCornerShape(16.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("СЦЕНАРИИ ПЕСОЧНИЦЫ", color = TacticalPalette.AccentAmber, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    DialogTabPill("ГОТОВЫЕ (11)", !showCustomTab) { showCustomTab = false }
                    DialogTabPill("МОИ СЦЕНЫ (${savedCustoms.size})", showCustomTab) { showCustomTab = true }
                }
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Закрыть",
                    tint = TacticalPalette.TextMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onDismiss() }
                )
            }

            Spacer(Modifier.height(8.dp))

            if (!showCustomTab) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ScenarioId.entries) { scenario ->
                        val active = scenario == currentScenario
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) TacticalPalette.AccentAmber.copy(alpha = 0.2f) else TacticalPalette.CardBg)
                                .border(1.dp, if (active) TacticalPalette.AccentAmber else TacticalPalette.Border, RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectScenario(scenario)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(scenario.title, color = TacticalPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(scenario.subtitle, color = TacticalPalette.TextMuted, fontSize = 10.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(TacticalPalette.AccentAmber.copy(alpha = 0.18f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(scenario.tag, color = TacticalPalette.AccentAmber, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            } else {
                // Save current sandbox layout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(TacticalPalette.CardBg)
                            .border(1.dp, TacticalPalette.Border, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = saveName,
                            onValueChange = { saveName = it },
                            singleLine = true,
                            textStyle = TextStyle(color = TacticalPalette.TextPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(TacticalPalette.AccentCyan),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(TacticalPalette.AccentGreen)
                            .clickable {
                                if (saveName.isNotBlank()) onSaveCustom(saveName.trim())
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, tint = Color(0xFF071019), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("СОХРАНИТЬ ТЕКУЩУЮ", color = Color(0xFF071019), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (savedCustoms.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("Нет сохранённых сцен. Расставьте SCP на карте и нажмите «Сохранить текущую».", color = TacticalPalette.TextMuted, fontSize = 11.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(savedCustoms, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(TacticalPalette.CardBg)
                                    .border(1.dp, TacticalPalette.Border, RoundedCornerShape(9.dp))
                                    .clickable {
                                        onLoadCustom(item.id)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(item.name, color = TacticalPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("Объектов SCP: ${item.entityCount}", color = TacticalPalette.AccentCyan, fontSize = 10.sp)
                                }
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Удалить",
                                    tint = TacticalPalette.AccentRed,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onDeleteCustom(item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Live World Conditions & 6x6 Team Diplomacy Matrix Dialog:
 * Change gravity, toggle/trigger Random Chaos Events, or flip Ally/Neutral/Hostile between any teams live mid-battle!
 */
@Composable
fun WorldConditionsDialog(
    hud: SandboxHudSnapshot,
    diplomacy: DiplomacyMatrix,
    onSetGravity: (Float) -> Unit,
    onToggleRandomEvents: (Boolean) -> Unit,
    onTriggerEvent: (RandomEventType) -> Unit,
    onCycleDiplomacy: (TeamId, TeamId) -> Unit,
    onSetAllFfa: () -> Unit,
    onResetDiplomacy: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .heightIn(max = 370.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(TacticalPalette.PanelSurface)
                .border(1.5.dp, TacticalPalette.Border, RoundedCornerShape(16.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("УСЛОВИЯ МИРА И ДИПЛОМАТИЯ КОМАНД", color = TacticalPalette.AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Закрыть",
                    tint = TacticalPalette.TextMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onDismiss() }
                )
            }

            // Gravity & Random Events row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Гравитация мира: ${String.format("%.2fx", hud.gravityMultiplier)}",
                        color = TacticalPalette.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Slider(
                        value = hud.gravityMultiplier,
                        onValueChange = onSetGravity,
                        valueRange = -1.0f..2.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = TacticalPalette.AccentCyan,
                            activeTrackColor = TacticalPalette.AccentCyan
                        ),
                        modifier = Modifier.height(26.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Случ. события", color = TacticalPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = hud.randomEventsEnabled,
                        onCheckedChange = onToggleRandomEvents,
                        colors = SwitchDefaults.colors(checkedThumbColor = TacticalPalette.AccentAmber)
                    )
                }
            }

            // Instant Random Event Trigger buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RandomEventType.entries.forEach { ev ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(TacticalPalette.AccentPurple.copy(alpha = 0.22f))
                            .border(1.dp, TacticalPalette.AccentPurple, RoundedCornerShape(8.dp))
                            .clickable { onTriggerEvent(ev) }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(ev.title, color = TacticalPalette.TextPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Team Diplomacy Matrix (live editable!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Отношения команд (нажмите на ячейку):", color = TacticalPalette.AccentAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DialogTabPill("ВСЕ ПРОТИВ ВСЕХ", false) { onSetAllFfa() }
                    DialogTabPill("СБРОС ДИПЛОМАТИИ", false) { onResetDiplomacy() }
                }
            }

            // Read hud.diplomacyRevision to recompose cleanly whenever a matrix cell changes
            val rev = hud.diplomacyRevision
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Header Row
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(56.dp))
                    TeamId.entries.forEach { col ->
                        Box(modifier = Modifier.width(66.dp), contentAlignment = Alignment.Center) {
                            Text(col.shortName, color = Color(col.colorInt), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                TeamId.entries.forEach { rowTeam ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.width(56.dp)) {
                            Text(rowTeam.shortName, color = Color(rowTeam.colorInt), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        TeamId.entries.forEach { colTeam ->
                            val rel = diplomacy.getRelation(rowTeam, colTeam)
                            val relColor = Color(rel.colorInt)
                            Box(
                                modifier = Modifier
                                    .width(66.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(relColor.copy(alpha = if (rev >= 0) 0.22f else 0.22f))
                                    .border(1.dp, relColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                    .clickable { onCycleDiplomacy(rowTeam, colTeam) }
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(rel.shortCode, color = relColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogTabPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) TacticalPalette.AccentAmber else TacticalPalette.CardBg)
            .border(1.dp, if (active) TacticalPalette.AccentAmber else TacticalPalette.Border, RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color(0xFF071019) else TacticalPalette.TextPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
