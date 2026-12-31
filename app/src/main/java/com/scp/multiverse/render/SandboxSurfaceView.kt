package com.scp.multiverse.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.Choreographer
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.Vec2
import kotlin.math.hypot

/**
 * Interactive tool state synchronized between Compose HUD and the hardware-accelerated 2D world view.
 */
data class SandboxPlacementTool(
    val scpDefId: String? = null,
    val propKind: PropKind? = null,
    val team: TeamId = TeamId.SCP_ANOMALIES,
    val spawnCount: Int = 1,
    val moveMode: Boolean = false
)

/**
 * Dedicated hardware-accelerated 2D sandbox View with Choreographer 60Hz loop and rock-solid multi-touch:
 * - 1-finger drag on map: smooth FREE CAMERA pan + inertial fling (works even while battle runs or paused!)
 * - 2-finger pinch: focal-point-locked zoom in/out
 * - Tap entity: select & inspect
 * - Drag selected entity (when moveMode active or touching selected entity): reposition even while PAUSED!
 * - Tap map when catalog SCP/Prop armed: spawn x1/x3/x5/x10 immediately at exact world spot
 * - Tap/drag minimap: instant camera jump anywhere across the 6400px facility!
 */
@SuppressLint("ViewConstructor")
class SandboxSurfaceView(
    context: Context,
    val engine: SandboxWorldEngine,
    private val onWorldInteraction: () -> Unit
) : View(context), Choreographer.FrameCallback {

    val renderer = SandboxCanvasRenderer()
    var placementTool: SandboxPlacementTool = SandboxPlacementTool()
    var showMinimap: Boolean = true

    private var lastFrameNanos: Long = 0L
    private var attached = false

    // Multi-touch state
    private var isPinching = false
    private var isDraggingMinimap = false
    private var draggedEntityId: Int? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var movedDistance = 0f
    private var velocityTracker: VelocityTracker? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isPinching = true
                draggedEntityId = null
                engine.camera.stopInertia()
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                synchronized(engine.worldLock) {
                    engine.camera.zoomAtScreenPoint(detector.scaleFactor, detector.focusX, detector.focusY)
                }
                onWorldInteraction()
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isPinching = false
            }
        }
    )

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        attached = false
        Choreographer.getInstance().removeFrameCallback(this)
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!attached) return
        val dt = if (lastFrameNanos == 0L) 1f / 60f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
        lastFrameNanos = frameTimeNanos
        engine.updateFrame(dt)
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        synchronized(engine.worldLock) {
            renderer.render(canvas, engine, width.toFloat(), height.toFloat())
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                movedDistance = 0f
                isDraggingMinimap = false
                draggedEntityId = null

                engine.camera.stopInertia()

                // Check minimap tap/drag first!
                if (showMinimap && renderer.minimapRect.contains(event.x, event.y)) {
                    isDraggingMinimap = true
                    jumpCameraFromMinimap(event.x, event.y)
                    onWorldInteraction()
                    return true
                }

                // Check if user grabbed the currently selected entity (or any entity in Move Mode) to reposition it
                synchronized(engine.worldLock) {
                    val worldPt = engine.camera.screenToWorld(Vec2(event.x, event.y))
                    val hit = engine.pickEntityAtWorld(worldPt, padding = 24f)
                    if (hit != null && (placementTool.moveMode || hit.id == engine.selectedEntityId) &&
                        placementTool.scpDefId == null && placementTool.propKind == null
                    ) {
                        draggedEntityId = hit.id
                        engine.selectedEntityId = hit.id
                        renderer.draggingEntityId = hit.id
                    } else if (placementTool.scpDefId != null || placementTool.propKind != null) {
                        renderer.ghostWorldPos = worldPt
                        renderer.ghostLabel = placementTool.scpDefId?.uppercase() ?: placementTool.propKind?.displayName
                        renderer.ghostColor = placementTool.team.colorInt
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Entering 2-finger pinch mode: cancel single-finger entity drag & ghost
                draggedEntityId = null
                renderer.draggingEntityId = null
                renderer.ghostWorldPos = null
                isDraggingMinimap = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (isPinching || event.pointerCount > 1) {
                    return true
                }
                val ptrIdx = event.findPointerIndex(activePointerId)
                if (ptrIdx < 0) return true
                val x = event.getX(ptrIdx)
                val y = event.getY(ptrIdx)
                val dx = x - lastX
                val dy = y - lastY
                movedDistance += hypot(dx.toDouble(), dy.toDouble()).toFloat()
                lastX = x
                lastY = y

                if (isDraggingMinimap) {
                    jumpCameraFromMinimap(x, y)
                    return true
                }

                val dragId = draggedEntityId
                if (dragId != null) {
                    synchronized(engine.worldLock) {
                        val worldPt = engine.camera.screenToWorld(Vec2(x, y))
                        val ent = engine.entities.firstOrNull { it.id == dragId }
                        if (ent != null) {
                            val clamped = Vec2(
                                worldPt.x.coerceIn(90f, engine.physics.worldWidth - 90f),
                                worldPt.y.coerceIn(110f, engine.physics.worldHeight - 130f)
                            )
                            ent.body.teleport(clamped, zeroVelocity = true)
                            ent.homePosition = clamped
                        }
                    }
                    return true
                }

                // 1-finger camera pan (works ALWAYS — even during battle and even when placement tool is armed once dragged > 14px!)
                if (movedDistance > 12f) {
                    renderer.ghostWorldPos = null
                    synchronized(engine.worldLock) {
                        engine.camera.panByScreenDelta(dx, dy)
                    }
                    onWorldInteraction()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasTap = movedDistance < 18f && !isPinching && !isDraggingMinimap
                if (wasTap) {
                    handleSingleTap(downX, downY)
                } else if (draggedEntityId == null && !isPinching && !isDraggingMinimap && movedDistance >= 18f) {
                    velocityTracker?.computeCurrentVelocity(1000, 4500f)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val vy = velocityTracker?.yVelocity ?: 0f
                    synchronized(engine.worldLock) {
                        engine.camera.applyFlingVelocity(vx, vy)
                    }
                }
                draggedEntityId = null
                renderer.draggingEntityId = null
                renderer.ghostWorldPos = null
                isDraggingMinimap = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                velocityTracker?.clear()
                onWorldInteraction()
            }
        }
        return true
    }

    private fun jumpCameraFromMinimap(screenX: Float, screenY: Float) {
        val r = renderer.minimapRect
        if (r.width() <= 1f || r.height() <= 1f) return
        val nx = ((screenX - r.left) / r.width()).coerceIn(0f, 1f)
        val ny = ((screenY - r.top) / r.height()).coerceIn(0f, 1f)
        synchronized(engine.worldLock) {
            engine.camera.jumpToWorld(Vec2(nx * engine.physics.worldWidth, ny * engine.physics.worldHeight))
        }
    }

    private fun handleSingleTap(screenX: Float, screenY: Float) {
        synchronized(engine.worldLock) {
            val worldPt = engine.camera.screenToWorld(Vec2(screenX, screenY))
            val tool = placementTool

            // 1. If a catalog SCP or Prop is armed, spawn it directly at tapped location!
            if (tool.scpDefId != null) {
                val spawned = engine.spawnScpBatch(tool.scpDefId, worldPt, tool.team, tool.spawnCount)
                spawned.firstOrNull()?.let { engine.selectedEntityId = it.id }
                return
            }
            if (tool.propKind != null) {
                engine.spawnProp(tool.propKind, worldPt)
                return
            }

            // 2. Otherwise select/deselect SCP entity at tap location
            val hit = engine.pickEntityAtWorld(worldPt, padding = 28f)
            engine.selectedEntityId = hit?.id
        }
    }
}
