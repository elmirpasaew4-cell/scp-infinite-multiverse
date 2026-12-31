package com.scp.multiverse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.ScpCatalog
import com.scp.multiverse.entities.ScpDefinition
import com.scp.multiverse.entities.ScpObjectClass
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.render.SandboxPlacementTool

enum class CatalogFilterTab(val label: String) {
    ALL("ВСЕ"),
    KETER("KETER"),
    EUCLID("EUCLID"),
    SAFE("SAFE"),
    HUMANS("ЛЮДИ"),
    PROPS("ОБЪЕКТЫ")
}

/**
 * Left Collapsible Battle Editor Catalog:
 * - Search by SCP code, name, or role
 * - Category tabs (All / Keter / Euclid / Safe / Humans / Props)
 * - Team selector & batch count (x1 / x3 / x5 / x10)
 * - Tap-to-arm + Tap-on-map OR Long-Press Drag-and-Drop directly onto the world map!
 */
@Composable
fun LeftCatalogPanel(
    tool: SandboxPlacementTool,
    onToolChange: (SandboxPlacementTool) -> Unit,
    onDragStart: (label: String, colorInt: Int, rootOffset: Offset, scpDefId: String?, propKind: PropKind?) -> Unit,
    onDragMove: (rootOffset: Offset) -> Unit,
    onDragDrop: (rootOffset: Offset) -> Unit,
    onDragCancel: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(CatalogFilterTab.ALL) }

    val filteredScps = remember(query, selectedTab) {
        if (selectedTab == CatalogFilterTab.PROPS) return@remember emptyList<ScpDefinition>()
        ScpCatalog.all.filter { def ->
            val tabOk = when (selectedTab) {
                CatalogFilterTab.ALL -> true
                CatalogFilterTab.KETER -> def.objectClass == ScpObjectClass.KETER
                CatalogFilterTab.EUCLID -> def.objectClass == ScpObjectClass.EUCLID
                CatalogFilterTab.SAFE -> def.objectClass == ScpObjectClass.SAFE || def.objectClass == ScpObjectClass.THAUMIEL
                CatalogFilterTab.HUMANS -> def.objectClass == ScpObjectClass.FOUNDATION ||
                    def.objectClass == ScpObjectClass.CHAOS || def.objectClass == ScpObjectClass.NEUTRAL
                CatalogFilterTab.PROPS -> false
            }
            val qOk = query.isBlank() ||
                def.code.contains(query, ignoreCase = true) ||
                def.name.contains(query, ignoreCase = true) ||
                def.description.contains(query, ignoreCase = true)
            tabOk && qOk
        }
    }

    val filteredProps = remember(query, selectedTab) {
        if (selectedTab != CatalogFilterTab.PROPS) return@remember emptyList<PropKind>()
        PropKind.entries.filter {
            query.isBlank() || it.displayName.contains(query, ignoreCase = true) || it.subtitle.contains(query, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .width(236.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(TacticalPalette.PanelBg)
            .border(1.dp, TacticalPalette.Border, RoundedCornerShape(14.dp))
            .padding(8.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "КАТАЛОГ SCP",
                color = TacticalPalette.AccentCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (tool.scpDefId != null || tool.propKind != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(TacticalPalette.AccentRed.copy(alpha = 0.22f))
                            .clickable { onToolChange(tool.copy(scpDefId = null, propKind = null)) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("СБРОС", color = TacticalPalette.AccentRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Свернуть каталог",
                    tint = TacticalPalette.TextMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onCollapse() }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Search input
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(TacticalPalette.CardBg)
                .border(1.dp, TacticalPalette.Border, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = TacticalPalette.TextMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Поиск SCP / МОГ / объектов...", color = TacticalPalette.TextMuted, fontSize = 11.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TacticalPalette.TextPrimary, fontSize = 11.sp),
                    cursorBrush = SolidColor(TacticalPalette.AccentCyan),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Очистить",
                    tint = TacticalPalette.TextMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable { query = "" }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Category tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CatalogFilterTab.entries.forEach { tab ->
                val active = (tab == selectedTab)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) TacticalPalette.AccentCyan else TacticalPalette.CardBg)
                        .clickable { selectedTab = tab }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) Color(0xFF071019) else TacticalPalette.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Team & Quantity Bar (spawn any SCP into any team, x1 / x3 / x5 / x10!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TeamId.entries.forEach { team ->
                val active = (tool.team == team)
                val teamColor = Color(team.colorInt)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) teamColor.copy(alpha = 0.28f) else TacticalPalette.CardBg)
                        .border(1.dp, if (active) teamColor else TacticalPalette.Border, RoundedCornerShape(6.dp))
                        .clickable { onToolChange(tool.copy(team = team)) }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = team.shortName,
                        color = if (active) teamColor else TacticalPalette.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Кол-во:", color = TacticalPalette.TextMuted, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1, 3, 5, 10).forEach { qty ->
                    val active = tool.spawnCount == qty
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) TacticalPalette.AccentAmber else TacticalPalette.CardBg)
                            .clickable { onToolChange(tool.copy(spawnCount = qty)) }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "x$qty",
                            color = if (active) Color(0xFF0B0F17) else TacticalPalette.TextPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = "Тап: выбрать кисть • Зажать: перетащить на карту",
            color = TacticalPalette.TextMuted.copy(alpha = 0.85f),
            fontSize = 9.sp
        )
        Spacer(Modifier.height(4.dp))

        // Scrollable catalog list
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            contentPadding = PaddingValues(bottom = 4.dp)
        ) {
            if (selectedTab != CatalogFilterTab.PROPS) {
                items(filteredScps, key = { it.id }) { def ->
                    CatalogScpItemCard(
                        def = def,
                        isSelected = tool.scpDefId == def.id,
                        onSelect = {
                            if (tool.scpDefId == def.id) {
                                onToolChange(tool.copy(scpDefId = null, propKind = null))
                            } else {
                                onToolChange(
                                    tool.copy(
                                        scpDefId = def.id,
                                        propKind = null,
                                        moveMode = false
                                    )
                                )
                            }
                        },
                        onDragStart = { rootPos ->
                            onDragStart("${def.code} x${tool.spawnCount}", tool.team.colorInt, rootPos, def.id, null)
                        },
                        onDragMove = onDragMove,
                        onDragDrop = onDragDrop,
                        onDragCancel = onDragCancel
                    )
                }
            } else {
                items(filteredProps, key = { it.id }) { prop ->
                    CatalogPropItemCard(
                        prop = prop,
                        isSelected = tool.propKind == prop,
                        onSelect = {
                            if (tool.propKind == prop) {
                                onToolChange(tool.copy(propKind = null, scpDefId = null))
                            } else {
                                onToolChange(tool.copy(propKind = prop, scpDefId = null, moveMode = false))
                            }
                        },
                        onDragStart = { rootPos ->
                            onDragStart(prop.displayName, prop.colorInt, rootPos, null, prop)
                        },
                        onDragMove = onDragMove,
                        onDragDrop = onDragDrop,
                        onDragCancel = onDragCancel
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogScpItemCard(
    def: ScpDefinition,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragDrop: (Offset) -> Unit,
    onDragCancel: () -> Unit
) {
    var cardRootPos by remember { mutableStateOf(Offset.Zero) }
    var lastDragRoot by remember { mutableStateOf(Offset.Zero) }
    val classColor = Color(def.objectClass.colorInt)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> cardRootPos = coords.positionInRoot() }
            .clip(RoundedCornerShape(9.dp))
            .background(if (isSelected) TacticalPalette.AccentCyan.copy(alpha = 0.2f) else TacticalPalette.CardBg)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) TacticalPalette.AccentCyan else TacticalPalette.Border,
                shape = RoundedCornerShape(9.dp)
            )
            .clickable { onSelect() }
            .pointerInput(def.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        lastDragRoot = cardRootPos + localOffset
                        onDragStart(lastDragRoot)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        lastDragRoot += dragAmount
                        onDragMove(lastDragRoot)
                    },
                    onDragEnd = { onDragDrop(lastDragRoot) },
                    onDragCancel = { onDragCancel() }
                )
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(def.primaryColor))
                .border(2.dp, Color(def.accentColor), CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = def.code,
                    color = TacticalPalette.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Spacer(Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(classColor.copy(alpha = 0.22f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(def.objectClass.label, color = classColor, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                text = def.name,
                color = TacticalPalette.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "${def.maxHp.toInt()}",
            color = TacticalPalette.AccentGreen,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CatalogPropItemCard(
    prop: PropKind,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragDrop: (Offset) -> Unit,
    onDragCancel: () -> Unit
) {
    var cardRootPos by remember { mutableStateOf(Offset.Zero) }
    var lastDragRoot by remember { mutableStateOf(Offset.Zero) }
    val c = Color(prop.colorInt)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> cardRootPos = coords.positionInRoot() }
            .clip(RoundedCornerShape(9.dp))
            .background(if (isSelected) c.copy(alpha = 0.22f) else TacticalPalette.CardBg)
            .border(1.dp, if (isSelected) c else TacticalPalette.Border, RoundedCornerShape(9.dp))
            .clickable { onSelect() }
            .pointerInput(prop.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        lastDragRoot = cardRootPos + localOffset
                        onDragStart(lastDragRoot)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        lastDragRoot += dragAmount
                        onDragMove(lastDragRoot)
                    },
                    onDragEnd = { onDragDrop(lastDragRoot) },
                    onDragCancel = { onDragCancel() }
                )
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(c)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(prop.displayName, color = TacticalPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(prop.subtitle, color = TacticalPalette.TextMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
