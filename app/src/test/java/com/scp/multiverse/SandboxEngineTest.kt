package com.scp.multiverse

import com.scp.multiverse.ai.AiState
import com.scp.multiverse.camera.CameraMode
import com.scp.multiverse.camera.SandboxCamera
import com.scp.multiverse.engine.RandomEventType
import com.scp.multiverse.engine.SandboxWorldEngine
import com.scp.multiverse.entities.DiplomacyRelation
import com.scp.multiverse.entities.PropKind
import com.scp.multiverse.entities.ScpCatalog
import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.Collider2D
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxEngineTest {

    @Test
    fun physicsMaterialsAndGravityWorkCorrectly() {
        val world = PhysicsWorld2D(2000f, 1000f, Vec2(0f, 1000f))
        val floor = RigidBody2D(
            id = world.allocateBodyId(),
            position = Vec2(1000f, 950f),
            collider = Collider2D.Box(1000f, 50f),
            material = PhysicsMaterial2D.CONCRETE,
            isStatic = true
        )
        val rubber = RigidBody2D(
            id = world.allocateBodyId(),
            position = Vec2(500f, 300f),
            collider = Collider2D.Circle(20f),
            material = PhysicsMaterial2D.RUBBER_ELASTIC
        )
        val concrete = RigidBody2D(
            id = world.allocateBodyId(),
            position = Vec2(700f, 300f),
            collider = Collider2D.Circle(20f),
            material = PhysicsMaterial2D.CONCRETE
        )
        world.addBody(floor)
        world.addBody(rubber)
        world.addBody(concrete)

        var rubberMaxReboundVel = 0f
        var concreteMaxReboundVel = 0f
        repeat(120) {
            world.step(1f / 60f)
            if (rubber.velocity.y < rubberMaxReboundVel) rubberMaxReboundVel = rubber.velocity.y
            if (concrete.velocity.y < concreteMaxReboundVel) concreteMaxReboundVel = concrete.velocity.y
        }
        assertTrue("Rubber should rebound much faster upward than concrete", rubberMaxReboundVel < concreteMaxReboundVel - 120f)
    }

    @Test
    fun distanceAndSpringJointsConstrainBodies() {
        val world = PhysicsWorld2D(2000f, 1000f, Vec2(0f, 900f))
        val anchor = world.addBody(
            RigidBody2D(world.allocateBodyId(), Vec2(600f, 200f), Collider2D.Box(10f, 10f), isStatic = true)
        )
        val bob = world.addBody(
            RigidBody2D(world.allocateBodyId(), Vec2(750f, 200f), Collider2D.Circle(16f))
        )
        world.addJoint(Joint2D.DistanceJoint(world.allocateJointId(), anchor, bob, targetDistance = 150f))

        repeat(90) { world.step(1f / 60f) }

        val dist = anchor.position.distanceTo(bob.position)
        assertTrue("DistanceJoint must keep bob near 150 units (was $dist)", dist in 135f..168f)
    }

    @Test
    fun triggerZonesFireEnterStayAndExitEvents() {
        val world = PhysicsWorld2D(2000f, 1000f, Vec2.ZERO)
        val body = world.addBody(
            RigidBody2D(world.allocateBodyId(), Vec2(100f, 500f), Collider2D.Circle(16f), gravityScale = 0f)
        )
        body.velocity = Vec2(400f, 0f)
        val trigger = world.addTrigger(
            TriggerZone2D(world.allocateTriggerId(), TriggerType.JUMP_PAD, Vec2(260f, 500f), 40f, 40f)
        )

        var entered = 0
        var stayed = 0
        var exited = 0
        world.triggerListener = object : TriggerListener {
            override fun onTriggerEnter(trigger: TriggerZone2D, body: RigidBody2D) { entered++ }
            override fun onTriggerStay(trigger: TriggerZone2D, body: RigidBody2D, dt: Float) { stayed++ }
            override fun onTriggerExit(trigger: TriggerZone2D, body: RigidBody2D) { exited++ }
        }

        repeat(90) { world.step(1f / 60f) }
        assertEquals("Body should enter trigger once", 1, entered)
        assertTrue("Body should stay inside trigger multiple ticks", stayed >= 3)
        assertEquals("Body should exit trigger once", 1, exited)
    }

    @Test
    fun independentCameraSupportsAllFourModesAndImmediateManualTakeover() {
        val cam = SandboxCamera(6400f, 2200f)
        cam.setViewport(1920f, 1080f)
        assertEquals("Camera must default to FREE mode, never locked to fighters", CameraMode.FREE, cam.mode)

        // Pinch zoom locks world focal point
        val focusScreen = Vec2(1200f, 640f)
        val beforeWorld = cam.screenToWorld(focusScreen)
        cam.zoomAtScreenPoint(1.5f, focusScreen.x, focusScreen.y)
        val afterWorld = cam.screenToWorld(focusScreen)
        assertTrue("Pinch focal world coordinate must remain stable", beforeWorld.distanceTo(afterWorld) < 3f)

        // Overview mode zooms out to show entire world
        cam.setMode(CameraMode.OVERVIEW)
        repeat(60) { cam.update(1f / 60f, emptyList()) }
        assertEquals(CameraMode.OVERVIEW, cam.mode)
        assertTrue("Overview zoom should frame full 6400px facility", cam.zoom <= 0.46f)

        // Cinematic mode immediately yields to FREE on 1-finger pan
        cam.setMode(CameraMode.CINEMATIC)
        cam.reportActionEvent(Vec2(4800f, 1200f), 9.0f)
        cam.update(1f / 60f, emptyList())
        assertEquals(CameraMode.CINEMATIC, cam.mode)

        cam.panByScreenDelta(50f, -20f)
        assertEquals("Manual pan must immediately restore FREE CAMERA control", CameraMode.FREE, cam.mode)
    }

    @Test
    fun scp173FreezesUnderDirectObservationAndMovesDuringBlackout() {
        val engine = SandboxWorldEngine()
        engine.clearAllEntitiesAndProps()

        val floorY = engine.physics.worldHeight - 160f
        val statue = engine.spawnScp("scp_173", Vec2(2000f, floorY), TeamId.SCP_ANOMALIES)
        val guard = engine.spawnScp("mtf_fox", Vec2(2350f, floorY), TeamId.FOUNDATION_MTF)
        guard.facingDir = -1 // Looking directly at SCP-173
        guard.isBlinking = false
        guard.blinkTimer = 99f // Keep eyes wide open for deterministic test

        repeat(10) { engine.stepFixed(1f / 60f) }
        assertTrue("SCP-173 must be marked observed", statue.isObserved)
        assertEquals("SCP-173 must freeze in OBSERVED_FROZEN state", AiState.OBSERVED_FROZEN, statue.stateMachine.currentState)

        // Trigger Blackout event -> SCP-173 is no longer frozen!
        engine.triggerRandomEventNow(RandomEventType.BLACKOUT)
        repeat(12) { engine.stepFixed(1f / 60f) }
        assertFalse("SCP-173 must not be frozen during Blackout", statue.isObserved)
        assertNotEquals(AiState.OBSERVED_FROZEN, statue.stateMachine.currentState)
    }

    @Test
    fun scp096AgitatesAndEnragesWhenLookedAt() {
        val engine = SandboxWorldEngine()
        engine.clearAllEntitiesAndProps()

        val floorY = engine.physics.worldHeight - 160f
        val shyGuy = engine.spawnScp("scp_096", Vec2(2000f, floorY), TeamId.SCP_ANOMALIES)
        val viewer = engine.spawnScp("mtf_jug", Vec2(2480f, floorY), TeamId.FOUNDATION_MTF)
        viewer.maxHp = 4000f
        viewer.hp = 4000f
        viewer.facingDir = -1
        viewer.isBlinking = false
        viewer.blinkTimer = 99f

        assertEquals(0, shyGuy.rageStage)
        repeat(5) { engine.stepFixed(1f / 60f) }
        assertEquals("SCP-096 must enter Agitation stage 1 when viewed", 1, shyGuy.rageStage)

        // Advance past 2.6s agitation duration
        var reachedEnraged = false
        repeat(170) {
            engine.stepFixed(1f / 60f)
            if (shyGuy.rageStage == 2) reachedEnraged = true
        }
        assertTrue("SCP-096 must enter Enraged stage 2", reachedEnraged)
        assertEquals("SCP-096 must stay enraged while viewer is still alive", 2, shyGuy.rageStage)
    }

    @Test
    fun liveDiplomacyAndSimulationTimelineSnapshotResetWork() {
        val engine = SandboxWorldEngine()
        engine.clearAllEntitiesAndProps()
        val a = engine.spawnScp("scp_682", Vec2(1600f, 1800f), TeamId.SCP_ANOMALIES)
        val b = engine.spawnScp("mtf_fox", Vec2(2400f, 1800f), TeamId.FOUNDATION_MTF)
        assertTrue("SCP-682 should have spring-joint tail segments", a.tailBodyIds.size == 3)

        assertTrue(engine.diplomacy.areHostile(a, b))
        engine.diplomacy.setRelation(TeamId.SCP_ANOMALIES, TeamId.FOUNDATION_MTF, DiplomacyRelation.ALLY)
        assertFalse("Diplomacy flip to ALLY must immediately stop hostility", engine.diplomacy.areHostile(a, b))

        engine.captureInitialSnapshot()
        // Step frame-by-frame while paused
        engine.pause()
        val t0 = engine.simTime
        engine.stepSingleFrame()
        assertTrue("Step-by-step must advance simulation time by one fixed step", engine.simTime > t0)
        assertFalse("Step-by-step must remain paused", engine.isRunning)

        // Add extra entity then RESET -> should cleanly restore exact 2-entity snapshot
        engine.spawnScp("scp_999", Vec2(2000f, 1800f), TeamId.NEUTRAL_SUBJECTS)
        assertEquals(3, engine.entities.size)
        engine.resetToSnapshot()
        assertEquals("Reset must restore exact snapshot entity count", 2, engine.entities.size)
    }

    @Test
    fun allElevenScenariosLoadAndSimulateSixtyTicksWithoutError() {
        val engine = SandboxWorldEngine()
        assertEquals("Catalog should expose all 18 SCP/faction units", 18, ScpCatalog.all.size)
        assertEquals("Prop catalog should expose all 8 interactive props", 8, PropKind.entries.size)

        for (scenario in ScenarioId.entries) {
            ScenarioLibrary.loadScenario(engine, scenario)
            assertTrue("Scenario $scenario must populate entities", engine.entities.isNotEmpty())
            if (scenario == ScenarioId.ONE_VS_HUNDRED) {
                assertTrue("1 vs Many must spawn 45+ entities", engine.entities.size >= 45)
            }
            if (scenario == ScenarioId.FREE_FOR_ALL) {
                assertEquals("FFA must spawn all 18 unique SCPs", 18, engine.entities.size)
            }
            repeat(60) {
                engine.stepFixed(1f / 60f)
            }
            assertTrue("Simulation time must advance in $scenario", engine.simTime > 0.9f)
        }
    }
}
