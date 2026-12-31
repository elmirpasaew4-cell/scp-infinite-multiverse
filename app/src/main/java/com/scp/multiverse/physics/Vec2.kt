package com.scp.multiverse.physics

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight 2D vector used across physics, AI steering, camera transforms, and rendering.
 */
data class Vec2(
    val x: Float = 0f,
    val y: Float = 0f
) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Float) = Vec2(x * s, y * s)
    operator fun div(s: Float) = if (abs(s) > 1e-6f) Vec2(x / s, y / s) else ZERO
    operator fun unaryMinus() = Vec2(-x, -y)

    fun dot(o: Vec2): Float = x * o.x + y * o.y
    fun cross(o: Vec2): Float = x * o.y - y * o.x
    fun perp(): Vec2 = Vec2(-y, x)

    fun lengthSq(): Float = x * x + y * y
    fun length(): Float = sqrt(lengthSq())

    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-6f) Vec2(x / len, y / len) else ZERO
    }

    fun distanceTo(o: Vec2): Float = hypot((o.x - x).toDouble(), (o.y - y).toDouble()).toFloat()
    fun distanceSqTo(o: Vec2): Float {
        val dx = o.x - x
        val dy = o.y - y
        return dx * dx + dy * dy
    }

    fun rotate(rad: Float): Vec2 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec2(x * c - y * s, x * s + y * c)
    }

    fun clampLength(maxLen: Float): Vec2 {
        val lenSq = lengthSq()
        if (lenSq <= maxLen * maxLen) return this
        val scale = maxLen / sqrt(lenSq)
        return Vec2(x * scale, y * scale)
    }

    fun lerp(target: Vec2, t: Float): Vec2 {
        val ct = t.coerceIn(0f, 1f)
        return Vec2(x + (target.x - x) * ct, y + (target.y - y) * ct)
    }

    companion object {
        val ZERO = Vec2(0f, 0f)
        val UP = Vec2(0f, -1f)
        val DOWN = Vec2(0f, 1f)
        val LEFT = Vec2(-1f, 0f)
        val RIGHT = Vec2(1f, 0f)

        fun fromAngle(rad: Float, magnitude: Float = 1f): Vec2 =
            Vec2(cos(rad) * magnitude, sin(rad) * magnitude)
    }
}

/**
 * Axis-aligned bounding box in world space (Y increases downward in 2D screen/world coordinates).
 */
data class Aabb2D(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerY: Float get() = (minY + maxY) * 0.5f

    fun intersects(other: Aabb2D): Boolean =
        minX <= other.maxX && maxX >= other.minX && minY <= other.maxY && maxY >= other.minY

    fun contains(p: Vec2): Boolean =
        p.x in minX..maxX && p.y in minY..maxY

    fun expanded(margin: Float): Aabb2D =
        Aabb2D(minX - margin, minY - margin, maxX + margin, maxY + margin)
}
