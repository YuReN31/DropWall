package app.dropwall.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.app.WallpaperManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Papel de parede animado:
 *  - parallax: a imagem se move ao inclinar o celular (a área pintada se move mais = profundidade);
 *  - balanço: a área pintada balança ao tocar ou sacudir o celular.
 */
class DropWallService : WallpaperService() {

    override fun onCreateEngine(): Engine = DropEngine()

    inner class DropEngine : Engine(), SensorEventListener {

        private val handler = Handler(Looper.getMainLooper())
        private lateinit var sensorManager: SensorManager

        private var photo: Bitmap? = null
        private var cols = 28
        private var rows = 28
        private var weights = FloatArray(0)
        private var verts = FloatArray(0)

        private var strength = 0.6f
        private var firmness = 0.5f
        private var loadedVersion = -1L

        private var surfW = 1
        private var surfH = 1
        private var running = false
        private var forceDraw = true

        private var amp = 0f
        private var phase = 0f
        private var tiltX = 0f
        private var tiltY = 0f
        private var targetTX = 0f
        private var targetTY = 0f
        private var gx = 0f
        private var gy = 0f
        private var gz = 0f
        private var lastTime = 0L

        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
            textAlign = Paint.Align.CENTER
        }

        private val ticker = object : Runnable {
            override fun run() {
                if (!running) return
                val now = SystemClock.uptimeMillis()
                val dt = ((now - lastTime) / 1000f).coerceIn(0.001f, 0.05f)
                lastTime = now
                step(dt)
                val moving = amp > 0f ||
                    abs(targetTX - tiltX) > 0.0005f ||
                    abs(targetTY - tiltY) > 0.0005f
                if (moving || forceDraw) {
                    draw()
                    forceDraw = false
                }
                handler.postDelayed(this, if (moving) 16L else 40L)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            setTouchEventsEnabled(true)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfW = max(1, width)
            surfH = max(1, height)
            forceDraw = true
        }

        override fun onVisibilityChanged(visible: Boolean) {
            if (visible) {
                reloadIfNeeded()
                sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
                }
                running = true
                forceDraw = true
                lastTime = SystemClock.uptimeMillis()
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            } else {
                stopAll()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            stopAll()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            stopAll()
            super.onDestroy()
        }

        private fun stopAll() {
            running = false
            handler.removeCallbacks(ticker)
            if (::sensorManager.isInitialized) sensorManager.unregisterListener(this)
        }

        // ---------- entrada: toque e sensores ----------

        override fun onTouchEvent(event: MotionEvent) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> kick(0.9f)
                MotionEvent.ACTION_MOVE -> kick(0.06f)
            }
            super.onTouchEvent(event)
        }

        override fun onCommand(
            action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean
        ): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP) kick(0.8f)
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        private fun kick(v: Float) {
            amp = min(1.3f, amp + v)
        }

        override fun onSensorChanged(e: SensorEvent) {
            val ax = e.values[0]
            val ay = e.values[1]
            val az = e.values[2]
            val a = 0.85f
            gx = a * gx + (1f - a) * ax
            gy = a * gy + (1f - a) * ay
            gz = a * gz + (1f - a) * az

            // sacudir: aceleração sem a gravidade
            val lx = ax - gx
            val ly = ay - gy
            val lz = az - gz
            val mag = sqrt(lx * lx + ly * ly + lz * lz)
            if (mag > 1.5f) kick(min(0.3f, mag * 0.02f))

            // inclinar: parallax
            targetTX = (gx / 9.81f).coerceIn(-1f, 1f)
            targetTY = ((gy / 9.81f) - 0.75f).coerceIn(-0.5f, 0.5f) * 2f
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

        // ---------- carregar dados ----------

        private fun reloadIfNeeded() {
            val p = Store.prefs(applicationContext)
            val ver = p.getLong("version", 0L)
            if (ver == loadedVersion && photo != null) return
            loadedVersion = ver
            strength = p.getInt("strength", 60) / 100f
            firmness = p.getInt("firmness", 50) / 100f

            val f = Store.photoFile(applicationContext)
            photo = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
            buildWeights()
            forceDraw = true
        }

        private fun buildWeights() {
            val bmp = photo ?: return
            cols = 28
            rows = (cols * bmp.height / bmp.width.toFloat()).roundToInt().coerceIn(16, 60)
            val n = (cols + 1) * (rows + 1)
            var w = FloatArray(n)
            verts = FloatArray(n * 2)

            val mf = Store.maskFile(applicationContext)
            val m = if (mf.exists()) BitmapFactory.decodeFile(mf.path) else null
            if (m != null) {
                val mw = m.width
                val mh = m.height
                val px = IntArray(mw * mh)
                m.getPixels(px, 0, mw, 0, 0, mw, mh)
                val rx = max(1, mw / cols)
                val ry = max(1, mh / rows)
                for (j in 0..rows) {
                    for (i in 0..cols) {
                        val cx = (i.toFloat() / cols * (mw - 1)).toInt()
                        val cy = (j.toFloat() / rows * (mh - 1)).toInt()
                        val x0 = max(0, cx - rx)
                        val x1 = min(mw - 1, cx + rx)
                        val y0 = max(0, cy - ry)
                        val y1 = min(mh - 1, cy + ry)
                        val sx = max(1, (x1 - x0) / 8)
                        val sy = max(1, (y1 - y0) / 8)
                        var sum = 0
                        var cnt = 0
                        var y = y0
                        while (y <= y1) {
                            var x = x0
                            while (x <= x1) {
                                sum += px[y * mw + x] ushr 24
                                cnt++
                                x += sx
                            }
                            y += sy
                        }
                        w[j * (cols + 1) + i] = if (cnt > 0) sum / (255f * cnt) else 0f
                    }
                }
                w = blur(w)
            }
            weights = w
        }

        /** Suaviza os pesos (média 3x3) para a deformação não ter "degraus". */
        private fun blur(src: FloatArray): FloatArray {
            val out = FloatArray(src.size)
            for (j in 0..rows) {
                for (i in 0..cols) {
                    var s = 0f
                    var c = 0
                    for (dj in -1..1) {
                        for (di in -1..1) {
                            val jj = j + dj
                            val ii = i + di
                            if (jj in 0..rows && ii in 0..cols) {
                                s += src[jj * (cols + 1) + ii]
                                c++
                            }
                        }
                    }
                    out[j * (cols + 1) + i] = s / c
                }
            }
            return out
        }

        // ---------- física e desenho ----------

        private fun step(dt: Float) {
            val decay = 1.2f + firmness * 5f
            amp *= exp(-decay * dt)
            if (amp < 0.0005f) amp = 0f
            phase += (9f + firmness * 10f) * dt
            val k = min(1f, dt * 8f)
            tiltX += (targetTX - tiltX) * k
            tiltY += (targetTY - tiltY) * k
        }

        private fun draw() {
            val holder = surfaceHolder
            var c: Canvas? = null
            try {
                c = holder.lockCanvas()
                if (c != null) render(c)
            } catch (e: Exception) {
                // superfície ainda não está pronta
            } finally {
                if (c != null) {
                    try {
                        holder.unlockCanvasAndPost(c)
                    } catch (e: Exception) {
                    }
                }
            }
        }

        private fun render(c: Canvas) {
            c.drawColor(Color.BLACK)
            val bmp = photo
            if (bmp == null || weights.isEmpty()) {
                c.drawText(
                    "Abra o app DropWall e escolha uma foto",
                    surfW / 2f, surfH / 2f, textPaint
                )
                return
            }

            val sw = surfW.toFloat()
            val sh = surfH.toFloat()
            val over = 1.16f
            val scale = max(sw / bmp.width, sh / bmp.height) * over
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val left = (sw - dw) / 2f
            val top = (sh - dh) / 2f

            val base = min(sw, sh)
            val maxShift = base * 0.03f
            val maxShake = base * 0.022f * (0.3f + 1.4f * strength)

            var k = 0
            for (j in 0..rows) {
                val v = j / rows.toFloat()
                for (i in 0..cols) {
                    val u = i / cols.toFloat()
                    val w = weights[j * (cols + 1) + i]
                    var x = left + u * dw
                    var y = top + v * dh

                    // profundidade: a área pintada é "mais perto", então se move mais
                    val depth = 0.25f + 0.75f * w
                    x += tiltX * maxShift * depth
                    y += tiltY * maxShift * depth

                    // balanço
                    if (w > 0f && amp > 0f) {
                        val a = amp * w * maxShake
                        x += a * sin(phase + v * 5f + u * 2f)
                        y += a * 0.35f * sin(phase * 1.3f + u * 4f)
                    }
                    verts[k++] = x
                    verts[k++] = y
                }
            }
            c.drawBitmapMesh(bmp, cols, rows, verts, 0, null, 0, paint)
        }
    }
}
