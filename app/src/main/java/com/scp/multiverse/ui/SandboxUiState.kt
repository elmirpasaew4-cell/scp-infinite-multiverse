package com.scp.multiverse.ui

import androidx.compose.ui.graphics.Color
import com.scp.multiverse.ai.AiState
import com.scp.multiverse.camera.CameraMode
import com.scp.multiverse.engine.RandomEventType
import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.AiDirective
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.PhysicsMaterial2D
import com.scp.multiverse.scenarios.ScenarioId

object TacticalPalette {
    val PanelBg = Color(0xD90B101A)
    val PanelSurface = Color(0xE6131B2B)
    val CardBg = Color(0xFF192336)
    val Border = Color(0xFF2B3952)
    val AccentCyan = Color(0xFF38BDF8)
    val AccentAmber = Color(0xFFF59E0B)
    val AccentRed = Color(0xFFEF4444)
    val AccentGreen = Color(0xFF22C55E)
    val AccentPurple = Color(0xFFA855F7)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
}

data class SelectedEntityUi(
    val id: Int,
    val defId: String,
    val code: String,
    val name: String,
    val classLabel: String,
    val classColor: Int,
    val abilityName: String,
    val hp: Float,
    val maxHp: Float,
    val damageMultiplier: Float,
    val speedMultiplier: Float,
    val scale: Float,
    val mass: Float,
    val team: TeamId,
    val directive: AiDirective,
    val material: PhysicsMaterial2D,
    val aiState: AiState,
    val btNodeName: String,
    val alive: Boolean,
    val kills: Int,
    val damageDealt: Float,
    val isFollowed: Boolean,
    val isObserved: Boolean,
    val rageStage: Int
)

data class SandboxHudSnapshot(
    val isRunning: Boolean = false,
    val timeScale: Float = 1.0f,
    val simTime: Float = 0f,
    val fps: Int = 60,
    val aliveCount: Int = 0,
    val totalCount: Int = 0,
    val propCount: Int = 0,
    val cameraMode: CameraMode = CameraMode.FREE,
    val cameraZoom: Float = 0.65f,
    val currentScenario: ScenarioId = ScenarioId.EMPTY_SANDBOX,
    val gravityMultiplier: Float = 1.0f,
    val randomEventsEnabled: Boolean = false,
    val activeEvent: RandomEventType? = null,
    val activeEventTimer: Float = 0f,
    val bannerMessage: String? = null,
    val showDebugPhysics: Boolean = false,
    val escapedCount: Int = 0,
    val teamCounts: Map<TeamId, Int> = emptyMap(),
    val selectedEntity: SelectedEntityUi? = null,
    val diplomacyRevision: Int = 0
)

fun SandboxWorldEngine.captureHudSnapshot(diplomacyRev: Int = 0): SandboxHudSnapshot {
    return synchronized(worldLock) {
        val counts = HashMap<TeamId, Int>()
        var alive = 0
        for (e in entities) {
            if (e.alive) {
                alive++
                val t = e.effectiveTeam()
                counts[t] = (counts[t] ?: 0) + 1
            }
        }
        val sel = getSelectedEntity()?.let { e ->
            SelectedEntityUi(
                id = e.id,
                defId = e.def.id,
                code = e.def.code,
                name = e.def.name,
                classLabel = e.def.objectClass.label,
                classColor = e.def.objectClass.colorInt,
                abilityName = e.def.abilityName,
                hp = e.hp,
                maxHp = e.maxHp,
                damageMultiplier = e.damageMultiplier,
                speedMultiplier = e.speedMultiplier,
                scale = e.scale,
                mass = e.body.mass,
                team = e.team,
                directive = e.aiDirective,
                material = e.body.material,
                aiState = e.stateMachine.currentState,
                btNodeName = e.activeBtNodeName,
                alive = e.alive,
                kills = e.kills,
                damageDealt = e.damageDealt,
                isFollowed = (camera.mode == CameraMode.FOLLOW && camera.followEntityId == e.id),
                isObserved = e.isObserved,
                rageStage = e.rageStage
            )
        }
        SandboxHudSnapshot(
            isRunning = isRunning,
            timeScale = timeScale,
            simTime = simTime,
            fps = currentFps,
            aliveCount = alive,
            totalCount = entities.size,
            propCount = props.size,
            cameraMode = camera.mode,
            cameraZoom = camera.zoom,
            currentScenario = currentScenario,
            gravityMultiplier = gravityMultiplier,
            randomEventsEnabled = randomEventsEnabled,
            activeEvent = activeEvent,
            activeEventTimer = activeEventTimer,
            bannerMessage = latestBannerMessage,
            showDebugPhysics = showDebugPhysics,
            escapedCount = escapedCount,
            teamCounts = counts,
            selectedEntity = sel,
            diplomacyRevision = diplomacyRev
        )
    }
}
