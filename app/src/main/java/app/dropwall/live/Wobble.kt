package app.dropwall.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Efeito da foto: parallax ao inclinar + balanço da área pintada.
 * É o mesmo efeito do papel de parede, mas desenhado em qualquer Canvas
 * (usado pelo simulador dentro do app).
 */
class Wobble(private val ctx: Context) {

    var photo: Bitmap? = null
        private set

    private var strength = 0.6f
    private var firmness = 0.5f
    private var cols = 28
    private var rows = 28
    private var weights = FloatArray(0)
    private var verts = FloatArray(0)

    private var amp = 0f
    private var phase = 0f
    private var tiltX = 0f
    private var tiltY = 0f
    private var targetTX = 0f
    private var targetTY = 0f
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** Lê foto, máscara e ajustes salvos. */
    fun load() {
        val p = Store.prefs(ctx)
        strength = p.getInt("strength", 60) / 100f
        firmness = p.getInt("firmness", 50) / 100f

        val f = Store.photoFile(ctx)
        photo = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
        buildWeights()
    }

    fun kick(v: Float) {
        amp = min(1.3f, amp + v)
    }

    /** Recebe o acelerômetro: faz o parallax (inclinar) e o balanço (sacudir). */
    fun onAccel(ax: Float, ay: Float, az: Float) {
        val a = 0.85f
        gx = a * gx + (1f - a) * ax
        gy = a * gy + (1f - a) * ay
        gz = a * gz + (1f - a) * az

        val lx = ax - gx
        val ly = ay - gy
        val lz = az - gz
        val mag = sqrt(lx * lx + ly * ly + lz * lz)
        if (mag > 1.5f) kick(min(0.3f, mag * 0.02f))

        targetTX = (gx / 9.81f).coerceIn(-1f, 1f)
        targetTY = ((gy / 9.81f) - 0.75f).coerceIn(-0.5f, 0.5f) * 2f
    }

    /** Avança a física. Devolve true se ainda está se mexendo. */
    fun step(dt: Float): Boolean {
        val decay = 1.2f + firmness * 5f
        amp *= exp(-decay * dt)
        if (amp < 0.0005f) amp = 0f
        phase += (9f + firmness * 10f) * dt
        val k = min(1f, dt * 8f)
        tiltX += (targetTX - tiltX) * k
        tiltY += (targetTY - tiltY) * k
        return amp > 0f || abs(targetTX - tiltX) > 0.0005f || abs(targetTY - tiltY) > 0.0005f
    }

    fun render(c: Canvas, sw: Float, sh: Float) {
        c.drawColor(Color.BLACK)
        val bmp = photo
        if (bmp == null || weights.isEmpty() || sw < 1f || sh < 1f) return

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

                val depth = 0.25f + 0.75f * w
                x += tiltX * maxShift * depth
                y += tiltY * maxShift * depth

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

    private fun buildWeights() {
        val bmp = photo ?: return
        cols = 28
        rows = (cols * bmp.height / bmp.width.toFloat()).roundToInt().coerceIn(16, 60)
        val n = (cols + 1) * (rows + 1)
        var w = FloatArray(n)
        verts = FloatArray(n * 2)

        val mf = Store.maskFile(ctx)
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
}
