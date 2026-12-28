package com.pangya.overlay

object GameState {
    @Volatile var targetDistanceYd: Float = 0f
    @Volatile var elevationM: Float = 0f
    @Volatile var clubMaxYd: Float = 0f
    @Volatile var clubName: String = ""
    @Volatile var windSpeed: Float = 0f
    @Volatile var windAngleDeg: Float = 0f
    @Volatile var windFactorHead: Float = 1.0f
    @Volatile var windFactorCross: Float = 0.7f
    @Volatile var elevationFactor: Float = 1.0f

    @Volatile var ballX: Float = 0f
    @Volatile var ballY: Float = 0f
    @Volatile var ballSet: Boolean = false
    @Volatile var pinX: Float = 0f
    @Volatile var pinY: Float = 0f
    @Volatile var pinSet: Boolean = false

    @Volatile var lastOcrText: String = ""

    fun hasCoreData(): Boolean =
        targetDistanceYd > 0f && clubMaxYd > 0f
}
