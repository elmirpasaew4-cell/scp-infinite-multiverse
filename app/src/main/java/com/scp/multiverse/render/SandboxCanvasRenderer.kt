package com.scp.multiverse.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.BodySilhouette
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.ScpEntity
import com.scp.multiverse.entities.WorldProp
import com.scp.multiverse.physics.Aabb2D
import com.scp.multiverse.physics.Collider2D
import com.scp.multiverse.physics.Joint2D
import com.scp.multiverse.physics.TriggerType
import com.scp.multiverse.physics.TriggerZone2D
import com.scp.multiverse.physics.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated 2D side-view SCP Sandbox renderer.
 * Renders multi-layer Site-19 facility architecture, real joints, trigger zones,
 * 18 distinct procedurally articulated SCP figures, VFX, debug physics/AI overlays,
 * ghost placement cursor, and an interactive world minimap.
 */
class SandboxCanvasRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val tempRect = RectF()
    private val tempPath = Path()

    /** Minimap screen bounds cached each frame so touch handler can intercept minimap taps. */
    val minimapRect = RectF()

    var ghostWorldPos: Vec2? = null
    var ghostLabel: String? = null
    var ghostColor: Int = 0xFF38BDF8.toInt()
    var draggingEntityId: Int? = null

    fun render(canvas: Canvas, engine: SandboxWorldEngine, width: Float, height: Float) {
        val cam = engine.camera
        cam.setViewport(width, height)

        // 1. Subterranean Site-19 backdrop gradient
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, height,
            if (engine.isBlackoutActive) 0xFF030508.toInt() else 0xFF0A0F18.toInt(),
            if (engine.isBlackoutActive) 0xFF06090F.toInt() else 0xFF131C2B.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width, height, fillPaint)
        fillPaint.shader = null

        val visible = cam.visibleWorldBounds().expanded(220f)

        canvas.save()
        canvas.translate(width * 0.5f + cam.shakeOffset.x, height * 0.5f + cam.shakeOffset.y)
        canvas.scale(cam.zoom, cam.zoom)
        canvas.translate(-cam.position.x, -cam.position.y)

        // 2. Facility architectural parallax ribs, sector signage, hazard stripes
        drawFacilityBackdrop(canvas, engine, visible)

        // 3. Trigger Zones (Acid pools, Tesla gates, Medbays, Jump pads, Rifts, Escape Exits)
        for (i in engine.physics.triggers.indices) {
            val trig = engine.physics.triggers[i]
            if (trig.active && trig.aabb.intersects(visible)) {
                drawTriggerZone(canvas, trig, engine.simTime)
            }
        }

        // 4. Terrain blocks & multi-tier steel catwalks
        for (i in engine.terrainBlocks.indices) {
            val blk = engine.terrainBlocks[i]
            if (blk.body.aabb.intersects(visible)) {
                drawTerrainBlock(canvas, blk.body.aabb, blk.oneWay, blk.label)
            }
        }

        // 5. Physics Joints (Chains, Spring tails, Welds, Revolutes)
        for (i in engine.physics.joints.indices) {
            val j = engine.physics.joints[i]
            if (j.active) drawJoint(canvas, j)
        }

        // 6. Interactive Props (Blast doors, Crates, Explosive Barrels, Wrecking Balls)
        for (i in engine.props.indices) {
            val p = engine.props[i]
            if (p.alive && p.body.aabb.intersects(visible)) {
                drawWorldProp(canvas, p)
            }
        }

        // 7. SCP & Human Entities (dead ragdolls first, then living actors)
        for (i in engine.entities.indices) {
            val e = engine.entities[i]
            if (!e.alive && e.body.aabb.intersects(visible)) {
                drawScpEntity(canvas, e, engine, isSelected = (e.id == engine.selectedEntityId))
            }
        }
        for (i in engine.entities.indices) {
            val e = engine.entities[i]
            if (e.alive && e.body.aabb.intersects(visible)) {
                drawScpEntity(canvas, e, engine, isSelected = (e.id == engine.selectedEntityId))
            }
        }

        // 8. Projectiles, Beams, Shockwaves, Particles, Callouts
        drawVfx(canvas, engine, visible)

        // 9. Blackout darkness atmospheric overlay (with glowing eyes & MTF flashlights!)
        if (engine.isBlackoutActive) {
            drawBlackoutLayer(canvas, engine, visible)
        }

        // 10. Optional Physics & AI Debug Overlay
        if (engine.showDebugPhysics) {
            drawDebugOverlay(canvas, engine, visible)
        }

        // 11. Placement Ghost Preview
        val gPos = ghostWorldPos
        if (gPos != null) {
            drawPlacementGhost(canvas, gPos, ghostLabel ?: "SPAWN", ghostColor)
        }

        canvas.restore()

        // 12. Screen-space Interactive Minimap (top-right safe area below top bar)
        drawMinimap(canvas, engine, width, height)
    }

    private fun drawFacilityBackdrop(canvas: Canvas, engine: SandboxWorldEngine, visible: Aabb2D) {
        val w = engine.physics.worldWidth
        val h = engine.physics.worldHeight
        val isDark = engine.isBlackoutActive

        // World interior chamber background
        fillPaint.color = if (isDark) 0xFF05080E.toInt() else 0xFF0E1522.toInt()
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        // Vertical structural steel pillars every 400 units
        val startX = (max(0f, (visible.minX / 400f).toInt() * 400f))
        val endX = min(w, visible.maxX + 400f)
        var x = startX
        while (x <= endX) {
            fillPaint.color = if (isDark) 0xFF0B1019.toInt() else 0xFF141E2F.toInt()
            canvas.drawRect(x - 18f, 90f, x + 18f, h - 110f, fillPaint)

            // Cross-beam highlights & sector markers every 800 units
            val sectorIdx = (x / 800f).toInt()
            if (x.toInt() % 800 == 0 && x in 400f..(w - 400f)) {
                fillPaint.color = if (isDark) 0xFF162030.toInt() else 0xFF1E2B40.toInt()
                canvas.drawRect(x - 90f, 220f, x + 90f, 275f, fillPaint)
                textPaint.color = if (isDark) 0xFF334155.toInt() else 0xFF64748B.toInt()
                textPaint.textSize = 24f
                canvas.drawText("SECTOR-0${sectorIdx + 1}", x, 256f, textPaint)

                // Overhead emergency beacon
                val pulse = (sin(engine.simTime * 4f + sectorIdx) * 0.5f + 0.5f)
                fillPaint.color = if (isDark) {
                    Color.argb((80 + pulse * 140).toInt(), 239, 68, 68)
                } else {
                    Color.argb((55 + pulse * 95).toInt(), 56, 189, 248)
                }
                canvas.drawCircle(x, 118f, 16f, fillPaint)
            }
            x += 400f
        }

        // Subtle horizontal tactical grid lines
        strokePaint.color = if (isDark) 0x10FFFFFF else 0x1894A3B8
        strokePaint.strokeWidth = 2f
        var y = 200f
        while (y < h - 110f) {
            if (y in visible.minY..visible.maxY) {
                canvas.drawLine(max(40f, visible.minX), y, min(w - 40f, visible.maxX), y, strokePaint)
            }
            y += 200f
        }
    }

    private fun drawTerrainBlock(canvas: Canvas, box: Aabb2D, oneWay: Boolean, label: String) {
        if (oneWay) {
            // Industrial steel grating catwalk with caution trim
            fillPaint.color = 0xFF283548.toInt()
            canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
            fillPaint.color = 0xFF38BDF8.toInt()
            canvas.drawRect(box.minX, box.minY, box.maxX, box.minY + 4f, fillPaint)
            strokePaint.color = 0xFF475569.toInt()
            strokePaint.strokeWidth = 2.5f
            var gx = box.minX + 26f
            while (gx < box.maxX - 10f) {
                canvas.drawLine(gx, box.minY + 4f, gx - 12f, box.maxY, strokePaint)
                gx += 28f
            }
        } else {
            // Heavy reinforced containment concrete
            fillPaint.color = 0xFF1A2332.toInt()
            canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
            strokePaint.color = 0xFF334155.toInt()
            strokePaint.strokeWidth = 4f
            canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, strokePaint)

            // Yellow-black hazard trim along top edge of main floor
            if (label == "MAIN FLOOR") {
                fillPaint.color = 0xFFF59E0B.toInt()
                canvas.drawRect(box.minX, box.minY, box.maxX, box.minY + 9f, fillPaint)
                fillPaint.color = 0xFF0F172A.toInt()
                var sx = box.minX
                while (sx < box.maxX) {
                    canvas.drawRect(sx, box.minY, sx + 22f, box.minY + 9f, fillPaint)
                    sx += 44f
                }
            }
        }
    }

    private fun drawTriggerZone(canvas: Canvas, trig: TriggerZone2D, simTime: Float) {
        val box = trig.aabb
        when (trig.type) {
            TriggerType.TESLA_GATE -> {
                // High-voltage frame pillars + crackling lightning when pulseActive
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawRect(box.minX, box.minY, box.minX + 12f, box.maxY, fillPaint)
                canvas.drawRect(box.maxX - 12f, box.minY, box.maxX, box.maxY, fillPaint)
                fillPaint.color = if (trig.pulseActive) 0x5538BDF8 else 0x1A38BDF8
                canvas.drawRect(box.minX + 12f, box.minY, box.maxX - 12f, box.maxY, fillPaint)
                if (trig.pulseActive) {
                    strokePaint.color = 0xFF7DD3FC.toInt()
                    strokePaint.strokeWidth = 5f
                    drawJaggedLine(canvas, Vec2(box.centerX, box.minY), Vec2(box.centerX, box.maxY), simTime * 25f)
                }
                textPaint.color = 0xFF38BDF8.toInt()
                textPaint.textSize = 16f
                canvas.drawText("TESLA", box.centerX, box.minY - 8f, textPaint)
            }

            TriggerType.ACID_POOL -> {
                fillPaint.color = 0xAA65A30D.toInt()
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
                fillPaint.color = 0xFFBEF264.toInt()
                canvas.drawRect(box.minX, box.minY, box.maxX, box.minY + 6f, fillPaint)
                // Animated acid bubbles
                for (b in 0..4) {
                    val bx = box.minX + ((b + 0.5f) / 5f) * box.width
                    val by = box.minY + 8f - (abs(sin(simTime * 3.5f + b * 1.4f)) * 14f)
                    canvas.drawCircle(bx, by, 5f, fillPaint)
                }
            }

            TriggerType.HEAL_BAY -> {
                fillPaint.color = 0x3310B981
                canvas.drawRect(box.minX, box.minY - 45f, box.maxX, box.maxY, fillPaint)
                fillPaint.color = 0xFF10B981.toInt()
                canvas.drawRect(box.minX, box.maxY - 12f, box.maxX, box.maxY, fillPaint)
                // Glowing medical cross
                val cx = box.centerX
                val cy = box.minY - 14f + sin(simTime * 3f) * 5f
                canvas.drawRect(cx - 12f, cy - 4f, cx + 12f, cy + 4f, fillPaint)
                canvas.drawRect(cx - 4f, cy - 12f, cx + 4f, cy + 12f, fillPaint)
            }

            TriggerType.JUMP_PAD -> {
                fillPaint.color = 0xFF581C87.toInt()
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
                strokePaint.color = 0xFFD8B4FE.toInt()
                strokePaint.strokeWidth = 4f
                val lift = (simTime * 40f) % 28f
                canvas.drawLine(box.centerX - 18f, box.minY - lift, box.centerX, box.minY - 14f - lift, strokePaint)
                canvas.drawLine(box.centerX + 18f, box.minY - lift, box.centerX, box.minY - 14f - lift, strokePaint)
            }

            TriggerType.RIFT_PORTAL -> {
                val cx = box.centerX
                val cy = box.centerY
                val pulse = 1f + sin(simTime * 5f) * 0.12f
                fillPaint.color = 0x667C3AED
                canvas.drawOval(cx - 56f * pulse, cy - 92f * pulse, cx + 56f * pulse, cy + 92f * pulse, fillPaint)
                strokePaint.color = 0xFFE879F9.toInt()
                strokePaint.strokeWidth = 6f
                canvas.drawOval(cx - 40f * pulse, cy - 72f * pulse, cx + 40f * pulse, cy + 72f * pulse, strokePaint)
                textPaint.color = 0xFFE879F9.toInt()
                textPaint.textSize = 18f
                canvas.drawText("РАЗЛОМ", cx, box.minY - 10f, textPaint)
            }

            TriggerType.ESCAPE_EXIT -> {
                fillPaint.color = 0x3322C55E
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
                strokePaint.color = 0xFF22C55E.toInt()
                strokePaint.strokeWidth = 5f
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, strokePaint)
                textPaint.color = 0xFF4ADE80.toInt()
                textPaint.textSize = 24f
                canvas.drawText("ВЫХОД", box.centerX, box.centerY, textPaint)
            }

            else -> {
                fillPaint.color = 0x33F59E0B
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
            }
        }
    }

    private fun drawJoint(canvas: Canvas, joint: Joint2D) {
        val a = joint.worldAnchorA()
        val b = joint.worldAnchorB()
        strokePaint.color = joint.visualColor
        strokePaint.strokeWidth = joint.visualThickness
        canvas.drawLine(a.x, a.y, b.x, b.y, strokePaint)
        fillPaint.color = 0xFFE2E8F0.toInt()
        canvas.drawCircle(a.x, a.y, 4.5f, fillPaint)
        canvas.drawCircle(b.x, b.y, 4.5f, fillPaint)
    }

    private fun drawWorldProp(canvas: Canvas, prop: WorldProp) {
        val box = prop.body.aabb
        canvas.save()
        canvas.rotate(Math.toDegrees(prop.body.angle.toDouble()).toFloat(), prop.body.position.x, prop.body.position.y)

        when (prop.kind) {
            PropKind.BLAST_DOOR -> {
                fillPaint.color = if (prop.hitFlashTimer > 0f) 0xFFF8FAFC.toInt() else 0xFF475569.toInt()
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
                strokePaint.color = 0xFF94A3B8.toInt()
                strokePaint.strokeWidth = 4f
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, strokePaint)
                // Red/amber bulkhead lock bar
                fillPaint.color = 0xFFEF4444.toInt()
                canvas.drawRect(box.minX + 3f, box.centerY - 12f, box.maxX - 3f, box.centerY + 12f, fillPaint)
                // Damage cracks if injured
                val ratio = prop.hp / prop.maxHp
                if (ratio < 0.85f) {
                    strokePaint.color = 0xFF0F172A.toInt()
                    strokePaint.strokeWidth = 3f
                    canvas.drawLine(box.minX + 4f, box.centerY - 35f, box.maxX - 4f, box.centerY + 15f, strokePaint)
                    if (ratio < 0.45f) {
                        canvas.drawLine(box.maxX - 4f, box.centerY - 50f, box.minX + 4f, box.centerY + 45f, strokePaint)
                    }
                }
            }

            PropKind.STEEL_CRATE -> {
                fillPaint.color = if (prop.hitFlashTimer > 0f) 0xFFFFFFFF.toInt() else 0xFF334155.toInt()
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, fillPaint)
                strokePaint.color = 0xFF64748B.toInt()
                strokePaint.strokeWidth = 4f
                canvas.drawRect(box.minX, box.minY, box.maxX, box.maxY, strokePaint)
                canvas.drawLine(box.minX, box.minY, box.maxX, box.maxY, strokePaint)
                canvas.drawLine(box.maxX, box.minY, box.minX, box.maxY, strokePaint)
            }

            PropKind.EXPLOSIVE_BARREL -> {
                fillPaint.color = if (prop.hitFlashTimer > 0f) 0xFFFEF08A.toInt() else 0xFFDC2626.toInt()
                tempRect.set(box.minX, box.minY, box.maxX, box.maxY)
                canvas.drawRoundRect(tempRect, 8f, 8f, fillPaint)
                fillPaint.color = 0xFFFACC15.toInt()
                canvas.drawRect(box.minX + 2f, box.centerY - 8f, box.maxX - 2f, box.centerY + 8f, fillPaint)
                strokePaint.color = 0xFF7F1D1D.toInt()
                strokePaint.strokeWidth = 3f
                canvas.drawRoundRect(tempRect, 8f, 8f, strokePaint)
            }

            PropKind.WRECKING_CHAIN -> {
                val r = (prop.body.collider as? Collider2D.Circle)?.radius ?: 34f
                fillPaint.color = 0xFF334155.toInt()
                canvas.drawCircle(prop.body.position.x, prop.body.position.y, r, fillPaint)
                strokePaint.color = 0xFFF59E0B.toInt()
                strokePaint.strokeWidth = 5f
                canvas.drawCircle(prop.body.position.x, prop.body.position.y, r, strokePaint)
            }

            else -> Unit
        }
        canvas.restore()

        // Destructible prop HP bar if damaged
        if (prop.maxHp < 9000f && prop.hp < prop.maxHp) {
            val bw = max(44f, box.width)
            val bx = box.centerX - bw * 0.5f
            val by = box.minY - 14f
            fillPaint.color = 0xAA0F172A.toInt()
            canvas.drawRect(bx, by, bx + bw, by + 6f, fillPaint)
            fillPaint.color = 0xFFF59E0B.toInt()
            canvas.drawRect(bx, by, bx + bw * (prop.hp / prop.maxHp).coerceIn(0f, 1f), by + 6f, fillPaint)
        }
    }

    /**
     * Procedurally renders each of the 18 SCPs as a live articulated physics entity (never a static sprite!).
     */
    private fun drawScpEntity(
        canvas: Canvas,
        e: ScpEntity,
        engine: SandboxWorldEngine,
        isSelected: Boolean
    ) {
        val pos = e.body.position
        val s = e.scale
        val dir = e.facingDir.toFloat()
        val box = e.body.aabb

        // Selection ring & team indicator underneath entity
        if (isSelected) {
            strokePaint.color = 0xFF38BDF8.toInt()
            strokePaint.strokeWidth = 4f
            canvas.drawCircle(pos.x, pos.y, e.body.collider.boundingRadius + 14f, strokePaint)
        }

        // Ground shadow
        fillPaint.color = 0x55000000
        canvas.drawOval(pos.x - 24f * s, box.maxY - 6f, pos.x + 24f * s, box.maxY + 6f, fillPaint)

        // Shield aura (SCP-343)
        if (e.shieldHp > 0f && e.alive) {
            fillPaint.color = 0x28FDE047
            canvas.drawCircle(pos.x, pos.y, e.body.collider.boundingRadius + 12f, fillPaint)
            strokePaint.color = 0xCCFDE047.toInt()
            strokePaint.strokeWidth = 3f
            canvas.drawCircle(pos.x, pos.y, e.body.collider.boundingRadius + 12f, strokePaint)
        }

        canvas.save()
        canvas.translate(pos.x, pos.y)

        // Physical velocity tilt + ragdoll angle when defeated!
        if (!e.alive) {
            canvas.rotate(Math.toDegrees(e.body.angle.toDouble()).toFloat())
        } else {
            val tilt = (e.body.velocity.x / 90f).coerceIn(-12f, 12f)
            canvas.rotate(tilt)
        }

        val alpha = when {
            !e.alive -> 145
            e.body.isPhasing -> 125
            else -> 255
        }
        val stride = sin(e.stridePhase)
        val swing = if (e.attackAnimTimer > 0f) sin((e.attackAnimTimer / 0.25f) * PI.toFloat()) else 0f
        val primary = if (e.hitFlashTimer > 0f) 0xFFFFFFFF.toInt() else withAlpha(e.def.primaryColor, alpha)
        val accent = withAlpha(e.def.accentColor, alpha)

        when (e.def.silhouette) {
            BodySilhouette.STATUE_173 -> {
                // Iconic tapered concrete peanut sculpture with rebar stub arms & painted face
                fillPaint.color = primary
                canvas.drawOval(-18f * s, -48f * s, 18f * s, -12f * s, fillPaint) // head
                canvas.drawOval(-14f * s, -18f * s, 14f * s, 26f * s, fillPaint)  // torso
                // Stubby rigid arms
                strokePaint.color = primary
                strokePaint.strokeWidth = 7f * s
                canvas.drawLine(0f, -6f * s, dir * (22f + swing * 12f) * s, -10f * s, strokePaint)
                canvas.drawLine(-7f * s, 22f * s, -9f * s, 50f * s, strokePaint)
                canvas.drawLine(7f * s, 22f * s, 9f * s, 50f * s, strokePaint)
                // Painted red & green face markings
                fillPaint.color = accent
                canvas.drawCircle(dir * 7f * s, -34f * s, 3.8f * s, fillPaint)
                fillPaint.color = 0xFF15803D.toInt()
                canvas.drawCircle(dir * 12f * s, -26f * s, 3.2f * s, fillPaint)
                // Eye lock indicator when frozen!
                if (e.isObserved && e.alive) {
                    strokePaint.color = 0xFF38BDF8.toInt()
                    strokePaint.strokeWidth = 3f
                    canvas.drawOval(-16f * s, -68f * s, 16f * s, -52f * s, strokePaint)
                    fillPaint.color = 0xFF38BDF8.toInt()
                    canvas.drawCircle(0f, -60f * s, 4f * s, fillPaint)
                }
            }

            BodySilhouette.SHY_GUY_096 -> {
                // Tall gaunt pale humanoid — crouches & shakes when agitating, gaping crimson jaw when enraged!
                val jitterX = if (e.rageStage == 1) sin(engine.simTime * 55f) * 4f else 0f
                canvas.translate(jitterX, 0f)
                strokePaint.color = primary
                strokePaint.strokeWidth = 7f * s
                // Long articulated legs
                canvas.drawLine(-6f * s, 12f * s, (-6f - stride * 18f) * s, 58f * s, strokePaint)
                canvas.drawLine(6f * s, 12f * s, (6f + stride * 18f) * s, 58f * s, strokePaint)
                // Gaunt torso
                canvas.drawLine(0f, -34f * s, 0f, 16f * s, strokePaint)
                // Unnaturally long arms (covering face if docile/agitating, slashing forward if enraged!)
                val armX = if (e.rageStage == 2) dir * (36f + swing * 24f) * s else dir * 10f * s
                val armY = if (e.rageStage == 2) (-16f - swing * 12f) * s else -36f * s
                canvas.drawLine(0f, -24f * s, armX, armY, strokePaint)
                // Head + Enraged crimson gaping jaw
                fillPaint.color = primary
                canvas.drawCircle(dir * 3f * s, -44f * s, 12f * s, fillPaint)
                if (e.rageStage >= 1) {
                    fillPaint.color = accent
                    canvas.drawOval(dir * 2f * s - 5f * s, -42f * s, dir * 2f * s + 7f * s, -24f * s, fillPaint)
                }
            }

            BodySilhouette.REPTILE_682 -> {
                // Massive armored quadruped predator with skull-like snout & glowing acid eyes
                fillPaint.color = primary
                tempRect.set(-44f * s, -16f * s, 38f * s, 22f * s)
                canvas.drawRoundRect(tempRect, 18f * s, 18f * s, fillPaint)
                // Armored dorsal ridge spikes
                fillPaint.color = 0xFF2F4533.toInt()
                for (sp in -2..2) {
                    canvas.drawCircle(sp * 14f * s, -18f * s, 7f * s, fillPaint)
                }
                // Heavy crocodilian head & snapping jaws
                fillPaint.color = primary
                canvas.drawOval(dir * 22f * s - 18f * s, -22f * s, dir * 48f * s + 16f * s, 10f * s, fillPaint)
                // Jaws open on attack
                if (swing > 0.1f) {
                    fillPaint.color = 0xFF991B1B.toInt()
                    canvas.drawRect(dir * 32f * s, -4f * s, dir * 56f * s, (6f + swing * 10f) * s, fillPaint)
                }
                // Acid glowing eye
                fillPaint.color = accent
                canvas.drawCircle(dir * 36f * s, -12f * s, 4.5f * s, fillPaint)
                // Quadruped powerful legs
                strokePaint.color = primary
                strokePaint.strokeWidth = 10f * s
                canvas.drawLine(-24f * s, 16f * s, (-24f + stride * 18f) * s, 46f * s, strokePaint)
                canvas.drawLine(20f * s, 16f * s, (20f - stride * 18f) * s, 46f * s, strokePaint)
            }

            BodySilhouette.PLAGUE_DOCTOR_049 -> {
                // Dark hooded cloak + iconic ivory plague beak mask
                fillPaint.color = primary
                tempPath.reset()
                tempPath.moveTo(0f, -44f * s)
                tempPath.lineTo(-22f * s, 48f * s)
                tempPath.lineTo(22f * s, 48f * s)
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)
                // Hood & ivory beak mask
                canvas.drawCircle(0f, -38f * s, 14f * s, fillPaint)
                fillPaint.color = accent
                tempPath.reset()
                tempPath.moveTo(dir * 6f * s, -44f * s)
                tempPath.lineTo(dir * 28f * s, -34f * s)
                tempPath.lineTo(dir * 6f * s, -28f * s)
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)
                // Reaching surgical hand with green glow
                strokePaint.color = 0xFF10B981.toInt()
                strokePaint.strokeWidth = 5f * s
                canvas.drawLine(dir * 6f * s, -12f * s, dir * (28f + swing * 14f) * s, -8f * s, strokePaint)
            }

            BodySilhouette.SLIME_999 -> {
                // Bouncy translucent squishy orange blob with cheerful dark eyes!
                val sqX = e.squishFactor
                val sqY = 1f / e.squishFactor.coerceAtLeast(0.6f)
                fillPaint.color = withAlpha(primary, 205)
                canvas.drawOval(-28f * s * sqX, -22f * s * sqY, 28f * s * sqX, 26f * s, fillPaint)
                fillPaint.color = withAlpha(accent, 140)
                canvas.drawOval(-16f * s * sqX, -14f * s * sqY, 10f * s * sqX, 4f * s, fillPaint)
                // Cute eyes
                fillPaint.color = 0xFF1E293B.toInt()
                canvas.drawCircle(dir * 6f * s, -4f * s, 3.8f * s, fillPaint)
                canvas.drawCircle(dir * 16f * s, -4f * s, 3.8f * s, fillPaint)
            }

            BodySilhouette.VOICES_939 -> {
                // Crimson quadrupedal predator with dorsal spines and translucent teeth
                fillPaint.color = primary
                tempRect.set(-30f * s, -14f * s, 28f * s, 14f * s)
                canvas.drawRoundRect(tempRect, 12f * s, 12f * s, fillPaint)
                canvas.drawOval(dir * 16f * s - 12f * s, -18f * s, dir * 34f * s + 10f * s, 6f * s, fillPaint)
                // White fangs (no eyes — blind predator!)
                fillPaint.color = accent
                canvas.drawCircle(dir * 32f * s, 1f * s, 3.5f * s, fillPaint)
                strokePaint.color = primary
                strokePaint.strokeWidth = 7f * s
                canvas.drawLine(-18f * s, 10f * s, (-18f + stride * 16f) * s, 36f * s, strokePaint)
                canvas.drawLine(14f * s, 10f * s, (14f - stride * 16f) * s, 36f * s, strokePaint)
            }

            BodySilhouette.GATE_GUARDIAN_001 -> {
                // Towering radiant flaming angel with 4 golden wings and colossal greatsword!
                val wingFlap = sin(engine.simTime * 5f) * 14f * s
                fillPaint.color = 0x99F97316.toInt()
                // Blazing wings
                tempPath.reset()
                tempPath.moveTo(0f, -30f * s)
                tempPath.lineTo(-78f * s, -82f * s + wingFlap)
                tempPath.lineTo(-42f * s, 10f * s)
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)
                tempPath.reset()
                tempPath.moveTo(0f, -30f * s)
                tempPath.lineTo(78f * s, -82f * s + wingFlap)
                tempPath.lineTo(42f * s, 10f * s)
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)
                // Radiant silhouette body
                fillPaint.color = primary
                canvas.drawOval(-24f * s, -55f * s, 24f * s, 45f * s, fillPaint)
                canvas.drawCircle(0f, -72f * s, 18f * s, fillPaint)
                // Colossal Flaming Greatsword
                strokePaint.color = accent
                strokePaint.strokeWidth = 10f * s
                val swordTipX = dir * (68f + swing * 40f) * s
                val swordTipY = (-48f + swing * 75f) * s
                canvas.drawLine(dir * 14f * s, -15f * s, swordTipX, swordTipY, strokePaint)
            }

            BodySilhouette.GOD_343 -> {
                // Hovering golden halo & radiant robed figure
                val bob = sin(engine.simTime * 4f) * 6f
                canvas.translate(0f, bob)
                strokePaint.color = primary
                strokePaint.strokeWidth = 4f * s
                canvas.drawOval(-20f * s, -62f * s, 20f * s, -52f * s, strokePaint) // Halo
                fillPaint.color = withAlpha(primary, 210)
                canvas.drawOval(-16f * s, -30f * s, 16f * s, 34f * s, fillPaint)
                fillPaint.color = accent
                canvas.drawCircle(0f, -40f * s, 12f * s, fillPaint)
            }

            BodySilhouette.BURNING_457 -> {
                // Roaring humanoid flame pillar
                val flicker = sin(engine.simTime * 22f) * 6f * s
                fillPaint.color = primary
                canvas.drawOval(-22f * s, -44f * s - flicker, 22f * s, 46f * s, fillPaint)
                fillPaint.color = accent
                canvas.drawOval(-12f * s, -30f * s + flicker * 0.5f, 12f * s, 30f * s, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(dir * 5f * s, -24f * s, 4f * s, fillPaint)
            }

            BodySilhouette.BEAR_1048 -> {
                // Compact teddy bear silhouette with round ears
                fillPaint.color = primary
                canvas.drawCircle(-9f * s, -28f * s, 6f * s, fillPaint)
                canvas.drawCircle(9f * s, -28f * s, 6f * s, fillPaint)
                canvas.drawCircle(0f, -18f * s, 12f * s, fillPaint)
                canvas.drawOval(-13f * s, -8f * s, 13f * s, 22f * s, fillPaint)
                fillPaint.color = accent
                canvas.drawCircle(0f, 7f * s, 6f * s, fillPaint)
                fillPaint.color = 0xFF000000.toInt()
                canvas.drawCircle(dir * 5f * s, -20f * s, 2.5f * s, fillPaint)
            }

            else -> {
                // Articulated humanoid chassis for MTF Fox, Nu-7 Juggernaut, Chaos Raider, Able 076-2, 106, 035, 049-2, D-Class
                val torsoHalfH = e.def.colliderHalfSegment * 0.55f * s
                val legLen = e.def.colliderHalfSegment * 0.95f * s
                strokePaint.color = primary
                strokePaint.strokeWidth = (if (e.def.silhouette == BodySilhouette.MTF_JUGGERNAUT) 11f else 7.5f) * s

                // Articulated stride legs
                canvas.drawLine(-5f * s, torsoHalfH, (-5f - stride * 15f) * s, torsoHalfH + legLen, strokePaint)
                canvas.drawLine(5f * s, torsoHalfH, (5f + stride * 15f) * s, torsoHalfH + legLen, strokePaint)

                // Armored torso
                fillPaint.color = primary
                val halfW = e.def.colliderRadius * 0.78f * s
                tempRect.set(-halfW, -torsoHalfH, halfW, torsoHalfH + 4f * s)
                canvas.drawRoundRect(tempRect, 8f * s, 8f * s, fillPaint)

                // Head / Helmet / Mask
                val headY = -torsoHalfH - 13f * s
                fillPaint.color = when (e.def.silhouette) {
                    BodySilhouette.MASK_035 -> 0xFFF8FAFC.toInt()
                    BodySilhouette.OLD_MAN_106 -> 0xFF0F172A.toInt()
                    else -> primary
                }
                canvas.drawCircle(0f, headY, 12f * s, fillPaint)

                // Visor / Glowing Eyes
                fillPaint.color = accent
                if (e.def.silhouette == BodySilhouette.MTF_FOX || e.def.silhouette == BodySilhouette.MTF_JUGGERNAUT || e.def.silhouette == BodySilhouette.CHAOS_RAIDER) {
                    canvas.drawRect(dir * 2f * s, headY - 4f * s, dir * 13f * s, headY + 2f * s, fillPaint)
                    // Tactical Rifle / Minigun barrel
                    strokePaint.color = 0xFFCBD5E1.toInt()
                    strokePaint.strokeWidth = (if (e.def.silhouette == BodySilhouette.MTF_JUGGERNAUT) 7f else 4.5f) * s
                    canvas.drawLine(0f, -4f * s, dir * 32f * s, -4f * s, strokePaint)
                } else if (e.def.silhouette == BodySilhouette.ABLE_076) {
                    // Obsidian blade
                    strokePaint.color = accent
                    strokePaint.strokeWidth = 6f * s
                    canvas.drawLine(dir * 8f * s, -4f * s, dir * (38f + swing * 20f) * s, (-24f + swing * 32f) * s, strokePaint)
                    canvas.drawCircle(dir * 5f * s, headY - 2f * s, 3f * s, fillPaint)
                } else {
                    canvas.drawCircle(dir * 5f * s, headY - 2f * s, 3.2f * s, fillPaint)
                    // Melee swinging arm
                    strokePaint.color = primary
                    strokePaint.strokeWidth = 6f * s
                    canvas.drawLine(0f, -6f * s, dir * (22f + swing * 16f) * s, (-4f - swing * 8f) * s, strokePaint)
                }
            }
        }

        // Status visual rings (burn/acid/stun/charm)
        if (e.alive) {
            if (e.burnTimer > 0f) {
                strokePaint.color = 0xCCF97316.toInt()
                strokePaint.strokeWidth = 3f
                canvas.drawCircle(0f, 0f, e.body.collider.boundingRadius + 4f, strokePaint)
            }
            if (e.acidTimer > 0f) {
                strokePaint.color = 0xCC84CC16.toInt()
                strokePaint.strokeWidth = 3f
                canvas.drawCircle(0f, 0f, e.body.collider.boundingRadius + 7f, strokePaint)
            }
            if (e.charmedTimer > 0f) {
                strokePaint.color = 0xCCA855F7.toInt()
                strokePaint.strokeWidth = 4f
                canvas.drawCircle(0f, -e.body.collider.boundingRadius, 12f, strokePaint)
            }
        }

        canvas.restore()

        // Overhead compact HP bar + Team dot + SCP code (visible when zoom >= 0.36)
        if (e.alive && engine.camera.zoom >= 0.34f) {
            val barW = (46f * s).coerceIn(36f, 88f)
            val bx = pos.x - barW * 0.5f
            val by = box.minY - 18f

            // Team color badge dot
            fillPaint.color = e.effectiveTeam().colorInt
            canvas.drawCircle(bx - 7f, by + 3f, 4.5f, fillPaint)

            // HP Bar
            fillPaint.color = 0xBB090D16.toInt()
            canvas.drawRect(bx, by, bx + barW, by + 6f, fillPaint)
            val ratio = (e.hp / e.maxHp).coerceIn(0f, 1f)
            fillPaint.color = when {
                ratio > 0.55f -> 0xFF22C55E.toInt()
                ratio > 0.25f -> 0xFFF59E0B.toInt()
                else -> 0xFFEF4444.toInt()
            }
            canvas.drawRect(bx, by, bx + barW * ratio, by + 6f, fillPaint)

            if (engine.camera.zoom >= 0.52f || isSelected) {
                textPaint.color = if (isSelected) 0xFF38BDF8.toInt() else 0xFFE2E8F0.toInt()
                textPaint.textSize = 15f
                canvas.drawText(e.def.code, pos.x, by - 5f, textPaint)
            }
        }
    }

    private fun drawVfx(canvas: Canvas, engine: SandboxWorldEngine, visible: Aabb2D) {
        val vfx = engine.vfx

        // Projectiles
        for (i in vfx.projectiles.indices) {
            val p = vfx.projectiles[i]
            if (!p.alive) continue
            strokePaint.color = p.colorInt
            strokePaint.strokeWidth = p.radius * 1.1f
            canvas.drawLine(p.prevPosition.x, p.prevPosition.y, p.position.x, p.position.y, strokePaint)
            fillPaint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(p.position.x, p.position.y, p.radius * 0.65f, fillPaint)
        }

        // Beams & Lightning arcs
        for (i in vfx.beams.indices) {
            val b = vfx.beams[i]
            val a = ((b.life / b.maxLife).coerceIn(0f, 1f) * 255).toInt()
            strokePaint.color = withAlpha(b.colorInt, a)
            strokePaint.strokeWidth = b.thickness
            if (b.jagged) {
                drawJaggedLine(canvas, b.start, b.end, b.life * 60f)
            } else {
                canvas.drawLine(b.start.x, b.start.y, b.end.x, b.end.y, strokePaint)
            }
        }

        // Expanding shockwaves
        for (i in vfx.shockwaves.indices) {
            val s = vfx.shockwaves[i]
            val a = ((s.life / s.maxLife).coerceIn(0f, 1f) * 210).toInt()
            strokePaint.color = withAlpha(s.colorInt, a)
            strokePaint.strokeWidth = s.strokeWidth
            canvas.drawCircle(s.position.x, s.position.y, s.radius, strokePaint)
        }

        // Particles
        for (i in vfx.particles.indices) {
            val p = vfx.particles[i]
            if (!visible.contains(p.position)) continue
            val a = ((p.life / p.maxLife).coerceIn(0f, 1f) * 255).toInt()
            fillPaint.color = withAlpha(p.colorInt, a)
            canvas.drawCircle(p.position.x, p.position.y, p.size, fillPaint)
        }

        // Floating combat & status callouts
        textPaint.textSize = 18f
        for (i in vfx.callouts.indices) {
            val c = vfx.callouts[i]
            if (!visible.contains(c.position)) continue
            val a = ((c.life / c.maxLife).coerceIn(0f, 1f) * 255).toInt()
            textPaint.color = withAlpha(c.colorInt, a)
            canvas.drawText(c.text, c.position.x, c.position.y, textPaint)
        }
    }

    private fun drawBlackoutLayer(canvas: Canvas, engine: SandboxWorldEngine, visible: Aabb2D) {
        fillPaint.color = 0xAA020408.toInt()
        canvas.drawRect(visible.minX, visible.minY, visible.maxX, visible.maxY, fillPaint)
        // Glowing SCP eyes & tactical flashlight cones punch through blackout darkness!
        for (e in engine.entities) {
            if (!e.alive || !e.body.aabb.intersects(visible)) continue
            if (e.def.id == "mtf_fox" || e.def.id == "mtf_jug") {
                fillPaint.color = 0x337DD3FC
                tempPath.reset()
                tempPath.moveTo(e.body.position.x, e.body.position.y - 10f)
                tempPath.lineTo(e.body.position.x + e.facingDir * 320f, e.body.position.y - 80f)
                tempPath.lineTo(e.body.position.x + e.facingDir * 320f, e.body.position.y + 70f)
                tempPath.close()
                canvas.drawPath(tempPath, fillPaint)
            } else {
                fillPaint.color = e.def.accentColor
                canvas.drawCircle(e.body.position.x + e.facingDir * 6f, e.body.position.y - 26f * e.scale, 4.5f, fillPaint)
            }
        }
    }

    private fun drawDebugOverlay(canvas: Canvas, engine: SandboxWorldEngine, visible: Aabb2D) {
        // Colliders
        strokePaint.strokeWidth = 2f
        for (b in engine.physics.bodies) {
            if (!b.active || !b.aabb.intersects(visible)) continue
            strokePaint.color = if (b.isStatic) 0x8838BDF8.toInt() else 0xAA22C55E.toInt()
            val a = b.aabb
            canvas.drawRect(a.minX, a.minY, a.maxX, a.maxY, strokePaint)
            // Velocity vector
            if (!b.isStatic && b.velocity.lengthSq() > 100f) {
                strokePaint.color = 0xFFF59E0B.toInt()
                canvas.drawLine(
                    b.position.x, b.position.y,
                    b.position.x + b.velocity.x * 0.2f, b.position.y + b.velocity.y * 0.2f,
                    strokePaint
                )
            }
        }
        // Trigger bounds
        dashPaint.color = 0xFFEC4899.toInt()
        dashPaint.strokeWidth = 2.5f
        for (t in engine.physics.triggers) {
            if (!t.active) continue
            val a = t.aabb
            canvas.drawRect(a.minX, a.minY, a.maxX, a.maxY, dashPaint)
        }
        // AI State + BT Node badges & Target sightlines
        textPaint.textSize = 13f
        for (e in engine.entities) {
            if (!e.alive || !e.body.aabb.intersects(visible)) continue
            textPaint.color = 0xFF38BDF8.toInt()
            canvas.drawText(
                "[${e.stateMachine.currentState.name}] ${e.activeBtNodeName}",
                e.body.position.x,
                e.body.aabb.minY - 32f,
                textPaint
            )
            val target = e.blackboard.target
            if (target != null) {
                strokePaint.color = if (e.blackboard.hasLosToTarget) 0x66EF4444 else 0x44F59E0B
                strokePaint.strokeWidth = 2f
                canvas.drawLine(e.body.position.x, e.body.position.y, target.body.position.x, target.body.position.y, strokePaint)
            }
        }
    }

    private fun drawPlacementGhost(canvas: Canvas, worldPos: Vec2, label: String, colorInt: Int) {
        fillPaint.color = withAlpha(colorInt, 65)
        canvas.drawCircle(worldPos.x, worldPos.y, 38f, fillPaint)
        dashPaint.color = colorInt
        dashPaint.strokeWidth = 3f
        canvas.drawCircle(worldPos.x, worldPos.y, 40f, dashPaint)
        textPaint.color = colorInt
        textPaint.textSize = 17f
        canvas.drawText(label, worldPos.x, worldPos.y - 48f, textPaint)
    }

    private fun drawMinimap(canvas: Canvas, engine: SandboxWorldEngine, screenW: Float, screenH: Float) {
        val mapW = min(210f, screenW * 0.20f)
        val mapH = mapW * (engine.physics.worldHeight / engine.physics.worldWidth)
        val marginRight = 16f
        val topY = 66f
        minimapRect.set(screenW - mapW - marginRight, topY, screenW - marginRight, topY + mapH)

        // Frame
        fillPaint.color = 0xCC0B111D.toInt()
        canvas.drawRoundRect(minimapRect, 10f, 10f, fillPaint)
        strokePaint.color = 0xFF334155.toInt()
        strokePaint.strokeWidth = 2f
        canvas.drawRoundRect(minimapRect, 10f, 10f, strokePaint)

        val sx = mapW / engine.physics.worldWidth
        val sy = mapH / engine.physics.worldHeight

        // Platforms
        fillPaint.color = 0xFF475569.toInt()
        for (blk in engine.terrainBlocks) {
            val a = blk.body.aabb
            canvas.drawRect(
                minimapRect.left + a.minX * sx,
                minimapRect.top + a.minY * sy,
                minimapRect.left + a.maxX * sx,
                minimapRect.top + a.maxY * sy,
                fillPaint
            )
        }

        // Entity dots colored by team
        for (e in engine.entities) {
            if (!e.alive) continue
            fillPaint.color = e.effectiveTeam().colorInt
            val mx = minimapRect.left + e.body.position.x * sx
            val my = minimapRect.top + e.body.position.y * sy
            canvas.drawCircle(mx, my, if (e.id == engine.selectedEntityId) 4.2f else 2.6f, fillPaint)
        }

        // Live Camera Viewport rectangle
        val vis = engine.camera.visibleWorldBounds()
        val vl = (minimapRect.left + vis.minX * sx).coerceIn(minimapRect.left, minimapRect.right)
        val vt = (minimapRect.top + vis.minY * sy).coerceIn(minimapRect.top, minimapRect.bottom)
        val vr = (minimapRect.left + vis.maxX * sx).coerceIn(minimapRect.left, minimapRect.right)
        val vb = (minimapRect.top + vis.maxY * sy).coerceIn(minimapRect.top, minimapRect.bottom)
        strokePaint.color = 0xFF38BDF8.toInt()
        strokePaint.strokeWidth = 2f
        canvas.drawRect(vl, vt, vr, vb, strokePaint)
    }

    private fun drawJaggedLine(canvas: Canvas, a: Vec2, b: Vec2, seed: Float) {
        val steps = 6
        var prev = a
        val perp = (b - a).normalized().perp()
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            val base = a.lerp(b, t)
            val jitter = if (i == steps) 0f else sin(seed + i * 3.7f) * 16f
            val pt = base + perp * jitter
            canvas.drawLine(prev.x, prev.y, pt.x, pt.y, strokePaint)
            prev = pt
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
}
