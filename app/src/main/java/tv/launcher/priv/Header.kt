package tv.launcher.priv

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.StateListDrawable
import android.graphics.PorterDuff
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Date

/** 100% в настройках = прежние 120% для кнопок и 150% для времени. */
const val BTN_BASE = 1.2f
const val CLOCK_BASE = 1.5f

/** Диаметр круглой кнопки сверху при 100%, dp. Вкладки «Главная»/«Приложения» используют ту же шкалу: высота = этому числу. */
const val BTN_DP = 36f * BTN_BASE

/** Вкладка «Главная» / «Приложения». Размер задаётся в тех же процентах, что и кнопки сверху. */
class TabView(ctx: Context, title: String) : TextView(ctx) {
    var sel = false
        set(v) { field = v; isSelected = v; refresh() }
    private var textAnim: ValueAnimator? = null
    private var sizePct = 72
    private var fontPct = 100
    /** Скользящее выделение: белую подсветку рисует шапка, у самой вкладки при фокусе фон прозрачный. */
    var slideMode = false
        set(v) { if (field != v) { field = v; setSizePct(sizePct, fontPct) } }

    init {
        text = tr(title)
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        setSizePct(72, 100)
    }

    /** Высота вкладки = BTN_DP * pct / 100 (одинаковое число — одинаковый размер с кнопкой); font — размер шрифта, %. */
    fun setSizePct(pct: Int, font: Int = 100) {
        sizePct = pct
        fontPct = font
        val h = BTN_DP * pct / 100f
        val k = pct / 72f
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f * k * font / 100f)
        setPadding(Ui.dp(14f * k), 0, Ui.dp(14f * k), 0)
        val r = h / 2f
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused), Ui.rounded(if (slideMode) 0x00000000 else 0xFFF1F3F4.toInt(), r))
        s.addState(intArrayOf(android.R.attr.state_selected), Ui.rounded(if (slideMode) 0x00000000 else 0xFF3D3D3D.toInt(), r))
        s.addState(intArrayOf(), Ui.rounded(0x00000000, r))
        s.setEnterFadeDuration(Anim.d(120).toInt())
        s.setExitFadeDuration(Anim.d(160).toInt())
        background = s
        refresh(false)
    }

    /** Для предпросмотра в настройках: вид «в фокусе» без настоящего фокуса. */
    private var demo = false

    fun setDemo(on: Boolean) {
        if (demo == on) return
        demo = on
        refreshDrawableState()
        refresh()
    }

    override fun onCreateDrawableState(extraSpace: Int): IntArray {
        val st = super.onCreateDrawableState(extraSpace + 1)
        if (demo) mergeDrawableStates(st, intArrayOf(android.R.attr.state_focused))
        return st
    }

    private fun targetColor(): Int =
        if (isFocused || demo) 0xFF202124.toInt() else 0xFFA8ABAF.toInt()

    fun refresh(animate: Boolean = true) {
        val to = targetColor()
        textAnim?.cancel()
        val d = Anim.d(120)
        if (!animate || d <= 0L || !isAttachedToWindow) {
            setTextColor(to)
            return
        }
        val a = ValueAnimator.ofObject(ArgbEvaluator(), currentTextColor, to)
        a.duration = d
        a.addUpdateListener { setTextColor(it.animatedValue as Int) }
        a.start()
        textAnim = a
    }

    override fun onFocusChanged(gained: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gained, direction, previouslyFocusedRect)
        refresh()
    }
}

/** Круглая кнопка в шапке (шестерёнка / профиль): при фокусе плавно появляется белый круг, значок темнеет. */
class HeaderButton(ctx: Context, val labelText: String) : FrameLayout(ctx) {
    val gearIcon = ImageView(ctx)
    val avatar = AvatarView(ctx)
    var onFocusLabel: ((Boolean) -> Unit)? = null
    private var sizeDp = BTN_DP
    private var fx = 0f
    private var fxAnim: ValueAnimator? = null
    var slideMode = false
        set(v) { if (field != v) { field = v; rebuildBg() } }

    init {
        clipChildren = false
        clipToPadding = false
        isFocusable = true
        isClickable = true
        gearIcon.visibility = View.GONE
        avatar.visibility = View.GONE
        addView(gearIcon, LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.CENTER))
        addView(avatar, LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.CENTER))
        rebuildBg()
        applyFx(0f)
    }

    private fun rebuildBg() {
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_focused), Ui.rounded(if (slideMode) 0x00000000 else 0xFFF1F3F4.toInt(), sizeDp / 2f))
        s.addState(intArrayOf(), Ui.rounded(0x00000000, sizeDp / 2f))
        s.setEnterFadeDuration(Anim.d(120).toInt())
        s.setExitFadeDuration(Anim.d(160).toInt())
        background = s
    }

    /** Размер кнопки в dp (по умолчанию 43,2); значок внутри — 20/36 от размера. */
    fun setSize(size: Float) {
        sizeDp = size
        val icon = Ui.dp(size * 20f / 36f)
        val g = gearIcon.layoutParams as LayoutParams
        g.width = icon; g.height = icon
        gearIcon.layoutParams = g
        val a = avatar.layoutParams as LayoutParams
        a.width = icon; a.height = icon
        avatar.layoutParams = a
        rebuildBg()
    }

    fun useGear() {
        gearIcon.setImageResource(R.drawable.ic_gear)
        gearIcon.visibility = View.VISIBLE
        applyFx(fx)
    }

    fun useAvatar() {
        avatar.visibility = View.VISIBLE
        applyFx(fx)
    }

    private fun applyFx(v: Float) {
        fx = v
        gearIcon.setColorFilter(Ui.blend(0xFFB8BBBF.toInt(), 0xFF202124.toInt(), v), PorterDuff.Mode.SRC_IN)
        avatar.darkness = v
    }

    private fun animateFx(focused: Boolean) {
        val target = if (focused) 1f else 0f
        fxAnim?.cancel()
        val d = Anim.d(120)
        if (d <= 0L || !isAttachedToWindow) { applyFx(target); return }
        val a = ValueAnimator.ofFloat(fx, target)
        a.duration = d
        a.addUpdateListener { applyFx(it.animatedValue as Float) }
        a.start()
        fxAnim = a
    }

    private var demo = false

    /** Для предпросмотра в настройках: вид «в фокусе» (белый круг, подпись) без настоящего фокуса. */
    fun setDemo(on: Boolean) {
        if (demo == on) return
        demo = on
        refreshDrawableState()
        animateFx(on)
        onFocusLabel?.invoke(on)
    }

    override fun onCreateDrawableState(extraSpace: Int): IntArray {
        val st = super.onCreateDrawableState(extraSpace + 1)
        if (demo) mergeDrawableStates(st, intArrayOf(android.R.attr.state_focused))
        return st
    }

    override fun onFocusChanged(gained: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gained, direction, previouslyFocusedRect)
        animateFx(gained)
        onFocusLabel?.invoke(gained)
    }
}

/** Белая «скользящая» подсветка под кнопками шапки (второй вариант анимации). */
class HighlightView(ctx: Context) : View(ctx) {
    val r = android.graphics.RectF()
    var shown = 0f
        set(v) { field = v; invalidate() }
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val selPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    /** Серая плашка выбранной вкладки в режиме скользящего выделения: рисуется под белой подсветкой, а не поверх неё. */
    val sel = android.graphics.RectF()
    var selOn = false
        set(v) { field = v; invalidate() }

    init { paint.color = 0xFFF1F3F4.toInt(); selPaint.color = 0xFF3D3D3D.toInt() }

    override fun onDraw(c: android.graphics.Canvas) {
        if (selOn && !sel.isEmpty) c.drawRoundRect(sel, sel.height() / 2f, sel.height() / 2f, selPaint)
        if (shown <= 0f || r.isEmpty) return
        paint.alpha = (255 * shown).toInt().coerceIn(0, 255)
        val rad = r.height() / 2f
        c.drawRoundRect(r, rad, rad, paint)
    }
}

class Header(ctx: Context) : FrameLayout(ctx) {
    val tabs = ArrayList<TabView>()
    val gear = HeaderButton(ctx, "Настройки")
    val profileBtn = HeaderButton(ctx, "TV Launcher")
    private val clock = Ui.text(ctx, "", 14f, 0xFFD0D3D6.toInt())
    private val hoverLabel = Ui.text(ctx, "", 12f, 0xFFE8EAED.toInt())
    var onTabFocus: ((Int) -> Unit)? = null
    var labelsOn = true
        set(v) {
            field = v
            if (!v) { hoverLabel.animate().cancel(); hoverLabel.alpha = 0f }
        }
    private val tabRow = LinearLayout(ctx)
    private val right = LinearLayout(ctx)
    private val hl = HighlightView(ctx)
    private var hlAnim: ValueAnimator? = null
    private var slide = false
    var labelFont = 100

    init {
        clipChildren = false
        clipToPadding = false
        addView(hl, LayoutParams(-1, -1))
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.clipChildren = false
        for ((i, t) in listOf("Главная", "Приложения").withIndex()) {
            val tv = TabView(ctx, t)
            tv.id = View.generateViewId()
            tv.setOnFocusChangeListener { _, has -> if (has) onTabFocus?.invoke(i) }
            tabs.add(tv)
            val lp = LinearLayout.LayoutParams(-2, Ui.dp(31))
            lp.rightMargin = Ui.dp(8)
            tabRow.addView(tv, lp)
        }
        val tlp = LayoutParams(-2, -2)
        tlp.leftMargin = Ui.dp(54)
        tlp.topMargin = Ui.dp(26)
        addView(tabRow, tlp)

        gear.useGear()
        profileBtn.useAvatar()
        right.orientation = LinearLayout.HORIZONTAL
        right.gravity = Gravity.CENTER_VERTICAL
        right.clipChildren = false
        right.addView(gear, LinearLayout.LayoutParams(Ui.dp(BTN_DP), Ui.dp(BTN_DP)))
        right.addView(profileBtn, LinearLayout.LayoutParams(Ui.dp(BTN_DP), Ui.dp(BTN_DP)))
        right.addView(clock, LinearLayout.LayoutParams(-2, -2))
        val rlp = LayoutParams(-2, Ui.dp(84))
        rlp.gravity = Gravity.END or Gravity.TOP
        rlp.rightMargin = Ui.dp(54)
        addView(right, rlp)

        // подпись при наведении рисуется самой шапкой, поверх всего
        hoverLabel.alpha = 0f
        hoverLabel.setPadding(Ui.dp(8), Ui.dp(2), Ui.dp(8), Ui.dp(2))
        addView(hoverLabel, LayoutParams(-2, -2))
        gear.onFocusLabel = { f -> showLabel(gear, f) }
        profileBtn.onFocusLabel = { f -> showLabel(profileBtn, f) }

        applySizes(100, 100, 72)
        updateClock()
    }

    private fun showLabel(btn: HeaderButton, show: Boolean) {
        hoverLabel.animate().cancel()
        if (!show || !labelsOn) {
            if (hoverLabel.alpha > 0f) hoverLabel.animate().alpha(0f).setDuration(Anim.d(100)).start()
            return
        }
        hoverLabel.text = tr(btn.labelText)
        hoverLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f * labelFont / 100f)
        hoverLabel.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val w = hoverLabel.measuredWidth
        val cx = right.left + btn.left + btn.width / 2f
        hoverLabel.translationX = cx - w / 2f
        hoverLabel.translationY = right.top + btn.bottom + Ui.dpf(2f)
        hoverLabel.animate().alpha(1f).setDuration(Anim.d(120)).start()
    }

    /** Размеры: время и кнопки сверху (настройки, профиль) в процентах; вкладки — в тех же единицах, что и кнопки. */
    fun applySizes(clockPct: Int, btnPct: Int, tabPct: Int, tabFont: Int = 100, labelFontPct: Int = 100, slideTop: Boolean = false, clockGap: Int = 26) {
        labelFont = labelFontPct
        slide = slideTop
        for (t in tabs) t.slideMode = slideTop
        gear.slideMode = slideTop
        profileBtn.slideMode = slideTop
        if (!slideTop) { hlAnim?.cancel(); hl.shown = 0f }
        post { updateSel() }
        val b = BTN_DP * btnPct / 100f
        gear.setSize(b)
        profileBtn.setSize(b)
        val gl = gear.layoutParams as LinearLayout.LayoutParams
        gl.width = Ui.dp(b); gl.height = Ui.dp(b)
        gear.layoutParams = gl
        val pl = profileBtn.layoutParams as LinearLayout.LayoutParams
        pl.width = Ui.dp(b); pl.height = Ui.dp(b)
        pl.leftMargin = Ui.dp(13f * btnPct / 100f * BTN_BASE)
        profileBtn.layoutParams = pl
        clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f * clockPct / 100f * CLOCK_BASE)
        val cl = clock.layoutParams as LinearLayout.LayoutParams
        cl.leftMargin = Ui.dp(clockGap.toFloat())
        clock.layoutParams = cl

        val th = BTN_DP * tabPct / 100f
        for (t in tabs) {
            t.setSizePct(tabPct, tabFont)
            val lp = t.layoutParams as LinearLayout.LayoutParams
            lp.height = Ui.dp(th)
            lp.rightMargin = Ui.dp(8f * tabPct / 72f)
            t.layoutParams = lp
        }
        val tlp = tabRow.layoutParams as LayoutParams
        tlp.topMargin = Ui.dp(42f - th / 2f)
        tabRow.layoutParams = tlp
        // размеры изменились: подсветку ставим заново на сфокусированную кнопку
        if (slideTop) post { val f = findFocus() ?: demoCur; if (isItem(f)) moveHighlight(null, f, false) }
    }

    // ---- скользящее выделение ----

    private fun isItem(v: View?): Boolean = v is TabView || v is HeaderButton

    // ---- предпросмотр в настройках ----

    private var demoCur: View? = null

    /** Делает шапку «картинкой»: ничего не фокусируется и не нажимается. */
    fun makePreview() {
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        for (t in tabs) { t.isFocusable = false; t.isClickable = false }
        gear.isFocusable = false; gear.isClickable = false
        profileBtn.isFocusable = false; profileBtn.isClickable = false
    }

    /** Элементы, между которыми предпросмотр показывает «фокус»: 0 — Главная, 1 — Приложения, 2 — Настройки, 3 — профиль. */
    fun demoItems(): List<View> = listOf(tabs[0], tabs[1], gear, profileBtn)

    /** Показывает вид «в фокусе» у элемента i (−1 — ни у кого), с той же анимацией, что и вживую. */
    fun demoFocus(i: Int) {
        val items = demoItems()
        val nw = items.getOrNull(i)
        val old = demoCur
        if (old === nw) return
        (old as? TabView)?.setDemo(false)
        (old as? HeaderButton)?.setDemo(false)
        (nw as? TabView)?.setDemo(true)
        (nw as? HeaderButton)?.setDemo(true)
        demoCur = nw
        if (slide) {
            if (nw != null) moveHighlight(old, nw, true) else fadeHighlightOut()
        }
    }

    fun setClockText(t: String) { clock.text = t }

    private fun rectOf(v: View, out: android.graphics.RectF) {
        val p = v.parent as View
        out.set(p.left + v.left.toFloat(), p.top + v.top.toFloat(), p.left + v.right.toFloat(), p.top + v.bottom.toFloat())
    }

    private val focusListener = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { old, new ->
        if (slide) {
            if (isItem(new) && isDescendant(new)) moveHighlight(old, new, true)
            else if (isItem(old) && isDescendant(old)) fadeHighlightOut()
        }
    }

    private fun isDescendant(v: View?): Boolean {
        var p: android.view.ViewParent? = v?.parent
        while (p != null) { if (p === this) return true; p = p.parent }
        return false
    }

    private fun moveHighlight(old: View?, new: View?, animate: Boolean) {
        if (new == null) return
        val to = android.graphics.RectF()
        rectOf(new, to)
        hlAnim?.cancel()
        val d = Anim.d(200)
        val fromHeader = isItem(old) && isDescendant(old) && hl.shown > 0f
        if (!animate || d <= 0L) {
            hl.r.set(to); hl.shown = 1f
            return
        }
        if (!fromHeader) {
            // фокус пришёл снизу — подсветка просто проявляется на месте
            hl.r.set(to)
            val a = ValueAnimator.ofFloat(hl.shown, 1f)
            a.duration = Anim.d(140)
            a.addUpdateListener { hl.shown = it.animatedValue as Float }
            a.start()
            hlAnim = a
            return
        }
        val from = android.graphics.RectF(hl.r)
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = d
        a.interpolator = android.view.animation.DecelerateInterpolator(1.6f)
        a.addUpdateListener {
            val t = it.animatedValue as Float
            hl.r.set(
                from.left + (to.left - from.left) * t, from.top + (to.top - from.top) * t,
                from.right + (to.right - from.right) * t, from.bottom + (to.bottom - from.bottom) * t
            )
            hl.shown = 1f
            hl.invalidate()
        }
        a.start()
        hlAnim = a
    }

    private fun fadeHighlightOut() {
        hlAnim?.cancel()
        val d = Anim.d(160)
        if (d <= 0L) { hl.shown = 0f; return }
        val a = ValueAnimator.ofFloat(hl.shown, 0f)
        a.duration = d
        a.addUpdateListener { hl.shown = it.animatedValue as Float }
        a.start()
        hlAnim = a
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(focusListener)
        super.onDetachedFromWindow()
    }

    private var selIdx = 0

    fun selectTab(i: Int) {
        selIdx = i
        for ((k, t) in tabs.withIndex()) t.sel = (k == i)
        updateSel()
    }

    private fun updateSel() {
        val t = tabs.getOrNull(selIdx)
        if (!slide || t == null || t.width == 0) { hl.selOn = false; return }
        rectOf(t, hl.sel)
        hl.selOn = true
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        updateSel()
    }

    fun updateClock() {
        clock.text = DateFormat.getTimeFormat(context).format(Date())
    }

    fun bindProfile(p: Profile) {
        profileBtn.avatar.bind(p)
    }

    fun setEdge(edgeDp: Int) {
        val tlp = tabRow.layoutParams as LayoutParams
        tlp.leftMargin = Ui.dp(edgeDp)
        tabRow.layoutParams = tlp
        val rlp = right.layoutParams as LayoutParams
        rlp.rightMargin = Ui.dp(edgeDp)
        right.layoutParams = rlp
    }
}
