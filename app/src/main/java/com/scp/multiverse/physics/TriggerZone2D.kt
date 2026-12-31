package com.scp.multiverse.physics

/**
 * Non-solid trigger volumes that track body enter, stay, and exit events.
 */
enum class TriggerType(val displayName: String) {
    TESLA_GATE("Тесла-ворота"),
    ACID_POOL("Кислотная ванна"),
    HEAL_BAY("Медблок / Регенерация"),
    JUMP_PAD("Грави-катапульта"),
    RADIATION_ZONE("Зона радиации"),
    ESCAPE_EXIT("Зона побега"),
    RIFT_PORTAL("Портал аномалий"),
    GRAVITY_WELL("Аномалия гравитации")
}

class TriggerZone2D(
    val id: Int,
    val type: TriggerType,
    var position: Vec2,
    var halfWidth: Float,
    var halfHeight: Float,
    var damagePerSecond: Float = 0f,
    var healPerSecond: Float = 0f,
    var impulse: Vec2 = Vec2.ZERO,
    var pulseInterval: Float = 0f,
    var pulseDuration: Float = 0.5f,
    var ownerEntityId: Int = -1,
    var lifeTime: Float = -1f // -1 = permanent
) {
    var active: Boolean = true
    var timer: Float = 0f
    var pulseActive: Boolean = pulseInterval <= 0f
    val overlappingBodyIds: MutableSet<Int> = mutableSetOf()

    val aabb: Aabb2D
        get() = Aabb2D(
            position.x - halfWidth,
            position.y - halfHeight,
            position.x + halfWidth,
            position.y + halfHeight
        )

    fun stepTimer(dt: Float) {
        if (!active) return
        timer += dt
        if (lifeTime > 0f) {
            lifeTime -= dt
            if (lifeTime <= 0f) {
                active = false
                return
            }
        }
        if (pulseInterval > 0f) {
            val phase = timer % pulseInterval
            pulseActive = phase < pulseDuration
        } else {
            pulseActive = true
        }
    }
}

interface TriggerListener {
    fun onTriggerEnter(trigger: TriggerZone2D, body: RigidBody2D)
    fun onTriggerStay(trigger: TriggerZone2D, body: RigidBody2D, dt: Float)
    fun onTriggerExit(trigger: TriggerZone2D, body: RigidBody2D)
}
