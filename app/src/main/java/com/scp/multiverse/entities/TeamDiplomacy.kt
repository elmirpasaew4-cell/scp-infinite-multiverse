package com.scp.multiverse.entities

/**
 * Six independent sandbox teams/factions with full pairwise diplomacy support.
 */
enum class TeamId(
    val displayName: String,
    val shortName: String,
    val colorInt: Int
) {
    SCP_ANOMALIES("Аномалии SCP", "SCP", 0xFFEF4444.toInt()),
    FOUNDATION_MTF("Фонд / МОГ", "МОГ", 0xFF38BDF8.toInt()),
    CHAOS_INSURGENCY("Повстанцы Хаоса", "ХАОС", 0xFFF59E0B.toInt()),
    NEUTRAL_SUBJECTS("Персонал / D-Класс", "ПЕРС", 0xFF2DD4BF.toInt()),
    TEAM_OMEGA("Отряд Омега", "ОМЕГА", 0xFFA855F7.toInt()),
    ROGUE_FFA("Каждый за себя", "FFA", 0xFFEC4899.toInt())
}

enum class DiplomacyRelation(val displayName: String, val shortCode: String, val colorInt: Int) {
    ALLY("Союзники", "СОЮЗ", 0xFF22C55E.toInt()),
    NEUTRAL("Нейтралы", "НЕЙТР", 0xFF94A3B8.toInt()),
    HOSTILE("Враги", "ВРАГ", 0xFFEF4444.toInt())
}

enum class AiDirective(val displayName: String) {
    AUTO("Авто-ИИ"),
    BERSERK("Берсерк (атакует всех)"),
    DEFEND_POST("Оборона позиции"),
    HOLD_POSITION("Стоять на месте"),
    FLEE("Бегство"),
    FFA_ROGUE("Свободный (против всех)")
}

/**
 * Mutable pairwise team relationship matrix editable live during simulation.
 */
class DiplomacyMatrix {
    private val relations = HashMap<Pair<TeamId, TeamId>, DiplomacyRelation>()

    init {
        resetDefaults()
    }

    fun resetDefaults() {
        relations.clear()
        for (a in TeamId.entries) {
            for (b in TeamId.entries) {
                val rel = when {
                    a == TeamId.ROGUE_FFA || b == TeamId.ROGUE_FFA -> DiplomacyRelation.HOSTILE
                    a == b -> DiplomacyRelation.ALLY
                    a == TeamId.SCP_ANOMALIES && (b == TeamId.FOUNDATION_MTF || b == TeamId.CHAOS_INSURGENCY || b == TeamId.NEUTRAL_SUBJECTS || b == TeamId.TEAM_OMEGA) ->
                        DiplomacyRelation.HOSTILE
                    b == TeamId.SCP_ANOMALIES && (a == TeamId.FOUNDATION_MTF || a == TeamId.CHAOS_INSURGENCY || a == TeamId.NEUTRAL_SUBJECTS || a == TeamId.TEAM_OMEGA) ->
                        DiplomacyRelation.HOSTILE
                    a == TeamId.FOUNDATION_MTF && b == TeamId.NEUTRAL_SUBJECTS -> DiplomacyRelation.ALLY
                    b == TeamId.FOUNDATION_MTF && a == TeamId.NEUTRAL_SUBJECTS -> DiplomacyRelation.ALLY
                    a == TeamId.FOUNDATION_MTF && b == TeamId.CHAOS_INSURGENCY -> DiplomacyRelation.HOSTILE
                    b == TeamId.FOUNDATION_MTF && a == TeamId.CHAOS_INSURGENCY -> DiplomacyRelation.HOSTILE
                    a == TeamId.TEAM_OMEGA || b == TeamId.TEAM_OMEGA -> DiplomacyRelation.HOSTILE
                    a == TeamId.CHAOS_INSURGENCY && b == TeamId.NEUTRAL_SUBJECTS -> DiplomacyRelation.NEUTRAL
                    b == TeamId.CHAOS_INSURGENCY && a == TeamId.NEUTRAL_SUBJECTS -> DiplomacyRelation.NEUTRAL
                    else -> DiplomacyRelation.NEUTRAL
                }
                relations[a to b] = rel
            }
        }
    }

    fun setAllHostileFfa() {
        for (a in TeamId.entries) {
            for (b in TeamId.entries) {
                relations[a to b] = DiplomacyRelation.HOSTILE
            }
        }
    }

    fun setRelation(a: TeamId, b: TeamId, relation: DiplomacyRelation) {
        relations[a to b] = relation
        relations[b to a] = relation
    }

    fun getRelation(a: TeamId, b: TeamId): DiplomacyRelation =
        relations[a to b] ?: if (a == b && a != TeamId.ROGUE_FFA) DiplomacyRelation.ALLY else DiplomacyRelation.HOSTILE

    fun cycleRelation(a: TeamId, b: TeamId): DiplomacyRelation {
        val next = when (getRelation(a, b)) {
            DiplomacyRelation.ALLY -> DiplomacyRelation.NEUTRAL
            DiplomacyRelation.NEUTRAL -> DiplomacyRelation.HOSTILE
            DiplomacyRelation.HOSTILE -> DiplomacyRelation.ALLY
        }
        setRelation(a, b, next)
        return next
    }

    fun areHostile(a: ScpEntity, b: ScpEntity): Boolean {
        if (a.id == b.id || !a.alive || !b.alive) return false
        if (a.pacifiedTimer > 0f) return false
        if (a.aiDirective == AiDirective.FFA_ROGUE || b.aiDirective == AiDirective.FFA_ROGUE) return true
        if (a.aiDirective == AiDirective.BERSERK) return true
        val teamA = a.effectiveTeam()
        val teamB = b.effectiveTeam()
        if (teamA == TeamId.ROGUE_FFA || teamB == TeamId.ROGUE_FFA) return true
        return getRelation(teamA, teamB) == DiplomacyRelation.HOSTILE
    }

    fun areAllies(a: ScpEntity, b: ScpEntity): Boolean {
        if (a.id == b.id || !a.alive || !b.alive) return false
        if (a.aiDirective == AiDirective.FFA_ROGUE || b.aiDirective == AiDirective.FFA_ROGUE) return false
        val teamA = a.effectiveTeam()
        val teamB = b.effectiveTeam()
        if (teamA == TeamId.ROGUE_FFA || teamB == TeamId.ROGUE_FFA) return false
        return getRelation(teamA, teamB) == DiplomacyRelation.ALLY
    }

    fun snapshot(): Map<Pair<TeamId, TeamId>, DiplomacyRelation> = HashMap(relations)

    fun restore(snap: Map<Pair<TeamId, TeamId>, DiplomacyRelation>) {
        relations.clear()
        relations.putAll(snap)
    }
}
