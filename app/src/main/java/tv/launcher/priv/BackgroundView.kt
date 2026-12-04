package tv.launcher.priv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File

/**
 * Фон профиля: картинка, GIF или видео (видео всегда без звука — звук ведёт SoundPlayer).
 * Блюр: картинка размывается один раз, GIF декодируется в малом размере (без нагрузки на каждый кадр),
 * видео размывается средствами GPU (Android 12+).
 */
const val FADE_MS = 1000L

class BackgroundView(ctx: Context) : FrameLayout(ctx) {
    private val image = ImageView(ctx)
    private val scrim = View(ctx)
    private var texture: TextureView? = null
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private val main = Handler(Looper.getMainLooper())

    private var curKey = ""
    private var curType = BgType.NONE
    private var curPath: String? = null
    private var curBlur = 0
    private var curFade = false
    private var fading = false
    private var token = 0
    private var resumed = false
    private var vw = 0
    private var vh = 0
    private var prepared = false
    private var retries = 0
    private var waits = 0

    init {
        setBackgroundColor(0xFF000000.toInt())
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(image, LayoutParams(-1, -1))
        scrim.setBackgroundColor(0x59000000)
        scrim.visibility = View.GONE
        addView(scrim, LayoutParams(-1, -1))
    }

    fun set(p: Profile) {
        val file: File? = Store.mediaFile(p, p.bgFile)
        val type = if (file == null) BgType.NONE else p.bgType
        val path = file?.absolutePath
        val blur = p.bgBlur
        val fade = p.videoFade
        val key = type + "|" + path + "|" + blur + "|" + fade
        if (key == curKey) return
        clear()
        curKey = key
        curType = type
        curPath = path
        curBlur = blur
        curFade = fade
        token++
        val my = token
        scrim.visibility = if (type == BgType.NONE) View.GONE else View.VISIBLE
        if (file == null) return
        when (type) {
            BgType.IMAGE -> loadStatic(file, my)
            BgType.GIF -> loadGif(file, my)
            BgType.VIDEO -> setupVideo()
        }
    }

    private fun loadStatic(file: File, my: Int) {
        val blur = curBlur
        Thread {
            var b: Bitmap? = Images.decodeFile(file, 1920, 1080, true)
            if (b != null && blur > 0) {
                try { b = Blur.blur(b, blur) } catch (e: Throwable) { }
            }
            val res = b
            main.post { if (my == token) image.setImageBitmap(res) }
        }.start()
    }

    private fun loadGif(file: File, my: Int) {
        if (Build.VERSION.SDK_INT < 28) { loadStatic(file, my); return }
        val blur = curBlur
        Thread {
            var d: Drawable? = null
            try {
                val src = android.graphics.ImageDecoder.createSource(file)
                d = android.graphics.ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                    // Декодируем сразу в небольшом размере: меньше памяти и нагрузки на каждый кадр.
                    val maxW = 1280f
                    var k = if (info.size.width > maxW) maxW / info.size.width else 1f
                    if (blur > 0) k /= (1f + blur / 100f * 9f)
                    val tw = maxOf(16, (info.size.width * k).toInt())
                    val th = maxOf(16, (info.size.height * k).toInt())
                    decoder.setTargetSize(tw, th)
                }
            } catch (e: Throwable) { d = null }
            val res: Drawable? = d
            main.post {
                if (my == token && res != null) {
                    image.setImageDrawable(res)
                    if (Build.VERSION.SDK_INT >= 28 && res is AnimatedImageDrawable) {
                        res.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        if (resumed) res.start()
                    }
                }
            }
        }.start()
    }

    private fun setupVideo() {
        val tv = TextureView(context)
        texture = tv
        if (curBlur > 0 && Build.VERSION.SDK_INT >= 31) applyVideoBlur(tv, curBlur)
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                surface = Surface(st)
                if (resumed) startVideo()
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { fit() }
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                stopVideo()
                surface?.release()
                surface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        addView(tv, 1, LayoutParams(-1, -1))
    }

    private fun applyVideoBlur(tv: View, strength: Int) {
        if (Build.VERSION.SDK_INT >= 31) {
            val r = maxOf(2f, strength * 0.25f)
            tv.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP))
        }
    }

    private fun startVideo() {
        val path = curPath ?: return
        val s = surface ?: return
        if (curType != BgType.VIDEO || player != null) return
        try {
            val m = MediaPlayer()
            m.setSurface(s)
            m.setDataSource(path)
            m.setVolume(0f, 0f)
            m.setOnVideoSizeChangedListener { _, w, h -> vw = w; vh = h; fit() }
            if (curFade) {
                // плавный переход: в конце видео гаснет, затем начинается заново и плавно проявляется
                m.isLooping = false
                m.setOnCompletionListener { pl ->
                    try { pl.seekTo(0); pl.start() } catch (e: Exception) { }
                    fading = false
                    texture?.animate()?.alpha(1f)?.setDuration(FADE_MS)?.start()
                }
            } else {
                m.isLooping = true
            }
            m.setOnPreparedListener {
                prepared = true
                retries = 0
                it.start()
                if (curFade) main.postDelayed(fadePoll, 150)
            }
            // после выключения экрана системный плеер/поверхность может «умереть» — собираем видео заново
            m.setOnErrorListener { _, _, _ -> stopVideo(); main.post { rebuildVideo() }; true }
            prepared = false
            m.prepareAsync()
            player = m
        } catch (e: Exception) {
            stopVideo()
            main.post { rebuildVideo() }
        }
    }

    /** Пересоздаёт TextureView (новая поверхность) и запускает видео заново; вызывается при сбое воспроизведения. */
    private fun rebuildVideo() {
        if (!resumed || curType != BgType.VIDEO || retries >= 6) return
        retries++
        stopVideo()
        texture?.let { removeView(it) }
        texture = null
        surface?.release()
        surface = null
        setupVideo()   // как только у нового TextureView появится поверхность, видео запустится само
        scheduleWatchdog()
    }

    private val watchdog = Runnable { checkVideo() }

    private fun scheduleWatchdog() {
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, 2500)
    }

    /** Проверка: видео должно идти. Если нет — пробуем запустить на имеющейся поверхности, затем пересоздаём её. */
    private fun checkVideo() {
        if (!resumed || curType != BgType.VIDEO) return
        val m = player
        if (m == null) {
            if (surface != null) startVideo() else rebuildVideo()
            scheduleWatchdog()
            return
        }
        if (!prepared) {
            // длинное видео может готовиться долго — ждём, но не бесконечно
            if (++waits < 6) scheduleWatchdog() else { waits = 0; rebuildVideo() }
            return
        }
        waits = 0
        val playing = try { m.isPlaying } catch (e: Exception) { false }
        if (!playing) {
            try { m.start() } catch (e: Exception) { rebuildVideo(); return }
            main.postDelayed({
                val still = try { player?.isPlaying == true } catch (e: Exception) { false }
                if (!still && resumed && curType == BgType.VIDEO) rebuildVideo()
            }, 800)
        }
    }

    private val fadePoll = object : Runnable {
        override fun run() {
            val m = player ?: return
            try {
                if (m.isPlaying && !fading) {
                    val d = m.duration
                    val pos = m.currentPosition
                    if (d > 3000 && d - pos <= FADE_MS) {
                        fading = true
                        texture?.animate()?.alpha(0f)?.setDuration(maxOf(200L, (d - pos).toLong()))?.start()
                    }
                }
            } catch (e: Exception) { }
            main.postDelayed(this, 120)
        }
    }

    private fun stopVideo() {
        main.removeCallbacks(fadePoll)
        prepared = false
        fading = false
        texture?.animate()?.cancel()
        texture?.alpha = 1f
        val m = player ?: return
        player = null
        try { m.stop() } catch (e: Exception) { }
        try { m.release() } catch (e: Exception) { }
    }

    /** Центрирование с обрезкой (как center-crop). */
    private fun fit() {
        val tv = texture ?: return
        if (vw <= 0 || vh <= 0 || tv.width <= 0 || tv.height <= 0) return
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        val scale = maxOf(viewW / vw, viewH / vh)
        val m = Matrix()
        m.setScale(scale * vw / viewW, scale * vh / viewH, viewW / 2f, viewH / 2f)
        tv.setTransform(m)
    }

    private fun clear() {
        main.removeCallbacks(watchdog)
        stopVideo()
        texture?.let { removeView(it) }
        texture = null
        surface?.release()
        surface = null
        animStop()
        image.setImageDrawable(null)
        vw = 0; vh = 0
    }

    fun resume() {
        resumed = true
        animStart()
        if (curType == BgType.VIDEO) {
            retries = 0
            waits = 0
            if (surface != null) startVideo()
            scheduleWatchdog()
        }
    }

    fun pause() {
        resumed = false
        main.removeCallbacks(watchdog)
        animStop()
        stopVideo()
    }

    private fun animStart() {
        if (Build.VERSION.SDK_INT >= 28) {
            val d = image.drawable
            if (d is AnimatedImageDrawable) d.start()
        }
    }

    private fun animStop() {
        if (Build.VERSION.SDK_INT >= 28) {
            val d = image.drawable
            if (d is AnimatedImageDrawable) d.stop()
        }
    }
}
