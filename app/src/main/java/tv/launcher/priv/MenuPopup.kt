package tv.launcher.priv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Стрелка меню: смотрит на приложение (вверх, вниз, влево или вправо). */
class CaretView(ctx: Context) : View(ctx) {
    companion object { const val UP = 0; const val DOWN = 1; const val LEFT = 2; const val RIGHT = 3 }
    var dir = UP
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { p.color = 0xFFEDEDED.toInt() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val path = Path()
        when (dir) {
            UP -> { path.moveTo(0f, h); path.lineTo(w / 2f, 0f); path.lineTo(w, h) }
            DOWN -> { path.moveTo(0f, 0f); path.lineTo(w / 2f, h); path.lineTo(w, 0f) }
            LEFT -> { path.moveTo(w, 0f); path.lineTo(0f, h / 2f); path.lineTo(w, h) }
            else -> { path.moveTo(0f, 0f); path.lineTo(w, h / 2f); path.lineTo(0f, h) }
        }
        path.close()
        c.drawPath(path, p)
    }
}

/** Всплывающее меню приложения: затемнение, карточка сверху, список действий. */
class MenuPopup(ctx: Context) : FrameLayout(ctx) {
    class Item(val icon: Int, val title: String, val action: () -> Unit) {
        /** true — действие выполняется до закрытия меню (например, «Переместить»: фокус не должен возвращаться на карточку). */
        var early = false
    }

    var onHidden: (() -> Unit)? = null
    var open = false
        private set

    private val scrim = View(ctx)
    private val snap = ImageView(ctx)
    private val name = TextView(ctx)
    private val menu = LinearLayout(ctx)
    private val caret = CaretView(ctx)

    init {
        visibility = View.GONE
        scrim.setBackgroundColor(0x99000000.toInt())
        addView(scrim, LayoutParams(-1, -1))
        addView(snap, LayoutParams(-2, -2))
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
        name.setTextColor(0xFFF1F3F4.toInt())
        name.gravity = Gravity.CENTER
        addView(name, LayoutParams(-2, -2))
        menu.orientation = LinearLayout.VERTICAL
        menu.background = Ui.rounded(0xFFEDEDED.toInt(), 4f)
        menu.clipToOutline = true
        menu.elevation = Ui.dpf(12f)
        addView(caret, LayoutParams(Ui.dp(14), Ui.dp(7)))
        addView(menu, LayoutParams(Ui.dp(229), -2))
    }

    fun snapshot(cell: CardCell): Bitmap? {
        return try {
            val w = (cell.card.width * cell.card.scaleX).toInt()
            val h = (cell.card.height * cell.card.scaleY).toInt()
            if (w <= 0 || h <= 0) return null
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            // скруглённые углы, как у живой карточки
            val rad = Ui.dpf(CARD_RADIUS_DP) * cell.card.scaleX
            val clip = Path()
            clip.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), rad, rad, Path.Direction.CW)
            c.clipPath(clip)
            c.scale(cell.card.scaleX, cell.card.scaleY)
            cell.card.draw(c)
            b
        } catch (e: Throwable) {
            null
        }
    }

    fun show(anchor: Rect, shot: Bitmap?, label: String, items: List<Item>) {
        menu.removeAllViews()
        val ctx = context
        for (it in items) {
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.isFocusable = true
            row.isClickable = true
            row.background = Ui.focusBg(0xFFD3D3D3.toInt(), 0f)
            row.setPadding(Ui.dp(16), 0, Ui.dp(16), 0)
            val ic = Ui.icon(ctx, it.icon, 24, 0xFF202124.toInt())
            row.addView(ic)
            val t = Ui.text(ctx, it.title, 14f, 0xFF202124.toInt())
            val tlp = LinearLayout.LayoutParams(-2, -2)
            tlp.leftMargin = Ui.dp(16)
            row.addView(t, tlp)
            row.setOnClickListener { _ ->
                if (it.early) { it.action(); hide() } else { hide(); it.action() }
            }
            menu.addView(row, LinearLayout.LayoutParams(-1, Ui.dp(48)))
        }

        // картинка карточки и подпись
        val sw = shot?.width ?: anchor.width()
        val sh = shot?.height ?: anchor.height()
        snap.setImageBitmap(shot)
        val slp = snap.layoutParams as LayoutParams
        slp.width = sw; slp.height = sh
        slp.leftMargin = anchor.left; slp.topMargin = anchor.top
        snap.layoutParams = slp
        name.text = label
        val nlp = name.layoutParams as LayoutParams
        nlp.width = sw
        nlp.leftMargin = anchor.left
        nlp.topMargin = anchor.bottom + Ui.dp(3)
        name.layoutParams = nlp

        // Положение меню: всегда под карточкой, если хватает места по высоте; иначе справа, затем слева, затем над ней. Стрелка всегда указывает на приложение.
        val menuH = items.size * Ui.dp(48)
        val screenH = resources.displayMetrics.heightPixels
        val screenW = resources.displayMetrics.widthPixels
        val menuW = Ui.dp(229)
        val gap = Ui.dp(16)
        val m = Ui.dp(12)
        val cw = Ui.dp(14)   // длинная сторона стрелки
        val ch = Ui.dp(7)    // короткая сторона стрелки
        var left = anchor.left
        var top = anchor.bottom + gap
        var mode = CaretView.UP
        val fitsBelow = top + menuH <= screenH - m
        if (fitsBelow) {
            // всегда под карточкой; у правого края сдвигаем меню влево, стрелка остаётся на карточке
            mode = CaretView.UP
            if (left + menuW > screenW - m) left = anchor.right - menuW
        } else if (anchor.right + gap + menuW <= screenW - m) {
            mode = CaretView.LEFT           // меню справа, стрелка слева смотрит на карточку
            left = anchor.right + gap
            top = anchor.top
        } else if (anchor.left - gap - menuW >= m) {
            mode = CaretView.RIGHT          // меню слева, стрелка справа
            left = anchor.left - gap - menuW
            top = anchor.top
        } else {
            mode = CaretView.DOWN
            top = anchor.top - gap - menuH
            if (left + menuW > screenW - m) left = screenW - m - menuW
        }
        if (mode == CaretView.LEFT || mode == CaretView.RIGHT) {
            top = minOf(top, screenH - m - menuH)
        }
        if (top < m) top = m
        if (left < m) left = m
        val mlp = menu.layoutParams as LayoutParams
        mlp.leftMargin = left; mlp.topMargin = top
        menu.layoutParams = mlp

        val clp = caret.layoutParams as LayoutParams
        caret.dir = mode
        if (mode == CaretView.UP || mode == CaretView.DOWN) {
            clp.width = cw; clp.height = ch
            val cx = (anchor.centerX() - cw / 2).coerceIn(left + Ui.dp(10), left + menuW - cw - Ui.dp(10))
            clp.leftMargin = cx
            clp.topMargin = if (mode == CaretView.UP) top - ch else top + menuH
        } else {
            clp.width = ch; clp.height = cw
            val cy = (anchor.centerY() - cw / 2).coerceIn(top + Ui.dp(10), top + menuH - cw - Ui.dp(10))
            clp.topMargin = cy
            clp.leftMargin = if (mode == CaretView.LEFT) left - ch else left + menuW
        }
        caret.layoutParams = clp
        caret.visibility = View.VISIBLE

        // Затемнение плавно появляется, а копия карточки сразу лежит поверх неё — карточка не мигает
        open = true
        alpha = 1f
        visibility = View.VISIBLE
        scrim.animate().cancel()
        scrim.alpha = 0f
        scrim.animate().alpha(1f).setDuration(Anim.d(140)).start()
        menu.animate().cancel()
        menu.alpha = 0f
        caret.alpha = 0f
        if (Anim.on) { menu.scaleX = 0.94f; menu.scaleY = 0.94f }
        menu.pivotX = 0f; menu.pivotY = 0f
        menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Anim.d(140)).start()
        caret.animate().alpha(1f).setDuration(Anim.d(140)).start()
        if (menu.childCount > 0) menu.getChildAt(0).requestFocus()
    }

    fun hide() {
        if (!open) return
        open = false
        menu.animate().alpha(0f).setDuration(Anim.d(100)).start()
        caret.animate().alpha(0f).setDuration(Anim.d(100)).start()
        scrim.animate().alpha(0f).setDuration(Anim.d(100)).withEndAction {
            if (!open) {
                visibility = View.GONE
                menu.removeAllViews()
                snap.setImageBitmap(null)
            }
        }.start()
        onHidden?.invoke()
    }
}
