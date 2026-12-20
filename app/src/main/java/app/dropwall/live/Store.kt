package app.dropwall.live

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/** Onde a foto, a máscara pintada e as configurações ficam guardadas. */
object Store {
    fun photoFile(c: Context): File = File(c.filesDir, "photo.jpg")
    fun maskFile(c: Context): File = File(c.filesDir, "mask.png")
    fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences("dropwall", Context.MODE_PRIVATE)
}
