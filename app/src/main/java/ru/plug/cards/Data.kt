package ru.plug.cards

import android.content.Context
import android.graphics.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import android.net.Uri
import android.media.ExifInterface
import android.graphics.BitmapFactory
import kotlin.math.max

data class CardItem(
    val id: String, val name: String, val number: String, val format: String,
    val presetId: String?, val imagePath: String?, val inWidget: Boolean
)

data class Preset(val id: String, val name: String, val c1: Int, val c2: Int, val fg: Int = Color.WHITE)

object Presets {
    private fun p(id: String, n: String, a: Long, b: Long) = Preset(id, n, a.toInt(), b.toInt())
    val all = listOf(
        p("magnit", "Магнит", 0xFFE8131F, 0xFFB00010),
        p("pyaterochka", "Пятёрочка", 0xFFE5251B, 0xFF1F9D3A),
        p("perekrestok", "Перекрёсток", 0xFF1BA64A, 0xFF0B7A33),
        p("lenta", "Лента", 0xFF1649A8, 0xFF0A2C6E),
        p("dixy", "Дикси", 0xFFF47C20, 0xFFD85A00),
        p("auchan", "Ашан", 0xFFE2001A, 0xFF9E0012),
        p("kb", "Красное&Белое", 0xFFD1002B, 0xFF1A1A1A),
        p("bristol", "Бристоль", 0xFFE3002B, 0xFF8F0019),
        p("vkusvill", "ВкусВилл", 0xFF7DBB00, 0xFF4E8A00),
        p("letual", "Л’Этуаль", 0xFF1C1C1E, 0xFF000000),
        p("chitai", "Читай-город", 0xFFE20A17, 0xFF8E0009),
        p("mvideo", "М.Видео", 0xFFE30613, 0xFF7C0008),
        p("dns", "DNS", 0xFFFF6A00, 0xFFD24C00),
        p("sportmaster", "Спортмастер", 0xFF1E5EFF, 0xFF0B2E9E),
        p("apteka", "Аптека", 0xFF00A99D, 0xFF006D66),
    )
    fun find(id: String?) = all.firstOrNull { it.id == id }
}

object Store {
    private fun sp(c: Context) = c.getSharedPreferences("plug", Context.MODE_PRIVATE)

    fun load(c: Context): List<CardItem> = try {
        val a = JSONArray(sp(c).getString("cards", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            CardItem(
                o.getString("id"), o.getString("name"), o.getString("number"),
                o.optString("format", "CODE_128"),
                o.optString("preset").ifEmpty { null }, o.optString("image").ifEmpty { null },
                o.optBoolean("w", true)
            )
        }
    } catch (e: Exception) { emptyList() }

    fun save(c: Context, list: List<CardItem>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("number", it.number)
                .put("format", it.format).put("preset", it.presetId ?: "")
                .put("image", it.imagePath ?: "").put("w", it.inWidget))
        }
        sp(c).edit().putString("cards", a.toString()).apply()
        CardsWidget.updateAll(c)
    }

    fun find(c: Context, id: String) = load(c).firstOrNull { it.id == id }
    fun widgetCards(c: Context) = load(c).filter { it.inWidget }
    fun index(c: Context) = sp(c).getInt("widx", 0)
    fun setIndex(c: Context, i: Int) = sp(c).edit().putInt("widx", i).apply()
}

object CardArt {
    fun render(ctx: Context, c: CardItem, w: Int = 640, h: Int = 403): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val wf = w.toFloat(); val hf = h.toFloat()
        val img = c.imagePath?.let { BitmapFactory.decodeFile(it) }
        if (img != null) {
            cv.drawBitmap(img, null, RectF(0f, 0f, wf, hf), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else drawPreset(cv, c, wf, hf)
        val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        val r = hf * 0.075f
        cv.drawRoundRect(RectF(0f, 0f, wf, hf), r, r, mask)
        return bmp
    }

    private fun drawPreset(cv: Canvas, c: CardItem, w: Float, h: Float) {
        val p = Presets.find(c.presetId)
        val c1 = p?.c1 ?: 0xFF5558F0.toInt()
        val c2 = p?.c2 ?: 0xFF2B2FC8.toInt()
        val fg = p?.fg ?: Color.WHITE
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = Color.argb(36, 255, 255, 255)
        cv.drawCircle(w * 0.9f, h * 0.1f, h * 0.55f, paint)
        cv.drawCircle(w * 1.02f, h * 0.6f, h * 0.38f, paint)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = h * 0.19f
        }
        while (t.measureText(c.name) > w * 0.84f && t.textSize > 10f) t.textSize -= 2f
        cv.drawText(c.name, w * 0.08f, h * 0.56f, t)
        val s = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 255, 255, 255); textSize = h * 0.06f; letterSpacing = 0.14f
        }
        cv.drawText("КАРТА ЛОЯЛЬНОСТИ", w * 0.08f, h * 0.9f, s)
    }
}

object Barcode {
    private val twoD = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC)

    fun make(text: String, format: String): Bitmap {
        for (f in listOf(format, "CODE_128", "QR_CODE")) {
            try {
                val bf = BarcodeFormat.valueOf(f)
                val w = if (bf in twoD) 800 else 1200
                val h = when { bf in twoD -> 800; bf == BarcodeFormat.PDF_417 -> 400; else -> 360 }
                val m = MultiFormatWriter().encode(text, bf, w, h, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
                val px = IntArray(m.width * m.height)
                for (y in 0 until m.height) for (x in 0 until m.width)
                    px[y * m.width + x] = if (m[x, y]) Color.BLACK else Color.WHITE
                return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
            } catch (e: Exception) { /* try next format */ }
        }
        return Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }
}

object Img {
    fun decode(ctx: Context, uri: Uri): Bitmap? = try {
        val cr = ctx.contentResolver
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
        var sample = 1
        while (max(b.outWidth, b.outHeight) / sample > 2048) sample *= 2
        val bmp = cr.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        val rot = cr.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
            }
        } ?: 0f
        if (bmp != null && rot != 0f)
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
        else bmp
    } catch (e: Exception) { null }

    fun save(ctx: Context, bmp: Bitmap): String {
        val dir = File(ctx.filesDir, "cards").apply { mkdirs() }
        val f = File(dir, "c_${System.currentTimeMillis()}.jpg")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return f.absolutePath
    }
}
