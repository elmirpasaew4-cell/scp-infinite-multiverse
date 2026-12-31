package com.scp.multiverse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.scp.multiverse.camera.CameraMode
import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.physics.Vec2
import com.scp.multiverse.render.SandboxPlacementTool
import com.scp.multiverse.render.SandboxSurfaceView
import com.scp.multiverse.scenarios.CustomScenarioStorage
import com.scp.multiverse.scenarios.ScenarioLibrary
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class CatalogDragState(
    val label: String,
    val colorInt: Int,
    val rootOffset: Offset,
    val scpDefId: String?,
    val propKind: PropKind?
)

/**
 * Root 2D Sandbox Battle Simulator Screen:
 * - Full-screen hardware-accelerated 2D world canvas (center)
 * - Collapsible Left SCP Catalog with search, filters, team/batch picker, and drag-and-drop onto the map
 * - Collapsible Right Object Inspector for live parameter editing
 * - Collapsible Bottom Simulation & Time Control bar
 * - Top Camera/Scenario/Conditions/Debug bar
 * - 1-tap Hide All Panels ("Cinema / Pure World View") button!
 */
@Composable
fun SandboxMainScreen(engine: SandboxWorldEngine) {
    val context = LocalContext.current

    var hud by remember { mutableStateOf(engine.captureHudSnapshot()) }
    var diplomacyRev by remember { mutableIntStateOf(0) }
    var placementTool by remember { mutableStateOf(SandboxPlacementTool()) }

    var leftPanelVisible by remember { mutableStateOf(true) }
    var rightPanelVisible by remember { mutableStateOf(true) }
    var allPanelsHidden by remember { mutableStateOf(false) }

    var showScenarioDialog by remember { mutableStateOf(false) }
    var showConditionsDialog by remember { mutableStateOf(false) }
    var savedCustoms by remember { mutableStateOf(CustomScenarioStorage.listSaved(context)) }

    var activeDrag by remember { mutableStateOf<CatalogDragState?>(null) }
    var canvasRootOffset by remember { mutableStateOf(Offset.Zero) }
    var surfaceViewRef by remember { mutableStateOf<SandboxSurfaceView?>(null) }

    fun refreshHudNow() {
        hud = engine.captureHudSnapshot(diplomacyRev)
    }

    // Smooth ~12Hz HUD telemetry poll so sliders, HP, AI state & clock update cleanly without taxing 60fps canvas
    LaunchedEffect(engine) {
        while (true) {
            hud = engine.captureHudSnapshot(diplomacyRev)
            delay(85L)
        }
    }

    // Keep SurfaceView synced with current placement tool & minimap visibility
    LaunchedEffect(placementTool, allPanelsHidden) {
        surfaceViewRef?.placementTool = placementTool
        surfaceViewRef?.showMinimap = !allPanelsHidden
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090C11))
    ) {
        // 1. HUGE 2D SANDBOX WORLD CANVAS (CENTER — FULL SCREEN)
        AndroidView(
            factory = { ctx ->
                SandboxSurfaceView(ctx, engine) {
                    // Instant HUD sync when user taps/selects entity or switches camera via touch
                    refreshHudNow()
                }.also {
                    it.placementTool = placementTool
                    surfaceViewRef = it
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords -> canvasRootOffset = coords.positionInRoot() }
        )

        // 2. TOP CAMERA, SCENARIO & WORLD BAR
        AnimatedVisibility(
            visible = !allPanelsHidden,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp, start = 10.dp, end = 10.dp)
        ) {
            TopControlBar(
                hud = hud,
                leftPanelVisible = leftPanelVisible,
                rightPanelVisible = rightPanelVisible,
                onToggleLeftPanel = { leftPanelVisible = !leftPanelVisible },
                onToggleRightPanel = { rightPanelVisible = !rightPanelVisible },
                onSelectCameraMode = { mode ->
                    synchronized(engine.worldLock) {
                        if (mode == CameraMode.FOLLOW) {
                            val targetId = engine.selectedEntityId ?: engine.entities.firstOrNull { it.alive }?.id
                            if (targetId != null) {
                                engine.selectedEntityId = targetId
                                engine.camera.followEntity(targetId)
                            } else {
                                engine.camera.setMode(CameraMode.FREE)
                            }
                        } else {
                            engine.camera.setMode(mode)
                        }
                    }
                    refreshHudNow()
                },
                onCycleFollowTarget = { dir ->
                    synchronized(engine.worldLock) {
                        val chosen = engine.camera.cycleFollowTarget(engine.entities, dir)
                        if (chosen != null) engine.selectedEntityId = chosen.id
                    }
                    refreshHudNow()
                },
                onZoomStep = { mult ->
                    synchronized(engine.worldLock) { engine.camera.zoomStep(mult) }
                    refreshHudNow()
                },
                onOpenScenarios = {
                    savedCustoms = CustomScenarioStorage.listSaved(context)
                    showScenarioDialog = true
                },
                onOpenConditions = { showConditionsDialog = true },
                onToggleDebug = {
                    synchronized(engine.worldLock) { engine.showDebugPhysics = !engine.showDebugPhysics }
                    refreshHudNow()
                },
                onHideAllPanels = { allPanelsHidden = true }
            )
        }

        // 3. LIVE EVENT / BREACH BANNER
        val banner = hud.bannerMessage
        if (banner != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (allPanelsHidden) 14.dp else 54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TacticalPalette.AccentRed.copy(alpha = 0.85f))
                    .border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(banner, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        // 4. LEFT COLLAPSIBLE SCP CATALOG (with Tap-Brush + Drag-and-Drop onto Map!)
        AnimatedVisibility(
            visible = !allPanelsHidden && leftPanelVisible,
            enter = fadeIn() + slideInHorizontally { -it },
            exit = fadeOut() + slideOutHorizontally { -it },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 8.dp, top = 54.dp, bottom = 60.dp)
        ) {
            LeftCatalogPanel(
                tool = placementTool,
                onToolChange = { placementTool = it },
                onDragStart = { label, colorInt, rootPos, scpId, propKind ->
                    activeDrag = CatalogDragState(label, colorInt, rootPos, scpId, propKind)
                },
                onDragMove = { rootPos ->
                    activeDrag = activeDrag?.copy(rootOffset = rootPos)
                    val localX = rootPos.x - canvasRootOffset.x
                    val localY = rootPos.y - canvasRootOffset.y
                    synchronized(engine.worldLock) {
                        val worldPt = engine.camera.screenToWorld(Vec2(localX, localY))
                        surfaceViewRef?.renderer?.ghostWorldPos = worldPt
                        surfaceViewRef?.renderer?.ghostLabel = activeDrag?.label
                        surfaceViewRef?.renderer?.ghostColor = activeDrag?.colorInt ?: 0xFF38BDF8.toInt()
                    }
                },
                onDragDrop = { rootPos ->
                    val drag = activeDrag
                    if (drag != null) {
                        val localX = rootPos.x - canvasRootOffset.x
                        val localY = rootPos.y - canvasRootOffset.y
                        synchronized(engine.worldLock) {
                            val worldPt = engine.camera.screenToWorld(Vec2(localX, localY))
                            if (drag.scpDefId != null) {
                                val spawned = engine.spawnScpBatch(
                                    drag.scpDefId,
                                    worldPt,
                                    placementTool.team,
                                    placementTool.spawnCount
                                )
                                spawned.firstOrNull()?.let { engine.selectedEntityId = it.id }
                            } else if (drag.propKind != null) {
                                engine.spawnProp(drag.propKind, worldPt)
                            }
                            surfaceViewRef?.renderer?.ghostWorldPos = null
                        }
                        refreshHudNow()
                    }
                    activeDrag = null
                },
                onDragCancel = {
                    activeDrag = null
                    surfaceViewRef?.renderer?.ghostWorldPos = null
                },
                onCollapse = { leftPanelVisible = false }
            )
        }

        // 5. RIGHT COLLAPSIBLE SELECTED OBJECT INSPECTOR
        AnimatedVisibility(
            visible = !allPanelsHidden && rightPanelVisible,
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp, top = 148.dp, bottom = 60.dp)
        ) {
            RightInspectorPanel(
                selected = hud.selectedEntity,
                moveMode = placementTool.moveMode,
                onToggleMoveMode = {
                    placementTool = placementTool.copy(
                        moveMode = !placementTool.moveMode,
                        scpDefId = null,
                        propKind = null
                    )
                },
                onToggleFollow = { id ->
                    synchronized(engine.worldLock) {
                        if (engine.camera.mode == CameraMode.FOLLOW && engine.camera.followEntityId == id) {
                            engine.camera.disableFollow()
                        } else {
                            engine.camera.followEntity(id)
                        }
                    }
                    refreshHudNow()
                },
                onUpdateMaxHp = { id, newMax ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.let { e ->
                            val ratio = (e.hp / e.maxHp).coerceIn(0.1f, 1f)
                            e.maxHp = newMax
                            e.hp = (newMax * ratio).coerceAtMost(newMax)
                        }
                    }
                    refreshHudNow()
                },
                onUpdateDamageMult = { id, mult ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.damageMultiplier = mult
                    }
                    refreshHudNow()
                },
                onUpdateSpeedMult = { id, mult ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.speedMultiplier = mult
                    }
                    refreshHudNow()
                },
                onUpdateScale = { id, scale ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.applyScale(scale)
                    }
                    refreshHudNow()
                },
                onUpdateTeam = { id, team ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.team = team
                    }
                    refreshHudNow()
                },
                onUpdateDirective = { id, dir ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.let { e ->
                            e.aiDirective = dir
                            e.homePosition = e.body.position
                        }
                    }
                    refreshHudNow()
                },
                onUpdateMaterial = { id, mat ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.applyMaterial(mat)
                    }
                    refreshHudNow()
                },
                onTriggerAbility = { id ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.let { e ->
                            engine.castSignatureAbility(e, e.blackboard.target)
                        }
                    }
                    refreshHudNow()
                },
                onHealFull = { id ->
                    synchronized(engine.worldLock) {
                        engine.entities.firstOrNull { it.id == id }?.let { e ->
                            e.hp = e.maxHp
                            e.burnTimer = 0f
                            e.acidTimer = 0f
                            e.stunTimer = 0f
                        }
                    }
                    refreshHudNow()
                },
                onClone = { id ->
                    synchronized(engine.worldLock) {
                        engine.cloneEntity(id)?.let { engine.selectedEntityId = it.id }
                    }
                    refreshHudNow()
                },
                onDelete = { id ->
                    synchronized(engine.worldLock) { engine.removeEntity(id) }
                    refreshHudNow()
                },
                onCollapse = { rightPanelVisible = false }
            )
        }

        // 6. BOTTOM SIMULATION TIMELINE & SPEED BAR
        AnimatedVisibility(
            visible = !allPanelsHidden,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp, start = 10.dp, end = 10.dp)
        ) {
            BottomSimulationBar(
                hud = hud,
                onTogglePlayPause = {
                    synchronized(engine.worldLock) { engine.togglePlayPause() }
                    refreshHudNow()
                },
                onStepFrame = {
                    synchronized(engine.worldLock) { engine.stepSingleFrame() }
                    refreshHudNow()
                },
                onReset = {
                    synchronized(engine.worldLock) { engine.resetToSnapshot() }
                    refreshHudNow()
                },
                onClearMap = {
                    synchronized(engine.worldLock) {
                        engine.pause()
                        engine.clearAllEntitiesAndProps()
                    }
                    refreshHudNow()
                },
                onSetTimeScale = { speed ->
                    synchronized(engine.worldLock) { engine.timeScale = speed }
                    refreshHudNow()
                }
            )
        }

        // 7. RESTORE UI PILL WHEN ALL PANELS ARE HIDDEN
        if (allPanelsHidden) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TacticalPalette.PanelBg)
                    .border(1.dp, TacticalPalette.AccentCyan, RoundedCornerShape(20.dp))
                    .clickable { allPanelsHidden = false }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Visibility, contentDescription = "Показать интерфейс", tint = TacticalPalette.AccentCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("ПАНЕЛИ", color = TacticalPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        // 8. FLOATING DRAG-AND-DROP GHOST BADGE
        val drag = activeDrag
        if (drag != null) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (drag.rootOffset.x - 64f).roundToInt(),
                            (drag.rootOffset.y - 46f).roundToInt()
                        )
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(drag.colorInt).copy(alpha = 0.88f))
                    .border(1.5.dp, Color.White, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(drag.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        // 9. SCENARIO PICKER & CUSTOM SAVE/LOAD DIALOG
        if (showScenarioDialog) {
            ScenarioPickerDialog(
                currentScenario = hud.currentScenario,
                savedCustoms = savedCustoms,
                onSelectScenario = { scenario ->
                    synchronized(engine.worldLock) {
                        engine.pause()
                        ScenarioLibrary.loadScenario(engine, scenario)
                    }
                    diplomacyRev++
                    refreshHudNow()
                },
                onSaveCustom = { name ->
                    CustomScenarioStorage.saveCurrent(context, engine, name)
                    savedCustoms = CustomScenarioStorage.listSaved(context)
                    engine.showBanner("Сохранено: $name", 2.2f)
                    refreshHudNow()
                },
                onLoadCustom = { id ->
                    CustomScenarioStorage.loadCustom(context, engine, id)
                    diplomacyRev++
                    refreshHudNow()
                },
                onDeleteCustom = { id ->
                    CustomScenarioStorage.deleteCustom(context, id)
                    savedCustoms = CustomScenarioStorage.listSaved(context)
                },
                onDismiss = { showScenarioDialog = false }
            )
        }

        // 10. LIVE WORLD CONDITIONS & TEAM DIPLOMACY DIALOG
        if (showConditionsDialog) {
            WorldConditionsDialog(
                hud = hud,
                diplomacy = engine.diplomacy,
                onSetGravity = { g ->
                    synchronized(engine.worldLock) { engine.setGravityMultiplier(g) }
                    refreshHudNow()
                },
                onToggleRandomEvents = { enabled ->
                    synchronized(engine.worldLock) { engine.randomEventsEnabled = enabled }
                    refreshHudNow()
                },
                onTriggerEvent = { ev ->
                    synchronized(engine.worldLock) { engine.triggerRandomEventNow(ev) }
                    refreshHudNow()
                },
                onCycleDiplomacy = { a, b ->
                    synchronized(engine.worldLock) { engine.diplomacy.cycleRelation(a, b) }
                    diplomacyRev++
                    refreshHudNow()
                },
                onSetAllFfa = {
                    synchronized(engine.worldLock) { engine.diplomacy.setAllHostileFfa() }
                    diplomacyRev++
                    refreshHudNow()
                },
                onResetDiplomacy = {
                    synchronized(engine.worldLock) { engine.diplomacy.resetDefaults() }
                    diplomacyRev++
                    refreshHudNow()
                },
                onDismiss = { showConditionsDialog = false }
            )
        }
    }
}
