package com.scp.multiverse.engine

import com.scp.multiverse.entities.TeamId
import com.scp.multiverse.physics.Vec2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class ProjectileKind {
    BULLET,
    HEAVY_ROUND,
    SHOTGUN_PELLET,
    FRAG_GRENADE,
    BREACH_CHARGE,
    ACID_GLOB,
    FIREBALL,
    OBSIDIAN_BLADE,
    TELEKINETIC_ORB,
    SOLAR_WAVE
}

class Projectile2D(
    val id: Int,
    val kind: ProjectileKind,
    val ownerEntityId: Int,
    val ownerTeam: TeamId,
    var position: Vec2,
    var velocity: Vec2,
    val damage: Float,
    val radius: Float,
    val colorInt: Int,
    var lifeTime: Float,
    val gravityScale: Float = 0f,
    val splashRadius: Float = 0f,
    val knockback: Float = 220f,
    val doorBonusMultiplier: Float = 1f,
    val appliesBurn: Boolean = false,
    val appliesAcid: Boolean = false,
    val appliesCharm: Boolean = false
) {
    var prevPosition: Vec2 = position
    var alive: Boolean = true
}

class Particle2D(
    var position: Vec2,
    var velocity: Vec2,
    var size: Float,
    var colorInt: Int,
    var life: Float,
    val maxLife: Float,
    val gravityScale: Float = 0.6f
)

class ShockwaveRing(
    val position: Vec2,
    var radius: Float,
    val maxRadius: Float,
    val colorInt: Int,
    var life: Float,
    val maxLife: Float,
    val strokeWidth: Float = 6f
)

class BeamArc(
    val start: Vec2,
    val end: Vec2,
    val colorInt: Int,
    var life: Float,
    val maxLife: Float,
    val thickness: Float = 4f,
    val jagged: Boolean = false
)

class FloatingCallout(
    var position: Vec2,
    val text: String,
    val colorInt: Int,
    var life: Float,
    val maxLife: Float = 0.95f
)

enum class RandomEventType(val title: String, val subtitle: String, val duration: Float) {
    BLACKOUT("ОТКЛЮЧЕНИЕ СВЕТА", "Тьма в комплексе — SCP-173 не остановить!", 8.0f),
    LOW_GRAVITY("ГРАВИ-АНОМАЛИЯ", "Гравитация снижена до 25%", 9.0f),
    EARTHQUAKE("СЕЙСМИЧЕСКИЙ УДАР", "Объекты теряют равновесие!", 4.5f),
    RIFT_WAVE("ПРОРЫВ РАЗЛОМА", "Новые аномалии врываются в комплекс!", 2.5f),
    BERSERK_SURGE("ПСИ-ВСПЛЕСК", "Все существа впадают в агрессию!", 7.0f),
    ACID_SURGE("ВЫБРОС КИСЛОТЫ", "Коррозийные лужи по всему сектору!", 5.0f)
}

/**
 * Lightweight, capped VFX & projectile manager keeping mobile rendering smooth at 60 FPS.
 */
class VfxSystem {
    val projectiles = ArrayList<Projectile2D>(96)
    val particles = ArrayList<Particle2D>(380)
    val shockwaves = ArrayList<ShockwaveRing>(48)
    val beams = ArrayList<BeamArc>(48)
    val callouts = ArrayList<FloatingCallout>(48)

    private var nextProjectileId = 1
    private val rng = Random(42)

    fun nextProjectileId(): Int = nextProjectileId++

    fun clear() {
        projectiles.clear()
        particles.clear()
        shockwaves.clear()
        beams.clear()
        callouts.clear()
    }

    fun emitBurst(
        pos: Vec2,
        colorInt: Int,
        count: Int = 10,
        minSpeed: Float = 60f,
        maxSpeed: Float = 320f,
        size: Float = 5f,
        life: Float = 0.45f,
        gravityScale: Float = 0.65f
    ) {
        val allowed = count.coerceAtMost(24)
        for (i in 0 until allowed) {
            if (particles.size >= 360) particles.removeAt(0)
            val angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
            val speed = minSpeed + rng.nextFloat() * (maxSpeed - minSpeed)
            particles.add(
                Particle2D(
                    position = pos,
                    velocity = Vec2(cos(angle) * speed, sin(angle) * speed - 40f),
                    size = size * (0.65f + rng.nextFloat() * 0.7f),
                    colorInt = colorInt,
                    life = life * (0.6f + rng.nextFloat() * 0.6f),
                    maxLife = life,
                    gravityScale = gravityScale
                )
            )
        }
    }

    fun emitShockwave(
        pos: Vec2,
        maxRadius: Float,
        colorInt: Int,
        duration: Float = 0.36f,
        strokeWidth: Float = 6f
    ) {
        if (shockwaves.size >= 40) shockwaves.removeAt(0)
        shockwaves.add(ShockwaveRing(pos, 10f, maxRadius, colorInt, duration, duration, strokeWidth))
    }

    fun emitBeam(
        start: Vec2,
        end: Vec2,
        colorInt: Int,
        duration: Float = 0.16f,
        thickness: Float = 4f,
        jagged: Boolean = false
    ) {
        if (beams.size >= 42) beams.removeAt(0)
        beams.add(BeamArc(start, end, colorInt, duration, duration, thickness, jagged))
    }

    fun emitCallout(pos: Vec2, text: String, colorInt: Int) {
        if (callouts.size >= 32) callouts.removeAt(0)
        callouts.add(FloatingCallout(pos + Vec2(0f, -38f), text, colorInt, 0.9f, 0.9f))
    }

    fun stepVisuals(dt: Float, gravityY: Float) {
        particles.removeAll { p ->
            p.life -= dt
            p.velocity = Vec2(p.velocity.x * 0.97f, p.velocity.y + gravityY * p.gravityScale * dt)
            p.position = p.position + p.velocity * dt
            p.life <= 0f
        }
        shockwaves.removeAll { s ->
            s.life -= dt
            val t = 1f - (s.life / s.maxLife).coerceIn(0f, 1f)
            s.radius = 12f + (s.maxRadius - 12f) * t
            s.life <= 0f
        }
        beams.removeAll { b ->
            b.life -= dt
            b.life <= 0f
        }
        callouts.removeAll { c ->
            c.life -= dt
            c.position = c.position + Vec2(0f, -46f * dt)
            c.life <= 0f
        }
    }
}
