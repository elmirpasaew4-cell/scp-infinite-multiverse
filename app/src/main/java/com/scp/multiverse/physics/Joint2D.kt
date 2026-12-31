package com.scp.multiverse.physics

import kotlin.math.abs

/**
 * Constraint and Joint system supporting Distance, Spring, Revolute (Hinge), and Weld joints.
 * Used for articulated tentacles, hanging chains/pendulums, grabbing locks, and ragdoll collapse.
 */
sealed class Joint2D(
    val id: Int,
    val bodyA: RigidBody2D,
    val bodyB: RigidBody2D,
    val localAnchorA: Vec2 = Vec2.ZERO,
    val localAnchorB: Vec2 = Vec2.ZERO,
    val breakForce: Float = Float.POSITIVE_INFINITY
) {
    var active: Boolean = true
    var visualColor: Int = 0xFF94A3B8.toInt()
    var visualThickness: Float = 4f
    var lifeTime: Float = -1f // -1 = permanent

    fun worldAnchorA(): Vec2 = bodyA.position + localAnchorA.rotate(bodyA.angle)
    fun worldAnchorB(): Vec2 = bodyB.position + localAnchorB.rotate(bodyB.angle)

    abstract fun solve(dt: Float)

    fun tickLifeTime(dt: Float) {
        if (!active) return
        if (!bodyA.active || !bodyB.active) {
            active = false
            return
        }
        if (lifeTime > 0f) {
            lifeTime -= dt
            if (lifeTime <= 0f) active = false
        }
    }

    /**
     * Rigid distance constraint (exact length or rope max-length).
     * Ideal for hanging facility chains, wrecking balls, and rigid limb links.
     */
    class DistanceJoint(
        id: Int,
        bodyA: RigidBody2D,
        bodyB: RigidBody2D,
        val targetDistance: Float,
        localAnchorA: Vec2 = Vec2.ZERO,
        localAnchorB: Vec2 = Vec2.ZERO,
        val ropeOnly: Boolean = false,
        val stiffness: Float = 0.85f,
        breakForce: Float = Float.POSITIVE_INFINITY
    ) : Joint2D(id, bodyA, bodyB, localAnchorA, localAnchorB, breakForce) {
        override fun solve(dt: Float) {
            if (!active) return
            val pA = worldAnchorA()
            val pB = worldAnchorB()
            val delta = pB - pA
            val dist = delta.length()
            if (dist < 1e-4f) return
            if (ropeOnly && dist <= targetDistance) return

            val invMassSum = bodyA.invMass + bodyB.invMass
            if (invMassSum <= 0f) return

            val normal = delta / dist
            val error = dist - targetDistance

            // Break check
            val estForce = abs(error) / (dt.coerceAtLeast(1e-4f)) * (1f / invMassSum)
            if (estForce > breakForce) {
                active = false
                return
            }

            // Positional correction
            val correction = normal * (error * stiffness / invMassSum)
            if (bodyA.invMass > 0f) bodyA.position = bodyA.position + correction * bodyA.invMass
            if (bodyB.invMass > 0f) bodyB.position = bodyB.position - correction * bodyB.invMass

            // Velocity constraint along axis
            val relVel = bodyB.velocity - bodyA.velocity
            val velAlong = relVel.dot(normal)
            if (!ropeOnly || velAlong > 0f) {
                val j = -velAlong / invMassSum
                val impulse = normal * (j * 0.9f)
                bodyA.applyImpulseAtPoint(-impulse, pA)
                bodyB.applyImpulseAtPoint(impulse, pB)
            }
        }
    }

    /**
     * Hooke's law damped spring joint.
     * Ideal for tentacles, elastic slime/gelatin bodies, grappling tethers, and bouncy props.
     */
    class SpringJoint(
        id: Int,
        bodyA: RigidBody2D,
        bodyB: RigidBody2D,
        val restLength: Float,
        val springConstant: Float = 26f,
        val damping: Float = 4.5f,
        localAnchorA: Vec2 = Vec2.ZERO,
        localAnchorB: Vec2 = Vec2.ZERO,
        breakForce: Float = Float.POSITIVE_INFINITY
    ) : Joint2D(id, bodyA, bodyB, localAnchorA, localAnchorB, breakForce) {
        override fun solve(dt: Float) {
            if (!active) return
            val pA = worldAnchorA()
            val pB = worldAnchorB()
            val delta = pB - pA
            val dist = delta.length()
            if (dist < 1e-4f) return

            val normal = delta / dist
            val stretch = dist - restLength
            val relVel = (bodyB.velocity - bodyA.velocity).dot(normal)
            val forceMag = stretch * springConstant + relVel * damping

            if (abs(forceMag) > breakForce) {
                active = false
                return
            }

            val impulse = normal * (forceMag * dt)
            bodyA.applyImpulseAtPoint(impulse, pA)
            bodyB.applyImpulseAtPoint(-impulse, pB)
        }
    }

    /**
     * Pinned rotational hinge with optional angle limits and rotational motor.
     * Ideal for swinging doors, pendulums, and jointed ragdoll segments.
     */
    class RevoluteJoint(
        id: Int,
        bodyA: RigidBody2D,
        bodyB: RigidBody2D,
        localAnchorA: Vec2 = Vec2.ZERO,
        localAnchorB: Vec2 = Vec2.ZERO,
        val minAngle: Float = -Float.POSITIVE_INFINITY,
        val maxAngle: Float = Float.POSITIVE_INFINITY,
        val motorSpeed: Float = 0f,
        val motorTorque: Float = 0f,
        breakForce: Float = Float.POSITIVE_INFINITY
    ) : Joint2D(id, bodyA, bodyB, localAnchorA, localAnchorB, breakForce) {
        override fun solve(dt: Float) {
            if (!active) return
            val pA = worldAnchorA()
            val pB = worldAnchorB()
            val error = pB - pA
            val invMassSum = bodyA.invMass + bodyB.invMass
            if (invMassSum <= 0f) return

            val errLen = error.length()
            if (errLen / dt.coerceAtLeast(1e-4f) > breakForce) {
                active = false
                return
            }

            // Pin anchors tightly together
            val corr = error * (0.9f / invMassSum)
            if (bodyA.invMass > 0f) bodyA.position = bodyA.position + corr * bodyA.invMass
            if (bodyB.invMass > 0f) bodyB.position = bodyB.position - corr * bodyB.invMass

            val relVel = bodyB.velocity - bodyA.velocity
            val impulse = -relVel * (0.75f / invMassSum)
            bodyA.applyImpulseAtPoint(-impulse, pA)
            bodyB.applyImpulseAtPoint(impulse, pB)

            // Rotational motor & angle clamping
            if (!bodyB.fixedRotation) {
                if (motorTorque > 0f) {
                    val angErr = motorSpeed - (bodyB.angularVelocity - bodyA.angularVelocity)
                    val deltaW = (angErr * 0.4f).coerceIn(-motorTorque * dt, motorTorque * dt)
                    bodyB.angularVelocity += deltaW
                }
                val relAngle = bodyB.angle - bodyA.angle
                if (relAngle < minAngle) {
                    bodyB.angle = bodyA.angle + minAngle
                    if (bodyB.angularVelocity < 0f) bodyB.angularVelocity *= -0.2f
                } else if (relAngle > maxAngle) {
                    bodyB.angle = bodyA.angle + maxAngle
                    if (bodyB.angularVelocity > 0f) bodyB.angularVelocity *= -0.2f
                }
            }
        }
    }

    /**
     * Temporary rigid weld lock (e.g. SCP-049/106 grab hold or stuck blade/prop).
     */
    class WeldJoint(
        id: Int,
        bodyA: RigidBody2D,
        bodyB: RigidBody2D,
        val targetOffset: Vec2,
        breakForce: Float = Float.POSITIVE_INFINITY
    ) : Joint2D(id, bodyA, bodyB, Vec2.ZERO, Vec2.ZERO, breakForce) {
        override fun solve(dt: Float) {
            if (!active) return
            val invMassSum = bodyA.invMass + bodyB.invMass
            if (invMassSum <= 0f) return

            val desiredB = bodyA.position + targetOffset.rotate(bodyA.angle)
            val err = desiredB - bodyB.position
            if (err.length() / dt.coerceAtLeast(1e-4f) > breakForce) {
                active = false
                return
            }
            val corr = err * (0.85f / invMassSum)
            if (bodyA.invMass > 0f) bodyA.position = bodyA.position - corr * bodyA.invMass
            if (bodyB.invMass > 0f) bodyB.position = bodyB.position + corr * bodyB.invMass

            val avgVel = (bodyA.velocity * bodyA.mass + bodyB.velocity * bodyB.mass) /
                (bodyA.mass + bodyB.mass).coerceAtLeast(0.01f)
            if (bodyA.invMass > 0f) bodyA.velocity = bodyA.velocity.lerp(avgVel, 0.7f)
            if (bodyB.invMass > 0f) bodyB.velocity = bodyB.velocity.lerp(avgVel, 0.7f)
        }
    }
}
