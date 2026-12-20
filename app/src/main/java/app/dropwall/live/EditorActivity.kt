package app.dropwall.live

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.FileOutputStream

private val MASK_COLOR = Color.argb(255, 33, 150, 243)

/** Tela onde você pinta a área da foto que vai balançar. */
class EditorActivity : Activity() {

    private lateinit var view: MaskView
    private var strength = 60
    private var firmness = 50
    private lateinit var brushBtn: Button
    private lateinit var eraserBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val photo = BitmapFactory.decodeFile(Store.photoFile(this).path)
        if (photo == null) {
            Toast.makeText(this, "Escolha uma foto primeiro", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val prefs = Store.prefs(this)
        strength = prefs.getInt("strength", 60)
        firmness = prefs.getInt("firmness", 50)

        view = MaskView(this, photo)
        view.brushPct = prefs.getInt("brush", 40)
        val maskFile = Store.maskFile(this)
        if (maskFile.exists()) {
            BitmapFactory.decodeFile(maskFile.path)?.let { view.loadMask(it) }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F1115"))
        }
        root.addView(view, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val hint = TextView(this).apply {
            text = "Pinte a área que deve balançar"
            setTextColor(Color.parseColor("#B8C0CC"))
            textSize = 13f
        }
        panel.addView(hint)

        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        brushBtn = toolButton("Pincel") { setErasing(false) }
        eraserBtn = toolButton("Borracha") { setErasing(true) }
        tools.addView(brushBtn, weight())
        tools.addView(eraserBtn, weight())
        tools.addView(toolButton("Inverter") { view.invert() }, weight())
        tools.addView(toolButton("Limpar") { view.clear() }, weight())
        panel.addView(tools)
        setErasing(false)

        panel.addView(label("Tamanho do pincel"))
        panel.addView(seek(view.brushPct) { view.brushPct = it })
        panel.addView(label("Força do balanço"))
        panel.addView(seek(strength) { strength = it })
        panel.addView(label("Firmeza (maior = balança menos tempo)"))
        panel.addView(seek(firmness) { firmness = it })

        val sim = Button(this).apply {
            text = "Simular papel de parede"
            setOnClickListener {
                save()
                startActivity(Intent(this@EditorActivity, SimulatorActivity::class.java))
            }
        }
        panel.addView(sim)

        val apply = Button(this).apply {
            text = "Aplicar papel de parede (se o celular suportar)"
            setOnClickListener { applyWallpaper() }
        }
        panel.addView(apply)

        root.addView(panel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        setContentView(root)
    }

    override fun onPause() {
        super.onPause()
        if (::view.isInitialized) save()
    }

    private fun setErasing(erase: Boolean) {
        view.erasing = erase
        brushBtn.alpha = if (erase) 0.5f else 1f
        eraserBtn.alpha = if (erase) 1f else 0.5f
    }

    private fun save() {
        try {
            FileOutputStream(Store.maskFile(this)).use {
                view.mask.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            Store.prefs(this).edit()
                .putInt("strength", strength)
                .putInt("firmness", firmness)
                .putInt("brush", view.brushPct)
                .putLong("version", System.currentTimeMillis())
                .apply()
        } catch (e: Exception) {
            Toast.makeText(this, "Erro ao salvar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyWallpaper() {
        save()
        try {
            val i = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this, DropWallService::class.java)
            )
            startActivity(i)
        } catch (e: Exception) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (e2: Exception) {
                Toast.makeText(this, "Abra Papéis de parede e escolha DropWall", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun toolButton(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun weight() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(Color.parseColor("#B8C0CC"))
        setPadding(0, dp(6), 0, 0)
    }

    private fun seek(initial: Int, onChange: (Int) -> Unit) = SeekBar(this).apply {
        max = 100
        progress = initial
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) = onChange(p)
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

/** View que mostra a foto e deixa pintar a máscara por cima. */
class MaskView(context: Context, private val photo: Bitmap) : View(context) {

    val mask: Bitmap = Bitmap.createBitmap(
        maxOf(photo.width / 2, 64), maxOf(photo.height / 2, 64), Bitmap.Config.ARGB_8888
    )
    private val maskCanvas = Canvas(mask)

    var erasing = false
    var brushPct = 40

    private val dst = RectF()
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val overlayPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 150 }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = MASK_COLOR
    }
    private var lastX = 0f
    private var lastY = 0f

    fun loadMask(b: Bitmap) {
        maskCanvas.drawBitmap(b, null, Rect(0, 0, mask.width, mask.height), null)
        invalidate()
    }

    fun clear() {
        mask.eraseColor(Color.TRANSPARENT)
        invalidate()
    }

    fun invert() {
        val px = IntArray(mask.width * mask.height)
        mask.getPixels(px, 0, mask.width, 0, 0, mask.width, mask.height)
        for (i in px.indices) {
            px[i] = if ((px[i] ushr 24) > 127) 0 else MASK_COLOR
        }
        mask.setPixels(px, 0, mask.width, 0, 0, mask.width, mask.height)
        invalidate()
    }

    private fun computeRect() {
        val s = minOf(width.toFloat() / photo.width, height.toFloat() / photo.height)
        val w = photo.width * s
        val h = photo.height * s
        dst.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        computeRect()
        canvas.drawBitmap(photo, null, dst, photoPaint)
        canvas.drawBitmap(mask, null, dst, overlayPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        computeRect()
        val mx = (e.x - dst.left) / dst.width() * mask.width
        val my = (e.y - dst.top) / dst.height() * mask.height
        val radius = mask.width * (0.015f + 0.10f * brushPct / 100f)
        stroke.strokeWidth = radius * 2f
        stroke.xfermode = if (erasing) PorterDuffXfermode(PorterDuff.Mode.CLEAR) else null

        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                maskCanvas.drawPoint(mx, my, stroke)
                lastX = mx
                lastY = my
            }
            MotionEvent.ACTION_MOVE -> {
                maskCanvas.drawLine(lastX, lastY, mx, my, stroke)
                lastX = mx
                lastY = my
            }
        }
        invalidate()
        return true
    }
}
