package tv.launcher.priv

import android.graphics.Bitmap

/**
 * Дешёвый блюр для картинок: уменьшаем изображение и несколько раз размываем «коробочным» фильтром.
 * Выполняется один раз при выборе фона, затем картинка просто растягивается на экран.
 */
object Blur {
    fun blur(src: Bitmap, strength: Int): Bitmap {
        val targetW = 480
        val scale = if (src.width > targetW) targetW.toFloat() / src.width else 1f
        val sw = maxOf(8, (src.width * scale).toInt())
        val sh = maxOf(8, (src.height * scale).toInt())
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val bmp = small.copy(Bitmap.Config.ARGB_8888, true)
        if (small !== src && small !== bmp) small.recycle()
        val px = IntArray(sw * sh)
        bmp.getPixels(px, 0, sw, 0, 0, sw, sh)
        val tmp = IntArray(sw * sh)
        val r = maxOf(1, (strength.coerceIn(1, 100) * 0.16f).toInt())
        for (i in 0 until 2) {
            pass(px, tmp, sw, sh, r, true)
            pass(tmp, px, sw, sh, r, false)
        }
        bmp.setPixels(px, 0, sw, 0, 0, sw, sh)
        return bmp
    }

    private fun pass(inp: IntArray, out: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val lineStep = if (horizontal) w else 1
        val div = 2 * r + 1
        for (l in 0 until lines) {
            val base = l * lineStep
            var rs = 0
            var gs = 0
            var bs = 0
            for (k in -r..r) {
                val c = inp[base + k.coerceIn(0, len - 1) * step]
                rs += (c shr 16) and 0xFF
                gs += (c shr 8) and 0xFF
                bs += c and 0xFF
            }
            for (i in 0 until len) {
                out[base + i * step] = (0xFF shl 24) or ((rs / div) shl 16) or ((gs / div) shl 8) or (bs / div)
                val rem = inp[base + (i - r).coerceIn(0, len - 1) * step]
                val add = inp[base + (i + r + 1).coerceIn(0, len - 1) * step]
                rs += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                gs += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                bs += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }
}
