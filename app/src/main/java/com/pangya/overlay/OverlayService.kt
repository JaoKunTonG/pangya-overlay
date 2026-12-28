package com.pangya.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.IBinder
import android.view.*
import android.widget.*
import kotlin.math.max

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var overlay: OverlayView
    private lateinit var panel: View
    private lateinit var info: TextView
    private var placeMode: String? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        overlay = OverlayView(this)
        wm.addView(overlay, fullLp(false))

        panel = buildPanel()
        wm.addView(panel, WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30; y = 180
        })

        val h = android.os.Handler(android.os.Looper.getMainLooper())
        object : Runnable {
            override fun run() {
                info.text = buildInfo()
                overlay.invalidate()
                h.postDelayed(this, 33)
            }
        }.run()
    }

    override fun onDestroy() {
        if (::overlay.isInitialized) wm.removeView(overlay)
        if (::panel.isInitialized) wm.removeView(panel)
        super.onDestroy()
    }

    private fun buildInfo(): String {
        val s = GameState
        return buildString {
            append("Tgt:%.2fy  Club:%s(%.0fy)\n".format(s.targetDistanceYd, s.clubName, s.clubMaxYd))
            append("Elev:%.2fm  Wind:%.0f@%.0f°\n".format(s.elevationM, s.windSpeed, s.windAngleDeg))
            append("OCR:").append(if (s.lastOcrText.isEmpty()) "—" else "✓")
        }
    }

    private fun buildPanel(): View {
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(200, 0, 0, 0))
            setPadding(20, 20, 20, 20)
        }

        info = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 12f
            typeface = Typeface.MONOSPACE
            text = buildInfo()
        }
        ll.addView(info)

        fun b(label: String, fn: () -> Unit) = Button(this).apply {
            text = label; textSize = 11f
            setOnClickListener { fn(); info.text = buildInfo(); overlay.invalidate() }
        }
        fun row(vararg items: Button) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            items.forEach { addView(it) }
        }

        ll.addView(row(
            b("W+1") { GameState.windSpeed += 1 },
            b("W-1") { GameState.windSpeed = max(0f, GameState.windSpeed - 1) },
            b("A+45") { GameState.windAngleDeg = (GameState.windAngleDeg + 45f) % 360f },
            b("A-45") { GameState.windAngleDeg = (GameState.windAngleDeg - 45f + 360f) % 360f }
        ))
        ll.addView(row(
            b("F-") { GameState.windFactorHead -= 0.1f },
            b("F+") { GameState.windFactorHead += 0.1f },
            b("X-") { GameState.windFactorCross -= 0.1f },
            b("X+") { GameState.windFactorCross += 0.1f }
        ))
        ll.addView(row(
            b("D-") { TrajectoryCalculator.dragCoef = (TrajectoryCalculator.dragCoef - 0.0002f).coerceAtLeast(0f) },
            b("D+") { TrajectoryCalculator.dragCoef += 0.0002f },
            b("WF-") { TrajectoryCalculator.windFactor = (TrajectoryCalculator.windFactor - 0.05f).coerceAtLeast(0f) },
            b("WF+") { TrajectoryCalculator.windFactor += 0.05f }
        ))
        ll.addView(row(
            b("Ball") { placeMode = "ball"; setTouchable(true) },
            b("Pin") { placeMode = "pin"; setTouchable(true) },
            b("Clear") { GameState.ballSet = false; GameState.pinSet = false },
            b("X") { stopSelf() }
        ))

        return ll
    }

    private fun fullLp(touchable: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    )

    private fun setTouchable(t: Boolean) {
        wm.updateViewLayout(overlay, fullLp(t))
    }

    inner class OverlayView(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (placeMode != null && e.action == MotionEvent.ACTION_DOWN) {
                when (placeMode) {
                    "ball" -> {
                        GameState.ballX = e.x; GameState.ballY = e.y
                        GameState.ballSet = true
                    }
                    "pin" -> {
                        GameState.pinX = e.x; GameState.pinY = e.y
                        GameState.pinSet = true
                    }
                }
                placeMode = null
                setTouchable(false)
                invalidate()
                return true
            }
            return super.onTouchEvent(e)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val s = GameState

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            if (s.ballSet) {
                paint.color = Color.rgb(0, 255, 100)
                canvas.drawCircle(s.ballX, s.ballY, 12f, paint)
            }
            if (s.pinSet) {
                paint.color = Color.rgb(255, 255, 0)
                canvas.drawCircle(s.pinX, s.pinY, 12f, paint)
            }

            if (!s.ballSet || !s.pinSet) { drawHud(canvas); return }

            val r = TrajectoryCalculator.compute()
            if (r == null) { drawHud(canvas); return }

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
            paint.color = Color.argb(220, 80, 200, 255)
            for (i in 0 until r.arcPoints.size - 1) {
                canvas.drawLine(
                    r.arcPoints[i].x, r.arcPoints[i].y,
                    r.arcPoints[i + 1].x, r.arcPoints[i + 1].y, paint
                )
            }
            paint.pathEffect = null

            paint.color = Color.argb(220, 255, 60, 60)
            canvas.drawLine(s.ballX, s.ballY, r.aimEnd.x, r.aimEnd.y, paint)

            paint.color = Color.rgb(255, 150, 0)
            paint.strokeWidth = 5f
            canvas.drawCircle(r.land.x, r.land.y, 18f, paint)
            canvas.drawLine(r.land.x - 30, r.land.y, r.land.x + 30, r.land.y, paint)
            canvas.drawLine(r.land.x, r.land.y - 30, r.land.x, r.land.y + 30, paint)

            val bx = 40f; val by = 340f; val bw = 32f; val bh = 440f
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(160, 0, 0, 0)
            canvas.drawRect(bx, by, bx + bw, by + bh, paint)

            val pct = r.powerPct.coerceIn(0f, 120f)
            val fill = bh * (minOf(pct, 100f) / 100f)
            paint.color = when {
                pct > 100 -> Color.RED
                pct > 90 -> Color.YELLOW
                else -> Color.GREEN
            }
            canvas.drawRect(bx + 3, by + bh - fill, bx + bw - 3, by + bh - 3, paint)

            paint.color = Color.WHITE
            paint.textSize = 48f
            canvas.drawText("%.1f%%".format(pct), bx + 48, by + bh, paint)

            drawHud(canvas)
        }

        private fun drawHud(canvas: Canvas) {
            val s = GameState
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            paint.textSize = 34f
            val r = TrajectoryCalculator.compute()
            val line1 = if (r != null)
                "Hit:%.2fy  Aim:%+.2fyd  Pow:%.1f%%".format(r.hitYd, r.aimOffsetYd, r.powerPct)
            else "รอข้อมูลจากจอ…"
            canvas.drawText(line1, 50f, 80f, paint)

            paint.textSize = 26f
            paint.color = Color.argb(200, 200, 200, 200)
            canvas.drawText(
                "Club %s(%.0fy)  Elev %.2fm  Wind %.0f@%.0f°".format(
                    s.clubName, s.clubMaxYd, s.elevationM, s.windSpeed, s.windAngleDeg
                ), 50f, 120f, paint
            )

            r?.simWarning?.let {
                paint.color = Color.rgb(255, 100, 100)
                paint.textSize = 28f
                canvas.drawText(it, 50f, 160f, paint)
            }
        }
    }
}
