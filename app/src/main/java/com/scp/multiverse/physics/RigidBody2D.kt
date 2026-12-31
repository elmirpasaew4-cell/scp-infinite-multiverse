package com.scp.multiverse.physics

import kotlin.math.max

/**
 * 2D RigidBody supporting forces, impulses, angular dynamics, materials, phasing, and ground sensing.
 */
class RigidBody2D(
    val id: Int,
    var position: Vec2,
    var collider: Collider2D,
    var material: PhysicsMaterial2D = PhysicsMaterial2D.FLESH,
    var isStatic: Boolean = false,
    var isKinematic: Boolean = false,
    var fixedRotation: Boolean = true,
    var gravityScale: Float = 1.0f,
    var isOneWayPlatform: Boolean = false,
    var layer: Int = CollisionLayers.CHARACTER,
    var mask: Int = CollisionLayers.ALL,
    var customMass: Float? = null,
    var ownerEntityId: Int = -1,
    var ownerPropId: Int = -1
) {
    var prevPosition: Vec2 = position
    var velocity: Vec2 = Vec2.ZERO
    var force: Vec2 = Vec2.ZERO

    var angle: Float = 0f
    var angularVelocity: Float = 0f
    var torque: Float = 0f

    var mass: Float = 1f
        private set
    var invMass: Float = 1f
        private set
    var inertia: Float = 1f
        private set
    var invInertia: Float = 1f
        private set

    // Contact state refreshed every physics step
    var grounded: Boolean = false
    var groundNormal: Vec2 = Vec2.UP
    var wallContactDir: Int = 0 // -1 left wall, +1 right wall, 0 none
    var dropThroughTimer: Float = 0f
    var lastImpactSpeed: Float = 0f
    var active: Boolean = true

    /** When true (e.g. SCP-106 Phase Walk), body ignores doors and props while colliding with floors/bounds. */
    var isPhasing: Boolean = false

    val aabb: Aabb2D
        get() = collider.computeAabb(position)

    init {
        recomputeMassProperties()
    }

    fun recomputeMassProperties() {
        if (isStatic || isKinematic) {
            mass = 0f
            invMass = 0f
            inertia = 0f
            invInertia = 0f
        } else {
            val computed = customMass ?: max(0.4f, (collider.area() / 1200f) * material.density)
            mass = computed.coerceIn(0.25f, 5000f)
            invMass = 1f / mass
            if (fixedRotation) {
                inertia = 0f
                invInertia = 0f
            } else {
                inertia = max(50f, collider.computeInertia(mass))
                invInertia = 1f / inertia
            }
        }
    }

    fun setMass(newMass: Float) {
        customMass = newMass.coerceIn(0.25f, 5000f)
        recomputeMassProperties()
    }

    fun applyForce(f: Vec2) {
        if (invMass == 0f) return
        force = force + f
    }

    fun applyImpulse(impulse: Vec2) {
        if (invMass == 0f) return
        velocity = velocity + impulse * invMass
    }

    fun applyImpulseAtPoint(impulse: Vec2, worldPoint: Vec2) {
        if (invMass == 0f) return
        velocity = velocity + impulse * invMass
        if (!fixedRotation && invInertia > 0f) {
            val r = worldPoint - position
            angularVelocity += r.cross(impulse) * invInertia
        }
    }

    fun applyTorque(t: Float) {
        if (fixedRotation || invInertia == 0f) return
        torque += t
    }

    fun teleport(newPos: Vec2, zeroVelocity: Boolean = false) {
        prevPosition = newPos
        position = newPos
        if (zeroVelocity) {
            velocity = Vec2.ZERO
            angularVelocity = 0f
            force = Vec2.ZERO
            torque = 0f
        }
    }

    fun clearAccumulators() {
        force = Vec2.ZERO
        torque = 0f
    }

    fun canCollideWith(other: RigidBody2D): Boolean {
        if (!active || !other.active) return false
        if (isStatic && other.isStatic) return false
        val effMaskA = if (isPhasing) CollisionLayers.TERRAIN or CollisionLayers.CHARACTER else mask
        val effMaskB = if (other.isPhasing) CollisionLayers.TERRAIN or CollisionLayers.CHARACTER else other.mask
        return ((effMaskA and other.layer) != 0) && ((effMaskB and layer) != 0)
    }
}
