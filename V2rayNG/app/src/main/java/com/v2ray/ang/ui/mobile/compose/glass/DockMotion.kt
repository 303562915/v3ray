package com.v2ray.ang.ui.mobile.compose.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * One axis of the reference dock's motion, integrated the way Flutter's `SpringSimulation` does:
 * mass 1, a spring force pulled toward the target and a damping force proportional to velocity, so
 * each displacement has the frequency `sqrt(stiffness)` and the decay `2 * sqrt(stiffness) * ratio`.
 *
 * This exists because Compose's `Animatable` restarts with **zero velocity** whenever its target is
 * retargeted, and the dock retargets on every pointer move: that reads as a stutter, not as a hand
 * dragging glass. Here the target changes while the integration keeps running, so a drag stays
 * continuous and a release keeps the velocity the finger gave it.
 */
class DockSpring(initial: Float) {

    var value by mutableFloatStateOf(initial)
        private set
    var target = initial
        private set
    var velocity = 0f
        private set
    var acceleration = 0f
        private set

    private var stiffness = 0f
    private var dampingRatio = 1f

    val active: Boolean
        get() = abs(target - value) > VALUE_EPSILON || abs(velocity) > VELOCITY_EPSILON

    /** Puts the value at [value] with no motion, as a spring at rest. */
    fun jumpTo(value: Float) {
        this.value = value
        target = value
        velocity = 0f
        acceleration = 0f
    }

    /** Retargets without interrupting the motion already under way. */
    fun to(target: Float, stiffness: Float, dampingRatio: Float) {
        this.target = target
        this.stiffness = stiffness
        this.dampingRatio = dampingRatio
    }

    /** Advances one frame. [dt] is clamped by the caller to keep the integration stable. */
    fun step(dt: Float) {
        if (!active) {
            value = target
            velocity = 0f
            acceleration = 0f
            return
        }
        val spring = stiffness * (target - value)
        val damping = 2f * sqrt(stiffness) * dampingRatio * velocity
        acceleration = spring - damping
        velocity += acceleration * dt
        value += velocity * dt
        if (abs(target - value) <= VALUE_EPSILON && abs(velocity) <= VELOCITY_EPSILON) {
            value = target
            velocity = 0f
            acceleration = 0f
        }
    }

    private companion object {
        const val VALUE_EPSILON = 0.0005f
        const val VELOCITY_EPSILON = 0.005f
    }
}

/**
 * Every spring the reference dock animates with, one per axis of its motion:
 *
 *  - [lens] is the selection's position in destination units, which also drives the jelly;
 *  - [lift] raises the lens out of the platter into glass;
 *  - [swell] grows the whole bar while a pointer is down;
 *  - [jelly] stretches the lens sideways and squashes it as it travels;
 *  - [stretch] is the rubber band the bar leans on when a drag is pulled past either end;
 *  - [glow] is the touch light, and [glowSpread] is how far it has faded out.
 *
 * The frame loop that calls [step] lives in the bar; [wake] is how a retarget starts that loop again
 * after it has parked on `receive`.
 */
class DockMotion(initialLens: Float, private val onWake: () -> Unit = {}) {

    val lens = DockSpring(initialLens)
    val lift = DockSpring(0f)
    val swell = DockSpring(0f)
    val jelly = DockSpring(0f)
    val stretch = DockSpring(0f)
    val glow = DockSpring(0f)
    val glowSpread = DockSpring(0f)

    private val springs = listOf(lens, lift, swell, jelly, stretch, glow, glowSpread)

    fun anyActive(): Boolean = springs.any { it.active }

    fun step(dt: Float) {
        for (spring in springs) spring.step(dt)
    }

    fun wake() = onWake()
}
