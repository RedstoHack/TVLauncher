package tv.launcher.priv

import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator

/** Общие настройки анимации профиля: вкл/выкл и скорость, плавность прокрутки, затемнение. */
object Anim {
    var on = true
    var speed = 100   // % (100 = обычная скорость, больше — быстрее)
    var scroll = 60   // плавность прокрутки списка, 0..100
    var dimOn = true
    var dimLevel = 35 // %
    var dimMs = 250   // мс

    fun apply(p: Profile) {
        on = p.animOn
        speed = p.animSpeed.coerceIn(50, 200)
        scroll = p.scrollSmooth.coerceIn(0, 100)
        dimOn = p.dimOn
        dimLevel = p.dimLevel.coerceIn(0, 100)
        dimMs = p.dimMs.coerceIn(0, 2000)
    }

    fun d(base: Long): Long = if (!on) 0L else (base * 100L / speed)

    /** Длительность плавной прокрутки списка при смене строки, мс (с учётом скорости анимации). */
    fun scrollMs(): Int = d(120L + scroll * 7L).toInt()

    /** Кривая прокрутки: мягкое торможение, без резкого рывка в начале. */
    fun scrollInterpolator(): Interpolator = DecelerateInterpolator(1.1f + scroll / 100f)

    /** Длительность затемнения, мс. */
    fun dimDuration(): Long = if (!on) 0L else dimMs.toLong()
}
