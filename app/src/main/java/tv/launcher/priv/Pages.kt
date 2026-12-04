package tv.launcher.priv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout

class ColorDot(ctx: Context, val dotColor: Int) : View(ctx) {
    var checked = false
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isFocusable = true
        isClickable = true
    }

    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(Ui.dp(40), Ui.dp(40)) }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        if (isFocused) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = Ui.dpf(2.5f)
            p.color = 0xFFFFFFFF.toInt()
            c.drawCircle(cx, cy, Ui.dpf(16f), p)
        }
        p.style = Paint.Style.FILL
        p.color = dotColor
        c.drawCircle(cx, cy, Ui.dpf(12f), p)
        if (checked) {
            p.color = 0xFFFFFFFF.toInt()
            c.drawCircle(cx, cy, Ui.dpf(4f), p)
        }
    }

    override fun onFocusChanged(gained: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gained, direction, previouslyFocusedRect)
        invalidate()
    }
}

/** Все страницы боковых панелей: профили, настройки профиля, приложения, выбор избранного. */
object Pages {

    // ---------- «Выберите приложение» (добавить в избранное) ----------
    fun picker(h: HomeActivity): Page {
        val page = Page(h, "Выберите приложение")
        val fav = Store.current.favorites.toSet()
        val list = h.visibleApps().filter { !fav.contains(it.key) }.sortedBy { it.label.lowercase() }
        if (list.isEmpty()) page.add(PanelRow(h).set("Все приложения уже в избранном"))
        for (app in list) {
            val row = PanelRow(h)
            row.set(app.label)
            val iv = ImageView(h)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setBackgroundColor(0xFF2B3036.toInt())
            row.setLeadingSized(iv, 55, 31)
            thumb(h, app, iv)
            row.click { h.addFavorite(app) }
            page.add(row)
        }
        return page
    }

    private fun thumb(h: HomeActivity, app: AppEntry, iv: ImageView) {
        val custom = Store.mediaFile(Store.current, Store.current.customIcons[app.key])
        Images.loadCard(h, app, custom) { b -> iv.setImageBitmap(b) }
    }

    // ---------- Профили ----------
    fun profiles(h: HomeActivity): Page {
        val page = Page(h, "TV Launcher")
        for (p in ArrayList(Store.profiles)) {
            val row = PanelRow(h)
            val av = AvatarView(h)
            av.bind(p)
            row.setLeadingView(av, 32)
            row.set(p.name, if (p.id == Store.currentId) "Выбран" else null)
            row.setTrail(if (p.id == Store.currentId) "✓" else null)
            row.click {
                if (p.id != Store.currentId) {
                    h.switchProfile(p)
                    h.panel.replaceCurrent(profiles(h))
                } else {
                    h.panel.push(settings(h, p))
                }
            }
            row.setOnLongClickListener { h.panel.push(settings(h, p)); true }
            page.add(row)
        }
        val cur = Store.current
        val curTitle = if (cur.isDefault) "Настройки лаунчера" else tr("Настроить профиль") + " «" + cur.name + "»"
        val curSub = if (cur.isDefault) "Фон, звук, внешний вид, приложения" else "Имя, аватар, фон, звук, внешний вид"
        page.add(PanelRow(h).set(curTitle, curSub).click {
            h.panel.push(settings(h, Store.current))
        })
        val langLabel = when (Store.lang) {
            Lang.RU -> "Русский"
            Lang.EN -> "English"
            else -> "Автоматический"
        }
        page.add(PanelRow(h).set("Язык", null, langLabel).click { h.panel.push(language(h)) })
        page.add(PanelRow(h).set("+ Новый профиль").click {
            val np = Store.create(tr("Профиль") + " " + Store.profiles.size)
            h.switchProfile(np)
            h.panel.replaceCurrent(profiles(h))
            h.panel.push(settings(h, np))
        })
        return page
    }

    // ---------- Язык ----------
    fun language(h: HomeActivity): Page {
        val page = Page(h, "Язык")
        val items = listOf(
            Pair(Lang.AUTO, "Автоматический"),
            Pair(Lang.RU, "Русский"),
            Pair(Lang.EN, "English")
        )
        for (it in items) {
            val code = it.first
            val row = PanelRow(h)
            row.set(it.second, null, if (Store.lang == code) "✓" else null)
            row.click {
                if (Store.lang != code) {
                    Store.setLanguage(code)
                    h.recreate()
                }
            }
            page.add(row)
        }
        return page
    }

    // ---------- Настройки профиля ----------
    fun settings(h: HomeActivity, p: Profile): Page {
        val page = Page(h, if (p.isDefault) "Настройки" else "Профиль")

        val dots = ArrayList<ColorDot>()
        if (!p.isDefault) {
            // имя
            page.section(h, "ИМЯ")
            val et = EditText(h)
            et.setText(p.name)
            et.setSingleLine(true)
            et.setTextColor(Ui.TEXT_MAIN)
            et.setHintTextColor(Ui.TEXT_DIM)
            et.hint = tr("Имя профиля")
            et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            et.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            et.setPadding(Ui.dp(20), Ui.dp(12), Ui.dp(20), Ui.dp(12))
            et.background = Ui.focusBg(Ui.ROW_FOCUS, 0f)
            et.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    p.name = s?.toString() ?: ""
                    Store.save()
                    h.onProfileMeta()
                }
            })
            page.add(et)

            // аватар
            page.section(h, "АВАТАР")
            val rowA = LinearLayout(h)
            val rowB = LinearLayout(h)
            rowA.setPadding(Ui.dp(14), 0, 0, 0)
            rowB.setPadding(Ui.dp(14), 0, 0, 0)
            for ((i, col) in Store.AVATAR_COLORS.withIndex()) {
                val d = ColorDot(h, col)
                d.checked = (p.avatarImage == null && p.avatarColor == col)
                d.setOnClickListener {
                    p.avatarColor = col
                    if (p.avatarImage != null) { Store.deleteMedia(p, p.avatarImage); p.avatarImage = null }
                    for (o in dots) o.checked = (o.dotColor == col)
                    Store.save()
                    h.onProfileMeta()
                }
                dots.add(d)
                if (i < 5) rowA.addView(d) else rowB.addView(d)
            }
            page.add(rowA)
            page.add(rowB)
            page.add(PanelRow(h).set("Своя палитра…", "Любой цвет: оттенок, насыщенность, яркость").click {
                h.panel.push(colorPicker(h, p))
            })
            page.add(PanelRow(h).set("Своя картинка…").click {
                h.pickMedia(p, Kind.IMAGE, "avatar") { name ->
                    Store.deleteMedia(p, p.avatarImage)
                    p.avatarImage = name
                    for (o in dots) o.checked = false
                    Store.save()
                    h.onProfileMeta()
                }
            })
            page.add(PanelRow(h).set("Убрать картинку").click {
                Store.deleteMedia(p, p.avatarImage)
                p.avatarImage = null
                for (o in dots) o.checked = (o.dotColor == p.avatarColor)
                Store.save()
                h.onProfileMeta()
            })
        }

        // внешний вид и приложения
        page.section(h, "ЛАУНЧЕР")
        page.add(PanelRow(h).set("Внешний вид и анимация", "Отступы, размеры, значки, кнопки на главной").click {
            h.panel.push(appearance(h, p))
        })
        page.add(PanelRow(h).set("Приложения", "Показ, скрытие и свои значки").click {
            h.panel.push(apps(h, p))
        })

        // фон
        page.section(h, "ФОН")
        val bgRow = PanelRow(h)
        fun bgName(): String = when (p.bgType) {
            BgType.IMAGE -> "Картинка"
            BgType.GIF -> "GIF"
            BgType.VIDEO -> "Видео"
            else -> "Нет"
        }
        bgRow.set("Текущий фон", null, bgName())
        page.add(bgRow)
        fun setBg(kind: Kind, type: String) {
            h.pickMedia(p, kind, "bg") { name ->
                Store.deleteMedia(p, p.bgFile)
                p.bgFile = name
                p.bgType = type
                Store.save()
                bgRow.setTrail(bgName())
                h.applyBackground()
                h.applySound()
            }
        }
        page.add(PanelRow(h).set("Выбрать картинку…").click { setBg(Kind.IMAGE, BgType.IMAGE) })
        page.add(PanelRow(h).set("Выбрать GIF…").click { setBg(Kind.GIF, BgType.GIF) })
        page.add(PanelRow(h).set("Выбрать видео…").click { setBg(Kind.VIDEO, BgType.VIDEO) })
        val blur = SeekRow(h)
        blur.set("Размытие фона", "Для видео — на Android 12 и новее")
        blur.setup(0, 100, 5, "%", p.bgBlur)
        blur.onChanged = { v -> p.bgBlur = v; Store.save(); h.applyBackgroundDelayed() }
        page.add(blur)
        val fade = SwitchRow(h)
        fade.set("Плавный переход в конце видео", "Видео плавно гаснет и начинается заново")
        fade.checked = p.videoFade
        fade.onChanged = { v -> p.videoFade = v; Store.save(); h.applyBackground() }
        page.add(fade)
        page.add(PanelRow(h).set("Убрать фон").click {
            Store.deleteMedia(p, p.bgFile)
            p.bgFile = null
            p.bgType = BgType.NONE
            Store.save()
            bgRow.setTrail(bgName())
            h.applyBackground()
            h.applySound()
        })

        // звук
        page.section(h, "ЗВУК")
        val snd = SwitchRow(h)
        snd.set("Звук включён")
        snd.checked = p.soundEnabled
        snd.onChanged = { v -> p.soundEnabled = v; Store.save(); h.applySound() }
        page.add(snd)

        val vol = SeekRow(h)
        vol.set("Громкость")
        vol.setup(0, 100, 5, "%", p.volume)
        vol.onChanged = { v -> p.volume = v; Store.save(); SoundPlayer.setVolume(p) }
        page.add(vol)

        val srcNone = PanelRow(h)
        val srcVideo = PanelRow(h)
        val srcFile = PanelRow(h)
        fun refreshSrc() {
            srcNone.set("Без звука", null, if (p.soundSource == SoundSource.NONE) "✓" else null)
            srcVideo.set("Звук фонового видео", if (p.bgType == BgType.VIDEO) null else "Сначала выберите видео в качестве фона",
                if (p.soundSource == SoundSource.VIDEO) "✓" else null)
            srcFile.set("Свой аудиофайл", if (p.soundFile != null) "Файл выбран" else "Файл не выбран",
                if (p.soundSource == SoundSource.FILE) "✓" else null)
        }
        refreshSrc()
        srcNone.click { p.soundSource = SoundSource.NONE; Store.save(); refreshSrc(); h.applySound() }
        srcVideo.click {
            if (p.bgType == BgType.VIDEO) {
                p.soundSource = SoundSource.VIDEO; Store.save(); refreshSrc(); h.applySound()
            }
        }
        srcFile.click {
            if (p.soundFile != null) {
                p.soundSource = SoundSource.FILE; Store.save(); refreshSrc(); h.applySound()
            } else {
                h.pickMedia(p, Kind.AUDIO, "sound") { name ->
                    p.soundFile = name; p.soundSource = SoundSource.FILE
                    Store.save(); refreshSrc(); h.applySound()
                }
            }
        }
        page.add(srcNone)
        page.add(srcVideo)
        page.add(srcFile)
        page.add(PanelRow(h).set("Выбрать другой аудиофайл…").click {
            h.pickMedia(p, Kind.AUDIO, "sound") { name ->
                Store.deleteMedia(p, p.soundFile)
                p.soundFile = name; p.soundSource = SoundSource.FILE
                Store.save(); refreshSrc(); h.applySound()
            }
        })
        val everywhere = SwitchRow(h)
        everywhere.set("Играть звук в других приложениях")
        everywhere.checked = p.soundEverywhere
        everywhere.onChanged = { v -> p.soundEverywhere = v; Store.save(); h.applySound() }
        page.add(everywhere)

        // удаление
        if (!p.isDefault) {
            val del = PanelRow(h)
            var armed = false
            del.set("Удалить профиль")
            del.click {
                if (!armed) {
                    armed = true
                    del.set("Нажмите ещё раз для удаления")
                } else {
                    Store.delete(p)
                    h.switchProfile(Store.current)
                    h.panel.popTo(1)
                    h.panel.replaceCurrent(profiles(h))
                }
            }
            page.add(del)
        }
        return page
    }

    // ---------- Внешний вид и анимация ----------
    fun appearance(h: HomeActivity, p: Profile): Page {
        val page = Page(h, "Внешний вид")
        // предпросмотр верхней панели закреплён сверху и меняется сразу при движении ползунков
        page.pin(HeaderPreview(h, h), 54)

        page.section(h, "АНИМАЦИЯ")
        val anim = SwitchRow(h)
        anim.set("Плавная анимация", "Выключите на слабом ТВ — всё будет мгновенным")
        anim.checked = p.animOn
        anim.onChanged = { v -> p.animOn = v; Store.save(); h.onAnimChanged() }
        page.add(anim)
        val speed = SeekRow(h)
        speed.set("Скорость анимации", "Больше — быстрее")
        speed.setup(50, 200, 10, "%", p.animSpeed)
        speed.onChanged = { v -> p.animSpeed = v; Store.save(); h.onAnimChanged() }
        page.add(speed)
        val sm = SeekRow(h)
        sm.set("Плавность прокрутки", "Прокрутка списка приложений вверх и вниз: больше — мягче, меньше — резче")
        sm.setup(0, 100, 5, "%", p.scrollSmooth)
        sm.onChanged = { v -> p.scrollSmooth = v; Store.save(); Anim.apply(p) }
        page.add(sm)

        page.section(h, "ЗАТЕМНЕНИЕ")
        val dimOn = SwitchRow(h)
        dimOn.set("Затемнять приложения вне фокуса", "Когда курсор на верхних кнопках — затемняются все приложения, на строке — остальные строки")
        dimOn.checked = p.dimOn
        dimOn.onChanged = { v -> p.dimOn = v; Store.save(); h.onDimChanged() }
        page.add(dimOn)
        val dimLv = SeekRow(h)
        dimLv.set("Сила затемнения")
        dimLv.setup(0, 80, 5, "%", p.dimLevel)
        dimLv.onChanged = { v -> p.dimLevel = v; Store.save(); h.onDimChanged() }
        page.add(dimLv)
        val dimMs = SeekRow(h)
        dimMs.set("Плавность затемнения", "Время, за которое затемнение появляется и пропадает; 0 — мгновенно")
        dimMs.setup(0, 1000, 50, tr(" мс"), p.dimMs)
        dimMs.onChanged = { v -> p.dimMs = v; Store.save(); Anim.apply(p) }
        page.add(dimMs)

        page.section(h, "РАСПОЛОЖЕНИЕ")
        val edge = SeekRow(h)
        edge.set("Отступ от края экрана")
        edge.setup(0, 120, 2, " dp", p.edgePad)
        edge.onChanged = { v -> p.edgePad = v; Store.save(); h.applyLayoutDelayed() }
        page.add(edge)
        val gap = SeekRow(h)
        gap.set("Расстояние между приложениями")
        gap.setup(0, 40, 1, " dp", p.gap)
        gap.onChanged = { v -> p.gap = v; Store.save(); h.applyLayoutDelayed() }
        page.add(gap)

        page.section(h, "ВЕРХНЯЯ ПАНЕЛЬ")
        val clk = SeekRow(h)
        clk.set("Размер времени")
        clk.setup(50, 250, 10, "%", p.clockScale)
        clk.onChanged = { v -> p.clockScale = v; Store.save(); h.applyLayoutDelayed() }
        page.add(clk)
        val cg = SeekRow(h)
        cg.set("Расстояние между «TV Launcher» и временем", "Зазор между кнопкой профиля и временем")
        cg.setup(0, 60, 1, " dp", p.clockGap)
        cg.onChanged = { v -> p.clockGap = v; Store.save(); h.applyLayoutDelayed() }
        page.add(cg)
        val btn = SeekRow(h)
        btn.set("Размер кнопок сверху", "Настройки и профиль")
        btn.setup(50, 250, 10, "%", p.btnScale)
        btn.onChanged = { v -> p.btnScale = v; Store.save(); h.applyLayoutDelayed() }
        page.add(btn)
        val tab = SeekRow(h)
        tab.set("Размер кнопок Главная и Приложения", "Та же шкала, что у кнопок сверху: одинаковое число — одинаковый размер")
        tab.setup(50, 250, 2, "%", p.tabScale)
        tab.onChanged = { v -> p.tabScale = v; Store.save(); h.applyLayoutDelayed() }
        page.add(tab)
        val tabF = SeekRow(h)
        tabF.set("Размер шрифта «Главная» и «Приложения»")
        tabF.setup(50, 200, 10, "%", p.tabFont)
        tabF.onChanged = { v -> p.tabFont = v; Store.save(); h.applyLayoutDelayed() }
        page.add(tabF)
        val slide = SwitchRow(h)
        slide.set("Скользящее выделение сверху", "Вторая анимация: белая подсветка переезжает от кнопки к кнопке")
        slide.checked = p.slideTop
        slide.onChanged = { v -> p.slideTop = v; Store.save(); h.onAnimChanged() }
        page.add(slide)

        page.section(h, "ПОДПИСИ")
        val lbl = SwitchRow(h)
        lbl.set("Подписи при наведении", "Названия под значками приложений и кнопками «Настройки» и «TV Launcher»")
        lbl.checked = p.showLabels
        lbl.onChanged = { v -> p.showLabels = v; Store.save(); h.applyLayoutDelayed() }
        page.add(lbl)
        val lblF = SeekRow(h)
        lblF.set("Размер шрифта подписей")
        lblF.setup(50, 200, 10, "%", p.labelFont)
        lblF.onChanged = { v -> p.labelFont = v; Store.save(); h.applyLayoutDelayed() }
        page.add(lblF)

        page.section(h, "ГЛАВНАЯ ВКЛАДКА")
        val cards = SwitchRow(h)
        cards.set("Две кнопки внизу", "«Настройте главный экран» и «Профили и фон»")
        cards.checked = p.showHomeCards
        cards.onChanged = { v -> p.showHomeCards = v; Store.save(); h.applyLayoutDelayed() }
        page.add(cards)

        page.section(h, "ПЕРЕМЕЩЕНИЕ")
        val md = SeekRow(h)
        md.set("Затемнение фона при перемещении", "Насколько темнеет фон за приложениями; 0% — без затемнения")
        md.setup(0, 100, 5, "%", p.moveDim)
        md.onChanged = { v -> p.moveDim = v; Store.save() }
        page.add(md)

        page.section(h, "ЗНАЧКИ ПРИЛОЖЕНИЙ")
        val op = SeekRow(h)
        op.set("Непрозрачность значков", "100% — значки полностью видны, меньше — просвечивает фон")
        op.setup(20, 100, 5, "%", p.iconAlpha)
        op.onChanged = { v -> p.iconAlpha = v; Store.save(); h.applyIconAlpha() }
        page.add(op)
        val hideSelf = SwitchRow(h)
        hideSelf.set("Скрыть значок лаунчера", "В списке приложений")
        hideSelf.checked = p.hideSelf
        hideSelf.onChanged = { v -> p.hideSelf = v; Store.save(); h.refreshLists() }
        page.add(hideSelf)
        return page
    }

    // ---------- Палитра цвета аватара ----------
    fun colorPicker(h: HomeActivity, p: Profile): Page {
        val page = Page(h, "Цвет аватара")
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(p.avatarColor, hsv)

        val preview = AvatarView(h)
        preview.bind(p)
        val pl = LinearLayout(h)
        pl.gravity = Gravity.CENTER
        pl.setPadding(0, Ui.dp(16), 0, Ui.dp(8))
        pl.addView(preview, LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(72)))
        page.list.addView(pl, LinearLayout.LayoutParams(-1, -2))

        val hue = SeekRow(h)
        val sat = SeekRow(h)
        val bri = SeekRow(h)

        fun cur(): Int = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], hsv[2]))
        fun refreshBars() {
            val full = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
            sat.bar.colors = intArrayOf(0xFFFFFFFF.toInt(), full)
            bri.bar.colors = intArrayOf(0xFF000000.toInt(), full)
        }
        fun commit() {
            val c = cur()
            p.avatarColor = c
            if (p.avatarImage != null) { Store.deleteMedia(p, p.avatarImage); p.avatarImage = null }
            Store.save()
            preview.bind(p)
            h.onProfileMeta()
            refreshBars()
        }

        hue.set("Оттенок")
        hue.setup(0, 360, 6, "°", hsv[0].toInt())
        hue.bar.colors = intArrayOf(
            0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(),
            0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt()
        )
        hue.onChanged = { v -> hsv[0] = v.toFloat().coerceIn(0f, 359.9f); commit() }
        page.add(hue)

        sat.set("Насыщенность")
        sat.setup(0, 100, 2, "%", (hsv[1] * 100).toInt())
        sat.onChanged = { v -> hsv[1] = v / 100f; commit() }
        page.add(sat)

        bri.set("Яркость")
        bri.setup(10, 100, 2, "%", (hsv[2] * 100).toInt())
        bri.onChanged = { v -> hsv[2] = v / 100f; commit() }
        page.add(bri)
        refreshBars()
        return page
    }

    // ---------- Приложения профиля ----------
    fun apps(h: HomeActivity, p: Profile): Page {
        val page = Page(h, "Приложения")
        for (app in Store.sortApps(p, h.allApps)) {
            val row = PanelRow(h)
            val iv = ImageView(h)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.setBackgroundColor(0xFF2B3036.toInt())
            row.setLeadingSized(iv, 55, 31)
            thumb(h, app, iv)
            fun label() = row.set(app.label, null, if (p.hidden.contains(app.key)) "Скрыто" else "Показано")
            label()
            row.click { h.panel.push(appOptions(h, p, app)) }
            page.add(row)
        }
        return page
    }

    fun appOptions(h: HomeActivity, p: Profile, app: AppEntry): Page {
        val page = Page(h, app.label)
        val show = SwitchRow(h)
        show.set("Показывать в лаунчере")
        show.checked = !p.hidden.contains(app.key)
        show.onChanged = { v ->
            if (v) p.hidden.remove(app.key) else p.hidden.add(app.key)
            Store.save()
            h.refreshLists()
        }
        page.add(show)
        page.add(PanelRow(h).set("Своя картинка значка…", "Лучше формат 16:9").click {
            h.pickMedia(p, Kind.IMAGE, "icon") { name ->
                Store.deleteMedia(p, p.customIcons[app.key])
                p.customIcons[app.key] = name
                Store.save()
                h.refreshLists()
            }
        })
        page.add(PanelRow(h).set("Сбросить значок").click {
            Store.deleteMedia(p, p.customIcons[app.key])
            p.customIcons.remove(app.key)
            Store.save()
            h.refreshLists()
        })
        return page
    }
}
