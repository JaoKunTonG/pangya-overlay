package com.pangya.overlay

import kotlin.math.*

object PhysicsSimulator {

    private const val G = 9.8f
    private const val YD_TO_M = 0.9144f
    private const val M_TO_YD = 1.0936f

    data class TrailPoint(
        val forwardYd: Float,
        val sideYd: Float,
        val heightYd: Float
    )

    data class SimResult(
        val dropForwardYd: Float,
        val dropSideYd: Float,
        val trail: List<TrailPoint>,
        val flightTime: Float
    )

    fun v0ForDistance(distYd: Float, angleDeg: Float): Float {
        val a = Math.toRadians(angleDeg.toDouble())
        val R = distYd * YD_TO_M
        val sin2a = sin(2 * a)
        if (sin2a <= 0.01) return 30f
        return sqrt(R * G / sin2a).toFloat()
    }

    fun simulate(
        v0: Float,
        angleDeg: Float,
        windSpeed: Float,
        windAngleDeg: Float,
        elevationYd: Float = 0f,
        dragCoef: Float = 0.001f,
        windFactor: Float = 0.5f,
        spinAccelYd: Float = 0f
    ): SimResult {
        val ang = Math.toRadians(angleDeg.toDouble())
        var vx = (v0 * cos(ang)).toFloat()
        var vy = 0f
        var vz = (v0 * sin(ang)).toFloat()

        var x = 0f; var y = 0f; var z = 0f
        val dt = 0.02f
        val trail = ArrayList<TrailPoint>()
        trail.add(TrailPoint(0f, 0f, 0f))

        val wRad = Math.toRadians(windAngleDeg.toDouble())
        val windHead = (windSpeed * cos(wRad)).toFloat()
        val windSide = (windSpeed * sin(wRad)).toFloat()
        val spinAccel = spinAccelYd * YD_TO_M / 4f

        val elevM = elevationYd * YD_TO_M
        var t = 0f

        while (t < 15f) {
            val speed = sqrt(vx * vx + vy * vy + vz * vz)
            val drag = dragCoef * speed

            val ax = -vx * drag - windHead * windFactor
            val ay = -vy * drag + windSide * windFactor + spinAccel
            val az = -G - vz * drag

            vx += ax * dt; vy += ay * dt; vz += az * dt
            x += vx * dt;  y += vy * dt;  z += vz * dt
            t += dt

            trail.add(TrailPoint(x * M_TO_YD, y * M_TO_YD, z * M_TO_YD))

            if (z <= elevM && vz < 0f) break
        }

        return SimResult(
            dropForwardYd = x * M_TO_YD,
            dropSideYd = y * M_TO_YD,
            trail = trail,
            flightTime = t
        )
    }
}
