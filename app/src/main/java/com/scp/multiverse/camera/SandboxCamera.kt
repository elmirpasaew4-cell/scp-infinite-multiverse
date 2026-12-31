package com.scp.multiverse.camera

import com.scp.multiverse.entities.ScpEntity
import com.scp.multiverse.physics.Aabb2D
import com.scp.multiverse.physics.Vec2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class CameraMode(val displayName: String, val shortLabel: String) {
    FREE("Свободная камера", "FREE"),
    FOLLOW("Слежение за SCP", "FOLLOW"),
    OVERVIEW("Обзор всей карты", "OVERVIEW"),
    CINEMATIC("Кинематограф", "CINEMATIC")
}

data class CinematicHotspot(
    val position: Vec2,
    var score: Float,
    var ttl: Float
)

/**
 * Completely independent 2D Sandbox Camera system.
 * NEVER auto-locks to two fighters. Starts in FREE mode and always permits immediate manual takeover.
 */
class SandboxCamera(
    var worldWidth: Float = 6400f,
    var worldHeight: Float = 2200f
) {
    var mode: CameraMode = CameraMode.FREE
        private set

    /** World coordinates at the center of the viewport. */
    var position: Vec2 = Vec2(worldWidth * 0.5f, worldHeight - 420f)
    var zoom: Float = 0.72f

    var viewportWidth: Float = 1920f
    var viewportHeight: Float = 1080f

    var minZoom: Float = 0.20f
    var maxZoom: Float = 2.80f

    /** Inertial pan velocity in world units/sec when releasing a 1-finger drag. */
    private var panVelocity: Vec2 = Vec2.ZERO
    private var targetPosition: Vec2 = position
    private var targetZoom: Float = zoom
    private var smoothTransitionActive: Boolean = false

    /** Followed entity ID when mode == CameraMode.FOLLOW. */
    var followEntityId: Int? = null
        private set

    /** Cinematic director state: scores action events and smoothly glides between hotspots. */
    private val hotspots = ArrayList<CinematicHotspot>(24)
    private var cinematicHoldTimer: Float = 0f
    private var cinematicFocusPos: Vec2 = position
    private var cinematicTargetZoom: Float = 0.85f

    /** Non-intrusive impact screen shake. */
    private var shakeIntensity: Float = 0f
    private var shakeTime: Float = 0f
    var shakeOffset: Vec2 = Vec2.ZERO
        private set

    fun setViewport(width: Float, height: Float) {
        if (width > 10f && height > 10f) {
            viewportWidth = width
            viewportHeight = height
            // Keep overview minimum zoom capable of viewing the entire map cleanly
            val fitW = width / (worldWidth + 240f)
            val fitH = height / (worldHeight + 240f)
            minZoom = min(fitW, fitH).coerceIn(0.14f, 0.45f)
            zoom = zoom.coerceIn(minZoom, maxZoom)
        }
    }

    fun setWorldBounds(w: Float, h: Float) {
        worldWidth = w
        worldHeight = h
        setViewport(viewportWidth, viewportHeight)
        position = clampCameraPosition(position)
    }

    fun setMode(newMode: CameraMode, entityIdToFollow: Int? = followEntityId) {
        mode = newMode
        panVelocity = Vec2.ZERO
        when (newMode) {
            CameraMode.FREE -> {
                smoothTransitionActive = false
            }
            CameraMode.FOLLOW -> {
                followEntityId = entityIdToFollow
                smoothTransitionActive = false
            }
            CameraMode.OVERVIEW -> {
                val fitZoom = computeOverviewZoom()
                targetPosition = Vec2(worldWidth * 0.5f, worldHeight * 0.5f)
                targetZoom = fitZoom
                smoothTransitionActive = true
            }
            CameraMode.CINEMATIC -> {
                cinematicHoldTimer = 0f
                smoothTransitionActive = false
            }
        }
    }

    fun followEntity(entityId: Int) {
        followEntityId = entityId
        mode = CameraMode.FOLLOW
        panVelocity = Vec2.ZERO
        smoothTransitionActive = false
    }

    fun disableFollow() {
        if (mode == CameraMode.FOLLOW || mode == CameraMode.CINEMATIC || mode == CameraMode.OVERVIEW) {
            mode = CameraMode.FREE
        }
        smoothTransitionActive = false
    }

    /**
     * Cycles FOLLOW target to the next or previous living SCP on the map.
     */
    fun cycleFollowTarget(entities: List<ScpEntity>, direction: Int): ScpEntity? {
        val living = entities.filter { it.alive }
        if (living.isEmpty()) return null
        val currentIdx = living.indexOfFirst { it.id == followEntityId }
        val nextIdx = if (currentIdx < 0) {
            0
        } else {
            ((currentIdx + direction) % living.size + living.size) % living.size
        }
        val chosen = living[nextIdx]
        followEntity(chosen.id)
        return chosen
    }

    /**
     * Immediate manual pan from 1-finger touch drag (screen pixels).
     * Automatically releases CINEMATIC/OVERVIEW/FOLLOW back into FREE CAMERA for zero-friction manual control.
     */
    fun panByScreenDelta(dxScreen: Float, dyScreen: Float) {
        if (mode != CameraMode.FREE) {
            mode = CameraMode.FREE
        }
        smoothTransitionActive = false
        val worldDelta = Vec2(-dxScreen / zoom, -dyScreen / zoom)
        position = clampCameraPosition(position + worldDelta)
        targetPosition = position
    }

    fun applyFlingVelocity(vxScreenPerSec: Float, vyScreenPerSec: Float) {
        if (mode != CameraMode.FREE) return
        panVelocity = Vec2(-vxScreenPerSec / zoom, -vyScreenPerSec / zoom).clampLength(3200f)
    }

    fun stopInertia() {
        panVelocity = Vec2.ZERO
    }

    /**
     * 2-finger pinch zoom anchored to exact focal point on screen.
     */
    fun zoomAtScreenPoint(scaleFactor: Float, focusScreenX: Float, focusScreenY: Float) {
        if (mode == CameraMode.OVERVIEW || mode == CameraMode.CINEMATIC) {
            mode = CameraMode.FREE
        }
        smoothTransitionActive = false
        val worldBefore = screenToWorld(Vec2(focusScreenX, focusScreenY))
        val newZoom = (zoom * scaleFactor).coerceIn(minZoom, maxZoom)
        zoom = newZoom
        targetZoom = newZoom

        // Re-center so worldBefore remains directly under the pinch focal point
        val worldAfter = screenToWorld(Vec2(focusScreenX, focusScreenY))
        position = clampCameraPosition(position + (worldBefore - worldAfter))
        targetPosition = position
    }

    /**
     * Discrete button zoom in/out toward viewport center.
     */
    fun zoomStep(multiplier: Float) {
        if (mode == CameraMode.OVERVIEW) mode = CameraMode.FREE
        targetZoom = (zoom * multiplier).coerceIn(minZoom, maxZoom)
        targetPosition = position
        smoothTransitionActive = true
    }

    fun jumpToWorld(worldPos: Vec2, switchToFree: Boolean = true) {
        if (switchToFree) mode = CameraMode.FREE
        panVelocity = Vec2.ZERO
        position = clampCameraPosition(worldPos)
        targetPosition = position
        smoothTransitionActive = false
    }

    fun triggerShake(intensity: Float) {
        shakeIntensity = max(shakeIntensity, intensity.coerceIn(0f, 32f))
    }

    /**
     * Feeds combat/ability/breach excitement events into the CINEMATIC camera director.
     */
    fun reportActionEvent(worldPos: Vec2, excitement: Float) {
        if (hotspots.size > 20) hotspots.removeAt(0)
        hotspots.add(CinematicHotspot(worldPos, excitement, ttl = 3.2f))
    }

    fun update(realDt: Float, entities: List<ScpEntity>) {
        val dt = realDt.coerceIn(0.001f, 0.05f)

        // Decay hotspots
        hotspots.removeAll {
            it.ttl -= dt
            it.score *= exp((-0.55f * dt).toDouble()).toFloat()
            it.ttl <= 0f
        }

        // Update screen shake
        if (shakeIntensity > 0.2f) {
            shakeTime += dt * 42f
            shakeOffset = Vec2(
                sin(shakeTime * 1.7f) * shakeIntensity,
                sin(shakeTime * 2.3f + 1.1f) * shakeIntensity
            )
            shakeIntensity *= exp((-7.5f * dt).toDouble()).toFloat()
        } else {
            shakeIntensity = 0f
            shakeOffset = Vec2.ZERO
        }

        val followLerp = 1f - exp((-7.5f * dt).toDouble()).toFloat()
        val cineLerp = 1f - exp((-3.2f * dt).toDouble()).toFloat()

        when (mode) {
            CameraMode.FREE -> {
                if (smoothTransitionActive) {
                    zoom += (targetZoom - zoom) * followLerp
                    if (kotlin.math.abs(targetZoom - zoom) < 0.003f) {
                        zoom = targetZoom
                        smoothTransitionActive = false
                    }
                }
                if (panVelocity.lengthSq() > 4f) {
                    position = clampCameraPosition(position + panVelocity * dt)
                    val damp = exp((-5.5f * dt).toDouble()).toFloat()
                    panVelocity = panVelocity * damp
                } else {
                    panVelocity = Vec2.ZERO
                }
            }

            CameraMode.FOLLOW -> {
                val target = entities.firstOrNull { it.id == followEntityId && it.alive }
                    ?: entities.firstOrNull { it.id == followEntityId }
                if (target != null) {
                    // Slight lookahead along entity velocity
                    val lead = target.body.velocity * 0.14f
                    val desired = clampCameraPosition(target.body.position + lead)
                    position = position.lerp(desired, followLerp)
                }
                if (smoothTransitionActive) {
                    zoom += (targetZoom - zoom) * followLerp
                    if (kotlin.math.abs(targetZoom - zoom) < 0.003f) smoothTransitionActive = false
                }
            }

            CameraMode.OVERVIEW -> {
                val fitZoom = computeOverviewZoom()
                targetPosition = Vec2(worldWidth * 0.5f, worldHeight * 0.5f)
                targetZoom = fitZoom
                position = position.lerp(targetPosition, followLerp)
                zoom += (targetZoom - zoom) * followLerp
            }

            CameraMode.CINEMATIC -> {
                cinematicHoldTimer -= dt
                if (cinematicHoldTimer <= 0f) {
                    val bestHotspot = hotspots.maxByOrNull { it.score }
                    if (bestHotspot != null && bestHotspot.score > 1.2f) {
                        cinematicFocusPos = clampCameraPosition(bestHotspot.position)
                        cinematicTargetZoom = (0.85f + min(0.35f, bestHotspot.score * 0.04f)).coerceIn(0.55f, 1.35f)
                        cinematicHoldTimer = 1.6f
                    } else {
                        // Find densest active cluster of living SCPs
                        val living = entities.filter { it.alive }
                        if (living.isNotEmpty()) {
                            var bestEntity = living.first()
                            var bestClusterScore = -1f
                            for (e in living) {
                                var s = if (e.rageStage == 2) 5f else 0f
                                s += e.body.velocity.length() / 220f
                                for (other in living) {
                                    if (other.id != e.id && other.body.position.distanceSqTo(e.body.position) < 420f * 420f) {
                                        s += 1.4f
                                    }
                                }
                                if (s > bestClusterScore) {
                                    bestClusterScore = s
                                    bestEntity = e
                                }
                            }
                            cinematicFocusPos = clampCameraPosition(bestEntity.body.position)
                            cinematicTargetZoom = 0.78f
                            cinematicHoldTimer = 2.0f
                        }
                    }
                }
                position = position.lerp(cinematicFocusPos, cineLerp)
                zoom += (cinematicTargetZoom - zoom) * cineLerp
            }
        }
    }

    fun computeOverviewZoom(): Float {
        val fitW = viewportWidth / (worldWidth + 180f)
        val fitH = viewportHeight / (worldHeight + 180f)
        return min(fitW, fitH).coerceIn(minZoom, 1.0f)
    }

    fun worldToScreen(worldPos: Vec2): Vec2 {
        val sx = (worldPos.x - position.x) * zoom + viewportWidth * 0.5f + shakeOffset.x
        val sy = (worldPos.y - position.y) * zoom + viewportHeight * 0.5f + shakeOffset.y
        return Vec2(sx, sy)
    }

    fun screenToWorld(screenPos: Vec2): Vec2 {
        val wx = (screenPos.x - viewportWidth * 0.5f - shakeOffset.x) / zoom + position.x
        val wy = (screenPos.y - viewportHeight * 0.5f - shakeOffset.y) / zoom + position.y
        return Vec2(wx, wy)
    }

    fun visibleWorldBounds(): Aabb2D {
        val halfW = (viewportWidth * 0.5f) / zoom
        val halfH = (viewportHeight * 0.5f) / zoom
        return Aabb2D(
            position.x - halfW,
            position.y - halfH,
            position.x + halfW,
            position.y + halfH
        )
    }

    private fun clampCameraPosition(p: Vec2): Vec2 {
        val pad = 320f
        return Vec2(
            p.x.coerceIn(-pad, worldWidth + pad),
            p.y.coerceIn(-pad, worldHeight + pad)
        )
    }
}
