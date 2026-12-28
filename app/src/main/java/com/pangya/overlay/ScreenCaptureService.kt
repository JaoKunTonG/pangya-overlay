package com.pangya.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.IntentCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.regex.Pattern

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var busy = false

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private val RE_DIST = Pattern.compile("(\\d+\\.\\d+)\\s*y", Pattern.CASE_INSENSITIVE)
    private val RE_ELEV = Pattern.compile("(-?\\d+\\.\\d+)\\s*m\\b", Pattern.CASE_INSENSITIVE)
    private val RE_CLUB = Pattern.compile("^\\s*(\\d+)\\s*([IWi])", Pattern.CASE_INSENSITIVE)
    private val RE_CLUB_DIST = Pattern.compile("^\\s*(\\d+)\\s*y\\s*$", Pattern.CASE_INSENSITIVE)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra("resultCode", -1) ?: -1
        val data: Intent? = intent?.let {
            IntentCompat.getParcelableExtra(it, "data", Intent::class.java)
        }
        startFg()
        if (code != -1 && data != null) startCapture(code, data)
        return START_STICKY
    }

    private fun startFg() {
        val ch = NotificationChannel(
            "cap", "Pangya Capture", NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Screen capture for overlay" }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(ch)

        val notif = Notification.Builder(this, "cap")
            .setContentTitle("Pangya Overlay กำลังอ่านจอ")
            .setContentText("แตะเพื่อหยุด")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notif)
        }
    }

    private fun startCapture(code: Int, data: Intent) {
        stopCapture()
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopCapture() }
        }, handler)

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val w = dm.widthPixels
        val h = dm.heightPixels

        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection?.createVirtualDisplay(
            "PangyaCap", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, handler
        )
        loop()
    }

    private fun loop() {
        handler.postDelayed({
            if (!busy) processLatest()
            loop()
        }, 800L)
    }

    private fun processLatest() {
        val img = imageReader?.acquireLatestImage() ?: return
        try {
            val plane = img.planes[0]
            val w = img.width
            val h = img.height
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * w

            val bmp = Bitmap.createBitmap(
                w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888
            )
            bmp.copyPixelsFromBuffer(buffer)
            val clean = Bitmap.createBitmap(bmp, 0, 0, w, h)
            val scaled = Bitmap.createScaledBitmap(clean, w / 2, h / 2, false)
            bmp.recycle()
            clean.recycle()

            busy = true
            recognizer.process(InputImage.fromBitmap(scaled, 0))
                .addOnSuccessListener { result -> parse(result) }
                .addOnCompleteListener {
                    busy = false
                    scaled.recycle()
                }
        } catch (_: Exception) {
            busy = false
        } finally {
            img.close()
        }
    }

    private fun parse(result: com.google.mlkit.vision.text.Text) {
        val s = GameState
        s.lastOcrText = result.text

        val dists = ArrayList<Pair<Float, Float>>()
        val elevs = ArrayList<Float>()
        var clubName: String? = null
        var clubDist: Float? = null

        for (block in result.textBlocks) {
            for (line in block.lines) {
                val t = line.text.trim()
                val bb = line.boundingBox
                val yRatio = if (bb != null) bb.top.toFloat() / 1080f else 0f

                RE_DIST.matcher(t).let { m ->
                    while (m.find()) {
                        m.group(1)?.toFloatOrNull()?.let { dists.add(it to yRatio) }
                    }
                }
                RE_ELEV.matcher(t).let { m ->
                    while (m.find()) {
                        m.group(1)?.toFloatOrNull()?.let { elevs.add(it) }
                    }
                }
                RE_CLUB.matcher(t).let { m ->
                    if (m.find() && yRatio > 0.6f) {
                        clubName = (m.group(1) + m.group(2)).uppercase()
                    }
                }
                RE_CLUB_DIST.matcher(t).let { m ->
                    if (m.find() && yRatio > 0.6f) {
                        clubDist = m.group(1)?.toFloatOrNull()
                    }
                }
            }
        }

        if (dists.size >= 2) {
            dists.sortBy { it.second }
            s.targetDistanceYd = dists[1].first
        } else if (dists.size == 1) {
            s.targetDistanceYd = dists[0].first
        }

        if (elevs.isNotEmpty()) {
            s.elevationM = elevs.minByOrNull { kotlin.math.abs(it) } ?: 0f
        }
        clubName?.let { s.clubName = it }
        clubDist?.let { s.clubMaxYd = it }
    }

    private fun stopCapture() {
        virtualDisplay?.release(); virtualDisplay = null
        imageReader?.close(); imageReader = null
        projection?.stop(); projection = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopCapture()
        recognizer.close()
        super.onDestroy()
    }
}