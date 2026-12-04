package tv.launcher.priv

import android.content.Context
import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Прокрутка списков за фокусом с настраиваемой плавностью («Плавность прокрутки» в настройках). */
object Scroll {
    /**
     * То же правило, что у стандартного менеджера (минимальный сдвиг, чтобы карточка попала в окно между отступами списка),
     * но длительность и кривая берутся из настроек, а при выключенной анимации сдвиг мгновенный.
     */
    fun request(parent: RecyclerView, child: View, rect: Rect, immediate: Boolean, vertical: Boolean): Boolean {
        var dx = 0
        var dy = 0
        if (vertical) {
            val pStart = parent.paddingTop
            val pEnd = parent.height - parent.paddingBottom
            val cStart = child.top + rect.top - child.scrollY
            val cEnd = cStart + rect.height()
            val offStart = minOf(0, cStart - pStart)
            val offEnd = maxOf(0, cEnd - pEnd)
            dy = if (offStart != 0) offStart else minOf(cStart - pStart, offEnd)
        } else {
            val pStart = parent.paddingLeft
            val pEnd = parent.width - parent.paddingRight
            val cStart = child.left + rect.left - child.scrollX
            val cEnd = cStart + rect.width()
            val offStart = minOf(0, cStart - pStart)
            val offEnd = maxOf(0, cEnd - pEnd)
            dx = if (offStart != 0) offStart else minOf(cStart - pStart, offEnd)
        }
        if (dx == 0 && dy == 0) return false
        if (immediate || !Anim.on) parent.scrollBy(dx, dy)
        else parent.smoothScrollBy(dx, dy, Anim.scrollInterpolator(), Anim.scrollMs())
        return true
    }

    /**
     * Точное смещение списка в пикселях (для списков с одинаковыми ячейками): надёжнее computeVerticalScrollOffset,
     * который лишь оценивает его и «дрожит» при перестановках. Берётся положение последней раскладки.
     */
    fun offset(rv: RecyclerView, vertical: Boolean, span: Int, stride: Int): Int {
        var best: View? = null
        var bestPos = -1
        for (i in 0 until rv.childCount) {
            val c = rv.getChildAt(i)
            val pos = rv.getChildLayoutPosition(c)
            if (pos < 0) continue
            val b = best
            if (b == null || (if (vertical) c.top < b.top else c.left < b.left)) { best = c; bestPos = pos }
        }
        val b = best ?: return 0
        return if (vertical) (bestPos / maxOf(1, span)) * stride + rv.paddingTop - b.top
        else bestPos * stride + rv.paddingLeft - b.left
    }
}

/** Сетка приложений: прокрутка за фокусом с плавностью из настроек. */
class SmoothGrid(ctx: Context, span: Int) : GridLayoutManager(ctx, span) {
    override fun requestChildRectangleOnScreen(
        parent: RecyclerView, child: View, rect: Rect, immediate: Boolean, focusedChildVisible: Boolean
    ): Boolean = Scroll.request(parent, child, rect, immediate, true)
}

/** Горизонтальный ряд избранного: то же правило для прокрутки. */
class SmoothRow(ctx: Context) : LinearLayoutManager(ctx, HORIZONTAL, false) {
    override fun requestChildRectangleOnScreen(
        parent: RecyclerView, child: View, rect: Rect, immediate: Boolean, focusedChildVisible: Boolean
    ): Boolean = Scroll.request(parent, child, rect, immediate, false)
}
