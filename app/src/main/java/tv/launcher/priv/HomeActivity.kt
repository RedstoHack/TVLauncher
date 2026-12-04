package tv.launcher.priv

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.FileInputStream

/** Отступ сверху до первого ряда приложений, dp (над ним — шапка и заголовок, они прокручиваются вместе со списком). */
private const val APPS_PAD_TOP = 118

class HomeActivity : Activity() {
    var allApps: List<AppEntry> = emptyList()
        private set

    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private lateinit var bg: BackgroundView
    private lateinit var content: FrameLayout
    private lateinit var header: Header
    private lateinit var homePage: FrameLayout
    private lateinit var appsPage: FrameLayout
    private lateinit var favRv: RecyclerView
    private lateinit var appsRv: RecyclerView
    private lateinit var favAdapter: CardAdapter
    private lateinit var appsAdapter: CardAdapter
    private lateinit var cfgFav: CardCfg
    private lateinit var cfgApps: CardCfg
    private lateinit var menu: MenuPopup
    lateinit var panel: SidePanel
        private set
    private lateinit var move: MoveMode
    private lateinit var moveScrim: View

    private var currentTab = -1
    private var started = false
    private var browserBase = 1
    private var returnFocus: View? = null
    private lateinit var titleView: TextView
    private lateinit var topFade: View
    private var pendingFocusPlus = false
    private var menuPending = false
    private var pickerFromPlus = false
    private lateinit var cardsRow: LinearLayout
    // затемнение приложений: 0 — нет, 1 — фокус на верхних кнопках, 2 — на избранном, 3 — на нижних кнопках Главной, 4 — на строке в «Приложениях»
    private var dimArea = 0
    private var dimRow = -1
    private val homeDim = ArrayList<android.graphics.drawable.GradientDrawable>()
    private var homeDimCur = 0
    private var homeDimAnim: android.animation.ValueAnimator? = null
    /** Предпросмотр верхних кнопок на странице «Внешний вид»: обновляется при любом изменении настроек. */
    var previewRefresh: (() -> Unit)? = null
    private val layoutRunnable = Runnable { applyLayout() }
    private val bgRunnable = Runnable { bg.set(Store.current) }

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { scheduleReload() }
    }
    private val reloadRunnable = Runnable { reloadApps() }
    private val clockRunnable = object : Runnable {
        override fun run() {
            header.updateClock()
            main.postDelayed(this, 15000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        buildUi()
        val f = IntentFilter()
        f.addAction(Intent.ACTION_PACKAGE_ADDED)
        f.addAction(Intent.ACTION_PACKAGE_REMOVED)
        f.addAction(Intent.ACTION_PACKAGE_CHANGED)
        f.addAction(Intent.ACTION_PACKAGE_REPLACED)
        f.addDataScheme("package")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED)
        else registerReceiver(pkgReceiver, f)
        val p = Store.current
        Anim.apply(p)
        applyLayout()
        header.bindProfile(p)
        bg.set(p)
        showTab(0)
        header.selectTab(0)
        reloadApps()
        handleIntent(intent, true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent, false)
    }

    private fun handleIntent(i: Intent?, first: Boolean) {
        if (i == null || first) return
        // кнопка «Домой»: закрыть всё и вернуться на главную (профиль сам не открывается)
        if (i.hasCategory(Intent.CATEGORY_HOME)) {
            if (menu.open) menu.hide()
            if (panel.open) panel.close()
            showTab(0)
            header.selectTab(0)
            favRv.scrollToPosition(0)
            favRv.post { favRv.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
        }
    }

    // ---------------------------------------------------------------- UI

    private fun computeCfgs(p: Profile) {
        val screenW = resources.displayMetrics.widthPixels
        val edge = Ui.dp(p.edgePad)
        val gap = Ui.dp(p.gap)
        val cw = ((screenW - 2 * edge) / 6).coerceAtLeast(Ui.dp(60))
        val cardW = (cw - gap).coerceAtLeast(Ui.dp(40))
        val cardH = cardW * 9 / 16
        val lf = p.labelFont / 100f
        val extra = Ui.dp(28f * maxOf(1f, lf))
        cfgApps = CardCfg(cardW, cardH, cw, cardH + extra + gap, 1.28f, 12f * lf, false, 6, p.showLabels)
        val favCell = Ui.dp(96) + gap
        val favSpan = ((screenW - 2 * edge) / favCell).coerceAtLeast(1)
        cfgFav = CardCfg(Ui.dp(96), Ui.dp(54), favCell, Ui.dp(92f + 24f * (maxOf(1f, lf) - 1f)), 1.29f, 11f * lf, true, favSpan, p.showLabels)
    }

    private fun makeFavAdapter(): CardAdapter {
        val a = CardAdapter(this, cfgFav)
        a.upFocusId = header.tabs[0].id
        a.onClick = { app -> openApp(app) }
        a.onLong = { app, cell -> showMenu(app, cell, true) }
        a.onPlus = { showPicker() }
        return a
    }

    private fun makeAppsAdapter(): CardAdapter {
        val a = CardAdapter(this, cfgApps)
        a.gridSpan = cfgApps.span
        a.upFocusId = header.tabs[1].id
        a.onClick = { app -> openApp(app) }
        a.onLong = { app, cell -> showMenu(app, cell, false) }
        return a
    }

    private fun buildUi() {
        root = FrameLayout(this)
        root.clipChildren = false
        setContentView(root)
        root.viewTreeObserver.addOnGlobalFocusChangeListener { _, n -> onFocusMoved(n) }

        bg = BackgroundView(this)
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))

        moveScrim = View(this)
        moveScrim.setBackgroundColor(Color.BLACK)
        moveScrim.alpha = 0f
        root.addView(moveScrim, FrameLayout.LayoutParams(-1, -1))

        content = FrameLayout(this)
        content.clipChildren = false
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        computeCfgs(Store.current)

        header = Header(this)
        header.onTabFocus = { i -> showTab(i) }

        buildHomePage()
        buildAppsPage()
        content.addView(homePage, FrameLayout.LayoutParams(-1, -1))
        content.addView(appsPage, FrameLayout.LayoutParams(-1, -1))
        appsPage.visibility = View.GONE

        topFade = View(this)
        topFade.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x99000000.toInt(), 0x00000000)
        )
        topFade.alpha = 0f
        root.addView(topFade, FrameLayout.LayoutParams(-1, Ui.dp(64)))
        titleView = sectionTitle("Любимые приложения")
        root.addView(titleView)
        root.addView(header, FrameLayout.LayoutParams(-1, Ui.dp(84)))

        move = MoveMode(this)
        panel = SidePanel(this)
        panel.onClosed = { onOverlayClosed() }
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))
        menu = MenuPopup(this)
        menu.onHidden = { onOverlayClosed() }
        root.addView(menu, FrameLayout.LayoutParams(-1, -1))

        header.gear.setOnClickListener { openSystemSettings() }
        header.profileBtn.setOnClickListener { openProfilePanel() }
    }

    private fun sectionTitle(t: String): TextView {
        val tv = Ui.text(this, t, 12f, 0xFFF1F3F4.toInt())
        val lp = FrameLayout.LayoutParams(-2, -2)
        lp.leftMargin = Ui.dp(54)
        lp.topMargin = Ui.dp(88)
        tv.layoutParams = lp
        return tv
    }

    private fun buildHomePage() {
        homePage = FrameLayout(this)
        homePage.clipChildren = false

        favRv = RecyclerView(this)
        favRv.layoutManager = SmoothRow(this)
        favRv.clipChildren = false
        favRv.clipToPadding = false
        favRv.setPadding(Ui.dp(54), 0, Ui.dp(54), 0)
        favRv.itemAnimator = null
        favRv.setHasFixedSize(true)
        favAdapter = makeFavAdapter()
        favRv.adapter = favAdapter
        val rlp = FrameLayout.LayoutParams(-1, Ui.dp(110))
        rlp.topMargin = Ui.dp(117)
        homePage.addView(favRv, rlp)

        cardsRow = LinearLayout(this)
        cardsRow.orientation = LinearLayout.HORIZONTAL
        cardsRow.clipChildren = false
        val c1 = homeCard(R.drawable.ic_customize, "Настройте главный экран",
            "Добавляйте приложения в избранное или удаляйте их оттуда.") { showPicker() }
        val c2 = homeCard(R.drawable.ic_person, "Профили и фон",
            "Меняйте профиль, фон, звук и значки приложений.") { openProfilePanel() }
        val l1 = LinearLayout.LayoutParams(0, -1, 1f)
        l1.rightMargin = Ui.dp(8)
        val l2 = LinearLayout.LayoutParams(0, -1, 1f)
        l2.leftMargin = Ui.dp(8)
        cardsRow.addView(c1, l1)
        cardsRow.addView(c2, l2)
        val clp = FrameLayout.LayoutParams(-1, Ui.dp(176))
        clp.leftMargin = Ui.dp(54)
        clp.rightMargin = Ui.dp(54)
        clp.topMargin = Ui.dp(253)
        homePage.addView(cardsRow, clp)
    }

    private fun homeCard(icon: Int, title: String, desc: String, onClick: () -> Unit): View {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.setPadding(Ui.dp(24), Ui.dp(22), Ui.dp(24), Ui.dp(16))
        v.isFocusable = true
        v.isClickable = true
        v.background = Ui.rounded(0xFF373737.toInt(), 9f)
        val fg = android.graphics.drawable.GradientDrawable()
        fg.setColor(Color.BLACK)
        fg.cornerRadius = Ui.dpf(9f)
        fg.alpha = 0
        v.foreground = fg
        homeDim.add(fg)
        v.addView(Ui.icon(this, icon, 22, 0xFFD0D3D6.toInt()))
        val sp = View(this)
        v.addView(sp, LinearLayout.LayoutParams(1, 0, 1f))
        val t = Ui.text(this, title, 16f, 0xFFF1F3F4.toInt())
        v.addView(t)
        val d = Ui.text(this, desc, 11f, 0xFFD0D3D6.toInt())
        d.setPadding(0, Ui.dp(8), 0, Ui.dp(28))
        v.addView(d)
        v.setOnClickListener { onClick() }
        v.setOnFocusChangeListener { _, has ->
            v.background = Ui.rounded(if (has) 0xFF565656.toInt() else 0xFF373737.toInt(), 9f)
            v.animate().scaleX(if (has) 1.03f else 1f).scaleY(if (has) 1.03f else 1f)
                .translationZ(if (has) Ui.dpf(8f) else 0f).setDuration(Anim.d(150)).start()
        }
        return v
    }

    private fun buildAppsPage() {
        appsPage = FrameLayout(this)
        appsPage.clipChildren = false

        appsRv = RecyclerView(this)
        appsRv.layoutManager = SmoothGrid(this, 6)
        appsRv.clipChildren = false
        appsRv.clipToPadding = false
        appsRv.setPadding(Ui.dp(54), Ui.dp(APPS_PAD_TOP), Ui.dp(54), Ui.dp(260))
        appsRv.itemAnimator = null
        appsRv.setHasFixedSize(true)
        appsAdapter = makeAppsAdapter()
        appsRv.adapter = appsAdapter
        // Шапка, время и надпись раздела прокручиваются вместе со списком, как в оригинале:
        // при прокрутке вниз они уезжают вверх так же, как верхние ряды приложений.
        appsPage.addView(appsRv, FrameLayout.LayoutParams(-1, -1))
        // шапка следует за списком каждый кадр (в том числе во время анимации перестановки)
        appsRv.viewTreeObserver.addOnPreDrawListener {
            if (currentTab == 1) updateHeaderScroll()
            true
        }
        appsRv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { updateHeaderScroll() }
        })
    }

    /** Сдвиг шапки и заголовка вверх на величину прокрутки списка приложений + лёгкое затемнение рядов сверху. */
    private fun updateHeaderScroll() {
        val off = if (currentTab == 1) Scroll.offset(appsRv, true, cfgApps.span, cfgApps.cellH).coerceAtLeast(0).toFloat() else 0f
        header.translationY = -off
        titleView.translationY = -off
        topFade.alpha = (off / Ui.dpf(70f)).coerceIn(0f, 1f)
    }

    /** Применяет настройки внешнего вида профиля: отступы, размеры, кнопки, анимацию. */
    fun applyLayout() {
        val p = Store.current
        Anim.apply(p)
        computeCfgs(p)
        val edge = Ui.dp(p.edgePad)
        // пересоздаём адаптеры с новыми размерами карточек
        favAdapter = makeFavAdapter()
        favAdapter.alphaPct = p.iconAlpha
        appsAdapter = makeAppsAdapter()
        appsAdapter.alphaPct = p.iconAlpha
        favRv.setPadding(edge, 0, edge, 0)
        favRv.adapter = favAdapter
        appsRv.setPadding(edge, Ui.dp(APPS_PAD_TOP), edge, Ui.dp(260))
        appsRv.adapter = appsAdapter
        val tlp = titleView.layoutParams as FrameLayout.LayoutParams
        tlp.leftMargin = edge
        titleView.layoutParams = tlp
        val clp = cardsRow.layoutParams as FrameLayout.LayoutParams
        clp.leftMargin = edge
        clp.rightMargin = edge
        cardsRow.layoutParams = clp
        cardsRow.visibility = if (p.showHomeCards) View.VISIBLE else View.GONE
        header.setEdge(p.edgePad)
        header.applySizes(p.clockScale, p.btnScale, p.tabScale, p.tabFont, p.labelFont, p.slideTop, p.clockGap)
        header.labelsOn = p.showLabels
        refreshLists()
        applyDim(false)
        previewRefresh?.invoke()
        appsRv.post { updateHeaderScroll() }
    }

    /** Настройки анимации: применяются сразу и к верхним кнопкам/вкладкам (длительность плавного фокуса). */
    fun onAnimChanged() {
        val p = Store.current
        Anim.apply(p)
        header.applySizes(p.clockScale, p.btnScale, p.tabScale, p.tabFont, p.labelFont, p.slideTop, p.clockGap)
        previewRefresh?.invoke()
    }

    /** Настройки затемнения изменились: применяем сразу. */
    fun onDimChanged() {
        Anim.apply(Store.current)
        applyDim(true)
    }

    // ---------------------------------------------------------------- затемнение по фокусу

    private fun onFocusMoved(f: View?) {
        if (f == null || move.active) return
        if (f is TabView || f is HeaderButton) { setDimArea(1, -1); return }
        if (f is CardCell) {
            val rv = f.parent as? RecyclerView
            if (rv === favRv) setDimArea(2, -1)
            else if (rv === appsRv) {
                val pos = appsRv.getChildLayoutPosition(f)
                if (pos >= 0) setDimArea(4, pos / maxOf(1, cfgApps.span))
            }
            return
        }
        if (f.parent === cardsRow) setDimArea(3, -1)
    }

    private fun setDimArea(a: Int, row: Int) {
        if (a == dimArea && row == dimRow) return
        dimArea = a
        dimRow = row
        applyDim(true)
    }

    /** Затемняет карточки вне текущей строки (или все — когда фокус на верхних кнопках). */
    fun applyDim(animate: Boolean) {
        val a = dimArea
        favAdapter.dimAll = (a == 1 || a == 3)
        favAdapter.dimExcept = -1
        appsAdapter.dimAll = (a == 1)
        appsAdapter.dimExcept = if (a == 4) dimRow else -1
        favAdapter.applyDim(favRv, animate)
        appsAdapter.applyDim(appsRv, animate)
        dimHomeCards(a == 1 || a == 2, animate)
    }

    private fun dimHomeCards(on: Boolean, animate: Boolean) {
        val to = if (on && Anim.dimOn) Anim.dimLevel * 255 / 100 else 0
        homeDimAnim?.cancel()
        val d = if (animate) Anim.dimDuration() else 0L
        if (d <= 0L || to == homeDimCur) {
            homeDimCur = to
            for (g in homeDim) g.alpha = to
            return
        }
        val a = android.animation.ValueAnimator.ofInt(homeDimCur, to)
        a.duration = d
        a.addUpdateListener {
            homeDimCur = it.animatedValue as Int
            for (g in homeDim) g.alpha = homeDimCur
        }
        a.start()
        homeDimAnim = a
    }

    fun applyLayoutDelayed() {
        previewRefresh?.invoke()
        main.removeCallbacks(layoutRunnable)
        main.postDelayed(layoutRunnable, 180)
    }

    private fun showTab(i: Int) {
        if (i == currentTab) return
        val old = if (currentTab == 0) homePage else if (currentTab == 1) appsPage else null
        val nw = if (i == 0) homePage else appsPage
        currentTab = i
        header.selectTab(i)
        titleView.text = tr(if (i == 0) "Любимые приложения" else "Установленные приложения")
        old?.animate()?.cancel()
        old?.visibility = View.GONE
        nw.visibility = View.VISIBLE
        if (Anim.on) {
            nw.alpha = 0f
            nw.animate().alpha(1f).setDuration(Anim.d(220)).start()
        } else {
            nw.alpha = 1f
        }
        updateHeaderScroll()
    }

    // ---------------------------------------------------------------- данные

    fun visibleApps(): List<AppEntry> {
        val p = Store.current
        return Store.sortApps(p, allApps).filter {
            !p.hidden.contains(it.key) && !(it.isSelf && p.hideSelf)
        }
    }

    private fun scheduleReload() {
        main.removeCallbacks(reloadRunnable)
        main.postDelayed(reloadRunnable, 600)
    }

    private fun reloadApps() {
        val ctx = applicationContext
        Thread {
            val l = AppRepo.load(ctx)
            main.post {
                // обновляем интерфейс только если список действительно изменился
                if (!sameApps(l, allApps)) {
                    allApps = l
                    refreshLists()
                }
            }
        }.start()
    }

    private fun sameApps(a: List<AppEntry>, b: List<AppEntry>): Boolean {
        if (a.size != b.size) return false
        for (i in a.indices) {
            if (a[i].key != b[i].key || a[i].label != b[i].label) return false
        }
        return true
    }

    fun refreshLists() {
        if (move.active) return
        val p = Store.current
        val vis = visibleApps()
        val byKey = HashMap<String, AppEntry>()
        for (a in vis) byKey[a.key] = a
        val favs = ArrayList<AppEntry>()
        for (k in p.favorites) byKey[k]?.let { favs.add(it) }
        favAdapter.items = favs
        favAdapter.alphaPct = p.iconAlpha
        favAdapter.notifyDataSetChanged()
        appsAdapter.items = vis
        appsAdapter.alphaPct = p.iconAlpha
        appsAdapter.notifyDataSetChanged()
        if (!started || currentFocus == null) {
            main.post { if (currentFocus == null && !panel.open && !menu.open && !pendingFocusPlus) focusDefault() }
        }
    }

    private fun focusDefault() {
        val rv = if (currentTab == 0) favRv else appsRv
        rv.post { rv.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    fun applyBackground() { bg.set(Store.current) }

    /** Непрозрачность значков: обновляем видимые карточки без пересборки списков. */
    fun applyIconAlpha() {
        val a = Store.current.iconAlpha
        favAdapter.alphaPct = a
        appsAdapter.alphaPct = a
        for (rv in listOf(favRv, appsRv)) {
            for (k in 0 until rv.childCount) {
                val c = rv.getChildAt(k)
                if (c is CardCell) {
                    c.iconAlpha = a / 100f
                    c.applyFocus(c.hasFocus(), false)
                }
            }
        }
    }

    /** Блюр пересчитывается с задержкой, пока двигают ползунок. */
    fun applyBackgroundDelayed() {
        main.removeCallbacks(bgRunnable)
        main.postDelayed(bgRunnable, 500)
    }

    fun applySound() {
        val p = Store.current
        SoundPlayer.apply(p, started)
        if (p.soundEverywhere && SoundPlayer.pathFor(p) != null) SoundService.start(this)
        else SoundService.stop(this)
    }

    fun onProfileMeta() {
        header.bindProfile(Store.current)
    }

    fun switchProfile(p: Profile) {
        Store.select(p)
        Anim.apply(p)
        header.bindProfile(p)
        bg.set(p)
        applySound()
        applyLayout()
    }

    fun addFavorite(app: AppEntry) {
        val p = Store.current
        if (!p.favorites.contains(app.key)) p.favorites.add(app.key)
        Store.save()
        // Курсор остаётся там, где был: если picker открывали кнопкой «+», вернёмся на «+»
        // (она сдвинулась на одну позицию вправо), а не перескочим на добавленное приложение.
        pendingFocusPlus = pickerFromPlus
        pickerFromPlus = false
        refreshLists()
        showTab(0)
        panel.close()
    }

    private fun focusPlus() {
        val idx = favAdapter.items.size
        favRv.scrollToPosition(idx)
        favRv.postDelayed({
            val v = favRv.findViewHolderForAdapterPosition(idx)?.itemView
            if (v != null) v.requestFocus() else focusDefault()
        }, 80)
    }

    private fun focusKey(key: String, fav: Boolean) {
        val rv = if (fav) favRv else appsRv
        val ad = if (fav) favAdapter else appsAdapter
        val idx = ad.items.indexOfFirst { it.key == key }
        if (idx < 0) return
        rv.scrollToPosition(idx)
        rv.postDelayed({
            rv.findViewHolderForAdapterPosition(idx)?.itemView?.requestFocus()
        }, 80)
    }

    // ---------------------------------------------------------------- действия

    private fun openApp(app: AppEntry) {
        if (app.isSelf) { openProfilePanel(); return }
        if (!AppRepo.launch(this, app)) Toast.makeText(this, tr("Не удалось открыть") + " " + app.label, Toast.LENGTH_SHORT).show()
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(this, tr("Настройки недоступны"), Toast.LENGTH_SHORT).show()
        }
    }

    fun openProfilePanel() {
        if (menu.open) menu.hide()
        returnFocus = currentFocus
        updateBlock(true)
        panel.show(Pages.profiles(this))
    }

    private fun showPicker() {
        returnFocus = currentFocus
        pickerFromPlus = (currentFocus as? CardCell)?.showsPlus == true
        updateBlock(true)
        panel.show(Pages.picker(this))
    }

    private fun showMenu(app: AppEntry, cell: CardCell, favTab: Boolean) {
        val p = Store.current
        val isFav = p.favorites.contains(app.key)
        val items = ArrayList<MenuPopup.Item>()
        items.add(MenuPopup.Item(R.drawable.ic_open, "Открыть") { openApp(app) })
        val moveItem = MenuPopup.Item(R.drawable.ic_swap, "Переместить") { startMove(app, favTab) }
        moveItem.early = true
        items.add(moveItem)
        if (favTab || isFav) {
            items.add(MenuPopup.Item(R.drawable.ic_heart, "Удалить из избранного") {
                p.favorites.remove(app.key); Store.save(); refreshLists()
                main.postDelayed({ if (currentFocus == null) focusDefault() }, 100)
            })
        } else {
            items.add(MenuPopup.Item(R.drawable.ic_heart, "Добавить в избранное") {
                p.favorites.add(app.key); Store.save(); refreshLists()
            })
        }
        if (!favTab && !app.isSelf) {
            items.add(MenuPopup.Item(R.drawable.ic_info, "О приложении") {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.key)))
                } catch (e: Exception) {
                    Toast.makeText(this, tr("Недоступно"), Toast.LENGTH_SHORT).show()
                }
            })
            items.add(MenuPopup.Item(R.drawable.ic_delete, "Удалить") {
                try {
                    startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.key)))
                } catch (e: Exception) {
                    Toast.makeText(this, tr("Не удалось удалить"), Toast.LENGTH_SHORT).show()
                }
            })
        }
        val r = Rect()
        cell.scaledBounds(r)
        returnFocus = cell
        cell.hold = true
        updateBlock(true)
        // Если под карточкой не хватает места для меню — плавно прокручиваем список вниз (есть запас снизу),
        // а меню показываем, когда прокрутка закончилась.
        var need = 0
        if (!favTab) {
            val screenH = resources.displayMetrics.heightPixels
            need = r.bottom + Ui.dp(16) + items.size * Ui.dp(48) + Ui.dp(12) - screenH
            if (!appsRv.canScrollVertically(1)) need = 0
        }
        val present = {
            menuPending = false
            if (cell.isAttachedToWindow) {
                cell.scaledBounds(r)
                val shot = menu.snapshot(cell)
                menu.show(r, shot, app.label, items)
            } else onOverlayClosed()
        }
        if (need > 0) {
            menuPending = true
            val dur = Anim.d(220).toInt()
            if (dur <= 0) {
                appsRv.scrollBy(0, need)
                present()
            } else {
                appsRv.smoothScrollBy(0, need, android.view.animation.DecelerateInterpolator(), dur)
                main.postDelayed({ present() }, dur + 40L)
            }
        } else present()
    }

    /** Фон за приложениями слегка темнеет на время перемещения (степень — в настройках профиля). */
    private fun moveScrim(on: Boolean) {
        val target = if (on) Store.current.moveDim / 100f * 0.8f else 0f
        moveScrim.animate().cancel()
        moveScrim.animate().alpha(target).setDuration(Anim.d(200)).start()
    }

    /** Перемещение идёт прямо в обычном списке: ничего не скрывается и не сдвигается. */
    private fun startMove(app: AppEntry, favTab: Boolean) {
        val p = Store.current
        (returnFocus as? CardCell)?.hold = false
        returnFocus = null
        updateBlock(true)
        moveScrim(true)
        setDimArea(0, -1)
        if (favTab) {
            move.start(favRv, favAdapter, app.key, 0, cfgFav.cellW) { list, last ->
                moveScrim(false)
                p.favorites.clear()
                for (a in list) p.favorites.add(a.key)
                Store.save()
                updateBlock(false)
                // список уже в новом порядке — не перестраиваем его, а сразу ставим курсор на то же приложение
                focusKeyNow(last ?: app.key, true)
            }
        } else {
            move.start(appsRv, appsAdapter, app.key, cfgApps.span, cfgApps.cellH) { list, last ->
                moveScrim(false)
                val keys = ArrayList<String>()
                for (a in list) keys.add(a.key)
                val set = HashSet<String>(keys)
                for (k in p.order) if (!set.contains(k)) keys.add(k)
                p.order.clear()
                p.order.addAll(keys)
                Store.save()
                updateBlock(false)
                focusKeyNow(last ?: app.key, false)
            }
        }
    }

    /** Курсор на приложение без промежуточных прыжков: сразу, если карточка на экране, иначе после прокрутки. */
    private fun focusKeyNow(key: String, fav: Boolean) {
        val rv = if (fav) favRv else appsRv
        val ad = if (fav) favAdapter else appsAdapter
        val idx = ad.items.indexOfFirst { it.key == key }
        if (idx < 0) return
        val v = rv.findViewHolderForAdapterPosition(idx)?.itemView
        if (v != null) { v.requestFocus(); return }
        focusKey(key, fav)
    }

    // ---------------------------------------------------------------- фокус и клавиши

    private fun updateBlock(block: Boolean) {
        val mode = if (block) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        content.descendantFocusability = mode
        header.descendantFocusability = mode
    }

    private fun onOverlayClosed() {
        if (menu.open || panel.open || move.active) return
        updateBlock(false)
        val rf = returnFocus
        returnFocus = null
        if (rf is CardCell) rf.hold = false
        if (pendingFocusPlus) {
            pendingFocusPlus = false
            focusPlus()
            return
        }
        if (rf != null && rf.isAttachedToWindow && rf.isShown) {
            rf.requestFocus()
            if (rf is CardCell) rf.applyFocus(rf.hasFocus(), true)
        } else main.postDelayed({ if (currentFocus == null) focusDefault() }, 100)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (move.active) return move.handleKey(e)
        if (menuPending) return true
        if (e.keyCode == KeyEvent.KEYCODE_MENU && e.action == KeyEvent.ACTION_UP) {
            val f = currentFocus
            if (f is CardCell) { f.performLongClick(); return true }
        }
        return super.dispatchKeyEvent(e)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (menu.open) { menu.hide(); return }
        if (panel.open) { panel.back(); return }
        val f = currentFocus
        if (f != null && f !is TabView && f !is HeaderButton) {
            if (currentTab == 1) {
                val off = Scroll.offset(appsRv, true, cfgApps.span, cfgApps.cellH)
                if (off > 0 && Anim.on) appsRv.smoothScrollBy(0, -off, Anim.scrollInterpolator(), Anim.scrollMs())
                else appsRv.scrollToPosition(0)
            }
            header.tabs[if (currentTab < 0) 0 else currentTab].requestFocus()
            return
        }
        if (currentTab == 1) { header.tabs[0].requestFocus(); return }
        // на главном экране «Назад» ничего не закрывает
    }

    // ---------------------------------------------------------------- файлы

    fun pickMedia(p: Profile, kind: Kind, prefix: String, onSaved: (String) -> Unit) {
        FilePicker.pick(this, kind) { picked ->
            Toast.makeText(this, tr("Копирование файла…"), Toast.LENGTH_SHORT).show()
            Thread {
                var name: String? = null
                try {
                    name = if (picked.uri != null) Store.copyInUri(p, prefix, picked.uri, picked.ext)
                    else if (picked.file != null) Store.copyIn(p, prefix, picked.ext, FileInputStream(picked.file))
                    else null
                } catch (e: Exception) { name = null }
                runOnUiThread {
                    if (name != null) onSaved(name)
                    else Toast.makeText(this, tr("Не удалось прочитать файл"), Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    fun showFileBrowser(kind: Kind) {
        browserBase = panel.depth
        panel.push(FileBrowser.build(this, kind, null, panel))
    }

    fun closeFileBrowser() {
        panel.popTo(browserBase)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (panel.open) panel.current?.onRefresh?.invoke()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        FilePicker.onResult(this, requestCode, resultCode == RESULT_OK, data)
    }

    // ---------------------------------------------------------------- жизненный цикл

    override fun onStart() {
        super.onStart()
        started = true
        bg.resume()
        applySound()
        header.updateClock()
        main.removeCallbacks(clockRunnable)
        main.postDelayed(clockRunnable, 15000)
        if (allApps.isNotEmpty()) scheduleReload()
        if (panel.open) panel.current?.onRefresh?.invoke()
    }

    override fun onResume() {
        super.onResume()
        // после выключения/включения экрана видео-фон проверяется и при необходимости перезапускается
        bg.resume()
    }

    override fun onStop() {
        started = false
        bg.pause()
        main.removeCallbacks(clockRunnable)
        val p = Store.current
        if (!(p.soundEverywhere && SoundPlayer.pathFor(p) != null)) SoundPlayer.apply(p, false)
        Store.saveNow()
        super.onStop()
    }

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (e: Exception) { }
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
