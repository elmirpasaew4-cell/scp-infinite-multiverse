package com.scp.multiverse.ai

import com.scp.multiverse.entities.ScpEntity
import com.scp.multiverse.entities.WorldProp
import com.scp.multiverse.physics.Vec2

/**
 * Explicit Finite State Machine states visible in the Inspector and Debug HUD.
 */
enum class AiState(val displayName: String) {
    IDLE("Ожидание"),
    PATROL("Патруль"),
    PURSUE("Преследование"),
    FLANK_KITE("Такт. дистанция"),
    ATTACK_MELEE("Ближний бой"),
    ATTACK_RANGED("Огонь на поражение"),
    CAST_ABILITY("Способность"),
    OBSERVED_FROZEN("Застыл (под взглядом)"),
    AGITATING("Приступ ярости"),
    ENRAGED_CHARGE("Яростная охота"),
    BREACH_DOOR("Взлом преграды"),
    HEAL_ALLY("Лечение союзника"),
    FLEE("Бегство"),
    STUNNED("Оглушён"),
    DEAD("Уничтожен")
}

class AiStateMachine {
    var currentState: AiState = AiState.IDLE
        private set
    var stateTime: Float = 0f
        private set

    fun transition(newState: AiState) {
        if (currentState != newState) {
            currentState = newState
            stateTime = 0f
        }
    }

    fun tick(dt: Float) {
        stateTime += dt
    }
}

/**
 * Shared perception memory evaluated each AI tick for a single SCP entity.
 */
class AiBlackboard {
    var target: ScpEntity? = null
    var targetDist: Float = Float.POSITIVE_INFINITY
    var hasLosToTarget: Boolean = false
    var woundedAlly: ScpEntity? = null
    var blockingDoor: WorldProp? = null
    var nearestEscapePos: Vec2? = null
    var patrolTarget: Vec2? = null
    var patrolWaitTimer: Float = 0f
    var observerCount: Int = 0
    var dangerSource: Vec2? = null
    var lastMoveDir: Int = 1
}

/**
 * Runtime context passed into Behaviour Tree nodes so actions execute on the world cleanly.
 */
interface AiWorldContext {
    val dt: Float
    val simTime: Float
    val isBlackoutActive: Boolean
    val worldWidth: Float
    val worldHeight: Float

    fun moveTowards(entity: ScpEntity, targetPos: Vec2, speedScale: Float = 1f)
    fun moveAwayFrom(entity: ScpEntity, threatPos: Vec2, speedScale: Float = 1f)
    fun performMeleeAttack(attacker: ScpEntity, victim: ScpEntity)
    fun performRangedAttack(attacker: ScpEntity, victim: ScpEntity)
    fun performDoorStrike(attacker: ScpEntity, door: WorldProp)
    fun castSignatureAbility(caster: ScpEntity, target: ScpEntity?)
    fun performBlinkTeleport(scp173: ScpEntity, target: ScpEntity)
    fun performHealHug(healer: ScpEntity, target: ScpEntity)
    fun hasLineOfSight(a: Vec2, b: Vec2, ignoreBodyA: Int, ignoreBodyB: Int): Boolean
}

enum class BtStatus {
    SUCCESS,
    FAILURE,
    RUNNING
}

/**
 * Composable Behaviour Tree node abstraction.
 */
interface BtNode {
    val nodeName: String
    fun tick(entity: ScpEntity, ctx: AiWorldContext): BtStatus
}

class Selector(
    override val nodeName: String,
    private val children: List<BtNode>
) : BtNode {
    override fun tick(entity: ScpEntity, ctx: AiWorldContext): BtStatus {
        for (i in children.indices) {
            val status = children[i].tick(entity, ctx)
            if (status != BtStatus.FAILURE) {
                return status
            }
        }
        return BtStatus.FAILURE
    }
}

class Sequence(
    override val nodeName: String,
    private val children: List<BtNode>
) : BtNode {
    override fun tick(entity: ScpEntity, ctx: AiWorldContext): BtStatus {
        for (i in children.indices) {
            val status = children[i].tick(entity, ctx)
            if (status != BtStatus.SUCCESS) {
                return status
            }
        }
        return BtStatus.SUCCESS
    }
}

class Inverter(
    override val nodeName: String,
    private val child: BtNode
) : BtNode {
    override fun tick(entity: ScpEntity, ctx: AiWorldContext): BtStatus =
        when (child.tick(entity, ctx)) {
            BtStatus.SUCCESS -> BtStatus.FAILURE
            BtStatus.FAILURE -> BtStatus.SUCCESS
            BtStatus.RUNNING -> BtStatus.RUNNING
        }
}

class ConditionNode(
    override val nodeName: String,
    private val predicate: (ScpEntity, AiWorldContext) -> Boolean
) : BtNode {
    override fun tick(entity: ScpEntity, ctx: AiWorldContext): BtStatus =
        if (predicate(entity, ctx)) BtStatus.SUCCESS else BtStatus.FAILURE
}

class ActionNode(
    override val nodeName: String,
    private val action: (ScpEntity, AiWorldContext) -> BtStatus
) : BtNode {
    override fun tick(entity: ScpEntity, ctx: AiWorldContext): BtStatus {
        val status = action(entity, ctx)
        if (status != BtStatus.FAILURE) {
            entity.activeBtNodeName = nodeName
        }
        return status
    }
}
