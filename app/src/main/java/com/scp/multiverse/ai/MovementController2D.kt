package com.scp.multiverse.ai

import com.scp.multiverse.entities.MovementProfile
import com.scp.multiverse.entities.ScpEntity
import com.scp.multiverse.physics.Vec2
import kotlin.math.abs
import kotlin.math.sign

/**
 * Custom physics-driven movement controllers per SCP locomotion profile.
 * Drives rigidbodies through forces and impulses so collisions, friction, knockback, and joints stay physical.
 */
object MovementController2D {

    fun driveTowards(
        entity: ScpEntity,
        destination: Vec2,
        dt: Float,
        speedScale: Float = 1f
    ) {
        val body = entity.body
        if (!entity.alive || entity.stunTimer > 0f || body.isStatic) return

        val delta = destination - body.position
        val dx = delta.x
        val dy = delta.y
        val dirX = if (abs(dx) > 10f) sign(dx) else 0f
        if (dirX != 0f) entity.facingDir = if (dirX > 0f) 1 else -1

        val maxSpeed = entity.effectiveSpeed() * speedScale

        when (entity.def.movementProfile) {
            MovementProfile.HOVER_ENTITY -> {
                // Smooth 2D omnidirectional hover with PID damping (SCP-343, SCP-001)
                body.gravityScale = 0.05f
                val desiredY = (destination.y - 60f).coerceIn(140f, 1950f)
                val targetVel = Vec2(
                    (dx * 2.2f).coerceIn(-maxSpeed, maxSpeed),
                    ((desiredY - body.position.y) * 2.4f).coerceIn(-maxSpeed * 0.85f, maxSpeed * 0.85f)
                )
                val steerForce = (targetVel - body.velocity) * (body.mass * 6.5f)
                body.applyForce(steerForce)
            }

            MovementProfile.GELATINOUS_BOUNCER -> {
                // Squishy joyful bounces for SCP-999 using real rubber restitution + jump hops
                body.gravityScale = 1.0f
                val desiredVx = dirX * maxSpeed
                val accel = if (body.grounded) 14f else 5.5f
                body.applyForce(Vec2((desiredVx - body.velocity.x) * body.mass * accel, 0f))
                if (body.grounded && (abs(dx) > 40f || dy < -45f || body.wallContactDir != 0)) {
                    val hopPower = entity.def.jumpImpulse * (if (dy < -80f) 1.15f else 0.72f)
                    body.applyImpulse(Vec2(dirX * body.mass * 120f, -hopPower * body.mass))
                    entity.squishFactor = 1.38f
                }
            }

            MovementProfile.QUADRUPED_POUNCER -> {
                // Heavy high-traction predator gait + leaping pounces (SCP-682, SCP-939)
                body.gravityScale = 1.05f
                val desiredVx = dirX * maxSpeed
                val accel = if (body.grounded) 16f else 4.5f
                body.applyForce(Vec2((desiredVx - body.velocity.x) * body.mass * accel, 0f))
                if (body.grounded && (dy < -70f || body.wallContactDir != 0 || (abs(dx) in 140f..260f && abs(dy) < 90f && entity.attackCooldownTimer <= 0.1f))) {
                    body.applyImpulse(Vec2(dirX * body.mass * 240f, -entity.def.jumpImpulse * body.mass))
                }
                if (dy > 130f && body.grounded) {
                    body.dropThroughTimer = 0.25f
                }
            }

            MovementProfile.BLINK_STATUE -> {
                // SCP-173 moves with rigid high-acceleration concrete glides only when unobserved
                body.gravityScale = 1.1f
                if (entity.isObserved) {
                    body.velocity = Vec2(body.velocity.x * 0.2f, body.velocity.y)
                    return
                }
                val desiredVx = dirX * maxSpeed
                body.applyForce(Vec2((desiredVx - body.velocity.x) * body.mass * 22f, 0f))
                if (body.grounded && (dy < -75f || body.wallContactDir != 0)) {
                    body.applyImpulse(Vec2(dirX * body.mass * 180f, -entity.def.jumpImpulse * body.mass))
                }
                if (dy > 130f && body.grounded) body.dropThroughTimer = 0.25f
            }

            MovementProfile.PHASE_STALKER -> {
                // SCP-106 stalks relentlessly, floating gently when phasing through obstacles
                body.gravityScale = if (body.isPhasing) 0.35f else 1.0f
                val desiredVx = dirX * maxSpeed
                body.applyForce(Vec2((desiredVx - body.velocity.x) * body.mass * 12f, 0f))
                if (body.isPhasing && abs(dy) > 35f) {
                    body.applyForce(Vec2(0f, sign(dy) * body.mass * 750f))
                } else if (body.grounded && (dy < -75f || body.wallContactDir != 0)) {
                    body.applyImpulse(Vec2(dirX * body.mass * 110f, -entity.def.jumpImpulse * body.mass))
                }
                if (dy > 130f && body.grounded) body.dropThroughTimer = 0.25f
            }

            MovementProfile.AGILE_WARRIOR -> {
                // High-velocity parkour locomotion (SCP-096, SCP-076-2)
                body.gravityScale = 1.0f
                val desiredVx = dirX * maxSpeed
                val accel = if (body.grounded) 18f else 7.5f
                body.applyForce(Vec2((desiredVx - body.velocity.x) * body.mass * accel, 0f))
                if (body.grounded && (dy < -65f || body.wallContactDir != 0)) {
                    body.applyImpulse(Vec2(dirX * body.mass * 190f, -entity.def.jumpImpulse * body.mass))
                } else if (!body.grounded && body.wallContactDir != 0 && body.velocity.y > -50f) {
                    // Wall-kick vault!
                    body.applyImpulse(Vec2(-body.wallContactDir * body.mass * 260f, -entity.def.jumpImpulse * 0.85f * body.mass))
                }
                if (dy > 130f && body.grounded) body.dropThroughTimer = 0.25f
            }

            MovementProfile.BIPEDAL_WALKER,
            MovementProfile.TACTICAL_SHOOTER -> {
                body.gravityScale = 1.0f
                val desiredVx = dirX * maxSpeed
                val accel = if (body.grounded) 13.5f else 4.8f
                body.applyForce(Vec2((desiredVx - body.velocity.x) * body.mass * accel, 0f))
                if (body.grounded && (dy < -75f || body.wallContactDir != 0)) {
                    body.applyImpulse(Vec2(dirX * body.mass * 110f, -entity.def.jumpImpulse * body.mass))
                }
                if (dy > 140f && body.grounded) body.dropThroughTimer = 0.25f
            }
        }
    }

    fun brake(entity: ScpEntity) {
        val body = entity.body
        if (!entity.alive || body.isStatic) return
        if (entity.def.movementProfile == MovementProfile.HOVER_ENTITY) {
            body.gravityScale = 0.05f
            body.applyForce(-body.velocity * (body.mass * 4.5f))
        } else if (body.grounded) {
            body.applyForce(Vec2(-body.velocity.x * body.mass * 10f, 0f))
        }
    }
}
