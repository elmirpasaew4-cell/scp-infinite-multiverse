package com.scp.multiverse.scenarios

import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.AiDirective
import com.scp.multiverse.entities.DiplomacyRelation
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.ScpCatalog
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.TriggerType
import com.scp.multiverse.physics.Vec2

enum class ScenarioId(
    val title: String,
    val subtitle: String,
    val tag: String
) {
    EMPTY_SANDBOX(
        "Свободная песочница (Зона-19)",
        "Огромный многоэтажный комплекс — размещайте любых SCP, двери и триггеры",
        "SANDBOX"
    ),
    ONE_VS_HUNDRED(
        "1 против толпы",
        "Гигантский SCP-682 против 48 бойцов МОГ, D-Класса и зомби",
        "1 VS MANY"
    ),
    MULTI_TEAM_WAR(
        "Война 4 фракций",
        "SCP vs МОГ vs Повстанцы Хаоса vs Отряд Омега по всему комплексу",
        "4 TEAMS"
    ),
    FREE_FOR_ALL(
        "Каждый против каждого",
        "18 разных SCP на огромной арене — все враждебны друг другу",
        "FFA"
    ),
    FACILITY_ESCAPE(
        "Побег из комплекса",
        "SCP прорываются сквозь гермодвери, D-Класс бежит к выходу, МОГ держит Тесла-ворота",
        "ESCAPE"
    ),
    MASS_COLLISION(
        "Массовое столкновение",
        "Армия 22 аномалий против 24 оперативников на открытом полигоне",
        "MASS WAR"
    ),
    LAB_DEFENSE(
        "Оборона лаборатории",
        "Укреплённый 3-уровневый блок с гермодверями и Тесла-воротами против прорыва",
        "DEFENSE"
    ),
    ANOMALY_INVASION(
        "Вторжение аномалий",
        "Активные порталы разлома непрерывно порождают волны Кетер-аномалий",
        "INVASION"
    ),
    FOUNDATION_EXPERIMENT(
        "Эксперимент Фонда",
        "Кросс-тест камер содержания: SCP-173, 096, 682, 049, 999 и наблюдатели",
        "TEST LAB"
    ),
    SURVIVAL_WAVES(
        "Выживание (Волны)",
        "Отряд элитных бойцов и SCP-999 держит оборону против нарастающих волн",
        "SURVIVAL"
    ),
    RANDOM_CHAOS(
        "Случайные события",
        "Блэкауты, низкая гравитация, землетрясения, кислотные выбросы и порталы",
        "CHAOS"
    )
}

/**
 * Builds rich multi-tier 2D facility architecture, physics joints, triggers, diplomacy, and armies
 * for all 11 built-in sandbox scenarios.
 */
object ScenarioLibrary {

    fun loadScenario(engine: SandboxWorldEngine, scenario: ScenarioId) {
        engine.resetWorldStructure(worldW = 6400f, worldH = 2200f)
        engine.currentScenario = scenario
        engine.randomEventsEnabled = (scenario == ScenarioId.RANDOM_CHAOS)
        engine.invasionWaveTimer = 0f
        engine.invasionWaveCount = 0
        engine.diplomacy.resetDefaults()

        // Base multi-tier Site-19 facility architecture shared & specialized per scenario
        buildSite19BaseArchitecture(engine, openArena = (scenario == ScenarioId.MASS_COLLISION || scenario == ScenarioId.ONE_VS_HUNDRED))

        val groundY = engine.physics.worldHeight - 110f
        val midFloorY = engine.physics.worldHeight - 520f
        val upperFloorY = engine.physics.worldHeight - 940f

        when (scenario) {
            ScenarioId.EMPTY_SANDBOX -> {
                // Spacious facility ready for custom battle creation with sample interactive props
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(2150f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(4250f, groundY - 96f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(3200f, groundY - 110f))
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(1150f, groundY - 22f))
                engine.spawnProp(PropKind.ACID_POOL, Vec2(5250f, groundY - 26f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(2680f, groundY - 16f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(3720f, groundY - 16f))
                engine.spawnProp(PropKind.WRECKING_CHAIN, Vec2(3200f, midFloorY + 40f))
                engine.spawnProp(PropKind.STEEL_CRATE, Vec2(2880f, groundY - 40f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(3520f, groundY - 36f))
                // Place a starter cast spread across the map so the world feels alive immediately
                engine.spawnScp("scp_173", Vec2(1650f, groundY - 65f), TeamId.SCP_ANOMALIES)
                engine.spawnScp("scp_682", Vec2(2450f, groundY - 80f), TeamId.SCP_ANOMALIES)
                engine.spawnScp("scp_096", Vec2(1880f, midFloorY - 75f), TeamId.SCP_ANOMALIES)
                engine.spawnScp("scp_999", Vec2(3150f, midFloorY - 50f), TeamId.NEUTRAL_SUBJECTS)
                engine.spawnScp("mtf_fox", Vec2(3900f, groundY - 60f), TeamId.FOUNDATION_MTF)
                engine.spawnScp("mtf_fox", Vec2(4050f, groundY - 60f), TeamId.FOUNDATION_MTF)
                engine.spawnScp("mtf_jug", Vec2(4550f, groundY - 70f), TeamId.FOUNDATION_MTF)
                engine.spawnScp("chaos_raider", Vec2(4850f, midFloorY - 60f), TeamId.CHAOS_INSURGENCY)
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 260f))
                engine.camera.zoom = 0.62f
            }

            ScenarioId.ONE_VS_HUNDRED -> {
                // One colossal enraged SCP-682 boss vs 48 swarming enemies from both sides!
                val boss = engine.spawnScp("scp_682", Vec2(3200f, groundY - 120f), TeamId.SCP_ANOMALIES, scale = 1.65f)
                boss.maxHp = 8500f
                boss.hp = 8500f
                boss.damageMultiplier = 1.55f

                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(2750f, groundY - 36f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(3650f, groundY - 36f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(2150f, groundY - 16f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(4250f, groundY - 16f))
                engine.spawnProp(PropKind.WRECKING_CHAIN, Vec2(3200f, midFloorY + 25f))

                // Left wave: 24 MTF & D-Class
                for (i in 0 until 24) {
                    val x = 550f + i * 82f
                    val y = if (i % 4 == 0) midFloorY - 70f else groundY - 65f
                    val defId = when {
                        i % 6 == 0 -> "mtf_jug"
                        i % 3 == 0 -> "d_class"
                        else -> "mtf_fox"
                    }
                    val e = engine.spawnScp(defId, Vec2(x, y), TeamId.FOUNDATION_MTF)
                    if (defId == "d_class") e.aiDirective = AiDirective.BERSERK
                }
                // Right wave: 24 Chaos & Plague Zombies (allied with Foundation against 682!)
                engine.diplomacy.setRelation(TeamId.FOUNDATION_MTF, TeamId.CHAOS_INSURGENCY, DiplomacyRelation.ALLY)
                for (i in 0 until 24) {
                    val x = 3900f + i * 82f
                    val y = if (i % 4 == 0) midFloorY - 70f else groundY - 65f
                    val defId = if (i % 2 == 0) "scp_049_2" else "chaos_raider"
                    engine.spawnScp(defId, Vec2(x, y), TeamId.CHAOS_INSURGENCY)
                }
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 240f))
                engine.camera.zoom = 0.48f
            }

            ScenarioId.MULTI_TEAM_WAR -> {
                // 4 independent factions warring simultaneously across sectors
                val scpIds = listOf("scp_682", "scp_173", "scp_096", "scp_049", "scp_106", "scp_939", "scp_457")
                scpIds.forEachIndexed { idx, id ->
                    engine.spawnScp(id, Vec2(700f + idx * 130f, groundY - 70f), TeamId.SCP_ANOMALIES)
                }
                for (i in 0 until 8) {
                    val id = if (i % 3 == 0) "mtf_jug" else "mtf_fox"
                    engine.spawnScp(id, Vec2(2300f + i * 110f, midFloorY - 70f), TeamId.FOUNDATION_MTF)
                }
                for (i in 0 until 8) {
                    val id = if (i % 4 == 0) "scp_035" else "chaos_raider"
                    engine.spawnScp(id, Vec2(4200f + i * 115f, groundY - 70f), TeamId.CHAOS_INSURGENCY)
                }
                val omegaIds = listOf("scp_001", "scp_343", "scp_076", "scp_1048")
                omegaIds.forEachIndexed { idx, id ->
                    engine.spawnScp(id, Vec2(3100f + idx * 150f, upperFloorY - 85f), TeamId.TEAM_OMEGA)
                }
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(2000f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(4000f, groundY - 96f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(3200f, groundY - 110f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(2600f, groundY - 36f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(3700f, groundY - 36f))
                engine.spawnProp(PropKind.WRECKING_CHAIN, Vec2(3200f, midFloorY + 35f))
                engine.camera.jumpToWorld(Vec2(3200f, midFloorY))
                engine.camera.zoom = 0.42f
            }

            ScenarioId.FREE_FOR_ALL -> {
                engine.diplomacy.setAllHostileFfa()
                ScpCatalog.all.forEachIndexed { idx, def ->
                    val col = idx % 6
                    val row = idx / 6
                    val x = 850f + col * 920f + (row * 160f)
                    val y = when (row) {
                        0 -> groundY - 75f
                        1 -> midFloorY - 75f
                        else -> upperFloorY - 75f
                    }
                    val e = engine.spawnScp(def.id, Vec2(x, y), TeamId.ROGUE_FFA)
                    e.aiDirective = AiDirective.FFA_ROGUE
                }
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(1600f, groundY - 16f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(3200f, groundY - 16f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(4800f, groundY - 16f))
                engine.spawnProp(PropKind.ACID_POOL, Vec2(2400f, groundY - 26f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(4000f, groundY - 110f))
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(3200f, upperFloorY - 22f))
                engine.camera.jumpToWorld(Vec2(3200f, midFloorY + 60f))
                engine.camera.zoom = 0.40f
            }

            ScenarioId.FACILITY_ESCAPE -> {
                // Containment cells on left locked with blast doors; Escape Exit at far right!
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(1300f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(2500f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(3900f, groundY - 96f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(3200f, groundY - 110f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(4750f, groundY - 110f))
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(4350f, midFloorY - 22f))
                engine.addTriggerZone(TriggerType.ESCAPE_EXIT, Vec2(6050f, groundY - 110f), 110f, 120f)

                // Breaching anomalies on left wing
                listOf("scp_173", "scp_096", "scp_049", "scp_106", "scp_939", "scp_682").forEachIndexed { i, id ->
                    engine.spawnScp(id, Vec2(420f + i * 130f, groundY - 75f), TeamId.SCP_ANOMALIES)
                }
                // Fleeing D-Class in central wing trying to reach Escape Exit
                for (i in 0 until 8) {
                    engine.spawnScp("d_class", Vec2(1650f + i * 95f, groundY - 60f), TeamId.NEUTRAL_SUBJECTS)
                }
                // MTF checkpoints holding right corridors
                for (i in 0 until 7) {
                    val id = if (i % 3 == 0) "mtf_jug" else "mtf_fox"
                    engine.spawnScp(id, Vec2(3550f + i * 260f, if (i % 2 == 0) groundY - 65f else midFloorY - 65f), TeamId.FOUNDATION_MTF)
                }
                engine.camera.jumpToWorld(Vec2(1900f, groundY - 240f))
                engine.camera.zoom = 0.54f
            }

            ScenarioId.MASS_COLLISION -> {
                // Massive 22 vs 24 head-on physics clash!
                val leftArmy = listOf(
                    "scp_682", "scp_096", "scp_173", "scp_076", "scp_106", "scp_049",
                    "scp_939", "scp_939", "scp_457", "scp_035", "scp_1048"
                )
                leftArmy.forEachIndexed { i, id ->
                    engine.spawnScp(id, Vec2(850f + i * 135f, groundY - 75f), TeamId.SCP_ANOMALIES)
                }
                for (i in 0 until 11) {
                    engine.spawnScp("scp_049_2", Vec2(1050f + i * 120f, midFloorY - 65f), TeamId.SCP_ANOMALIES)
                }
                engine.diplomacy.setRelation(TeamId.FOUNDATION_MTF, TeamId.CHAOS_INSURGENCY, DiplomacyRelation.ALLY)
                for (i in 0 until 14) {
                    val id = if (i % 3 == 0) "mtf_jug" else "mtf_fox"
                    engine.spawnScp(id, Vec2(3900f + i * 115f, groundY - 65f), TeamId.FOUNDATION_MTF)
                }
                for (i in 0 until 10) {
                    engine.spawnScp("chaos_raider", Vec2(4100f + i * 130f, midFloorY - 65f), TeamId.CHAOS_INSURGENCY)
                }
                for (i in 0 until 5) {
                    engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(2800f + i * 200f, groundY - 36f))
                }
                engine.spawnProp(PropKind.WRECKING_CHAIN, Vec2(3200f, midFloorY + 30f))
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 260f))
                engine.camera.zoom = 0.44f
            }

            ScenarioId.LAB_DEFENSE -> {
                // Fortified right laboratory vs assaulting anomaly wave from left
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(3550f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(4450f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(3850f, midFloorY - 96f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(3980f, groundY - 110f))
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(5050f, groundY - 22f))
                engine.spawnProp(PropKind.STEEL_CRATE, Vec2(3720f, groundY - 40f))
                engine.spawnProp(PropKind.STEEL_CRATE, Vec2(3720f, groundY - 116f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(3420f, groundY - 36f))

                // Defenders
                for (i in 0 until 10) {
                    val id = if (i % 3 == 0) "mtf_jug" else "mtf_fox"
                    val pos = when (i % 3) {
                        0 -> Vec2(4150f + i * 90f, groundY - 65f)
                        1 -> Vec2(4100f + i * 100f, midFloorY - 65f)
                        else -> Vec2(4300f + i * 95f, upperFloorY - 65f)
                    }
                    val e = engine.spawnScp(id, pos, TeamId.FOUNDATION_MTF)
                    e.aiDirective = AiDirective.DEFEND_POST
                }
                engine.spawnScp("scp_999", Vec2(4950f, groundY - 50f), TeamId.FOUNDATION_MTF)

                // Attackers
                val attackers = listOf(
                    "scp_682", "scp_096", "scp_173", "scp_106", "scp_049",
                    "scp_939", "scp_939", "scp_457", "scp_076", "scp_049_2", "scp_049_2", "scp_049_2"
                )
                attackers.forEachIndexed { i, id ->
                    engine.spawnScp(id, Vec2(900f + i * 175f, groundY - 75f), TeamId.SCP_ANOMALIES)
                }
                engine.camera.jumpToWorld(Vec2(3700f, midFloorY + 120f))
                engine.camera.zoom = 0.50f
            }

            ScenarioId.ANOMALY_INVASION -> {
                // Active dimensional Rift Portals continuously spawn anomalies!
                engine.addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(750f, groundY - 120f), 75f, 110f)
                engine.addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(5650f, groundY - 120f), 75f, 110f)
                engine.addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(3200f, upperFloorY - 110f), 75f, 110f)

                engine.spawnProp(PropKind.TESLA_GATE, Vec2(2150f, groundY - 110f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(4250f, groundY - 110f))
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(3200f, groundY - 22f))

                for (i in 0 until 8) {
                    val id = if (i % 3 == 0) "mtf_jug" else "mtf_fox"
                    engine.spawnScp(id, Vec2(2650f + i * 145f, groundY - 65f), TeamId.FOUNDATION_MTF)
                }
                for (i in 0 until 4) {
                    engine.spawnScp("chaos_raider", Vec2(2800f + i * 210f, midFloorY - 65f), TeamId.CHAOS_INSURGENCY)
                }
                engine.spawnScp("scp_939", Vec2(920f, groundY - 65f), TeamId.SCP_ANOMALIES)
                engine.spawnScp("scp_049", Vec2(5480f, groundY - 65f), TeamId.SCP_ANOMALIES)
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 260f))
                engine.camera.zoom = 0.48f
            }

            ScenarioId.FOUNDATION_EXPERIMENT -> {
                // Cross-test containment chambers with breakable doors & upper observer gallery
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(2350f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(3200f, groundY - 96f))
                engine.spawnProp(PropKind.BLAST_DOOR, Vec2(4050f, groundY - 96f))
                engine.spawnProp(PropKind.ACID_POOL, Vec2(2780f, groundY - 26f))
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(3620f, groundY - 22f))

                engine.diplomacy.setRelation(TeamId.SCP_ANOMALIES, TeamId.TEAM_OMEGA, DiplomacyRelation.HOSTILE)
                engine.spawnScp("scp_173", Vec2(1950f, groundY - 70f), TeamId.SCP_ANOMALIES)
                engine.spawnScp("scp_096", Vec2(2650f, groundY - 75f), TeamId.TEAM_OMEGA)
                engine.spawnScp("scp_682", Vec2(3550f, groundY - 80f), TeamId.ROGUE_FFA)
                engine.spawnScp("scp_999", Vec2(3820f, groundY - 50f), TeamId.NEUTRAL_SUBJECTS)
                engine.spawnScp("scp_049", Vec2(4350f, groundY - 70f), TeamId.CHAOS_INSURGENCY)

                // D-Class test subjects & Foundation observers on upper observation deck
                for (i in 0 until 4) {
                    engine.spawnScp("d_class", Vec2(2150f + i * 520f, groundY - 60f), TeamId.NEUTRAL_SUBJECTS)
                }
                for (i in 0 until 5) {
                    val mtf = engine.spawnScp("mtf_fox", Vec2(2400f + i * 380f, midFloorY - 65f), TeamId.FOUNDATION_MTF)
                    mtf.aiDirective = AiDirective.DEFEND_POST
                }
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 240f))
                engine.camera.zoom = 0.58f
            }

            ScenarioId.SURVIVAL_WAVES -> {
                // Hero squad defending center medbay while Rift Portals escalate waves
                engine.addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(950f, groundY - 120f), 75f, 110f)
                engine.addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(5450f, groundY - 120f), 75f, 110f)
                engine.spawnProp(PropKind.MEDBAY_PAD, Vec2(3200f, groundY - 22f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(2550f, groundY - 16f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(3850f, groundY - 16f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(2250f, groundY - 36f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(4150f, groundY - 36f))

                // Player survival heroes (Foundation team)
                val able = engine.spawnScp("scp_076", Vec2(3050f, groundY - 70f), TeamId.FOUNDATION_MTF, scale = 1.15f)
                able.maxHp = 1800f; able.hp = 1800f
                val jug = engine.spawnScp("mtf_jug", Vec2(3350f, groundY - 70f), TeamId.FOUNDATION_MTF, scale = 1.15f)
                jug.maxHp = 1400f; jug.hp = 1400f
                engine.spawnScp("scp_999", Vec2(3200f, groundY - 50f), TeamId.FOUNDATION_MTF)

                // Initial wave
                for (i in 0 until 4) {
                    engine.spawnScp("scp_049_2", Vec2(1250f + i * 110f, groundY - 60f), TeamId.SCP_ANOMALIES)
                    engine.spawnScp("scp_049_2", Vec2(4750f + i * 110f, groundY - 60f), TeamId.SCP_ANOMALIES)
                }
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 220f))
                engine.camera.zoom = 0.56f
            }

            ScenarioId.RANDOM_CHAOS -> {
                // Diverse battlefield with Random Event Director firing Blackouts, Low-G, Rifts, Quakes!
                engine.randomEventsEnabled = true
                engine.nextRandomEventTimer = 4.5f
                val cast = listOf(
                    "scp_173", "scp_096", "scp_682", "scp_049", "scp_106",
                    "scp_939", "scp_999", "scp_076", "scp_457", "scp_343",
                    "mtf_fox", "mtf_fox", "mtf_jug", "chaos_raider", "chaos_raider", "d_class", "d_class"
                )
                cast.forEachIndexed { idx, id ->
                    val x = 900f + idx * 270f
                    val y = if (idx % 3 == 0) midFloorY - 70f else groundY - 70f
                    engine.spawnScp(id, Vec2(x, y))
                }
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(2400f, groundY - 110f))
                engine.spawnProp(PropKind.TESLA_GATE, Vec2(4000f, groundY - 110f))
                engine.spawnProp(PropKind.WRECKING_CHAIN, Vec2(3200f, midFloorY + 30f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(2900f, groundY - 36f))
                engine.spawnProp(PropKind.EXPLOSIVE_BARREL, Vec2(3500f, groundY - 36f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(1800f, groundY - 16f))
                engine.spawnProp(PropKind.JUMP_PAD, Vec2(4600f, groundY - 16f))
                engine.camera.jumpToWorld(Vec2(3200f, groundY - 260f))
                engine.camera.zoom = 0.50f
            }
        }

        // Snapshot initial layout so RESET restores this exact scenario setup!
        engine.captureInitialSnapshot()
    }

    private fun buildSite19BaseArchitecture(engine: SandboxWorldEngine, openArena: Boolean) {
        val w = engine.physics.worldWidth
        val h = engine.physics.worldHeight

        // Solid reinforced foundation floor, ceiling, and outer containment bulkheads
        engine.addTerrainBlock(Vec2(w * 0.5f, h - 55f), w * 0.5f, 55f, oneWay = false, label = "MAIN FLOOR")
        engine.addTerrainBlock(Vec2(w * 0.5f, 45f), w * 0.5f, 45f, oneWay = false, label = "CEILING")
        engine.addTerrainBlock(Vec2(40f, h * 0.5f), 40f, h * 0.5f, oneWay = false, label = "WEST WALL")
        engine.addTerrainBlock(Vec2(w - 40f, h * 0.5f), 40f, h * 0.5f, oneWay = false, label = "EAST WALL")

        val midY = h - 520f
        val upperY = h - 940f
        val highY = h - 1340f

        if (openArena) {
            // Wide open central battle arena with elevated tactical catwalks on sides
            engine.addTerrainBlock(Vec2(1250f, midY), 760f, 18f, oneWay = true, label = "CATWALK WEST")
            engine.addTerrainBlock(Vec2(3200f, midY - 40f), 620f, 18f, oneWay = true, label = "OVERPASS")
            engine.addTerrainBlock(Vec2(5150f, midY), 760f, 18f, oneWay = true, label = "CATWALK EAST")
            engine.addTerrainBlock(Vec2(2200f, upperY), 520f, 18f, oneWay = true, label = "GALLERY A")
            engine.addTerrainBlock(Vec2(4200f, upperY), 520f, 18f, oneWay = true, label = "GALLERY B")
        } else {
            // Multi-tier Site-19 containment facility with accessible gaps, decks, and observation catwalks
            engine.addTerrainBlock(Vec2(980f, midY), 720f, 20f, oneWay = true, label = "SECTOR-A DECK")
            engine.addTerrainBlock(Vec2(2520f, midY), 600f, 20f, oneWay = true, label = "SECTOR-B DECK")
            engine.addTerrainBlock(Vec2(3900f, midY), 620f, 20f, oneWay = true, label = "SECTOR-C DECK")
            engine.addTerrainBlock(Vec2(5420f, midY), 720f, 20f, oneWay = true, label = "SECTOR-D DECK")

            engine.addTerrainBlock(Vec2(1720f, upperY), 560f, 18f, oneWay = true, label = "UPPER LAB 1")
            engine.addTerrainBlock(Vec2(3200f, upperY), 740f, 18f, oneWay = true, label = "CENTRAL COMMAND")
            engine.addTerrainBlock(Vec2(4680f, upperY), 560f, 18f, oneWay = true, label = "UPPER LAB 2")

            engine.addTerrainBlock(Vec2(3200f, highY), 580f, 18f, oneWay = true, label = "SKYWAY")
        }
    }
}
