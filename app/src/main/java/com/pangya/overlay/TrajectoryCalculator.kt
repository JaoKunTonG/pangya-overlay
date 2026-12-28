package com.pangya.overlay

import android.graphics.PointF
import kotlin.math.*

data class CalcResult(
    val hitYd: Float,
    val powerPct: Float,
    val aimOffsetYd: Float,
    val land: PointF,
    val aimEnd: PointF,
    val arcPoints: List<PointF>,
    val simWarning: String?
)

object TrajectoryCalculator {

    @Volatile var dragCoef: Float = 0.001f
    @Volatile var windFactor: Float = 0.5f

    fun compute(): CalcResult? {
        val s = GameState
        if (!s.hasCoreData()) return null

        val elevYd = s.elevationM * 1.0936f * s.elevationFactor
        val rad = Math.toRadians(s.windAngleDeg.toDouble())
        val headYd = (s.windSpeed * cos(rad) * s.windFactorHead).toFloat()
        val crossYd = (s.windSpeed * sin(rad) * s.windFactorCross).toFloat()

        val hitYd = (s.targetDistanceYd + elevYd + headYd).coerceAtLeast(1f)
        val power = (hitYd / s.clubMaxYd * 100f).coerceIn(0f, 120f)

        val angleDeg = 45f
        val v0 = PhysicsSimulator.v0ForDistance(hitYd, angleDeg)
        val sim = PhysicsSimulator.simulate(
            v0 = v0,
            angleDeg = angleDeg,
            windSpeed = s.windSpeed,
            windAngleDeg = s.windAngleDeg,
            elevationYd = elevYd,
            dragCoef = dragCoef,
            windFactor = windFactor,
            spinAccelYd = 0f
        )

        val simHit = sim.dropForwardYd
        val simSide = sim.dropSideYd
        val warning = if (abs(simHit - hitYd) > hitYd * 0.15f) {
            "Sim %.1fy != Ana %.1fy".format(simHit, hitYd)
        } else null

        val dx = (s.pinX - s.ballX).toDouble()
        val dy = (s.pinY - s.ballY).toDouble()
        val pinPx = hypot(dx, dy)
        val yaw = atan2(dy, dx)
        val fx = cos(yaw).toFloat(); val fy = sin(yaw).toFloat()
        val rx = -sin(yaw).toFloat(); val ry = cos(yaw).toFloat()
        val pxPerYd = (pinPx / s.targetDistanceYd).toFloat()

        val land = PointF(
            s.ballX + fx * simHit * pxPerYd + rx * simSide * pxPerYd,
            s.ballY + fy * simHit * pxPerYd + ry * simSide * pxPerYd
        )

        val aimAngle = yaw - atan2(crossYd.toDouble(), s.targetDistanceYd.toDouble())
        val aimEnd = PointF(
            (s.ballX + cos(aimAngle) * pinPx * 1.12).toFloat(),
            (s.ballY + sin(aimAngle) * pinPx * 1.12).toFloat()
        )

        val arc = sim.trail.map { p ->
            PointF(
                s.ballX + fx * p.forwardYd * pxPerYd + rx * p.sideYd * pxPerYd,
                s.ballY + fy * p.forwardYd * pxPerYd + ry * p.sideYd * pxPerYd
            )
        }

        return CalcResult(hitYd, power, crossYd, land, aimEnd, arc, warning)
    }
}
