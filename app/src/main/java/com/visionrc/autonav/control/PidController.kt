package com.visionrc.autonav.control

import kotlin.math.max
import kotlin.math.min

/**
 * Closed-Loop PID Controller with Integral Anti-Windup and Output Clamping.
 */
class PidController(
    var kp: Float = 1.2f,
    var ki: Float = 0.05f,
    var kd: Float = 0.3f,
    var minOutput: Float = -45f,
    var maxOutput: Float = 45f,
    var maxIntegral: Float = 100f
) {
    private var integralError: Float = 0f
    private var previousError: Float = 0f
    private var lastTime: Long = 0L

    fun update(error: Float, now: Long = System.currentTimeMillis()): Float {
        if (lastTime == 0L) {
            lastTime = now
            previousError = error
            return 0f
        }

        val dt = ((now - lastTime).coerceAtLeast(1)) / 1000.0f
        lastTime = now

        // Proportional term
        val p = kp * error

        // Integral term with anti-windup clamping
        integralError += error * dt
        integralError = max(-maxIntegral, min(maxIntegral, integralError))
        val i = ki * integralError

        // Derivative term
        val derivative = (error - previousError) / dt
        previousError = error
        val d = kd * derivative

        val output = p + i + d
        return max(minOutput, min(maxOutput, output))
    }

    fun reset() {
        integralError = 0f
        previousError = 0f
        lastTime = 0L
    }
}
