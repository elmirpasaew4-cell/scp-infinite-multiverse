package com.scp.multiverse.physics

import kotlin.math.min
import kotlin.math.sqrt

/**
 * Physical surface and density properties driving restitution, friction, mass, and air/fluid drag.
 */
enum class PhysicsMaterial2D(
    val displayName: String,
    val restitution: Float,
    val staticFriction: Float,
    val dynamicFriction: Float,
    val density: Float,
    val linearDrag: Float,
    val angularDrag: Float
) {
    FLESH(
        displayName = "Плоть",
        restitution = 0.14f,
        staticFriction = 0.58f,
        dynamicFriction = 0.42f,
        density = 1.0f,
        linearDrag = 0.35f,
        angularDrag = 2.4f
    ),
    CONCRETE(
        displayName = "Бетон",
        restitution = 0.08f,
        staticFriction = 0.85f,
        dynamicFriction = 0.68f,
        density = 2.6f,
        linearDrag = 0.18f,
        angularDrag = 3.0f
    ),
    STEEL(
        displayName = "Сталь",
        restitution = 0.22f,
        staticFriction = 0.52f,
        dynamicFriction = 0.38f,
        density = 3.2f,
        linearDrag = 0.12f,
        angularDrag = 1.8f
    ),
    RUBBER_ELASTIC(
        displayName = "Гель / Резина",
        restitution = 0.82f,
        staticFriction = 0.72f,
        dynamicFriction = 0.50f,
        density = 0.75f,
        linearDrag = 0.25f,
        angularDrag = 1.2f
    ),
    SLIME(
        displayName = "Коррозийная слизь",
        restitution = 0.28f,
        staticFriction = 0.22f,
        dynamicFriction = 0.14f,
        density = 0.9f,
        linearDrag = 0.55f,
        angularDrag = 1.6f
    ),
    ICE(
        displayName = "Лёд",
        restitution = 0.12f,
        staticFriction = 0.08f,
        dynamicFriction = 0.05f,
        density = 1.0f,
        linearDrag = 0.08f,
        angularDrag = 0.6f
    ),
    CRYSTAL(
        displayName = "Кристалл / Плазма",
        restitution = 0.45f,
        staticFriction = 0.36f,
        dynamicFriction = 0.25f,
        density = 1.8f,
        linearDrag = 0.20f,
        angularDrag = 1.4f
    ),
    ETHEREAL(
        displayName = "Эфир (фазовый)",
        restitution = 0.05f,
        staticFriction = 0.12f,
        dynamicFriction = 0.08f,
        density = 0.55f,
        linearDrag = 0.85f,
        angularDrag = 3.0f
    ),
    WOOD_CRATE(
        displayName = "Дерево / Ящик",
        restitution = 0.24f,
        staticFriction = 0.62f,
        dynamicFriction = 0.48f,
        density = 0.85f,
        linearDrag = 0.22f,
        angularDrag = 2.0f
    );

    companion object {
        fun combineRestitution(a: PhysicsMaterial2D, b: PhysicsMaterial2D): Float =
            maxOf(a.restitution, b.restitution).coerceAtMost(0.92f)

        fun combineStaticFriction(a: PhysicsMaterial2D, b: PhysicsMaterial2D): Float =
            sqrt(a.staticFriction * b.staticFriction)

        fun combineDynamicFriction(a: PhysicsMaterial2D, b: PhysicsMaterial2D): Float =
            min(1f, sqrt(a.dynamicFriction * b.dynamicFriction))
    }
}
