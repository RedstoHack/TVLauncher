package tv.launcher.priv

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout

/**
 * Предпросмотр верхней панели (вкладки, кнопки, время) для страницы «Внешний вид».
 * Это настоящая шапка лаунчера, уменьшенная до ширины панели: размеры, шрифты, подписи и анимация выделения
 * выглядят так же, как на экране. «Фокус» сам переходит по кнопкам, показывая их вид при наведении.
 */
class HeaderPreview(ctx: Context, private val host: HomeActivity) : FrameLayout(ctx) {
    private val hdr = Header(ctx)
    private val handler = Handler(Looper.getMainLooper())
    private var step = 0
    private val order = intArrayOf(1, 2, 3, 0)
    private val refreshCb: () -> Unit = { refresh() }

    private val tick = object : Runnable {
        override fun run() {
            hdr.demoFocus(order[step % order.size])
            step++
            handler.postDelayed(this, 1600)
        }
    }

    init {
        background = Ui.rounded(0xFF0B0B0B.toInt(), 8f)
        clipChildren = true
        hdr.makePreview()
        val lp = LayoutParams(Ui.dp(VIRTUAL_W), Ui.dp(84))
        lp.leftMargin = 0
        lp.topMargin = Ui.dp(2)
        addView(hdr, lp)
        hdr.pivotX = 0f
        hdr.pivotY = 0f
        refresh()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val s = w.toFloat() / Ui.dp(VIRTUAL_W)
        hdr.scaleX = s
        hdr.scaleY = s
    }

    /** Подтягивает текущие настройки профиля. */
    fun refresh() {
        val p = Store.current
        // реальный отступ от края не помещается в уменьшенную копию — показываем его ограниченно
        hdr.setEdge(p.edgePad.coerceAtMost(40))
        hdr.applySizes(p.clockScale, p.btnScale, p.tabScale, p.tabFont, p.labelFont, p.slideTop, p.clockGap)
        hdr.labelsOn = p.showLabels
        hdr.bindProfile(p)
        hdr.updateClock()
        hdr.selectTab(0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        host.previewRefresh = refreshCb
        refresh()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 500)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick)
        if (host.previewRefresh === refreshCb) host.previewRefresh = null
        super.onDetachedFromWindow()
    }

    companion object {
        /** Ширина «виртуального экрана» предпросмотра, dp: шапка рисуется в натуральных размерах и сжимается до ширины панели. */
        const val VIRTUAL_W = 600
        /** Высота блока предпросмотра при ширине панели 360 dp (минус поля). */
        fun heightDp(widthDp: Int): Int = (84f * widthDp / VIRTUAL_W).toInt() + 6
    }
}
