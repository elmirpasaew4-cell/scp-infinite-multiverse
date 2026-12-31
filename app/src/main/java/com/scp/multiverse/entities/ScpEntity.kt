package com.scp.multiverse.entities

import com.scp.multiverse.ai.AiBlackboard
import com.scp.multiverse.ai.AiStateMachine
import com.scp.multiverse.ai.BtNode
import com.scp.multiverse.physics.Collider2D
import com.scp.multiverse.physics.PhysicsMaterial2D
import com.scp.multiverse.physics.RigidBody2D
import com.scp.multiverse.physics.Vec2
import kotlin.math.max
import kotlin.math.min

/**
 * Live autonomous SCP / Human entity combining a RigidBody2D, procedural articulated rig state,
 * status effects, SCP-specific mechanics, AI State Machine, and Behaviour Tree.
 */
class ScpEntity(
    val id: Int,
    val def: ScpDefinition,
    val body: RigidBody2D,
    var team: TeamId = def.defaultTeam,
    var aiDirective: AiDirective = AiDirective.AUTO,
    var scale: Float = 1.0f
) {
    var maxHp: Float = def.maxHp
    var hp: Float = def.maxHp
    var damageMultiplier: Float = 1.0f
    var speedMultiplier: Float = 1.0f

    var alive: Boolean = true
    var facingDir: Int = 1 // +1 right, -1 left
    var kills: Int = 0
    var damageDealt: Float = 0f

    // Combat timers
    var attackCooldownTimer: Float = 0f
    var abilityCooldownTimer: Float = def.abilityCooldown * 0.35f
    var hitFlashTimer: Float = 0f
    var attackAnimTimer: Float = 0f
    var abilityAnimTimer: Float = 0f
    var deathTimer: Float = 0f

    // Status effects
    var stunTimer: Float = 0f
    var burnTimer: Float = 0f
    var acidTimer: Float = 0f
    var pacifiedTimer: Float = 0f
    var confusionTimer: Float = 0f
    var shieldHp: Float = 0f
    var charmedTeam: TeamId? = null
    var charmedTimer: Float = 0f

    // Unique SCP mechanics state
    var isObserved: Boolean = false // SCP-173 freeze flag
    var blinkTimer: Float = 2.5f // Periodically blinks for living sighted actors
    var isBlinking: Boolean = false
    var rageStage: Int = 0 // SCP-096: 0=docile, 1=agitating, 2=enraged
    var agitationTimer: Float = 0f
    val rageTargetIds: MutableSet<Int> = mutableSetOf()
    var adaptationBonus: Float = 0f // SCP-682 adaptive damage resistance up to 0.65
    var phaseWalkTimer: Float = 0f // SCP-106 wall phasing
    var growthBonus: Float = 0f // SCP-457 burning growth
    var homePosition: Vec2 = body.position

    // Procedural articulated rig state (driven by real physics velocity & combat actions)
    var stridePhase: Float = 0f
    var squishFactor: Float = 1f
    var aimAngle: Float = 0f
    var tailBodyIds: MutableList<Int> = mutableListOf()

    // AI components
    val stateMachine = AiStateMachine()
    val blackboard = AiBlackboard()
    var behaviorTree: BtNode? = null
    var activeBtNodeName: String = "Init"

    fun effectiveTeam(): TeamId = if (charmedTimer > 0f && charmedTeam != null) charmedTeam!! else team

    fun effectiveDamage(): Float = def.attackDamage * damageMultiplier * (1f + growthBonus * 0.4f)

    fun effectiveSpeed(): Float {
        var spd = def.moveSpeed * speedMultiplier
        if (rageStage == 2 && def.id == "scp_096") spd *= 1.65f
        if (confusionTimer > 0f) spd *= 0.65f
        if (acidTimer > 0f) spd *= 0.78f
        return spd
    }

    fun applyScale(newScale: Float) {
        val clamped = newScale.coerceIn(0.55f, 2.8f)
        scale = clamped
        val newCol = Collider2D.Capsule(
            radius = (def.colliderRadius * clamped).coerceIn(8f, 150f),
            halfSegment = (def.colliderHalfSegment * clamped).coerceIn(6f, 200f)
        )
        body.collider = newCol
        body.setMass(def.baseMass * clamped * clamped)
    }

    fun applyMaterial(mat: PhysicsMaterial2D) {
        body.material = mat
        body.recomputeMassProperties()
    }

    fun takeDamage(rawDamage: Float, attacker: ScpEntity? = null, isHazard: Boolean = false): Float {
        if (!alive || rawDamage <= 0f) return 0f
        var dmg = rawDamage

        // SCP-682 Adaptive Resistance
        if (def.id == "scp_682") {
            dmg *= (1f - adaptationBonus)
            adaptationBonus = min(0.62f, adaptationBonus + 0.035f)
        }
        // MTF Juggernaut armor mitigation
        if (def.id == "mtf_jug") {
            dmg *= 0.72f
        }
        // Shield absorption (SCP-343 / buffs)
        if (shieldHp > 0f) {
            val absorbed = min(shieldHp, dmg)
            shieldHp -= absorbed
            dmg -= absorbed
        }

        if (dmg > 0f) {
            hp = max(0f, hp - dmg)
            hitFlashTimer = 0.16f
            attacker?.let {
                it.damageDealt += dmg
                // Taking damage from someone while SCP-096 triggers rage!
                if (def.id == "scp_096" && rageStage == 0) {
                    rageTargetIds.add(it.id)
                    rageStage = 1
                    agitationTimer = 2.6f
                }
            }
            if (hp <= 0f) {
                alive = false
                deathTimer = 0f
                body.fixedRotation = false
                body.angularVelocity += (if (facingDir > 0) -5.5f else 5.5f)
                attacker?.kills = (attacker?.kills ?: 0) + 1
            }
        }
        return dmg
    }

    fun heal(amount: Float) {
        if (!alive || amount <= 0f) return
        hp = min(maxHp, hp + amount)
    }

    fun tickTimers(dt: Float) {
        if (!alive) {
            deathTimer += dt
            return
        }
        if (attackCooldownTimer > 0f) attackCooldownTimer = max(0f, attackCooldownTimer - dt)
        if (abilityCooldownTimer > 0f) abilityCooldownTimer = max(0f, abilityCooldownTimer - dt)
        if (hitFlashTimer > 0f) hitFlashTimer = max(0f, hitFlashTimer - dt)
        if (attackAnimTimer > 0f) attackAnimTimer = max(0f, attackAnimTimer - dt)
        if (abilityAnimTimer > 0f) abilityAnimTimer = max(0f, abilityAnimTimer - dt)
        if (stunTimer > 0f) stunTimer = max(0f, stunTimer - dt)
        if (pacifiedTimer > 0f) pacifiedTimer = max(0f, pacifiedTimer - dt)
        if (confusionTimer > 0f) confusionTimer = max(0f, confusionTimer - dt)
        if (charmedTimer > 0f) {
            charmedTimer = max(0f, charmedTimer - dt)
            if (charmedTimer <= 0f) charmedTeam = null
        }

        // Phasing timer for SCP-106
        if (phaseWalkTimer > 0f) {
            phaseWalkTimer = max(0f, phaseWalkTimer - dt)
            body.isPhasing = phaseWalkTimer > 0f
        } else {
            body.isPhasing = false
        }

        // Burn & Acid DoTs
        if (burnTimer > 0f) {
            burnTimer = max(0f, burnTimer - dt)
            takeDamage(22f * dt, isHazard = true)
        }
        if (acidTimer > 0f) {
            acidTimer = max(0f, acidTimer - dt)
            takeDamage(28f * dt, isHazard = true)
        }

        // Passive SCP-682 regeneration
        if (def.id == "scp_682" && hp < maxHp) {
            heal(26f * dt)
        }

        // Natural blink cycle for living eyes (enables SCP-173 windows!)
        if (def.hasEyes) {
            blinkTimer -= dt
            if (blinkTimer <= 0f) {
                isBlinking = !isBlinking
                blinkTimer = if (isBlinking) 0.34f else (2.6f + (id % 5) * 0.35f)
            }
        }

        // Procedural stride driven by true rigidbody horizontal speed
        val horizSpeed = kotlin.math.abs(body.velocity.x)
        if (body.grounded && horizSpeed > 18f) {
            stridePhase += (horizSpeed / 44f) * dt
        } else {
            stridePhase += dt * 1.4f
        }
        // Springy squish recovery for SCP-999 & jumps
        squishFactor += (1f - squishFactor) * (dt * 9f).coerceAtMost(1f)
    }
}

/**
 * Interactive destructible / movable facility prop linked to a RigidBody2D (and optional TriggerZone2D / Joint).
 */
class WorldProp(
    val id: Int,
    val kind: PropKind,
    val body: RigidBody2D,
    var hp: Float = kind.maxHp,
    val maxHp: Float = kind.maxHp,
    val triggerId: Int = -1
) {
    var alive: Boolean = true
    var hitFlashTimer: Float = 0f

    fun takeDamage(amount: Float): Boolean {
        if (!alive || maxHp >= 9000f) return false
        hp = max(0f, hp - amount)
        hitFlashTimer = 0.14f
        if (hp <= 0f) {
            alive = false
            return true
        }
        return false
    }
}
