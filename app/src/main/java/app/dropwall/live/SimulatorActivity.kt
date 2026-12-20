package app.dropwall.live

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Simula o papel de parede dentro do app, com relógio, data e ícones,
 * para celulares que não suportam papel de parede animado.
 */
class SimulatorActivity : Activity() {

    private lateinit var sim: SimView
    private val labels = arrayOf("Tela de bloqueio", "Tela inicial", "Só a foto")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!Store.photoFile(this).exists()) {
            Toast.makeText(this, "Escolha uma foto primeiro", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            val attrs = window.attributes
            attrs.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attrs
        }

        sim = SimView(this)
        val frame = FrameLayout(this)
        frame.addView(
            sim,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val btn = TextView(this)
        btn.text = labels[0] + " ▾"
        btn.setTextColor(Color.WHITE)
        btn.textSize = 13f
        btn.setPadding(dp(16), dp(8), dp(16), dp(8))
        btn.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(Color.argb(110, 0, 0, 0))
        }
        btn.setOnClickListener {
            sim.mode = (sim.mode + 1) % 3
            btn.text = labels[sim.mode] + " ▾"
            sim.invalidate()
        }
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        lp.topMargin = dp(56)
        frame.addView(btn, lp)

        setContentView(frame)
        Toast.makeText(
            this, "Toque na foto para balançar. Incline o celular para o efeito 3D.",
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        if (::sim.isInitialized) sim.start()
    }

    override fun onPause() {
        super.onPause()
        if (::sim.isInitialized) sim.stop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

class SimView(context: Context) : View(context), SensorEventListener {

    /** 0 = tela de bloqueio, 1 = tela inicial, 2 = só a foto */
    var mode = 0

    private val wobble = Wobble(context.applicationContext)
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var last = 0L

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR"))

    private val clockTick = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 1000L)
        }
    }

    private val gridNames = arrayOf(
        "Galeria", "Música", "Config.", "Relógio", "Mapas", "Loja", "Notas", "Vídeos"
    )
    private val gridColors = intArrayOf(
        0xFFE57373.toInt(), 0xFFBA68C8.toInt(), 0xFF90A4AE.toInt(), 0xFFFFB74D.toInt(),
        0xFF81C784.toInt(), 0xFF64B5F6.toInt(), 0xFFFFD54F.toInt(), 0xFFF06292.toInt()
    )
    private val dockColors = intArrayOf(
        0xFF66BB6A.toInt(), 0xFF42A5F5.toInt(), 0xFFEF5350.toInt(), 0xFF8D6E63.toInt()
    )

    fun start() {
        wobble.load()
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        last = SystemClock.uptimeMillis()
        removeCallbacks(clockTick)
        postDelayed(clockTick, 1000L)
        invalidate()
    }

    fun stop() {
        sm.unregisterListener(this)
        removeCallbacks(clockTick)
    }

    override fun onSensorChanged(e: SensorEvent) {
        wobble.onAccel(e.values[0], e.values[1], e.values[2])
        postInvalidateOnAnimation()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> wobble.kick(0.9f)
            MotionEvent.ACTION_MOVE -> wobble.kick(0.06f)
        }
        postInvalidateOnAnimation()
        return true
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - last) / 1000f).coerceIn(0.001f, 0.05f)
        last = now

        val moving = wobble.step(dt)
        wobble.render(c, width.toFloat(), height.toFloat())

        if (mode == 0) drawLock(c)
        if (mode == 1) drawHome(c)

        if (moving) postInvalidateOnAnimation()
    }

    // ---------- helpers ----------

    private fun text(
        c: Canvas, s: String, x: Float, y: Float, size: Float,
        align: Paint.Align, face: Typeface, alpha: Int = 255
    ) {
        txt.textSize = size * sp
        txt.textAlign = align
        txt.typeface = face
        txt.alpha = alpha
        txt.setShadowLayer(6f * d, 0f, 1f * d, Color.argb(120, 0, 0, 0))
        c.drawText(s, x, y, txt)
        txt.clearShadowLayer()
    }

    private val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val normal = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private fun drawStatusBar(c: Canvas) {
        val w = width.toFloat()
        text(c, timeFmt.format(Date()), 20f * d, 30f * d, 13f, Paint.Align.LEFT, medium)

        // sinal
        fill.color = Color.WHITE
        for (i in 0 until 4) {
            val h = (4 + i * 3) * d
            val x = w - 84f * d + i * 6f * d
            rect.set(x, 26f * d - h, x + 4f * d, 26f * d)
            c.drawRoundRect(rect, 1f * d, 1f * d, fill)
        }
        // bateria
        line.color = Color.WHITE
        line.strokeWidth = 1.4f * d
        rect.set(w - 50f * d, 16f * d, w - 24f * d, 27f * d)
        c.drawRoundRect(rect, 3f * d, 3f * d, line)
        rect.set(w - 48f * d, 18f * d, w - 48f * d + 17f * d, 25f * d)
        c.drawRoundRect(rect, 1.5f * d, 1.5f * d, fill)
        rect.set(w - 23f * d, 19.5f * d, w - 21f * d, 23.5f * d)
        c.drawRect(rect, fill)
    }

    private fun drawLock(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        drawStatusBar(c)

        val cx = w / 2f
        val date = dateFmt.format(Date()).replaceFirstChar { it.uppercase() }
        text(c, date, cx, h * 0.15f, 16f, Paint.Align.CENTER, normal)
        text(c, timeFmt.format(Date()), cx, h * 0.15f + 84f * sp, 88f, Paint.Align.CENTER, light)

        // atalhos
        val y = h - 96f * d
        val r = 26f * d
        fill.color = Color.argb(90, 0, 0, 0)
        c.drawCircle(56f * d, y, r, fill)
        c.drawCircle(w - 56f * d, y, r, fill)
        fill.color = Color.WHITE
        rect.set(56f * d - 4f * d, y - 10f * d, 56f * d + 4f * d, y + 10f * d)
        c.drawRoundRect(rect, 2f * d, 2f * d, fill)
        line.color = Color.WHITE
        line.strokeWidth = 2f * d
        c.drawCircle(w - 56f * d, y, 8f * d, line)

        // barra de deslize
        fill.color = Color.argb(200, 255, 255, 255)
        rect.set(cx - 60f * d, h - 22f * d, cx + 60f * d, h - 18f * d)
        c.drawRoundRect(rect, 2f * d, 2f * d, fill)
    }

    private fun drawHome(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        drawStatusBar(c)

        // widget de relógio
        text(c, timeFmt.format(Date()), 24f * d, 96f * d + 44f * sp, 52f, Paint.Align.LEFT, light)
        val date = dateFmt.format(Date()).replaceFirstChar { it.uppercase() }
        text(c, date, 26f * d, 96f * d + 66f * sp, 15f, Paint.Align.LEFT, normal)

        val dockTop = h - 112f * d
        val cell = w / 4f
        val size = 54f * d

        // grade de apps (2 linhas)
        for (i in gridNames.indices) {
            val col = i % 4
            val row = i / 4
            val cx = cell * col + cell / 2f
            val cy = dockTop - (170f - row * 90f) * d
            drawIcon(c, cx, cy, size, gridColors[i])
            text(c, gridNames[i], cx, cy + size / 2f + 16f * d, 11f, Paint.Align.CENTER, normal)
        }

        // dock
        fill.color = Color.argb(60, 255, 255, 255)
        rect.set(16f * d, dockTop, w - 16f * d, h - 32f * d)
        c.drawRoundRect(rect, 28f * d, 28f * d, fill)
        for (i in 0 until 4) {
            val cx = cell * i + cell / 2f
            drawIcon(c, cx, (dockTop + h - 32f * d) / 2f, 50f * d, dockColors[i])
        }

        // indicador de páginas
        fill.color = Color.WHITE
        c.drawCircle(w / 2f - 8f * d, dockTop - 14f * d, 3f * d, fill)
        fill.color = Color.argb(120, 255, 255, 255)
        c.drawCircle(w / 2f + 8f * d, dockTop - 14f * d, 3f * d, fill)
    }

    private fun drawIcon(c: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        fill.color = color
        rect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        c.drawRoundRect(rect, size * 0.28f, size * 0.28f, fill)
        fill.color = Color.argb(210, 255, 255, 255)
        c.drawCircle(cx, cy, size * 0.2f, fill)
    }
}
