package dev.gerchanisko.vimmimusic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Obaly: `ytcover://<id>?<px>` se stáhne z YouTube, ořežou se černé pruhy a vznikne čtverec. */
object Covers {
    fun url(id: String, size: Int) = "ytcover://$id?$size"

    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private var client = Http.client
    private val permits = Semaphore(6)

    fun init(context: Context) {
        client = Http.client.newBuilder().cache(Cache(File(context.cacheDir, "covers"), 256L shl 20)).build()
    }

    fun cached(url: String): Bitmap? = memory.get(url)

    suspend fun load(url: String): Bitmap? = cached(url) ?: withContext(Dispatchers.IO) {
        permits.withPermit {
            cached(url) ?: runCatching {
                if (url.startsWith("ytcover://")) cover(url) else decode(url, 600)
            }.getOrNull()?.also { memory.put(url, it) }
        }
    }

    private fun decode(url: String, target: Int): Bitmap? {
        val request = Request.Builder().url(url).cacheControl(CacheControl.Builder().maxStale(365, TimeUnit.DAYS).build()).build()
        val bytes = client.newCall(request).execute().use { if (it.isSuccessful) it.body.bytes() else return null }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun cover(url: String): Bitmap? {
        val (id, size) = url.removePrefix("ytcover://").split('?').let { it[0] to it[1].toInt() }
        val names = if (size > 480) listOf("maxresdefault", "sddefault", "hqdefault") else listOf("hqdefault")
        for (name in names) {
            val image = decode("https://i.ytimg.com/vi/$id/$name.jpg", size) ?: continue
            return square(image, size)
        }
        return null
    }

    /** Ořízne černé okraje, vezme střední čtverec a zmenší na `size`. */
    fun square(image: Bitmap, size: Int): Bitmap {
        val w = image.width
        val h = image.height
        if (w < 16 || h < 16) return image
        val px = IntArray(w * h)
        image.getPixels(px, 0, w, 0, 0, w, h)
        fun dark(x: Int, y: Int) = px[y * w + x].let { (it shr 16 and 255) <= 24 && (it shr 8 and 255) <= 24 && (it and 255) <= 24 }
        fun inset(bar: Int) = if (bar > 0) bar + 2 else 0

        var x = 0; var y = 0; var cw = w; var ch = h
        val top = (0 until h).indexOfFirst { r -> !(0 until w).all { dark(it, r) } }
        if (top >= 0) {
            val bottom = (0 until h).indexOfFirst { r -> !(0 until w).all { dark(it, h - 1 - r) } }
            val rows = top until h - bottom
            val left = (0 until w).indexOfFirst { c -> !rows.all { dark(c, it) } }
            val right = (0 until w).indexOfFirst { c -> !rows.all { dark(w - 1 - c, it) } }
            val nw = w - inset(left) - inset(right)
            val nh = h - inset(top) - inset(bottom)
            // kdyby to sežralo půlku obrázku, je to prostě tmavý obal
            if (nw * 2 >= w && nh * 2 >= h) { x = inset(left); y = inset(top); cw = nw; ch = nh }
        }
        val side = minOf(cw, ch)
        val cut = Bitmap.createBitmap(image, x + (cw - side) / 2, y + (ch - side) / 2, side, side)
        return if (side > size) Bitmap.createScaledBitmap(cut, size, size, true) else cut
    }
}
