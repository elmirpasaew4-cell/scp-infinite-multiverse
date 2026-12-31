package com.scp.multiverse.engine

import com.scp.multiverse.ai.AiState
import com.scp.multiverse.ai.AiWorldContext
import com.scp.multiverse.ai.MovementController2D
import com.scp.multiverse.ai.ScpBehaviorFactory
import com.scp.multiverse.camera.SandboxCamera
import com.scp.multiverse.entities.AiDirective
import com.scp.multiverse.entities.DiplomacyMatrix
import com.scp.multiverse.entities.DiplomacyRelation
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.ScpCatalog
import com.scp.multiverse.entities.ScpEntity
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.entities.WorldProp
import com.scp.multiverse.physics.Collider2D
import com.scp.multiverse.physics.CollisionEvent
import com.scp.multiverse.physics.CollisionLayers
import com.scp.multiverse.physics.Joint2D
import com.scp.multiverse.physics.PhysicsMaterial2D
import com.scp.multiverse.physics.PhysicsWorld2D
import com.scp.multiverse.physics.RigidBody2D
import com.scp.multiverse.physics.TriggerListener
import com.scp.multiverse.physics.TriggerType
import com.scp.multiverse.physics.TriggerZone2D
import com.scp.multiverse.physics.Vec2
import com.scp.multiverse.scenarios.ScenarioId
import com.scp.multiverse.scenarios.ScenarioLibrary
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

data class TerrainBlock(
    val body: RigidBody2D,
    val halfWidth: Float,
    val halfHeight: Float,
    val oneWay: Boolean,
    val label: String
)

data class EntitySnapshot(
    val defId: String,
    val position: Vec2,
    val team: TeamId,
    val directive: AiDirective,
    val scale: Float,
    val maxHp: Float,
    val damageMultiplier: Float,
    val speedMultiplier: Float,
    val material: PhysicsMaterial2D
)

data class PropSnapshot(
    val kind: PropKind,
    val position: Vec2
)

data class WorldSnapshot(
    val scenario: ScenarioId,
    val entities: List<EntitySnapshot>,
    val props: List<PropSnapshot>,
    val diplomacy: Map<Pair<TeamId, TeamId>, DiplomacyRelation>,
    val gravityMultiplier: Float,
    val randomEventsEnabled: Boolean
)

/**
 * Central 2D Sandbox Battle Simulator Engine.
 * Orchestrates PhysicsWorld2D, Joints, Triggers, AI Behaviour Trees, SCP signature abilities,
 * simulation timeline (Start/Pause/Resume/Reset/Slow-Mo/Fast-Forward/Step), and Random Events.
 */
class SandboxWorldEngine : AiWorldContext, TriggerListener {

    val worldLock = Any()

    val physics = PhysicsWorld2D(worldWidth = 6400f, worldHeight = 2200f)
    val camera = SandboxCamera(worldWidth = 6400f, worldHeight = 2200f)
    val diplomacy = DiplomacyMatrix()
    val vfx = VfxSystem()

    val terrainBlocks = ArrayList<TerrainBlock>(32)
    val entities = ArrayList<ScpEntity>(128)
    val props = ArrayList<WorldProp>(64)

    // Simulation state & timeline controls
    var isRunning: Boolean = false
    var timeScale: Float = 1.0f
    override var simTime: Float = 0f
    override var dt: Float = 1f / 60f
    var gravityMultiplier: Float = 1.0f
        private set

    var currentScenario: ScenarioId = ScenarioId.EMPTY_SANDBOX
    var selectedEntityId: Int? = null
    var showDebugPhysics: Boolean = false

    // Dynamic world events & invasion waves
    var randomEventsEnabled: Boolean = false
    var activeEvent: RandomEventType? = null
    var activeEventTimer: Float = 0f
    var nextRandomEventTimer: Float = 9.0f
    var invasionWaveTimer: Float = 0f
    var invasionWaveCount: Int = 0
    var escapedCount: Int = 0

    override val isBlackoutActive: Boolean
        get() = activeEvent == RandomEventType.BLACKOUT && activeEventTimer > 0f

    override val worldWidth: Float get() = physics.worldWidth
    override val worldHeight: Float get() = physics.worldHeight

    var latestBannerMessage: String? = null
    var bannerTimer: Float = 0f

    private var nextEntityId = 1
    private var nextPropId = 1
    private var accumulator = 0f
    private var initialSnapshot: WorldSnapshot? = null
    private val rng = Random(173096)

    // FPS tracking
    var currentFps: Int = 60
        private set
    private var fpsFrames = 0
    private var fpsTimer = 0f

    init {
        physics.collisionListener = { ev -> handleCollisionEvent(ev) }
        physics.triggerListener = this
        ScenarioLibrary.loadScenario(this, ScenarioId.EMPTY_SANDBOX)
    }

    fun setGravityMultiplier(mult: Float) {
        gravityMultiplier = mult.coerceIn(-1.2f, 2.5f)
        applyEffectiveGravity()
    }

    private fun applyEffectiveGravity() {
        val eventMult = if (activeEvent == RandomEventType.LOW_GRAVITY && activeEventTimer > 0f) 0.25f else 1.0f
        physics.gravity = Vec2(0f, 1180f * gravityMultiplier * eventMult)
    }

    fun resetWorldStructure(worldW: Float, worldH: Float) {
        physics.clearAll()
        physics.worldWidth = worldW
        physics.worldHeight = worldH
        camera.setWorldBounds(worldW, worldH)
        terrainBlocks.clear()
        entities.clear()
        props.clear()
        vfx.clear()
        selectedEntityId = null
        simTime = 0f
        accumulator = 0f
        activeEvent = null
        activeEventTimer = 0f
        escapedCount = 0
        gravityMultiplier = 1.0f
        applyEffectiveGravity()
    }

    fun addTerrainBlock(
        center: Vec2,
        halfWidth: Float,
        halfHeight: Float,
        oneWay: Boolean,
        label: String = ""
    ): TerrainBlock {
        val body = RigidBody2D(
            id = physics.allocateBodyId(),
            position = center,
            collider = Collider2D.Box(halfWidth, halfHeight),
            material = PhysicsMaterial2D.CONCRETE,
            isStatic = true,
            fixedRotation = true,
            isOneWayPlatform = oneWay,
            layer = CollisionLayers.TERRAIN,
            mask = CollisionLayers.ALL
        )
        physics.addBody(body)
        val block = TerrainBlock(body, halfWidth, halfHeight, oneWay, label)
        terrainBlocks.add(block)
        return block
    }

    fun addTriggerZone(
        type: TriggerType,
        position: Vec2,
        halfW: Float,
        halfH: Float,
        lifeTime: Float = -1f,
        ownerEntityId: Int = -1
    ): TriggerZone2D {
        val trig = when (type) {
            TriggerType.TESLA_GATE -> TriggerZone2D(
                id = physics.allocateTriggerId(),
                type = type,
                position = position,
                halfWidth = halfW,
                halfHeight = halfH,
                damagePerSecond = 260f,
                pulseInterval = 2.6f,
                pulseDuration = 0.65f,
                lifeTime = lifeTime
            )
            TriggerType.ACID_POOL -> TriggerZone2D(
                id = physics.allocateTriggerId(),
                type = type,
                position = position,
                halfWidth = halfW,
                halfHeight = halfH,
                damagePerSecond = 68f,
                lifeTime = lifeTime,
                ownerEntityId = ownerEntityId
            )
            TriggerType.HEAL_BAY -> TriggerZone2D(
                id = physics.allocateTriggerId(),
                type = type,
                position = position,
                halfWidth = halfW,
                halfHeight = halfH,
                healPerSecond = 85f,
                lifeTime = lifeTime
            )
            TriggerType.JUMP_PAD -> TriggerZone2D(
                id = physics.allocateTriggerId(),
                type = type,
                position = position,
                halfWidth = halfW,
                halfHeight = halfH,
                impulse = Vec2(0f, -1120f),
                lifeTime = lifeTime
            )
            else -> TriggerZone2D(
                id = physics.allocateTriggerId(),
                type = type,
                position = position,
                halfWidth = halfW,
                halfHeight = halfH,
                lifeTime = lifeTime
            )
        }
        return physics.addTrigger(trig)
    }

    fun spawnScp(
        defId: String,
        worldPos: Vec2,
        teamOverride: TeamId? = null,
        scale: Float = 1.0f,
        directive: AiDirective = AiDirective.AUTO
    ): ScpEntity {
        val def = ScpCatalog.get(defId)
        val clampedPos = Vec2(
            worldPos.x.coerceIn(110f, physics.worldWidth - 110f),
            worldPos.y.coerceIn(130f, physics.worldHeight - 150f)
        )
        val entityId = nextEntityId++
        val col = Collider2D.Capsule(
            radius = (def.colliderRadius * scale).coerceIn(8f, 150f),
            halfSegment = (def.colliderHalfSegment * scale).coerceIn(6f, 200f)
        )
        val body = RigidBody2D(
            id = physics.allocateBodyId(),
            position = clampedPos,
            collider = col,
            material = def.material,
            isStatic = false,
            fixedRotation = true,
            gravityScale = if (def.movementProfile == com.scp.multiverse.entities.MovementProfile.HOVER_ENTITY) 0.05f else 1.0f,
            layer = CollisionLayers.CHARACTER,
            mask = CollisionLayers.ALL,
            customMass = def.baseMass * scale * scale,
            ownerEntityId = entityId
        )
        physics.addBody(body)

        val entity = ScpEntity(
            id = entityId,
            def = def,
            body = body,
            team = teamOverride ?: def.defaultTeam,
            aiDirective = directive,
            scale = scale
        )
        entity.behaviorTree = ScpBehaviorFactory.createTreeFor(entity)
        entities.add(entity)

        // Attach articulated physics spring-joint tail for SCP-682!
        if (def.id == "scp_682") {
            attachTailJoints(entity)
        }

        vfx.emitShockwave(clampedPos, 48f * scale, entity.team.colorInt, 0.28f, 4f)
        return entity
    }

    fun spawnScpBatch(
        defId: String,
        centerPos: Vec2,
        teamOverride: TeamId?,
        count: Int
    ): List<ScpEntity> {
        val spawned = ArrayList<ScpEntity>(count)
        for (i in 0 until count) {
            val offsetX = if (count == 1) 0f else ((i - (count - 1) * 0.5f) * 52f) + rng.nextFloat() * 14f - 7f
            val offsetY = if (count == 1) 0f else -((i % 3) * 28f)
            spawned.add(spawnScp(defId, centerPos + Vec2(offsetX, offsetY), teamOverride))
        }
        return spawned
    }

    private fun attachTailJoints(entity: ScpEntity) {
        var prevBody = entity.body
        for (seg in 1..3) {
            val segRadius = (15f - seg * 2.8f) * entity.scale
            val segPos = entity.body.position + Vec2(-entity.facingDir * (34f + seg * 24f) * entity.scale, 10f)
            val tailBody = RigidBody2D(
                id = physics.allocateBodyId(),
                position = segPos,
                collider = Collider2D.Circle(segRadius.coerceAtLeast(5f)),
                material = PhysicsMaterial2D.FLESH,
                isStatic = false,
                fixedRotation = false,
                gravityScale = 0.65f,
                layer = CollisionLayers.RAGDOLL,
                mask = CollisionLayers.TERRAIN,
                customMass = 1.2f,
                ownerEntityId = entity.id
            )
            physics.addBody(tailBody)
            val joint = Joint2D.SpringJoint(
                id = physics.allocateJointId(),
                bodyA = prevBody,
                bodyB = tailBody,
                restLength = 24f * entity.scale,
                springConstant = 140f,
                damping = 14f
            ).apply {
                visualColor = entity.def.primaryColor
                visualThickness = (segRadius * 1.45f).coerceAtLeast(4f)
            }
            physics.addJoint(joint)
            entity.tailBodyIds.add(tailBody.id)
            prevBody = tailBody
        }
    }

    fun spawnProp(kind: PropKind, worldPos: Vec2): WorldProp {
        val pos = Vec2(
            worldPos.x.coerceIn(110f, physics.worldWidth - 110f),
            worldPos.y.coerceIn(120f, physics.worldHeight - 130f)
        )
        val propId = nextPropId++

        if (kind == PropKind.WRECKING_CHAIN) {
            // Static ceiling anchor + 4 jointed chain segments + heavy swinging wrecking ball!
            val anchorBody = RigidBody2D(
                id = physics.allocateBodyId(),
                position = pos,
                collider = Collider2D.Box(16f, 12f),
                material = PhysicsMaterial2D.STEEL,
                isStatic = true,
                layer = CollisionLayers.PROP,
                mask = 0,
                ownerPropId = propId
            )
            physics.addBody(anchorBody)
            var prev = anchorBody
            for (link in 1..4) {
                val isBall = (link == 4)
                val linkBody = RigidBody2D(
                    id = physics.allocateBodyId(),
                    position = pos + Vec2(link * 26f, link * 64f),
                    collider = Collider2D.Circle(if (isBall) 34f else 10f),
                    material = PhysicsMaterial2D.STEEL,
                    isStatic = false,
                    fixedRotation = false,
                    layer = CollisionLayers.PROP,
                    mask = CollisionLayers.ALL,
                    customMass = if (isBall) 22f else 2.2f,
                    ownerPropId = propId
                )
                physics.addBody(linkBody)
                val distJoint = Joint2D.DistanceJoint(
                    id = physics.allocateJointId(),
                    bodyA = prev,
                    bodyB = linkBody,
                    targetDistance = 68f,
                    ropeOnly = false,
                    stiffness = 0.92f
                ).apply {
                    visualColor = 0xFFF59E0B.toInt()
                    visualThickness = 6f
                }
                physics.addJoint(distJoint)
                prev = linkBody
            }
            // Give initial gentle swing impulse so the physics pendulum immediately looks alive!
            prev.applyImpulse(Vec2(4800f, 0f))
            val prop = WorldProp(propId, kind, prev)
            props.add(prop)
            return prop
        }

        // Trigger-based props
        val trigType = when (kind) {
            PropKind.TESLA_GATE -> TriggerType.TESLA_GATE
            PropKind.ACID_POOL -> TriggerType.ACID_POOL
            PropKind.MEDBAY_PAD -> TriggerType.HEAL_BAY
            PropKind.JUMP_PAD -> TriggerType.JUMP_PAD
            else -> null
        }

        val isDynamicProp = (kind == PropKind.STEEL_CRATE || kind == PropKind.EXPLOSIVE_BARREL)
        val layer = when {
            kind == PropKind.BLAST_DOOR -> CollisionLayers.DOOR
            trigType != null -> 0
            else -> CollisionLayers.PROP
        }

        val body = RigidBody2D(
            id = physics.allocateBodyId(),
            position = pos,
            collider = Collider2D.Box(kind.halfWidth, kind.halfHeight),
            material = if (kind == PropKind.STEEL_CRATE || kind == PropKind.BLAST_DOOR) PhysicsMaterial2D.STEEL else PhysicsMaterial2D.WOOD_CRATE,
            isStatic = !isDynamicProp,
            fixedRotation = !isDynamicProp,
            layer = layer,
            mask = if (layer == 0) 0 else CollisionLayers.ALL,
            customMass = if (kind == PropKind.STEEL_CRATE) 12f else 5.5f,
            ownerPropId = propId
        )
        physics.addBody(body)

        val trigId = if (trigType != null) {
            addTriggerZone(trigType, pos, kind.halfWidth, kind.halfHeight).id
        } else {
            -1
        }
        val prop = WorldProp(propId, kind, body, triggerId = trigId)
        props.add(prop)
        vfx.emitShockwave(pos, 42f, kind.colorInt, 0.25f, 3f)
        return prop
    }

    fun removeEntity(entityId: Int) {
        val entity = entities.firstOrNull { it.id == entityId } ?: return
        physics.removeBody(entity.body)
        for (tailId in entity.tailBodyIds) {
            physics.bodies.firstOrNull { it.id == tailId }?.let { physics.removeBody(it) }
        }
        entities.remove(entity)
        if (selectedEntityId == entityId) selectedEntityId = null
    }

    fun cloneEntity(entityId: Int): ScpEntity? {
        val src = entities.firstOrNull { it.id == entityId } ?: return null
        val copy = spawnScp(src.def.id, src.body.position + Vec2(70f, -20f), src.team, src.scale, src.aiDirective)
        copy.maxHp = src.maxHp
        copy.hp = src.maxHp
        copy.damageMultiplier = src.damageMultiplier
        copy.speedMultiplier = src.speedMultiplier
        copy.applyMaterial(src.body.material)
        return copy
    }

    fun clearAllEntitiesAndProps() {
        for (e in entities.toList()) removeEntity(e.id)
        for (p in props.toList()) {
            physics.removeBody(p.body)
            if (p.triggerId > 0) physics.triggers.removeAll { it.id == p.triggerId }
        }
        props.clear()
        physics.triggers.clear()
        physics.joints.clear()
        vfx.clear()
        selectedEntityId = null
        simTime = 0f
    }

    fun captureInitialSnapshot() {
        initialSnapshot = WorldSnapshot(
            scenario = currentScenario,
            entities = entities.map {
                EntitySnapshot(
                    defId = it.def.id,
                    position = it.body.position,
                    team = it.team,
                    directive = it.aiDirective,
                    scale = it.scale,
                    maxHp = it.maxHp,
                    damageMultiplier = it.damageMultiplier,
                    speedMultiplier = it.speedMultiplier,
                    material = it.body.material
                )
            },
            props = props.map { PropSnapshot(it.kind, it.body.position) },
            diplomacy = diplomacy.snapshot(),
            gravityMultiplier = gravityMultiplier,
            randomEventsEnabled = randomEventsEnabled
        )
    }

    fun startOrResume() {
        if (simTime == 0f && initialSnapshot == null) {
            captureInitialSnapshot()
        }
        isRunning = true
    }

    fun pause() {
        isRunning = false
    }

    fun togglePlayPause() {
        if (isRunning) pause() else startOrResume()
    }

    fun resetToSnapshot() {
        isRunning = false
        val snap = initialSnapshot
        if (snap == null) {
            ScenarioLibrary.loadScenario(this, currentScenario)
            return
        }
        val camPos = camera.position
        val camZoom = camera.zoom
        val camMode = camera.mode
        ScenarioLibrary.loadScenario(this, snap.scenario)
        clearAllEntitiesAndProps()
        diplomacy.restore(snap.diplomacy)
        gravityMultiplier = snap.gravityMultiplier
        randomEventsEnabled = snap.randomEventsEnabled
        applyEffectiveGravity()
        for (p in snap.props) {
            spawnProp(p.kind, p.position)
        }
        for (es in snap.entities) {
            val e = spawnScp(es.defId, es.position, es.team, es.scale, es.directive)
            e.maxHp = es.maxHp
            e.hp = es.maxHp
            e.damageMultiplier = es.damageMultiplier
            e.speedMultiplier = es.speedMultiplier
            e.applyMaterial(es.material)
        }
        // Re-restore scenario special triggers (like Escape Exit or Rift Portals) if needed
        if (snap.scenario == ScenarioId.FACILITY_ESCAPE) {
            addTriggerZone(TriggerType.ESCAPE_EXIT, Vec2(6050f, physics.worldHeight - 220f), 110f, 120f)
        } else if (snap.scenario == ScenarioId.ANOMALY_INVASION || snap.scenario == ScenarioId.SURVIVAL_WAVES) {
            addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(900f, physics.worldHeight - 230f), 75f, 110f)
            addTriggerZone(TriggerType.RIFT_PORTAL, Vec2(5500f, physics.worldHeight - 230f), 75f, 110f)
        }
        camera.jumpToWorld(camPos, switchToFree = false)
        camera.zoom = camZoom
        if (camMode != camera.mode) camera.setMode(camMode)
        captureInitialSnapshot()
    }

    /**
     * Deterministic single-frame step for Step-By-Step debugging and analysis while paused!
     */
    fun stepSingleFrame() {
        isRunning = false
        stepFixed(1f / 60f)
    }

    /**
     * Called every display frame (typically 60Hz) by SandboxSurfaceView.
     * Camera ALWAYS updates smoothly even when simulation is PAUSED!
     */
    fun updateFrame(realDt: Float) {
        synchronized(worldLock) {
            val clampedDt = realDt.coerceIn(0.001f, 0.05f)

            // FPS measurement
            fpsFrames++
            fpsTimer += clampedDt
            if (fpsTimer >= 0.5f) {
                currentFps = (fpsFrames / fpsTimer).toInt().coerceIn(1, 144)
                fpsFrames = 0
                fpsTimer = 0f
            }

            if (bannerTimer > 0f) {
                bannerTimer = max(0f, bannerTimer - clampedDt)
                if (bannerTimer <= 0f) latestBannerMessage = null
            }

            // Camera stays 100% responsive whether paused or running!
            camera.update(clampedDt, entities)

            if (!isRunning) return

            accumulator += clampedDt * timeScale
            val fixedDt = 1f / 60f
            var steps = 0
            val maxSteps = 5
            while (accumulator >= fixedDt && steps < maxSteps) {
                stepFixed(fixedDt)
                accumulator -= fixedDt
                steps++
            }
            if (steps == maxSteps) accumulator = 0f
        }
    }

    fun stepFixed(fixedDt: Float) {
        dt = fixedDt
        simTime += fixedDt

        // 1. Update active random events & invasion rifts
        stepWorldEvents(fixedDt)

        // 2. Tick entity timers & run perception + Behaviour Trees
        for (i in entities.indices) {
            val e = entities[i]
            e.tickTimers(fixedDt)
            if (e.alive) {
                e.stateMachine.tick(fixedDt)
            } else {
                e.stateMachine.transition(AiState.DEAD)
            }
        }
        updatePerceptions()
        for (i in entities.indices) {
            val e = entities[i]
            if (e.alive) {
                e.behaviorTree?.tick(e, this)
            }
        }

        // 3. Step projectiles & collision detection against entities/props/terrain
        stepProjectiles(fixedDt)

        // 4. Step full 2D Rigidbody + Collider + Joint + Trigger physics world
        physics.step(fixedDt)

        // 5. Update props hit flash and clean up dead ragdolls after lingering
        for (p in props) {
            if (p.hitFlashTimer > 0f) p.hitFlashTimer = max(0f, p.hitFlashTimer - fixedDt)
        }
        // Keep fallen bodies as physical ragdolls for 14 seconds before clearing to preserve performance in 1-vs-100
        val toPrune = entities.filter { !it.alive && it.deathTimer > 14f && it.id != selectedEntityId }
        for (dead in toPrune) removeEntity(dead.id)

        // 6. Step VFX particles, shockwaves, arcs, floating numbers
        vfx.stepVisuals(fixedDt, physics.gravity.y)
    }

    fun triggerRandomEventNow(type: RandomEventType? = null) {
        val chosen = type ?: RandomEventType.entries[rng.nextInt(RandomEventType.entries.size)]
        activeEvent = chosen
        activeEventTimer = chosen.duration
        showBanner("${chosen.title}: ${chosen.subtitle}", 3.5f)
        applyEffectiveGravity()

        when (chosen) {
            RandomEventType.EARTHQUAKE -> {
                camera.triggerShake(20f)
                for (e in entities) {
                    if (e.alive) {
                        e.body.applyImpulse(Vec2((rng.nextFloat() - 0.5f) * 620f * e.body.mass, -320f * e.body.mass))
                    }
                }
            }
            RandomEventType.RIFT_WAVE -> {
                val anomalyPool = listOf("scp_939", "scp_049_2", "scp_173", "scp_106", "scp_457", "scp_076", "scp_1048")
                repeat(4) {
                    val x = 600f + rng.nextFloat() * (worldWidth - 1200f)
                    val y = worldHeight - 280f
                    val pick = anomalyPool[rng.nextInt(anomalyPool.size)]
                    spawnScp(pick, Vec2(x, y), TeamId.SCP_ANOMALIES)
                    vfx.emitShockwave(Vec2(x, y), 140f, 0xFFA855F7.toInt(), 0.5f, 7f)
                }
                camera.reportActionEvent(Vec2(worldWidth * 0.5f, worldHeight - 300f), 8f)
            }
            RandomEventType.BERSERK_SURGE -> {
                for (e in entities) {
                    if (e.alive && e.def.id == "scp_096" && e.rageStage == 0) {
                        e.rageStage = 2
                    }
                    if (e.alive) {
                        vfx.emitShockwave(e.body.position, 55f, 0xFFEF4444.toInt(), 0.3f, 3f)
                    }
                }
            }
            RandomEventType.ACID_SURGE -> {
                repeat(3) {
                    val x = 900f + rng.nextFloat() * (worldWidth - 1800f)
                    addTriggerZone(TriggerType.ACID_POOL, Vec2(x, worldHeight - 132f), 130f, 26f, lifeTime = 11f)
                }
            }
            else -> Unit
        }
    }

    private fun stepWorldEvents(dt: Float) {
        if (activeEvent != null) {
            activeEventTimer -= dt
            if (activeEvent == RandomEventType.EARTHQUAKE && rng.nextFloat() < 0.25f) {
                camera.triggerShake(9f)
            }
            if (activeEventTimer <= 0f) {
                activeEvent = null
                activeEventTimer = 0f
                applyEffectiveGravity()
            }
        }
        if (randomEventsEnabled) {
            nextRandomEventTimer -= dt
            if (nextRandomEventTimer <= 0f) {
                triggerRandomEventNow()
                nextRandomEventTimer = 11.5f
            }
        }

        // Rift Portal wave spawner for Invasion & Survival scenarios
        val rifts = physics.triggers.filter { it.active && it.type == TriggerType.RIFT_PORTAL }
        if (rifts.isNotEmpty() && entities.count { it.alive } < 75) {
            invasionWaveTimer += dt
            val interval = if (currentScenario == ScenarioId.SURVIVAL_WAVES) 7.5f else 6.5f
            if (invasionWaveTimer >= interval) {
                invasionWaveTimer = 0f
                invasionWaveCount++
                val wavePool = when {
                    invasionWaveCount <= 2 -> listOf("scp_049_2", "scp_939", "scp_1048")
                    invasionWaveCount <= 4 -> listOf("scp_939", "scp_049", "scp_173", "scp_457")
                    else -> listOf("scp_682", "scp_096", "scp_106", "scp_076", "scp_035")
                }
                for (rift in rifts) {
                    val chosen = wavePool[rng.nextInt(wavePool.size)]
                    spawnScp(chosen, rift.position, TeamId.SCP_ANOMALIES)
                    vfx.emitShockwave(rift.position, 130f, 0xFFC084FC.toInt(), 0.45f, 6f)
                    camera.reportActionEvent(rift.position, 6f)
                }
                showBanner("ВОЛНА #$invasionWaveCount: Прорыв из порталов!", 2.5f)
            }
        }
    }

    private fun updatePerceptions() {
        val escapeZones = physics.triggers.filter { it.active && it.type == TriggerType.ESCAPE_EXIT }
        val doors = props.filter { it.alive && it.kind == PropKind.BLAST_DOOR }

        for (i in entities.indices) {
            val e = entities[i]
            if (!e.alive) continue
            val bb = e.blackboard
            bb.target = null
            bb.targetDist = Float.POSITIVE_INFINITY
            bb.hasLosToTarget = false
            bb.woundedAlly = null
            bb.blockingDoor = null
            bb.observerCount = 0
            bb.nearestEscapePos = escapeZones.minByOrNull { it.position.distanceSqTo(e.body.position) }?.position

            var bestTarget: ScpEntity? = null
            var bestScore = Float.POSITIVE_INFINITY
            var bestWounded: ScpEntity? = null
            var bestWoundedRatio = 0.92f

            for (j in entities.indices) {
                val other = entities[j]
                if (!other.alive || other.id == e.id) continue

                val dist = e.body.position.distanceTo(other.body.position)

                if (diplomacy.areHostile(e, other)) {
                    // Check if 'other' is directly looking at 'e' (for SCP-173 & SCP-096!)
                    if (other.def.hasEyes && !other.isBlinking && dist < 820f) {
                        val toE = e.body.position.x - other.body.position.x
                        val lookingAtE = (toE * other.facingDir > -20f) || dist < 110f
                        if (lookingAtE && hasLineOfSight(other.body.position, e.body.position, other.body.id, e.body.id)) {
                            bb.observerCount++
                            if (e.def.id == "scp_096") e.rageTargetIds.add(other.id)
                        }
                    }

                    // Priority score: SCP-096 prioritizes viewers; defenders prioritize enemies near post
                    var score = dist
                    if (e.def.id == "scp_096" && other.id in e.rageTargetIds) score *= 0.25f
                    if (e.aiDirective == AiDirective.DEFEND_POST && other.body.position.distanceTo(e.homePosition) > 640f) {
                        score += 1800f
                    }
                    if (score < bestScore) {
                        bestScore = score
                        bestTarget = other
                    }
                } else if (e.def.id == "scp_999" && diplomacy.areAllies(e, other)) {
                    val ratio = other.hp / other.maxHp
                    if (ratio < bestWoundedRatio && dist < 900f) {
                        bestWoundedRatio = ratio
                        bestWounded = other
                    }
                }
            }

            e.isObserved = (e.def.id == "scp_173" && bb.observerCount > 0 && !isBlackoutActive)
            bb.target = bestTarget
            bb.woundedAlly = bestWounded

            if (bestTarget != null) {
                bb.targetDist = e.body.position.distanceTo(bestTarget.body.position)
                bb.hasLosToTarget = hasLineOfSight(e.body.position, bestTarget.body.position, e.body.id, bestTarget.body.id)

                // Detect if a Blast Door sits between entity and target on roughly the same floor
                if (!bb.hasLosToTarget && doors.isNotEmpty()) {
                    val minX = min(e.body.position.x, bestTarget.body.position.x)
                    val maxX = max(e.body.position.x, bestTarget.body.position.x)
                    bb.blockingDoor = doors.firstOrNull { d ->
                        d.body.position.x in minX..maxX &&
                            abs(d.body.position.y - e.body.position.y) < 160f &&
                            d.body.position.distanceTo(e.body.position) < 420f
                    }
                }
            }
        }
    }

    // ---- AiWorldContext implementation ----

    override fun moveTowards(entity: ScpEntity, targetPos: Vec2, speedScale: Float) {
        MovementController2D.driveTowards(entity, targetPos, dt, speedScale)
    }

    override fun moveAwayFrom(entity: ScpEntity, threatPos: Vec2, speedScale: Float) {
        val dir = if (entity.body.position.x >= threatPos.x) 1f else -1f
        val destX = (entity.body.position.x + dir * 320f).coerceIn(130f, worldWidth - 130f)
        MovementController2D.driveTowards(entity, Vec2(destX, entity.body.position.y), dt, speedScale)
    }

    override fun hasLineOfSight(a: Vec2, b: Vec2, ignoreBodyA: Int, ignoreBodyB: Int): Boolean =
        physics.hasLineOfSight(a, b, ignoreBodyA, ignoreBodyB)

    override fun performMeleeAttack(attacker: ScpEntity, victim: ScpEntity) {
        if (attacker.attackCooldownTimer > 0f || !attacker.alive || !victim.alive) return
        attacker.attackCooldownTimer = attacker.def.attackCooldown
        attacker.attackAnimTimer = 0.24f
        attacker.facingDir = if (victim.body.position.x >= attacker.body.position.x) 1 else -1

        val dmg = attacker.effectiveDamage()
        val wasAlive = victim.alive
        val dealt = victim.takeDamage(dmg, attacker)

        // Real physical knockback impulse scaled by attacker mass
        val dir = (victim.body.position - attacker.body.position).normalized()
        val kbForce = (320f + attacker.body.mass * 24f) * attacker.scale
        victim.body.applyImpulse(Vec2(dir.x * kbForce * victim.body.mass, -190f * victim.body.mass))

        // Special on-hit traits
        if (attacker.def.id == "scp_457") {
            victim.burnTimer = max(victim.burnTimer, 3.5f)
            attacker.growthBonus = min(1.0f, attacker.growthBonus + 0.06f)
            attacker.applyScale(attacker.scale.coerceAtLeast(1f + attacker.growthBonus * 0.45f))
        } else if (attacker.def.id == "scp_106") {
            victim.acidTimer = max(victim.acidTimer, 4.0f)
        } else if (attacker.def.id == "scp_939") {
            victim.confusionTimer = max(victim.confusionTimer, 2.5f)
        }

        // SCP-049 Necromancy: fallen humanoids rise as SCP-049-2 on his team!
        if (wasAlive && !victim.alive && attacker.def.id == "scp_049" && entities.size < 95) {
            val z = spawnScp("scp_049_2", victim.body.position, attacker.effectiveTeam())
            vfx.emitShockwave(z.body.position, 90f, 0xFF84CC16.toInt(), 0.4f, 5f)
            vfx.emitCallout(z.body.position, "РЕАНИМАЦИЯ!", 0xFF84CC16.toInt())
        }

        vfx.emitBurst(victim.body.position, attacker.def.accentColor, 8, 80f, 260f, 5f, 0.35f)
        vfx.emitCallout(victim.body.position, "-${dealt.toInt()}", attacker.def.accentColor)
        camera.reportActionEvent(victim.body.position, 2.4f + (if (!victim.alive) 4.5f else 0f))
        if (dealt >= 140f) camera.triggerShake(7.5f)
    }

    override fun performRangedAttack(attacker: ScpEntity, victim: ScpEntity) {
        if (attacker.attackCooldownTimer > 0f || !attacker.alive || !victim.alive) return
        attacker.attackCooldownTimer = attacker.def.attackCooldown
        attacker.attackAnimTimer = 0.2f

        val origin = attacker.body.position + Vec2(attacker.facingDir * 24f * attacker.scale, -10f * attacker.scale)
        val dir = (victim.body.position - origin).normalized()
        attacker.aimAngle = atan2(dir.y, dir.x)

        when (attacker.def.id) {
            "chaos_raider" -> {
                // 4-pellet shotgun spread!
                for (s in -1..2) {
                    val spread = (s - 0.5f) * 0.09f
                    val v = dir.rotate(spread) * 980f
                    vfx.projectiles.add(
                        Projectile2D(
                            vfx.nextProjectileId(), ProjectileKind.SHOTGUN_PELLET,
                            attacker.id, attacker.effectiveTeam(), origin, v,
                            damage = attacker.effectiveDamage() * 0.36f, radius = 5f,
                            colorInt = 0xFFF59E0B.toInt(), lifeTime = 0.65f, knockback = 150f
                        )
                    )
                }
            }
            "mtf_jug" -> {
                val jitter = (rng.nextFloat() - 0.5f) * 0.06f
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(), ProjectileKind.HEAVY_ROUND,
                        attacker.id, attacker.effectiveTeam(), origin, dir.rotate(jitter) * 1260f,
                        damage = attacker.effectiveDamage(), radius = 6f,
                        colorInt = 0xFF93C5FD.toInt(), lifeTime = 0.9f, knockback = 175f
                    )
                )
            }
            "scp_035" -> {
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(), ProjectileKind.ACID_GLOB,
                        attacker.id, attacker.effectiveTeam(), origin, dir * 680f + Vec2(0f, -90f),
                        damage = attacker.effectiveDamage(), radius = 11f,
                        colorInt = 0xFF7C3AED.toInt(), lifeTime = 1.4f, gravityScale = 0.35f,
                        appliesAcid = true, knockback = 160f
                    )
                )
            }
            "scp_457" -> {
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(), ProjectileKind.FIREBALL,
                        attacker.id, attacker.effectiveTeam(), origin, dir * 740f,
                        damage = attacker.effectiveDamage(), radius = 13f,
                        colorInt = 0xFFF97316.toInt(), lifeTime = 1.1f, splashRadius = 68f,
                        appliesBurn = true, knockback = 210f
                    )
                )
            }
            "scp_343" -> {
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(), ProjectileKind.TELEKINETIC_ORB,
                        attacker.id, attacker.effectiveTeam(), origin, dir * 880f,
                        damage = attacker.effectiveDamage(), radius = 14f,
                        colorInt = 0xFFFDE047.toInt(), lifeTime = 1.3f, splashRadius = 90f,
                        knockback = 580f
                    )
                )
            }
            else -> {
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(), ProjectileKind.BULLET,
                        attacker.id, attacker.effectiveTeam(), origin, dir * 1320f,
                        damage = attacker.effectiveDamage(), radius = 4.5f,
                        colorInt = 0xFF38BDF8.toInt(), lifeTime = 0.9f, knockback = 120f
                    )
                )
            }
        }
        vfx.emitBeam(origin, origin + dir * 32f, attacker.def.accentColor, 0.08f, 3f)
    }

    override fun performDoorStrike(attacker: ScpEntity, door: WorldProp) {
        if (attacker.attackCooldownTimer > 0f || !door.alive) return
        attacker.attackCooldownTimer = attacker.def.attackCooldown
        attacker.attackAnimTimer = 0.25f
        val mult = when (attacker.def.id) {
            "scp_096" -> 3.2f
            "scp_682", "scp_001" -> 2.8f
            "chaos_raider" -> 2.4f
            else -> 1.15f
        }
        val destroyed = door.takeDamage(attacker.effectiveDamage() * mult)
        vfx.emitBurst(door.body.position, 0xFFF59E0B.toInt(), 8, 90f, 300f, 4f, 0.35f)
        if (destroyed) {
            destroyProp(door)
            vfx.emitCallout(door.body.position, "ПРОРЫВ ДВЕРИ!", 0xFFEF4444.toInt())
            camera.triggerShake(11f)
            camera.reportActionEvent(door.body.position, 6.5f)
        }
    }

    override fun performBlinkTeleport(scp173: ScpEntity, target: ScpEntity) {
        scp173.abilityCooldownTimer = scp173.def.abilityCooldown
        scp173.abilityAnimTimer = 0.3f
        val start = scp173.body.position
        val side = if (target.body.position.x > start.x) -46f else 46f
        val dest = Vec2(
            (target.body.position.x + side).coerceIn(110f, worldWidth - 110f),
            target.body.position.y
        )
        vfx.emitBeam(start, dest, 0xFFEF4444.toInt(), 0.22f, 9f)
        scp173.body.teleport(dest, zeroVelocity = false)
        scp173.facingDir = if (target.body.position.x >= dest.x) 1 else -1
        vfx.emitShockwave(dest, 78f, 0xFFEF4444.toInt(), 0.25f, 5f)
        val dealt = target.takeDamage(scp173.effectiveDamage() * 1.25f, scp173)
        target.body.applyImpulse(Vec2(scp173.facingDir * 420f * target.body.mass, -260f * target.body.mass))
        vfx.emitCallout(target.body.position, "ХРУСТ! -${dealt.toInt()}", 0xFFEF4444.toInt())
        camera.triggerShake(9f)
        camera.reportActionEvent(dest, 7.5f)
    }

    override fun performHealHug(healer: ScpEntity, target: ScpEntity) {
        if (healer.abilityCooldownTimer > 0f) return
        healer.abilityCooldownTimer = healer.def.abilityCooldown * 0.7f
        healer.abilityAnimTimer = 0.45f
        healer.squishFactor = 1.45f
        val healAmt = 185f * healer.damageMultiplier
        target.heal(healAmt)
        target.burnTimer = 0f
        target.acidTimer = 0f
        target.confusionTimer = 0f
        vfx.emitShockwave(target.body.position, 95f, 0xFF22C55E.toInt(), 0.4f, 5f)
        vfx.emitBurst(target.body.position, 0xFFFDE047.toInt(), 12, 60f, 180f, 6f, 0.55f, -0.25f)
        vfx.emitCallout(target.body.position, "+${healAmt.toInt()} HP", 0xFF22C55E.toInt())
    }

    /**
     * Triggers each SCP's bespoke signature ability (also manually callable from the Right Inspector!).
     */
    override fun castSignatureAbility(caster: ScpEntity, target: ScpEntity?) {
        if (!caster.alive) return
        caster.abilityCooldownTimer = caster.def.abilityCooldown
        caster.abilityAnimTimer = 0.45f
        val pos = caster.body.position

        when (caster.def.id) {
            "scp_173" -> {
                if (target != null) performBlinkTeleport(caster, target)
            }

            "scp_096" -> {
                // Unstoppable battering-ram lunge smashing enemies & props in path!
                val dir = if (target != null) (target.body.position - pos).normalized() else Vec2(caster.facingDir.toFloat(), 0f)
                caster.rageStage = 2
                caster.body.applyImpulse(Vec2(dir.x * 1150f * caster.body.mass, -280f * caster.body.mass))
                vfx.emitShockwave(pos, 150f, 0xFFDC2626.toInt(), 0.35f, 7f)
                vfx.emitCallout(pos, "ЯРОСТЬ 096!", 0xFFDC2626.toInt())
                applyRadialBlast(pos + dir * 65f, 165f * caster.scale, caster.effectiveDamage() * 1.1f, 650f, caster)
                camera.triggerShake(12f)
                camera.reportActionEvent(pos, 8.5f)
            }

            "scp_682" -> {
                // Tail slam shockwave + adaptive heal surge!
                caster.heal(220f)
                vfx.emitShockwave(pos, 260f * caster.scale, 0xFFA3E635.toInt(), 0.45f, 9f)
                vfx.emitCallout(pos, "АДАПТАЦИЯ!", 0xFFA3E635.toInt())
                applyRadialBlast(pos, 250f * caster.scale, caster.effectiveDamage() * 1.25f, 820f, caster, applyAcid = true)
                camera.triggerShake(14f)
                camera.reportActionEvent(pos, 8.0f)
            }

            "scp_049" -> {
                // Plague Surge: drains nearby enemies and raises a fresh SCP-049-2 if space allows
                vfx.emitShockwave(pos, 165f, 0xFF10B981.toInt(), 0.4f, 6f)
                applyRadialBlast(pos, 165f, caster.effectiveDamage() * 1.15f, 220f, caster)
                if (entities.count { it.alive } < 85) {
                    val z = spawnScp("scp_049_2", pos + Vec2(caster.facingDir * 52f, -10f), caster.effectiveTeam())
                    vfx.emitCallout(z.body.position, "ПОВЕТРИЕ!", 0xFF84CC16.toInt())
                }
            }

            "scp_106" -> {
                // Spawns a real Acid Pool Trigger + activates Phase Walk + pulls target with dark tether!
                caster.phaseWalkTimer = 3.5f
                caster.body.isPhasing = true
                addTriggerZone(TriggerType.ACID_POOL, Vec2(pos.x, pos.y + 24f), 96f, 24f, lifeTime = 9.0f, ownerEntityId = caster.id)
                if (target != null && target.alive) {
                    vfx.emitBeam(pos, target.body.position, 0xFF65A30D.toInt(), 0.35f, 7f, jagged = true)
                    target.acidTimer = 5.0f
                    target.stunTimer = max(target.stunTimer, 1.0f)
                    val pull = (pos - target.body.position).normalized()
                    target.body.applyImpulse(pull * 520f * target.body.mass)
                    vfx.emitCallout(target.body.position, "КАРМАННЫЙ МИР!", 0xFF84CC16.toInt())
                }
            }

            "scp_939" -> {
                // Amnestic Red Mist + predator leap
                vfx.emitShockwave(pos, 230f, 0xFFEF4444.toInt(), 0.5f, 8f)
                vfx.emitBurst(pos, 0xFFDC2626.toInt(), 18, 50f, 220f, 10f, 0.7f, -0.1f)
                for (other in entities) {
                    if (other.alive && diplomacy.areHostile(caster, other) && other.body.position.distanceTo(pos) < 230f) {
                        other.confusionTimer = 4.0f
                        other.takeDamage(caster.effectiveDamage() * 0.55f, caster)
                    }
                }
                if (target != null) {
                    val jump = (target.body.position - pos).normalized()
                    caster.body.applyImpulse(Vec2(jump.x * 780f * caster.body.mass, -440f * caster.body.mass))
                }
            }

            "scp_999" -> {
                // Euphoric Hug Wave: heals allies & pacifies hostiles (calming even SCP-096!)
                caster.squishFactor = 1.55f
                vfx.emitShockwave(pos, 220f, 0xFFFB923C.toInt(), 0.45f, 7f)
                for (other in entities) {
                    if (!other.alive || other.id == caster.id) continue
                    if (other.body.position.distanceTo(pos) <= 220f) {
                        if (diplomacy.areAllies(caster, other)) {
                            other.heal(160f)
                        } else {
                            other.pacifiedTimer = 3.5f
                            if (other.def.id == "scp_096") other.rageStage = 0
                            vfx.emitCallout(other.body.position, "УСПОКОЕН :)", 0xFFFDE047.toInt())
                        }
                    }
                }
            }

            "scp_076" -> {
                // Obsidian Blade Storm: 5 fan blades + dash!
                val baseDir = if (target != null) (target.body.position - pos).normalized() else Vec2(caster.facingDir.toFloat(), 0f)
                for (k in -2..2) {
                    val v = baseDir.rotate(k * 0.16f) * 1020f
                    vfx.projectiles.add(
                        Projectile2D(
                            vfx.nextProjectileId(), ProjectileKind.OBSIDIAN_BLADE,
                            caster.id, caster.effectiveTeam(), pos, v,
                            damage = caster.effectiveDamage() * 0.8f, radius = 9f,
                            colorInt = 0xFFC084FC.toInt(), lifeTime = 0.85f, knockback = 260f
                        )
                    )
                }
                caster.body.applyImpulse(Vec2(baseDir.x * 740f * caster.body.mass, -220f * caster.body.mass))
            }

            "scp_035" -> {
                // Psychic Domination Wave: temporarily charms weakened enemies to SCP-035's team!
                vfx.emitShockwave(pos, 320f, 0xFF7C3AED.toInt(), 0.5f, 7f)
                for (other in entities) {
                    if (other.alive && diplomacy.areHostile(caster, other) && other.body.position.distanceTo(pos) <= 320f) {
                        other.takeDamage(caster.effectiveDamage() * 0.65f, caster)
                        if (other.hp / other.maxHp < 0.7f && other.def.id != "scp_001" && other.def.id != "scp_343") {
                            other.charmedTeam = caster.effectiveTeam()
                            other.charmedTimer = 6.5f
                            vfx.emitCallout(other.body.position, "ПОДЧИНЁН!", 0xFFA855F7.toInt())
                        }
                    }
                }
            }

            "scp_457" -> {
                // Solar Inferno Ring + flame growth
                vfx.emitShockwave(pos, 260f * caster.scale, 0xFFF97316.toInt(), 0.45f, 9f)
                vfx.emitBurst(pos, 0xFFFEF08A.toInt(), 20, 120f, 380f, 8f, 0.55f, -0.3f)
                applyRadialBlast(pos, 260f * caster.scale, caster.effectiveDamage() * 1.1f, 450f, caster, applyBurn = true)
                caster.growthBonus = min(1.0f, caster.growthBonus + 0.14f)
                caster.applyScale(caster.scale.coerceAtLeast(1f + caster.growthBonus * 0.5f))
            }

            "scp_343" -> {
                // Telekinetic Mass Repulsion + Golden Shield
                caster.shieldHp = max(caster.shieldHp, 420f)
                vfx.emitShockwave(pos, 420f, 0xFFFDE047.toInt(), 0.55f, 10f)
                vfx.emitCallout(pos, "ТЕЛЕКИНЕЗ!", 0xFFFDE047.toInt())
                applyRadialBlast(pos, 420f, caster.effectiveDamage() * 0.9f, 1180f, caster)
                // Also hurl nearby physics props!
                for (p in props) {
                    if (p.alive && !p.body.isStatic && p.body.position.distanceTo(pos) < 440f) {
                        val away = (p.body.position - pos).normalized()
                        p.body.applyImpulse((away + Vec2(0f, -0.6f)) * 900f * p.body.mass)
                    }
                }
                camera.triggerShake(13f)
                camera.reportActionEvent(pos, 9.0f)
            }

            "scp_001" -> {
                // Gate Guardian Colossal Solar Flare Cleave!
                val dir = if (target != null) (target.body.position - pos).normalized() else Vec2(caster.facingDir.toFloat(), 0f)
                vfx.emitShockwave(pos, 380f, 0xFFFEF08A.toInt(), 0.55f, 12f)
                vfx.emitBeam(pos, pos + dir * 560f, 0xFFEF4444.toInt(), 0.35f, 22f)
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(), ProjectileKind.SOLAR_WAVE,
                        caster.id, caster.effectiveTeam(), pos + dir * 48f, dir * 860f,
                        damage = caster.effectiveDamage() * 1.45f, radius = 38f,
                        colorInt = 0xFFFEF08A.toInt(), lifeTime = 0.85f, splashRadius = 175f,
                        knockback = 1050f, doorBonusMultiplier = 4f, appliesBurn = true
                    )
                )
                vfx.emitCallout(pos, "СОЛНЕЧНЫЙ МЕЧ!", 0xFFFEF08A.toInt())
                camera.triggerShake(18f)
                camera.reportActionEvent(pos, 10.0f)
            }

            "scp_1048" -> {
                // Ultrasonic Ear-Piercing Shriek
                vfx.emitShockwave(pos, 290f, 0xFFFDE68A.toInt(), 0.45f, 8f)
                for (other in entities) {
                    if (other.alive && diplomacy.areHostile(caster, other) && other.body.position.distanceTo(pos) <= 290f) {
                        other.stunTimer = max(other.stunTimer, 1.5f)
                        other.takeDamage(caster.effectiveDamage() * 1.15f, caster)
                        val away = (other.body.position - pos).normalized()
                        other.body.applyImpulse(away * 520f * other.body.mass)
                    }
                }
                vfx.emitCallout(pos, "УЛЬТРАЗВУК!", 0xFFFDE68A.toInt())
            }

            "mtf_fox", "mtf_jug", "chaos_raider" -> {
                // Lob ballistic Frag Grenade or Breaching Charge!
                val dir = if (target != null) (target.body.position - pos).normalized() else Vec2(caster.facingDir.toFloat(), -0.35f)
                val isBreach = (caster.def.id == "chaos_raider")
                vfx.projectiles.add(
                    Projectile2D(
                        vfx.nextProjectileId(),
                        if (isBreach) ProjectileKind.BREACH_CHARGE else ProjectileKind.FRAG_GRENADE,
                        caster.id, caster.effectiveTeam(),
                        pos + Vec2(caster.facingDir * 20f, -14f),
                        Vec2(dir.x * 580f, dir.y * 420f - 280f),
                        damage = if (isBreach) 135f else 110f,
                        radius = 8f,
                        colorInt = if (isBreach) 0xFFF59E0B.toInt() else 0xFF38BDF8.toInt(),
                        lifeTime = 1.45f,
                        gravityScale = 0.85f,
                        splashRadius = 155f,
                        knockback = 620f,
                        doorBonusMultiplier = if (isBreach) 4.5f else 2.2f
                    )
                )
            }

            "d_class" -> {
                // Adrenaline panic dash away
                val dir = if (target != null) -sign(target.body.position.x - pos.x) else caster.facingDir.toFloat()
                caster.body.applyImpulse(Vec2(dir * 520f * caster.body.mass, -340f * caster.body.mass))
                vfx.emitCallout(pos, "БЕГУ!", 0xFFEA580C.toInt())
            }

            else -> {
                // Swarm lunge (SCP-049-2)
                if (target != null) {
                    val dir = (target.body.position - pos).normalized()
                    caster.body.applyImpulse(Vec2(dir.x * 580f * caster.body.mass, -340f * caster.body.mass))
                }
            }
        }
    }

    private fun applyRadialBlast(
        center: Vec2,
        radius: Float,
        damage: Float,
        knockback: Float,
        source: ScpEntity?,
        applyBurn: Boolean = false,
        applyAcid: Boolean = false,
        doorMult: Float = 2.0f
    ) {
        for (other in entities) {
            if (!other.alive) continue
            if (source != null && other.id == source.id) continue
            if (source != null && !diplomacy.areHostile(source, other)) continue
            val dist = other.body.position.distanceTo(center)
            if (dist <= radius) {
                val falloff = (1f - (dist / radius) * 0.55f).coerceIn(0.35f, 1f)
                other.takeDamage(damage * falloff, source)
                if (applyBurn) other.burnTimer = max(other.burnTimer, 3.2f)
                if (applyAcid) other.acidTimer = max(other.acidTimer, 3.2f)
                val away = if (dist > 4f) (other.body.position - center) / dist else Vec2(0f, -1f)
                other.body.applyImpulse(Vec2(away.x * knockback * falloff * other.body.mass, (away.y - 0.55f) * knockback * falloff * other.body.mass))
            }
        }
        for (p in props.toList()) {
            if (!p.alive) continue
            val dist = p.body.position.distanceTo(center)
            if (dist <= radius + 30f) {
                val away = if (dist > 4f) (p.body.position - center) / dist else Vec2(0f, -1f)
                if (!p.body.isStatic) {
                    p.body.applyImpulse(away * knockback * 0.8f * p.body.mass)
                }
                if (p.takeDamage(damage * doorMult)) {
                    destroyProp(p)
                }
            }
        }
    }

    private fun stepProjectiles(dt: Float) {
        val gravY = physics.gravity.y
        for (i in vfx.projectiles.indices) {
            val proj = vfx.projectiles[i]
            if (!proj.alive) continue
            proj.prevPosition = proj.position
            proj.lifeTime -= dt
            proj.velocity = Vec2(proj.velocity.x, proj.velocity.y + gravY * proj.gravityScale * dt)
            proj.position = proj.position + proj.velocity * dt

            if (proj.lifeTime <= 0f || proj.position.x < 40f || proj.position.x > worldWidth - 40f || proj.position.y > worldHeight - 40f) {
                if (proj.splashRadius > 0f) detonateProjectile(proj)
                proj.alive = false
                continue
            }

            // Terrain collision
            val hitTerrain = terrainBlocks.firstOrNull { !it.oneWay && it.body.aabb.contains(proj.position) }
            if (hitTerrain != null) {
                if (proj.kind == ProjectileKind.FRAG_GRENADE && proj.lifeTime > 0.2f) {
                    proj.velocity = Vec2(proj.velocity.x * 0.6f, -abs(proj.velocity.y) * 0.48f)
                    proj.position = proj.prevPosition
                } else {
                    if (proj.splashRadius > 0f) detonateProjectile(proj)
                    vfx.emitBurst(proj.position, proj.colorInt, 5, 60f, 180f, 3.5f, 0.25f)
                    proj.alive = false
                }
                continue
            }

            // Destructible props collision
            val hitProp = props.firstOrNull {
                it.alive && it.body.layer != 0 && it.body.aabb.expanded(proj.radius).contains(proj.position)
            }
            if (hitProp != null) {
                if (proj.splashRadius > 0f) {
                    detonateProjectile(proj)
                } else {
                    val destroyed = hitProp.takeDamage(proj.damage * proj.doorBonusMultiplier)
                    if (!hitProp.body.isStatic) {
                        hitProp.body.applyImpulse(proj.velocity.normalized() * proj.knockback * 0.6f * hitProp.body.mass)
                    }
                    if (destroyed) destroyProp(hitProp)
                }
                vfx.emitBurst(proj.position, proj.colorInt, 6, 80f, 220f, 4f, 0.28f)
                proj.alive = false
                continue
            }

            // Entity collision
            val attacker = entities.firstOrNull { it.id == proj.ownerEntityId }
            val hitEntity = entities.firstOrNull { e ->
                if (!e.alive || e.id == proj.ownerEntityId) return@firstOrNull false
                val hostile = if (attacker != null) diplomacy.areHostile(attacker, e) else (e.effectiveTeam() != proj.ownerTeam)
                hostile && e.body.aabb.expanded(proj.radius).contains(proj.position)
            }
            if (hitEntity != null) {
                if (proj.splashRadius > 0f) {
                    detonateProjectile(proj)
                } else {
                    val dealt = hitEntity.takeDamage(proj.damage, attacker)
                    if (proj.appliesBurn) hitEntity.burnTimer = max(hitEntity.burnTimer, 3f)
                    if (proj.appliesAcid) hitEntity.acidTimer = max(hitEntity.acidTimer, 3.5f)
                    hitEntity.body.applyImpulse(proj.velocity.normalized() * proj.knockback * hitEntity.body.mass)
                    vfx.emitBurst(proj.position, proj.colorInt, 6, 70f, 220f, 4f, 0.28f)
                    if (dealt >= 25f) vfx.emitCallout(hitEntity.body.position, "-${dealt.toInt()}", proj.colorInt)
                }
                proj.alive = false
            }
        }
        vfx.projectiles.removeAll { !it.alive }
    }

    private fun detonateProjectile(proj: Projectile2D) {
        val owner = entities.firstOrNull { it.id == proj.ownerEntityId }
        vfx.emitShockwave(proj.position, proj.splashRadius, proj.colorInt, 0.36f, 8f)
        vfx.emitBurst(proj.position, proj.colorInt, 16, 120f, 420f, 6f, 0.45f)
        applyRadialBlast(
            center = proj.position,
            radius = proj.splashRadius,
            damage = proj.damage,
            knockback = proj.knockback,
            source = owner,
            applyBurn = proj.appliesBurn,
            applyAcid = proj.appliesAcid,
            doorMult = proj.doorBonusMultiplier
        )
        camera.triggerShake(10f)
        camera.reportActionEvent(proj.position, 6.5f)
    }

    private fun destroyProp(prop: WorldProp) {
        prop.alive = false
        physics.removeBody(prop.body)
        if (prop.triggerId > 0) physics.triggers.removeAll { it.id == prop.triggerId }
        props.remove(prop)

        if (prop.kind == PropKind.EXPLOSIVE_BARREL) {
            vfx.emitShockwave(prop.body.position, 240f, 0xFFEF4444.toInt(), 0.45f, 10f)
            vfx.emitBurst(prop.body.position, 0xFFF97316.toInt(), 24, 160f, 520f, 8f, 0.55f)
            vfx.emitCallout(prop.body.position, "ВЗРЫВ!", 0xFFEF4444.toInt())
            applyRadialBlast(prop.body.position, 240f, 240f, 920f, source = null, applyBurn = true, doorMult = 3.0f)
            camera.triggerShake(16f)
            camera.reportActionEvent(prop.body.position, 9.0f)
        } else {
            vfx.emitBurst(prop.body.position, prop.kind.colorInt, 16, 100f, 340f, 7f, 0.5f)
        }
    }

    private fun handleCollisionEvent(ev: CollisionEvent) {
        // High-speed physics collision impact damage (falling crates, wrecking ball, telekinetic throws!)
        if (ev.impactSpeed > 440f) {
            vfx.emitBurst(ev.contactPoint, 0xFFFDE047.toInt(), 5, 60f, 200f, 3.5f, 0.25f)
            val entityA = entities.firstOrNull { it.body.id == ev.bodyA.id }
            val entityB = entities.firstOrNull { it.body.id == ev.bodyB.id }
            val propA = props.firstOrNull { it.body.id == ev.bodyA.id }
            val propB = props.firstOrNull { it.body.id == ev.bodyB.id }

            val impactDamage = ((ev.impactSpeed - 420f) * 0.14f).coerceIn(8f, 190f)

            // Wrecking ball or flung crate crushing entities!
            if (entityA != null && propB != null && ev.bodyB.mass > 4f) {
                entityA.takeDamage(impactDamage * 1.4f, isHazard = true)
            }
            if (entityB != null && propA != null && ev.bodyA.mass > 4f) {
                entityB.takeDamage(impactDamage * 1.4f, isHazard = true)
            }
            // Explosive barrel detonates on heavy collision!
            if (propA?.kind == PropKind.EXPLOSIVE_BARREL && ev.impactSpeed > 480f) {
                if (propA.takeDamage(impactDamage * 2f)) destroyProp(propA)
            }
            if (propB?.kind == PropKind.EXPLOSIVE_BARREL && ev.impactSpeed > 480f) {
                if (propB.takeDamage(impactDamage * 2f)) destroyProp(propB)
            }
            // Enraged SCP-096 or SCP-682 smashing through Blast Doors on impact!
            if (propB?.kind == PropKind.BLAST_DOOR && entityA != null && (entityA.rageStage == 2 || entityA.def.id == "scp_682")) {
                if (propB.takeDamage(impactDamage * 4.5f)) destroyProp(propB)
            }
            if (propA?.kind == PropKind.BLAST_DOOR && entityB != null && (entityB.rageStage == 2 || entityB.def.id == "scp_682")) {
                if (propA.takeDamage(impactDamage * 4.5f)) destroyProp(propA)
            }
        }
    }

    // ---- TriggerListener implementation ----

    override fun onTriggerEnter(trigger: TriggerZone2D, body: RigidBody2D) {
        val entity = entities.firstOrNull { it.body.id == body.id && it.alive }
        when (trigger.type) {
            TriggerType.JUMP_PAD -> {
                body.velocity = Vec2(body.velocity.x, 0f)
                body.applyImpulse(Vec2(trigger.impulse.x * body.mass, trigger.impulse.y * body.mass))
                vfx.emitShockwave(trigger.position, 80f, 0xFFA855F7.toInt(), 0.3f, 5f)
            }
            TriggerType.ESCAPE_EXIT -> {
                if (entity != null && entity.def.id == "d_class") {
                    escapedCount++
                    vfx.emitCallout(entity.body.position, "СБЕЖАЛ! (#$escapedCount)", 0xFF22C55E.toInt())
                    vfx.emitShockwave(entity.body.position, 90f, 0xFF22C55E.toInt(), 0.4f, 6f)
                    removeEntity(entity.id)
                }
            }
            else -> Unit
        }
    }

    override fun onTriggerStay(trigger: TriggerZone2D, body: RigidBody2D, dt: Float) {
        val entity = entities.firstOrNull { it.body.id == body.id && it.alive }
        when (trigger.type) {
            TriggerType.TESLA_GATE -> {
                if (trigger.pulseActive) {
                    if (entity != null) {
                        entity.takeDamage(trigger.damagePerSecond * dt, isHazard = true)
                        entity.stunTimer = max(entity.stunTimer, 0.35f)
                    }
                    val pushDir = if (body.position.x < trigger.position.x) -1f else 1f
                    body.applyImpulse(Vec2(pushDir * 140f * body.mass * dt * 10f, -60f * body.mass * dt * 10f))
                    if (rng.nextFloat() < 0.3f) {
                        vfx.emitBeam(
                            Vec2(trigger.position.x, trigger.aabb.minY),
                            body.position,
                            0xFF38BDF8.toInt(),
                            0.12f,
                            4f,
                            jagged = true
                        )
                    }
                }
            }
            TriggerType.ACID_POOL -> {
                // Viscous buoyancy drag + corrosive damage (SCP-106 immune to own acid)
                body.velocity = Vec2(body.velocity.x * 0.92f, body.velocity.y * 0.90f)
                if (entity != null && entity.def.id != "scp_106") {
                    entity.takeDamage(trigger.damagePerSecond * dt, isHazard = true)
                    entity.acidTimer = max(entity.acidTimer, 1.0f)
                }
            }
            TriggerType.HEAL_BAY -> {
                if (entity != null && entity.hp < entity.maxHp) {
                    entity.heal(trigger.healPerSecond * dt)
                    entity.burnTimer = 0f
                    entity.acidTimer = 0f
                }
            }
            TriggerType.GRAVITY_WELL -> {
                body.applyForce(Vec2(0f, -physics.gravity.y * 1.45f * body.mass))
            }
            else -> Unit
        }
    }

    override fun onTriggerExit(trigger: TriggerZone2D, body: RigidBody2D) = Unit

    fun showBanner(message: String, duration: Float = 3.0f) {
        latestBannerMessage = message
        bannerTimer = duration
    }

    fun pickEntityAtWorld(worldPos: Vec2, padding: Float = 26f): ScpEntity? {
        return entities
            .filter { it.body.aabb.expanded(padding).contains(worldPos) }
            .minByOrNull { it.body.position.distanceSqTo(worldPos) }
    }

    fun getSelectedEntity(): ScpEntity? = entities.firstOrNull { it.id == selectedEntityId }
}
