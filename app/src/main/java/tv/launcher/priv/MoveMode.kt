package tv.launcher.priv

import android.view.KeyEvent
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView

/**
 * Режим «Переместить» работает прямо на месте — в обычном списке («Главная» или «Приложения»),
 * ничего не переключая и не сдвигая. Карточка под курсором обведена белой рамкой.
 * OK берёт карточку (она чуть приподнимается) или кладёт её на место; стрелки двигают взятую карточку,
 * а если она не взята — просто переводят рамку на соседнее приложение. «Назад» завершает режим и сохраняет порядок.
 */
class MoveMode(private val host: HomeActivity) {
    var active = false
        private set

    private var rv: RecyclerView? = null
    private var adapter: CardAdapter? = null
    // новый список на каждый вход в режим: адаптер хранит ссылку на него и после выхода (иначе второй вход очищал бы собственный список)
    private var list = ArrayList<AppEntry>()
    private var pos = 0
    private var span = 0
    private var stride = 0
    /** Целевое смещение списка (в пикселях): держим его сами, чтобы быстрые нажатия не «недокручивали». */
    private var target = 0
    private var grabbed = true
    private var oldAnimator: RecyclerView.ItemAnimator? = null
    private var done: ((List<AppEntry>, String?) -> Unit)? = null

    /**
     * span — число колонок для стрелок вверх/вниз (0 — для горизонтального ряда избранного);
     * stride — высота строки (для сетки) или ширина ячейки (для ряда) в пикселях.
     */
    fun start(list0: RecyclerView, ad: CardAdapter, grabbedKey: String, span0: Int, stride0: Int, onDone: (List<AppEntry>, String?) -> Unit) {
        rv = list0
        adapter = ad
        list = ArrayList(ad.items)
        ad.items = list
        pos = list.indexOfFirst { it.key == grabbedKey }.let { if (it < 0) 0 else it }
        span = span0
        stride = stride0
        target = Scroll.offset(list0, span0 > 0, span0, stride0)
        grabbed = true
        done = onDone
        oldAnimator = list0.itemAnimator
        val ia = DefaultItemAnimator()
        ia.supportsChangeAnimations = false
        ia.addDuration = 0
        ia.removeDuration = 0
        ia.moveDuration = Anim.d(150)
        list0.itemAnimator = ia
        // обычный фокус не нужен: рамку ведёт сам режим
        host.currentFocus?.clearFocus()
        ad.lifted = true
        ad.grabbedKey = grabbedKey
        active = true
        ad.notifyItemChanged(pos)
    }

    /**
     * Минимальная прокрутка, чтобы карточка осталась в том же «окне», что и при обычной навигации (между отступами списка).
     * Считается по номеру строки, а не по виду на экране — поэтому не зависит от анимации перестановки и не «телепортирует».
     */
    private fun ensureVisible(i: Int, cur: Int) {
        val r = rv ?: return
        val vertical = span > 0
        if (r.scrollState == RecyclerView.SCROLL_STATE_IDLE) target = cur
        val idx = if (vertical) i / span else i
        val base = if (vertical) r.paddingTop else r.paddingLeft
        val start = base + idx * stride
        val end = start + stride
        val winStart = base
        val winEnd = if (vertical) r.height - r.paddingBottom else r.width - r.paddingRight
        var nt = target
        if (start - nt < winStart) nt = start - winStart
        else if (end - nt > winEnd) nt = end - winEnd
        if (nt < 0) nt = 0
        target = nt
        val d = nt - cur
        if (d == 0) return
        val dx = if (vertical) 0 else d
        val dy = if (vertical) d else 0
        if (!Anim.on) r.scrollBy(dx, dy)
        else r.smoothScrollBy(dx, dy, Anim.scrollInterpolator(), Anim.scrollMs())
    }

    private fun moveTo(np: Int) {
        if (np < 0 || np >= list.size || np == pos) return
        val ad = adapter ?: return
        val cur = Scroll.offset(rv ?: return, span > 0, span, stride)
        // стрелки влево/вправо не переносят карточку на другую строку сетки: у края строки она упирается
        if (span > 0) {
            val col = pos % span
            if (np == pos - 1 && col == 0) return
            if (np == pos + 1 && col == span - 1) return
        }
        pinAnchor(cur)
        if (grabbed) {
            val item = list.removeAt(pos)
            list.add(np, item)
            ad.notifyItemMoved(pos, np)
            pos = np
        } else {
            val old = pos
            pos = np
            ad.grabbedKey = list[pos].key
            ad.notifyItemChanged(old)
            ad.notifyItemChanged(pos)
        }
        ensureVisible(np, cur)
    }

    /**
     * Фиксирует, от какой позиции и с какого пикселя RecyclerView раскладывает список после перестановки.
     * Иначе он «цепляется» за переставленную карточку, и весь список скачет на несколько строк.
     */
    private fun pinAnchor(cur: Int) {
        val r = rv ?: return
        val lm = r.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager ?: return
        val vertical = span > 0
        val unit = if (vertical) span else 1
        val first = maxOf(0, cur) / stride
        lm.scrollToPositionWithOffset(first * unit, first * stride - cur)
    }

    private fun toggleGrab() {
        val ad = adapter ?: return
        grabbed = !grabbed
        ad.lifted = grabbed
        ad.grabbedKey = list.getOrNull(pos)?.key
        ad.notifyItemChanged(pos)
    }

    private fun finish() {
        if (!active) return
        active = false
        val ad = adapter
        ad?.grabbedKey = null
        ad?.lifted = true
        rv?.itemAnimator = oldAnimator
        // рамку снимаем сразу у самой карточки — без перерисовки списка (иначе курсор на миг «прыгает» на первое приложение)
        (rv?.findViewHolderForAdapterPosition(pos)?.itemView as? CardCell)?.setCursor(false, false)
        val key = list.getOrNull(pos)?.key
        done?.invoke(ArrayList(list), key)
        rv = null
        adapter = null
    }

    /** Возвращает true, если клавиша обработана (в режиме перемещения обрабатываются все клавиши). */
    fun handleKey(e: KeyEvent): Boolean {
        if (!active) return false
        val k = e.keyCode
        if (e.action == KeyEvent.ACTION_DOWN) {
            when (k) {
                KeyEvent.KEYCODE_DPAD_LEFT -> moveTo(pos - 1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> moveTo(pos + 1)
                KeyEvent.KEYCODE_DPAD_UP -> if (span > 0) moveTo(pos - span)
                KeyEvent.KEYCODE_DPAD_DOWN -> if (span > 0) moveTo(pos + span)
            }
        } else if (e.action == KeyEvent.ACTION_UP) {
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                toggleGrab()
            } else if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
                finish()
            }
        }
        return true
    }
}
