package com.scp.multiverse.physics

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class CollisionEvent(
    val bodyA: RigidBody2D,
    val bodyB: RigidBody2D,
    val normal: Vec2,
    val contactPoint: Vec2,
    val impactSpeed: Float
)

data class RaycastHit(
    val body: RigidBody2D,
    val point: Vec2,
    val normal: Vec2,
    val distance: Float
)

/**
 * Spatial hash broadphase keeping broadphase collision queries O(N) with 50-150+ active bodies.
 */
class SpatialHashGrid(private val cellSize: Float = 160f) {
    private val cells = HashMap<Long, MutableList<RigidBody2D>>(256)

    fun clear() {
        for (list in cells.values) list.clear()
    }

    private fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)

    fun insert(body: RigidBody2D) {
        val box = body.aabb
        val minCx = floor(box.minX / cellSize).toInt()
        val maxCx = floor(box.maxX / cellSize).toInt()
        val minCy = floor(box.minY / cellSize).toInt()
        val maxCy = floor(box.maxY / cellSize).toInt()
        for (cx in minCx..maxCx) {
            for (cy in minCy..maxCy) {
                val list = cells.getOrPut(key(cx, cy)) { ArrayList(8) }
                list.add(body)
            }
        }
    }

    fun query(aabb: Aabb2D, out: MutableList<RigidBody2D>, seenIds: MutableSet<Int>) {
        out.clear()
        seenIds.clear()
        val minCx = floor(aabb.minX / cellSize).toInt()
        val maxCx = floor(aabb.maxX / cellSize).toInt()
        val minCy = floor(aabb.minY / cellSize).toInt()
        val maxCy = floor(aabb.maxY / cellSize).toInt()
        for (cx in minCx..maxCx) {
            for (cy in minCy..maxCy) {
                val bucket = cells[key(cx, cy)] ?: continue
                for (i in bucket.indices) {
                    val b = bucket[i]
                    if (seenIds.add(b.id)) {
                        out.add(b)
                    }
                }
            }
        }
    }
}

/**
 * Full 2D rigidbody physics world with spatial hash broadphase, Circle/Box/Capsule narrowphase,
 * sequential impulse & Coulomb friction solver, joints, trigger zones, and raycasting.
 */
class PhysicsWorld2D(
    var worldWidth: Float = 6400f,
    var worldHeight: Float = 2200f,
    var gravity: Vec2 = Vec2(0f, 1180f)
) {
    val bodies: MutableList<RigidBody2D> = ArrayList(128)
    val joints: MutableList<Joint2D> = ArrayList(64)
    val triggers: MutableList<TriggerZone2D> = ArrayList(32)

    private var nextBodyId = 1
    private var nextJointId = 1
    private var nextTriggerId = 1

    private val grid = SpatialHashGrid(180f)
    private val queryBuf = ArrayList<RigidBody2D>(64)
    private val seenBuf = HashSet<Int>(64)
    private val manifolds = ArrayList<ContactManifold>(256)
    private val checkedPairs = HashSet<Long>(512)

    var collisionListener: ((CollisionEvent) -> Unit)? = null
    var triggerListener: TriggerListener? = null

    fun allocateBodyId(): Int = nextBodyId++
    fun allocateJointId(): Int = nextJointId++
    fun allocateTriggerId(): Int = nextTriggerId++

    fun addBody(body: RigidBody2D): RigidBody2D {
        bodies.add(body)
        return body
    }

    fun removeBody(body: RigidBody2D) {
        body.active = false
        bodies.remove(body)
        joints.removeAll { it.bodyA.id == body.id || it.bodyB.id == body.id }
        for (t in triggers) t.overlappingBodyIds.remove(body.id)
    }

    fun addJoint(joint: Joint2D): Joint2D {
        joints.add(joint)
        return joint
    }

    fun addTrigger(trigger: TriggerZone2D): TriggerZone2D {
        triggers.add(trigger)
        return trigger
    }

    fun clearAll() {
        bodies.clear()
        joints.clear()
        triggers.clear()
        manifolds.clear()
        grid.clear()
    }

    /**
     * Advances physics by one fixed timestep [dt] (typically 1/60s).
     */
    fun step(dt: Float) {
        if (dt <= 0f) return

        // 1. Integrate forces & velocities
        for (i in bodies.indices) {
            val b = bodies[i]
            if (!b.active) continue
            b.prevPosition = b.position
            b.grounded = false
            b.wallContactDir = 0
            b.lastImpactSpeed = 0f
            if (b.dropThroughTimer > 0f) b.dropThroughTimer = max(0f, b.dropThroughTimer - dt)

            if (b.isStatic || b.isKinematic) {
                if (b.isKinematic) {
                    b.position = b.position + b.velocity * dt
                    b.angle += b.angularVelocity * dt
                }
                b.clearAccumulators()
                continue
            }

            val accel = gravity * b.gravityScale + b.force * b.invMass
            b.velocity = b.velocity + accel * dt

            // Exponential drag for numerical stability
            val linDamp = exp((-b.material.linearDrag * dt).toDouble()).toFloat()
            b.velocity = b.velocity * linDamp
            b.velocity = b.velocity.clampLength(2600f)

            if (!b.fixedRotation) {
                b.angularVelocity += b.torque * b.invInertia * dt
                val angDamp = exp((-b.material.angularDrag * dt).toDouble()).toFloat()
                b.angularVelocity *= angDamp
                b.angularVelocity = b.angularVelocity.coerceIn(-18f, 18f)
            }

            b.position = b.position + b.velocity * dt
            if (!b.fixedRotation) {
                b.angle += b.angularVelocity * dt
            }
            b.clearAccumulators()
        }

        // 2. Clamp inside outer world boundaries (prevents runaway escapes into infinity)
        enforceWorldBounds()

        // 3. Populate spatial hash & detect contacts
        grid.clear()
        for (i in bodies.indices) {
            val b = bodies[i]
            if (b.active) grid.insert(b)
        }

        manifolds.clear()
        checkedPairs.clear()

        for (i in bodies.indices) {
            val a = bodies[i]
            if (!a.active || a.isStatic) continue
            grid.query(a.aabb.expanded(4f), queryBuf, seenBuf)
            for (j in queryBuf.indices) {
                val b = queryBuf[j]
                if (a.id == b.id) continue
                val pairKey = if (a.id < b.id) {
                    (a.id.toLong() shl 32) or (b.id.toLong() and 0xffffffffL)
                } else {
                    (b.id.toLong() shl 32) or (a.id.toLong() and 0xffffffffL)
                }
                if (!checkedPairs.add(pairKey)) continue
                if (!a.canCollideWith(b)) continue

                val manifold = detectCollision(a, b) ?: continue
                manifolds.add(manifold)
            }
        }

        // 4. Solve joints (pre-contact & post-contact iterations for tight chains/hinges)
        joints.removeAll {
            it.tickLifeTime(dt)
            !it.active
        }
        repeat(3) {
            for (i in joints.indices) {
                val j = joints[i]
                if (j.active) j.solve(dt)
            }
        }

        // 5. Sequential impulse resolution + positional correction
        repeat(5) { iter ->
            for (i in manifolds.indices) {
                resolveManifold(manifolds[i], emitEvents = (iter == 0))
            }
        }

        // Post-contact joint enforcement so anchored chains don't sag through floors
        repeat(2) {
            for (i in joints.indices) {
                val j = joints[i]
                if (j.active) j.solve(dt)
            }
        }

        // 6. Trigger zone enter / stay / exit evaluation
        stepTriggers(dt)
    }

    private fun enforceWorldBounds() {
        val margin = 32f
        for (i in bodies.indices) {
            val b = bodies[i]
            if (!b.active || b.isStatic || b.isKinematic) continue
            val box = b.aabb
            val halfW = box.width * 0.5f
            val halfH = box.height * 0.5f
            var px = b.position.x
            var py = b.position.y
            var vx = b.velocity.x
            var vy = b.velocity.y
            val rest = b.material.restitution * 0.5f

            if (px - halfW < margin) {
                px = margin + halfW
                if (vx < 0f) vx = -vx * rest
                b.wallContactDir = -1
            } else if (px + halfW > worldWidth - margin) {
                px = worldWidth - margin - halfW
                if (vx > 0f) vx = -vx * rest
                b.wallContactDir = 1
            }
            if (py - halfH < margin) {
                py = margin + halfH
                if (vy < 0f) vy = -vy * rest
            } else if (py + halfH > worldHeight - margin) {
                py = worldHeight - margin - halfH
                if (vy > 0f) {
                    b.lastImpactSpeed = max(b.lastImpactSpeed, vy)
                    vy = if (vy > 140f) -vy * rest else 0f
                }
                b.grounded = true
                b.groundNormal = Vec2.UP
            }
            b.position = Vec2(px, py)
            b.velocity = Vec2(vx, vy)
        }
    }

    private fun stepTriggers(dt: Float) {
        triggers.removeAll {
            it.stepTimer(dt)
            !it.active
        }
        val listener = triggerListener
        for (i in triggers.indices) {
            val trig = triggers[i]
            if (!trig.active) continue
            val tBox = trig.aabb
            grid.query(tBox, queryBuf, seenBuf)

            val currentlyInside = HashSet<Int>(queryBuf.size)
            for (j in queryBuf.indices) {
                val b = queryBuf[j]
                if (!b.active || b.isStatic) continue
                if (tBox.intersects(b.aabb)) {
                    currentlyInside.add(b.id)
                    if (trig.overlappingBodyIds.add(b.id)) {
                        listener?.onTriggerEnter(trig, b)
                    }
                    listener?.onTriggerStay(trig, b, dt)
                }
            }
            val iter = trig.overlappingBodyIds.iterator()
            while (iter.hasNext()) {
                val id = iter.next()
                if (id !in currentlyInside) {
                    iter.remove()
                    val exitedBody = bodies.firstOrNull { it.id == id }
                    if (exitedBody != null) {
                        listener?.onTriggerExit(trig, exitedBody)
                    }
                }
            }
        }
    }

    private fun detectCollision(a: RigidBody2D, b: RigidBody2D): ContactManifold? {
        if (!a.aabb.intersects(b.aabb)) return null

        // One-way platform check: only collide when dynamic body is falling onto top surface
        if (b.isOneWayPlatform && !a.isStatic) {
            if (a.dropThroughTimer > 0f || a.velocity.y < -15f) return null
            val aPrevBottom = a.collider.computeAabb(a.prevPosition).maxY
            val bTop = b.aabb.minY
            if (aPrevBottom > bTop + 14f) return null
        } else if (a.isOneWayPlatform && !b.isStatic) {
            if (b.dropThroughTimer > 0f || b.velocity.y < -15f) return null
            val bPrevBottom = b.collider.computeAabb(b.prevPosition).maxY
            val aTop = a.aabb.minY
            if (bPrevBottom > aTop + 14f) return null
        }

        val colA = a.collider
        val colB = b.collider

        return when {
            colA is Collider2D.Circle && colB is Collider2D.Circle ->
                circleVsCircle(a, colA, b, colB)
            colA is Collider2D.Box && colB is Collider2D.Box ->
                boxVsBox(a, colA, b, colB)
            colA is Collider2D.Circle && colB is Collider2D.Box ->
                circleVsBox(a, colA, b, colB)
            colA is Collider2D.Box && colB is Collider2D.Circle ->
                circleVsBox(b, colB, a, colA)?.flipped()
            colA is Collider2D.Capsule && colB is Collider2D.Box ->
                capsuleVsBox(a, colA, b, colB)
            colA is Collider2D.Box && colB is Collider2D.Capsule ->
                capsuleVsBox(b, colB, a, colA)?.flipped()
            colA is Collider2D.Capsule && colB is Collider2D.Circle ->
                capsuleVsCircle(a, colA, b, colB)
            colA is Collider2D.Circle && colB is Collider2D.Capsule ->
                capsuleVsCircle(b, colB, a, colA)?.flipped()
            colA is Collider2D.Capsule && colB is Collider2D.Capsule ->
                capsuleVsCapsule(a, colA, b, colB)
            else -> null
        }
    }

    private fun ContactManifold.flipped() =
        ContactManifold(bodyB, bodyA, -normal, penetration, contactPoint)

    private fun circleVsCircle(
        a: RigidBody2D, ca: Collider2D.Circle,
        b: RigidBody2D, cb: Collider2D.Circle
    ): ContactManifold? {
        val delta = b.position - a.position
        val rSum = ca.radius + cb.radius
        val distSq = delta.lengthSq()
        if (distSq >= rSum * rSum) return null
        val dist = sqrt(distSq)
        val normal = if (dist > 1e-4f) delta / dist else Vec2(1f, 0f)
        val pen = rSum - dist
        val cp = a.position + normal * (ca.radius - pen * 0.5f)
        return ContactManifold(a, b, normal, pen, cp)
    }

    private fun boxVsBox(
        a: RigidBody2D, ba: Collider2D.Box,
        b: RigidBody2D, bb: Collider2D.Box
    ): ContactManifold? {
        val dx = b.position.x - a.position.x
        val px = (ba.halfWidth + bb.halfWidth) - abs(dx)
        if (px <= 0f) return null
        val dy = b.position.y - a.position.y
        val py = (ba.halfHeight + bb.halfHeight) - abs(dy)
        if (py <= 0f) return null

        return if (px < py) {
            val sx = if (dx < 0f) -1f else 1f
            ContactManifold(a, b, Vec2(sx, 0f), px, Vec2(a.position.x + sx * ba.halfWidth, b.position.y))
        } else {
            val sy = if (dy < 0f) -1f else 1f
            ContactManifold(a, b, Vec2(0f, sy), py, Vec2(b.position.x, a.position.y + sy * ba.halfHeight))
        }
    }

    private fun circleVsBox(
        a: RigidBody2D, ca: Collider2D.Circle,
        b: RigidBody2D, bb: Collider2D.Box
    ): ContactManifold? {
        val minX = b.position.x - bb.halfWidth
        val maxX = b.position.x + bb.halfWidth
        val minY = b.position.y - bb.halfHeight
        val maxY = b.position.y + bb.halfHeight

        val closestX = a.position.x.coerceIn(minX, maxX)
        val closestY = a.position.y.coerceIn(minY, maxY)
        val dx = closestX - a.position.x
        val dy = closestY - a.position.y
        val distSq = dx * dx + dy * dy

        if (distSq > ca.radius * ca.radius) return null

        return if (distSq > 1e-6f) {
            val dist = sqrt(distSq)
            val normal = Vec2(dx / dist, dy / dist)
            ContactManifold(a, b, normal, ca.radius - dist, Vec2(closestX, closestY))
        } else {
            // Center inside box: push along shallowest axis
            val penX = bb.halfWidth - abs(a.position.x - b.position.x)
            val penY = bb.halfHeight - abs(a.position.y - b.position.y)
            if (penX < penY) {
                val sx = if (a.position.x < b.position.x) 1f else -1f
                ContactManifold(a, b, Vec2(sx, 0f), penX + ca.radius, a.position)
            } else {
                val sy = if (a.position.y < b.position.y) 1f else -1f
                ContactManifold(a, b, Vec2(0f, sy), penY + ca.radius, a.position)
            }
        }
    }

    private fun capsuleVsBox(
        a: RigidBody2D, cap: Collider2D.Capsule,
        b: RigidBody2D, box: Collider2D.Box
    ): ContactManifold? {
        // Reduce vertical capsule vs AABB to closest point on capsule's vertical spine vs AABB
        val boxMinY = b.position.y - box.halfHeight
        val boxMaxY = b.position.y + box.halfHeight
        val capTop = a.position.y - cap.halfSegment
        val capBot = a.position.y + cap.halfSegment

        val spineY = when {
            boxMaxY < capTop -> capTop
            boxMinY > capBot -> capBot
            else -> b.position.y.coerceIn(capTop, capBot)
        }
        val spinePoint = Vec2(a.position.x, spineY)
        val closestX = spinePoint.x.coerceIn(b.position.x - box.halfWidth, b.position.x + box.halfWidth)
        val closestY = spinePoint.y.coerceIn(boxMinY, boxMaxY)

        val dx = closestX - spinePoint.x
        val dy = closestY - spinePoint.y
        val distSq = dx * dx + dy * dy
        if (distSq > cap.radius * cap.radius) return null

        return if (distSq > 1e-6f) {
            val dist = sqrt(distSq)
            val normal = Vec2(dx / dist, dy / dist)
            ContactManifold(a, b, normal, cap.radius - dist, Vec2(closestX, closestY))
        } else {
            val boxA = Collider2D.Box(cap.radius, cap.totalHalfHeight)
            boxVsBox(a, boxA, b, box)
        }
    }

    private fun capsuleVsCircle(
        a: RigidBody2D, cap: Collider2D.Capsule,
        b: RigidBody2D, cir: Collider2D.Circle
    ): ContactManifold? {
        val clampedY = b.position.y.coerceIn(a.position.y - cap.halfSegment, a.position.y + cap.halfSegment)
        val spinePoint = Vec2(a.position.x, clampedY)
        val delta = b.position - spinePoint
        val rSum = cap.radius + cir.radius
        val distSq = delta.lengthSq()
        if (distSq >= rSum * rSum) return null
        val dist = sqrt(distSq)
        val normal = if (dist > 1e-4f) delta / dist else Vec2(1f, 0f)
        val pen = rSum - dist
        return ContactManifold(a, b, normal, pen, spinePoint + normal * cap.radius)
    }

    private fun capsuleVsCapsule(
        a: RigidBody2D, capA: Collider2D.Capsule,
        b: RigidBody2D, capB: Collider2D.Capsule
    ): ContactManifold? {
        val aTop = a.position.y - capA.halfSegment
        val aBot = a.position.y + capA.halfSegment
        val bTop = b.position.y - capB.halfSegment
        val bBot = b.position.y + capB.halfSegment

        val yA: Float
        val yB: Float
        if (aBot < bTop) {
            yA = aBot
            yB = bTop
        } else if (bBot < aTop) {
            yA = aTop
            yB = bBot
        } else {
            val mid = (max(aTop, bTop) + min(aBot, bBot)) * 0.5f
            yA = mid
            yB = mid
        }

        val pA = Vec2(a.position.x, yA)
        val pB = Vec2(b.position.x, yB)
        val delta = pB - pA
        val rSum = capA.radius + capB.radius
        val distSq = delta.lengthSq()
        if (distSq >= rSum * rSum) return null

        val dist = sqrt(distSq)
        val normal = if (dist > 1e-4f) delta / dist else Vec2(if (a.id < b.id) 1f else -1f, 0f)
        val pen = rSum - dist
        return ContactManifold(a, b, normal, pen, pA + normal * capA.radius)
    }

    private fun resolveManifold(m: ContactManifold, emitEvents: Boolean) {
        val a = m.bodyA
        val b = m.bodyB
        val invMassSum = a.invMass + b.invMass
        if (invMassSum <= 0f) return

        // Track ground & wall contact state for movement controllers
        if (m.normal.y > 0.55f && !a.isStatic) {
            a.grounded = true
            a.groundNormal = -m.normal
        } else if (m.normal.y < -0.55f && !b.isStatic) {
            b.grounded = true
            b.groundNormal = m.normal
        }
        if (abs(m.normal.x) > 0.7f && (b.isStatic || b.layer == CollisionLayers.DOOR)) {
            a.wallContactDir = if (m.normal.x > 0f) 1 else -1
        }
        if (abs(m.normal.x) > 0.7f && (a.isStatic || a.layer == CollisionLayers.DOOR)) {
            b.wallContactDir = if (m.normal.x < 0f) 1 else -1
        }

        // Positional Baumgarte separation (prevents sinking/stack jitter)
        val slop = 0.45f
        val percent = 0.55f
        val correctionMag = max(m.penetration - slop, 0f) / invMassSum * percent
        val correction = m.normal * correctionMag
        if (a.invMass > 0f) a.position = a.position - correction * a.invMass
        if (b.invMass > 0f) b.position = b.position + correction * b.invMass

        // Relative velocity along normal
        val rv = b.velocity - a.velocity
        val velAlongNormal = rv.dot(m.normal)
        if (velAlongNormal > 0f) return

        val impactSpeed = -velAlongNormal
        if (emitEvents && impactSpeed > 110f) {
            a.lastImpactSpeed = max(a.lastImpactSpeed, impactSpeed)
            b.lastImpactSpeed = max(b.lastImpactSpeed, impactSpeed)
            collisionListener?.invoke(CollisionEvent(a, b, m.normal, m.contactPoint, impactSpeed))
        }

        val e = if (impactSpeed < 95f) 0f else PhysicsMaterial2D.combineRestitution(a.material, b.material)
        val j = -(1f + e) * velAlongNormal / invMassSum
        val impulse = m.normal * j

        a.applyImpulseAtPoint(-impulse, m.contactPoint)
        b.applyImpulseAtPoint(impulse, m.contactPoint)

        // Coulomb friction along tangent
        val rvAfter = b.velocity - a.velocity
        var tangent = rvAfter - m.normal * rvAfter.dot(m.normal)
        val tLen = tangent.length()
        if (tLen > 1e-4f) {
            tangent = tangent / tLen
            val jt = -rvAfter.dot(tangent) / invMassSum
            val muStatic = PhysicsMaterial2D.combineStaticFriction(a.material, b.material)
            val muDynamic = PhysicsMaterial2D.combineDynamicFriction(a.material, b.material)
            val frictionImpulse = if (abs(jt) < j * muStatic) {
                tangent * jt
            } else {
                tangent * (-j * muDynamic)
            }
            a.applyImpulse(-frictionImpulse)
            b.applyImpulse(frictionImpulse)
        }
    }

    /**
     * Exact raycast against world AABBs for line-of-sight (SCP-173, SCP-096, MTF aiming, AI navigation).
     */
    fun raycast(
        origin: Vec2,
        direction: Vec2,
        maxDistance: Float,
        layerMask: Int = CollisionLayers.SOLID_WORLD,
        ignoreBodyId: Int = -1
    ): RaycastHit? {
        val dir = direction.normalized()
        if (dir.lengthSq() < 0.5f) return null

        var bestT = maxDistance
        var bestBody: RigidBody2D? = null
        var bestNormal = Vec2.ZERO

        for (i in bodies.indices) {
            val b = bodies[i]
            if (!b.active || b.id == ignoreBodyId || b.isOneWayPlatform) continue
            if ((b.layer and layerMask) == 0) continue

            val box = b.aabb
            val hit = rayVsAabb(origin, dir, box, bestT) ?: continue
            if (hit.first < bestT) {
                bestT = hit.first
                bestBody = b
                bestNormal = hit.second
            }
        }

        val hitBody = bestBody ?: return null
        return RaycastHit(hitBody, origin + dir * bestT, bestNormal, bestT)
    }

    /**
     * Fast line-of-sight check between two points against solid walls and blast doors.
     */
    fun hasLineOfSight(from: Vec2, to: Vec2, ignoreA: Int = -1, ignoreB: Int = -1): Boolean {
        val delta = to - from
        val dist = delta.length()
        if (dist < 1f) return true
        val dir = delta / dist
        val mask = CollisionLayers.TERRAIN or CollisionLayers.DOOR
        for (i in bodies.indices) {
            val b = bodies[i]
            if (!b.active || b.isOneWayPlatform) continue
            if (b.id == ignoreA || b.id == ignoreB) continue
            if ((b.layer and mask) == 0) continue
            val hit = rayVsAabb(from, dir, b.aabb, dist)
            if (hit != null && hit.first < dist - 4f) return false
        }
        return true
    }

    private fun rayVsAabb(origin: Vec2, dir: Vec2, box: Aabb2D, maxDist: Float): Pair<Float, Vec2>? {
        var tMin = 0f
        var tMax = maxDist
        var normal = Vec2.ZERO

        if (abs(dir.x) < 1e-6f) {
            if (origin.x < box.minX || origin.x > box.maxX) return null
        } else {
            val invD = 1f / dir.x
            var t1 = (box.minX - origin.x) * invD
            var t2 = (box.maxX - origin.x) * invD
            var nx = -1f
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
                nx = 1f
            }
            if (t1 > tMin) {
                tMin = t1
                normal = Vec2(nx, 0f)
            }
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        if (abs(dir.y) < 1e-6f) {
            if (origin.y < box.minY || origin.y > box.maxY) return null
        } else {
            val invD = 1f / dir.y
            var t1 = (box.minY - origin.y) * invD
            var t2 = (box.maxY - origin.y) * invD
            var ny = -1f
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
                ny = 1f
            }
            if (t1 > tMin) {
                tMin = t1
                normal = Vec2(0f, ny)
            }
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        return if (tMin in 0f..maxDist) Pair(tMin, normal) else null
    }
}
