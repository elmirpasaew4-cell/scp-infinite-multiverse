package com.scp.multiverse.ai

import com.scp.multiverse.entities.AiDirective
import com.scp.multiverse.entities.ScpEntity
import com.scp.multiverse.physics.Vec2
import kotlin.math.abs

/**
 * Constructs specialized Behaviour Trees for every SCP archetype so each anomaly behaves authentically
 * instead of acting like a generic melee sprite.
 */
object ScpBehaviorFactory {

    fun createTreeFor(entity: ScpEntity): BtNode {
        return when (entity.def.id) {
            "scp_173" -> buildScp173Tree()
            "scp_096" -> buildScp096Tree()
            "scp_999" -> buildScp999Tree()
            "d_class" -> buildDClassTree()
            else -> if (entity.def.isRanged) buildRangedTacticalTree() else buildPredatorCombatTree()
        }
    }

    private fun stunCheckNode(): BtNode = Sequence(
        "CheckStunned",
        listOf(
            ConditionNode("IsStunned") { e, _ -> e.stunTimer > 0f },
            ActionNode("WaitStun") { e, _ ->
                e.stateMachine.transition(AiState.STUNNED)
                BtStatus.RUNNING
            }
        )
    )

    private fun holdPositionNode(): BtNode = Sequence(
        "HoldOrder",
        listOf(
            ConditionNode("IsHoldDirective") { e, _ -> e.aiDirective == AiDirective.HOLD_POSITION },
            ActionNode("HoldAndEngageInRange") { e, ctx ->
                MovementController2D.brake(e)
                val t = e.blackboard.target
                if (t != null && e.blackboard.targetDist <= e.def.attackRange * e.scale) {
                    if (e.def.isRanged && e.blackboard.hasLosToTarget) {
                        e.stateMachine.transition(AiState.ATTACK_RANGED)
                        ctx.performRangedAttack(e, t)
                    } else if (!e.def.isRanged) {
                        e.stateMachine.transition(AiState.ATTACK_MELEE)
                        ctx.performMeleeAttack(e, t)
                    }
                } else {
                    e.stateMachine.transition(AiState.IDLE)
                }
                BtStatus.RUNNING
            }
        )
    )

    private fun fleeOrderNode(): BtNode = Sequence(
        "FleeOrder",
        listOf(
            ConditionNode("IsFleeDirective") { e, _ -> e.aiDirective == AiDirective.FLEE },
            ActionNode("RunFromThreat") { e, ctx ->
                val threat = e.blackboard.target?.body?.position ?: e.blackboard.dangerSource
                if (threat != null) {
                    e.stateMachine.transition(AiState.FLEE)
                    ctx.moveAwayFrom(e, threat, 1.15f)
                } else {
                    e.stateMachine.transition(AiState.IDLE)
                    MovementController2D.brake(e)
                }
                BtStatus.RUNNING
            }
        )
    )

    private fun breachBlockingDoorNode(): BtNode = Sequence(
        "BreachDoor",
        listOf(
            ConditionNode("HasBlockingDoor") { e, _ ->
                e.blackboard.blockingDoor != null && e.blackboard.target != null && e.def.id != "scp_106"
            },
            ActionNode("SmashDoor") { e, ctx ->
                val door = e.blackboard.blockingDoor ?: return@ActionNode BtStatus.FAILURE
                val dist = e.body.position.distanceTo(door.body.position)
                e.stateMachine.transition(AiState.BREACH_DOOR)
                if (dist > 82f * e.scale) {
                    ctx.moveTowards(e, door.body.position, 1.0f)
                } else {
                    ctx.performDoorStrike(e, door)
                }
                BtStatus.RUNNING
            }
        )
    )

    private fun patrolOrIdleNode(): BtNode = ActionNode("PatrolFacility") { e, ctx ->
        val bb = e.blackboard
        if (e.aiDirective == AiDirective.DEFEND_POST) {
            if (e.body.position.distanceTo(e.homePosition) > 90f) {
                e.stateMachine.transition(AiState.PATROL)
                ctx.moveTowards(e, e.homePosition, 0.75f)
            } else {
                e.stateMachine.transition(AiState.IDLE)
                MovementController2D.brake(e)
            }
            return@ActionNode BtStatus.RUNNING
        }
        if (bb.patrolWaitTimer > 0f) {
            bb.patrolWaitTimer -= ctx.dt
            e.stateMachine.transition(AiState.IDLE)
            MovementController2D.brake(e)
            return@ActionNode BtStatus.RUNNING
        }
        val dest = bb.patrolTarget
        if (dest == null || abs(dest.x - e.body.position.x) < 60f) {
            val offset = ((e.id * 293 + (ctx.simTime * 17).toInt()) % 700) - 350f
            val nextX = (e.body.position.x + offset).coerceIn(140f, ctx.worldWidth - 140f)
            bb.patrolTarget = Vec2(nextX, e.body.position.y)
            bb.patrolWaitTimer = 0.8f
            e.stateMachine.transition(AiState.IDLE)
        } else {
            e.stateMachine.transition(AiState.PATROL)
            ctx.moveTowards(e, dest, 0.52f)
        }
        BtStatus.RUNNING
    }

    /**
     * SCP-173: Freezes completely when directly observed by any non-blinking hostile;
     * teleports with lethal neck-snap kinetic impulse the instant eyes blink or lights cut!
     */
    private fun buildScp173Tree(): BtNode = Selector(
        "SCP-173 Root",
        listOf(
            stunCheckNode(),
            Sequence(
                "FreezeUnderObservation",
                listOf(
                    ConditionNode("IsObservedAndLit") { e, ctx -> e.isObserved && !ctx.isBlackoutActive },
                    ActionNode("StatueFreeze") { e, _ ->
                        e.stateMachine.transition(AiState.OBSERVED_FROZEN)
                        e.body.velocity = Vec2(e.body.velocity.x * 0.1f, e.body.velocity.y)
                        BtStatus.RUNNING
                    }
                )
            ),
            holdPositionNode(),
            breachBlockingDoorNode(),
            Sequence(
                "BlinkSnapAttack",
                listOf(
                    ConditionNode("CanBlinkSnap") { e, _ ->
                        val t = e.blackboard.target
                        t != null && e.abilityCooldownTimer <= 0f && e.blackboard.targetDist <= e.def.abilityRange
                    },
                    ActionNode("QuantumSnap") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        e.stateMachine.transition(AiState.CAST_ABILITY)
                        ctx.performBlinkTeleport(e, t)
                        BtStatus.SUCCESS
                    }
                )
            ),
            Sequence(
                "UnobservedKill",
                listOf(
                    ConditionNode("HasTarget") { e, _ -> e.blackboard.target != null },
                    ActionNode("SnapAndPursue") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        if (e.blackboard.targetDist <= e.def.attackRange * e.scale) {
                            e.stateMachine.transition(AiState.ATTACK_MELEE)
                            ctx.performMeleeAttack(e, t)
                        } else {
                            e.stateMachine.transition(AiState.PURSUE)
                            ctx.moveTowards(e, t.body.position, 1.3f)
                        }
                        BtStatus.RUNNING
                    }
                )
            ),
            patrolOrIdleNode()
        )
    )

    /**
     * SCP-096: Docile until looked at -> 2.6s Agitation Tremor -> Unstoppable Enraged Rampage.
     */
    private fun buildScp096Tree(): BtNode = Selector(
        "SCP-096 Root",
        listOf(
            stunCheckNode(),
            Sequence(
                "AgitationPhase",
                listOf(
                    ConditionNode("IsAgitating") { e, _ -> e.rageStage == 1 },
                    ActionNode("TrembleAndScream") { e, ctx ->
                        e.stateMachine.transition(AiState.AGITATING)
                        MovementController2D.brake(e)
                        e.agitationTimer -= ctx.dt
                        if (e.agitationTimer <= 0f) {
                            e.rageStage = 2
                        }
                        BtStatus.RUNNING
                    }
                )
            ),
            Sequence(
                "EnragedRampage",
                listOf(
                    ConditionNode("IsEnraged") { e, _ -> e.rageStage == 2 || e.aiDirective == AiDirective.BERSERK },
                    Selector(
                        "RageActions",
                        listOf(
                            breachBlockingDoorNode(),
                            Sequence(
                                "RageAbility",
                                listOf(
                                    ConditionNode("CanRageCharge") { e, _ ->
                                        e.blackboard.target != null &&
                                            e.abilityCooldownTimer <= 0f &&
                                            e.blackboard.targetDist in 110f..e.def.abilityRange
                                    },
                                    ActionNode("UnstoppableCharge") { e, ctx ->
                                        e.stateMachine.transition(AiState.CAST_ABILITY)
                                        ctx.castSignatureAbility(e, e.blackboard.target)
                                        BtStatus.SUCCESS
                                    }
                                )
                            ),
                            ActionNode("RelentlessHunt") { e, ctx ->
                                val t = e.blackboard.target
                                if (t == null) {
                                    e.rageStage = 0
                                    e.stateMachine.transition(AiState.IDLE)
                                    return@ActionNode BtStatus.FAILURE
                                }
                                if (e.blackboard.targetDist <= e.def.attackRange * e.scale) {
                                    e.stateMachine.transition(AiState.ATTACK_MELEE)
                                    ctx.performMeleeAttack(e, t)
                                } else {
                                    e.stateMachine.transition(AiState.ENRAGED_CHARGE)
                                    ctx.moveTowards(e, t.body.position, 1.35f)
                                }
                                BtStatus.RUNNING
                            }
                        )
                    )
                )
            ),
            ActionNode("DocileWeeping") { e, ctx ->
                // Check if any hostile looked at SCP-096's face
                if (e.blackboard.observerCount > 0 && e.pacifiedTimer <= 0f) {
                    e.rageStage = 1
                    e.agitationTimer = 2.6f
                    e.stateMachine.transition(AiState.AGITATING)
                    return@ActionNode BtStatus.RUNNING
                }
                patrolOrIdleNode().tick(e, ctx)
            }
        )
    )

    /**
     * SCP-999: Heals wounded allies first, then bounces playfully to hug & pacify hostile anomalies!
     */
    private fun buildScp999Tree(): BtNode = Selector(
        "SCP-999 Root",
        listOf(
            stunCheckNode(),
            holdPositionNode(),
            Sequence(
                "HealWoundedAlly",
                listOf(
                    ConditionNode("HasWoundedAlly") { e, _ -> e.blackboard.woundedAlly != null },
                    ActionNode("BounceToHeal") { e, ctx ->
                        val ally = e.blackboard.woundedAlly ?: return@ActionNode BtStatus.FAILURE
                        val dist = e.body.position.distanceTo(ally.body.position)
                        e.stateMachine.transition(AiState.HEAL_ALLY)
                        if (dist <= e.def.abilityRange * 0.7f) {
                            ctx.performHealHug(e, ally)
                        } else {
                            ctx.moveTowards(e, ally.body.position, 1.05f)
                        }
                        BtStatus.RUNNING
                    }
                )
            ),
            Sequence(
                "PacifyHostile",
                listOf(
                    ConditionNode("HasHostileToHug") { e, _ -> e.blackboard.target != null },
                    ActionNode("JoyfulTickleHug") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        if (e.blackboard.targetDist <= e.def.abilityRange * 0.65f && e.abilityCooldownTimer <= 0f) {
                            e.stateMachine.transition(AiState.CAST_ABILITY)
                            ctx.castSignatureAbility(e, t)
                        } else {
                            e.stateMachine.transition(AiState.PURSUE)
                            ctx.moveTowards(e, t.body.position, 1.0f)
                        }
                        BtStatus.RUNNING
                    }
                )
            ),
            patrolOrIdleNode()
        )
    )

    /**
     * D-Class Personnel: Flees from nearby monsters or sprints toward Escape Exit; defends only if ordered Berserk.
     */
    private fun buildDClassTree(): BtNode = Selector(
        "D-Class Root",
        listOf(
            stunCheckNode(),
            holdPositionNode(),
            Sequence(
                "SprintToEscapeExit",
                listOf(
                    ConditionNode("HasEscapeExit") { e, _ ->
                        e.blackboard.nearestEscapePos != null && e.aiDirective != AiDirective.BERSERK
                    },
                    ActionNode("EscapeFacility") { e, ctx ->
                        val exitPos = e.blackboard.nearestEscapePos ?: return@ActionNode BtStatus.FAILURE
                        e.stateMachine.transition(AiState.FLEE)
                        ctx.moveTowards(e, exitPos, 1.1f)
                        BtStatus.RUNNING
                    }
                )
            ),
            Sequence(
                "PanicFlee",
                listOf(
                    ConditionNode("ThreatNearby") { e, _ ->
                        e.aiDirective != AiDirective.BERSERK &&
                            e.blackboard.target != null &&
                            e.blackboard.targetDist < 420f
                    },
                    ActionNode("PanicRun") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        e.stateMachine.transition(AiState.FLEE)
                        if (e.abilityCooldownTimer <= 0f && e.blackboard.targetDist < 180f) {
                            ctx.castSignatureAbility(e, t)
                        }
                        ctx.moveAwayFrom(e, t.body.position, 1.18f)
                        BtStatus.RUNNING
                    }
                )
            ),
            Sequence(
                "DesperateFight",
                listOf(
                    ConditionNode("BerserkAttack") { e, _ ->
                        e.aiDirective == AiDirective.BERSERK && e.blackboard.target != null
                    },
                    ActionNode("ScrapAttack") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        if (e.blackboard.targetDist <= e.def.attackRange * e.scale) {
                            e.stateMachine.transition(AiState.ATTACK_MELEE)
                            ctx.performMeleeAttack(e, t)
                        } else {
                            e.stateMachine.transition(AiState.PURSUE)
                            ctx.moveTowards(e, t.body.position, 1.0f)
                        }
                        BtStatus.RUNNING
                    }
                )
            ),
            patrolOrIdleNode()
        )
    )

    /**
     * Tactical Ranged AI (MTF Nine-Tailed Fox, Nu-7 Juggernaut, Chaos Raider, SCP-035, SCP-457, SCP-343).
     * Actively maintains optimal firing distance, kites melee monsters, breaches doors, and uses grenades/abilities.
     */
    private fun buildRangedTacticalTree(): BtNode = Selector(
        "Ranged Tactical Root",
        listOf(
            stunCheckNode(),
            fleeOrderNode(),
            holdPositionNode(),
            breachBlockingDoorNode(),
            Sequence(
                "TacticalAbility",
                listOf(
                    ConditionNode("AbilityReady") { e, _ ->
                        e.blackboard.target != null &&
                            e.abilityCooldownTimer <= 0f &&
                            e.blackboard.targetDist <= e.def.abilityRange &&
                            e.blackboard.hasLosToTarget
                    },
                    ActionNode("DeployTacticalAbility") { e, ctx ->
                        e.stateMachine.transition(AiState.CAST_ABILITY)
                        ctx.castSignatureAbility(e, e.blackboard.target)
                        BtStatus.SUCCESS
                    }
                )
            ),
            Sequence(
                "EngageRanged",
                listOf(
                    ConditionNode("HasTarget") { e, _ -> e.blackboard.target != null },
                    ActionNode("KiteAndFire") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        val dist = e.blackboard.targetDist
                        val pref = e.def.preferredRange
                        e.facingDir = if (t.body.position.x >= e.body.position.x) 1 else -1

                        if (dist < pref * 0.58f && e.blackboard.hasLosToTarget) {
                            // Kite backward while firing!
                            e.stateMachine.transition(AiState.FLANK_KITE)
                            ctx.moveAwayFrom(e, t.body.position, 0.85f)
                            ctx.performRangedAttack(e, t)
                        } else if (dist <= e.def.attackRange && e.blackboard.hasLosToTarget) {
                            e.stateMachine.transition(AiState.ATTACK_RANGED)
                            MovementController2D.brake(e)
                            ctx.performRangedAttack(e, t)
                        } else {
                            e.stateMachine.transition(AiState.PURSUE)
                            ctx.moveTowards(e, t.body.position, 1.0f)
                        }
                        BtStatus.RUNNING
                    }
                )
            ),
            patrolOrIdleNode()
        )
    )

    /**
     * Melee & Predator Anomaly AI (SCP-682, SCP-049, SCP-049-2, SCP-106, SCP-939, SCP-076-2, SCP-001, SCP-1048).
     */
    private fun buildPredatorCombatTree(): BtNode = Selector(
        "Predator Combat Root",
        listOf(
            stunCheckNode(),
            fleeOrderNode(),
            holdPositionNode(),
            // SCP-106 triggers Phase Walk to slip right through doors/walls!
            Sequence(
                "PhaseThroughObstacle",
                listOf(
                    ConditionNode("ShouldPhaseWalk") { e, _ ->
                        e.def.id == "scp_106" &&
                            e.blackboard.target != null &&
                            (!e.blackboard.hasLosToTarget || e.blackboard.blockingDoor != null) &&
                            e.phaseWalkTimer <= 0f
                    },
                    ActionNode("ActivatePhaseWalk") { e, _ ->
                        e.phaseWalkTimer = 3.2f
                        e.body.isPhasing = true
                        BtStatus.SUCCESS
                    }
                )
            ),
            breachBlockingDoorNode(),
            Sequence(
                "UseSignatureAbility",
                listOf(
                    ConditionNode("CanCastAbility") { e, _ ->
                        e.blackboard.target != null &&
                            e.abilityCooldownTimer <= 0f &&
                            e.blackboard.targetDist <= e.def.abilityRange * e.scale
                    },
                    ActionNode("CastSignatureAbility") { e, ctx ->
                        e.stateMachine.transition(AiState.CAST_ABILITY)
                        ctx.castSignatureAbility(e, e.blackboard.target)
                        BtStatus.SUCCESS
                    }
                )
            ),
            Sequence(
                "MeleeCombat",
                listOf(
                    ConditionNode("InMeleeRange") { e, _ ->
                        e.blackboard.target != null &&
                            e.blackboard.targetDist <= e.def.attackRange * e.scale
                    },
                    ActionNode("ExecuteMeleeStrike") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        e.stateMachine.transition(AiState.ATTACK_MELEE)
                        e.facingDir = if (t.body.position.x >= e.body.position.x) 1 else -1
                        ctx.performMeleeAttack(e, t)
                        BtStatus.RUNNING
                    }
                )
            ),
            Sequence(
                "PursueTarget",
                listOf(
                    ConditionNode("HasTargetToChase") { e, _ -> e.blackboard.target != null },
                    ActionNode("ChaseHostile") { e, ctx ->
                        val t = e.blackboard.target ?: return@ActionNode BtStatus.FAILURE
                        e.stateMachine.transition(AiState.PURSUE)
                        ctx.moveTowards(e, t.body.position, 1.0f)
                        BtStatus.RUNNING
                    }
                )
            ),
            patrolOrIdleNode()
        )
    )
}
