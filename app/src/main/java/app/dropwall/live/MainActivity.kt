package app.dropwall.live

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.FileOutputStream

class MainActivity : Activity() {

    private val reqPick = 1
    private lateinit var editBtn: Button
    private lateinit var simBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = dp(28)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.parseColor("#0F1115"))
        }

        val title = TextView(this).apply {
            text = "DropWall"
            textSize = 34f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val desc = TextView(this).apply {
            text = "Transforme uma foto em papel de parede animado.\n\n" +
                "1. Escolha uma foto\n" +
                "2. Pinte a área que deve balançar\n" +
                "3. Aplique como papel de parede\n\n" +
                "Incline o celular para o efeito 3D e toque ou sacuda para balançar."
            textSize = 16f
            setTextColor(Color.parseColor("#B8C0CC"))
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(32))
        }
        val pickBtn = Button(this).apply {
            text = "Escolher foto"
            setOnClickListener { pickPhoto() }
        }
        editBtn = Button(this).apply {
            text = "Editar foto atual"
            setOnClickListener { startActivity(Intent(this@MainActivity, EditorActivity::class.java)) }
        }

        root.addView(title)
        root.addView(desc)
        simBtn = Button(this).apply {
            text = "Simular papel de parede"
            setOnClickListener { startActivity(Intent(this@MainActivity, SimulatorActivity::class.java)) }
        }

        root.addView(pickBtn)
        root.addView(simBtn)
        root.addView(editBtn)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val has = if (Store.photoFile(this).exists()) View.VISIBLE else View.GONE
        editBtn.visibility = has
        simBtn.visibility = has
    }

    private fun pickPhoto() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(i, "Escolher foto"), reqPick)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqPick && resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri != null) importPhoto(uri)
        }
    }

    private fun importPhoto(uri: Uri) {
        try {
            val maxSide = 1600

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2

            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            if (bmp == null) {
                Toast.makeText(this, "Não consegui abrir essa imagem", Toast.LENGTH_SHORT).show()
                return
            }

            // Corrige a rotação da foto (EXIF)
            val rotation = contentResolver.openInputStream(uri)?.use { readRotation(it) } ?: 0f
            val longest = maxOf(bmp.width, bmp.height)
            val scale = if (longest > maxSide) maxSide.toFloat() / longest else 1f
            if (rotation != 0f || scale != 1f) {
                val m = Matrix()
                m.postScale(scale, scale)
                m.postRotate(rotation)
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }

            FileOutputStream(Store.photoFile(this)).use {
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
            }
            Store.maskFile(this).delete()
            startActivity(Intent(this, EditorActivity::class.java))
        } catch (e: Exception) {
            Toast.makeText(this, "Erro ao importar a foto: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun readRotation(stream: java.io.InputStream): Float {
        return try {
            val exif = ExifInterface(stream)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) {
            0f
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
