package tv.launcher.priv

import android.content.ComponentName
import org.json.JSONArray
import org.json.JSONObject

/** Одно приложение в списке. key = имя пакета. */
class AppEntry(
    val key: String,
    val label: String,
    val component: ComponentName,
    val leanback: Boolean,
    val isSelf: Boolean
)

object BgType {
    const val NONE = "none"
    const val IMAGE = "image"
    const val GIF = "gif"
    const val VIDEO = "video"
}

object SoundSource {
    const val NONE = "none"
    const val VIDEO = "video"   // звук фонового видео
    const val FILE = "file"     // отдельный аудиофайл
}

class Profile(val id: String) {
    var name: String = "Профиль"
    var avatarColor: Int = 0xFF5F6A72.toInt()
    var avatarImage: String? = null

    var bgType: String = BgType.NONE
    var bgFile: String? = null

    var soundSource: String = SoundSource.NONE
    var soundFile: String? = null
    var soundEnabled: Boolean = true
    var volume: Int = 15
    var soundEverywhere: Boolean = false

    var iconAlpha: Int = 100
    var hideSelf: Boolean = false

    // внешний вид и анимация
    var animOn: Boolean = true
    var animSpeed: Int = 100        // 50..200 %
    var edgePad: Int = 54           // отступ от края экрана, dp
    var gap: Int = 12               // расстояние между приложениями, dp
    var clockScale: Int = 100       // размер времени, %
    var btnScale: Int = 100         // размер кнопок сверху (настройки, профиль), %
    var tabScale: Int = 72          // размер кнопок «Главная» и «Приложения»: та же шкала, что у btnScale
    var showLabels: Boolean = true  // подписи при наведении (приложения и кнопки сверху)
    var labelFont: Int = 100        // размер шрифта подписей, %
    var tabFont: Int = 100          // размер шрифта названий «Главная» / «Приложения», %
    var slideTop: Boolean = false   // второй вариант анимации сверху: скользящее выделение между кнопками
    var showHomeCards: Boolean = true
    var bgBlur: Int = 0             // 0..100
    var videoFade: Boolean = false  // плавный переход в конце видео
    var moveDim: Int = 40           // затемнение фона в режиме перемещения, % (0 — без затемнения)
    var scrollSmooth: Int = 60      // плавность прокрутки списка приложений, % (0 — быстро и резко, 100 — очень плавно)
    var dimOn: Boolean = true       // затемнять приложения вне текущей строки / при фокусе на верхних кнопках
    var dimLevel: Int = 35          // сила затемнения, %
    var clockGap: Int = 26          // расстояние между кнопкой «TV Launcher» и временем, dp
    var dimMs: Int = 250            // плавность (длительность) затемнения, мс

    val order = ArrayList<String>()
    val favorites = ArrayList<String>()
    val hidden = HashSet<String>()
    val customIcons = HashMap<String, String>()

    val isDefault: Boolean get() = id == Store.DEFAULT_ID

    fun letter(): String {
        val t = name.trim()
        return if (t.isEmpty()) "?" else t.substring(0, t.offsetByCodePoints(0, 1)).uppercase()
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id)
        o.put("name", name)
        o.put("avatarColor", avatarColor)
        o.put("avatarImage", avatarImage ?: JSONObject.NULL)
        o.put("bgType", bgType)
        o.put("bgFile", bgFile ?: JSONObject.NULL)
        o.put("soundSource", soundSource)
        o.put("soundFile", soundFile ?: JSONObject.NULL)
        o.put("soundEnabled", soundEnabled)
        o.put("volume", volume)
        o.put("soundEverywhere", soundEverywhere)
        o.put("iconAlpha", iconAlpha)
        o.put("hideSelf", hideSelf)
        o.put("animOn", animOn)
        o.put("animSpeed", animSpeed)
        o.put("edgePad", edgePad)
        o.put("gap", gap)
        o.put("clockScale", clockScale)
        o.put("btnScale", btnScale)
        o.put("tabScale", tabScale)
        o.put("showLabels", showLabels)
        o.put("labelFont", labelFont)
        o.put("tabFont", tabFont)
        o.put("slideTop", slideTop)
        o.put("showHomeCards", showHomeCards)
        o.put("bgBlur", bgBlur)
        o.put("videoFade", videoFade)
        o.put("moveDim", moveDim)
        o.put("scrollSmooth", scrollSmooth)
        o.put("dimOn", dimOn)
        o.put("dimLevel", dimLevel)
        o.put("dimMs", dimMs)
        o.put("clockGap", clockGap)
        o.put("ver", 5)
        o.put("order", JSONArray(order))
        o.put("favorites", JSONArray(favorites))
        o.put("hidden", JSONArray(hidden.toList()))
        val ci = JSONObject()
        for ((k, v) in customIcons) ci.put(k, v)
        o.put("customIcons", ci)
        return o
    }

    companion object {
        private fun JSONObject.str(k: String): String? =
            if (has(k) && !isNull(k)) getString(k) else null

        private fun JSONArray?.strings(): List<String> {
            val r = ArrayList<String>()
            if (this == null) return r
            for (i in 0 until length()) r.add(getString(i))
            return r
        }

        fun fromJson(o: JSONObject): Profile {
            val p = Profile(o.getString("id"))
            p.name = o.optString("name", "Профиль")
            p.avatarColor = o.optInt("avatarColor", p.avatarColor)
            p.avatarImage = o.str("avatarImage")
            p.bgType = o.optString("bgType", BgType.NONE)
            p.bgFile = o.str("bgFile")
            p.soundSource = o.optString("soundSource", SoundSource.NONE)
            p.soundFile = o.str("soundFile")
            p.soundEnabled = o.optBoolean("soundEnabled", true)
            p.volume = o.optInt("volume", 15)
            p.soundEverywhere = o.optBoolean("soundEverywhere", false)
            p.iconAlpha = o.optInt("iconAlpha", 100)
            p.hideSelf = o.optBoolean("hideSelf", false)
            p.animOn = o.optBoolean("animOn", true)
            p.animSpeed = o.optInt("animSpeed", 100)
            p.edgePad = o.optInt("edgePad", 54)
            p.gap = o.optInt("gap", 12)
            p.clockScale = o.optInt("clockScale", 100)
            p.btnScale = o.optInt("btnScale", 100)
            p.tabScale = o.optInt("tabScale", 72)
            p.showLabels = o.optBoolean("showLabels", true)
            p.labelFont = o.optInt("labelFont", 100)
            p.tabFont = o.optInt("tabFont", 100)
            p.slideTop = o.optBoolean("slideTop", false)
            p.showHomeCards = o.optBoolean("showHomeCards", true)
            p.bgBlur = o.optInt("bgBlur", 0)
            p.videoFade = o.optBoolean("videoFade", false)
            p.moveDim = o.optInt("moveDim", 40)
            p.scrollSmooth = o.optInt("scrollSmooth", 60)
            p.dimOn = o.optBoolean("dimOn", true)
            p.dimLevel = o.optInt("dimLevel", 35)
            p.dimMs = o.optInt("dimMs", 250)
            p.clockGap = o.optInt("clockGap", 26)
            // версия 1 хранила прежние значения по умолчанию — переводим на новые
            val ver = o.optInt("ver", 1)
            if (ver < 2) {
                if (p.volume == 70) p.volume = 15
            }
            // версия 3: расстояние между приложениями по умолчанию снова 12 dp
            if (ver < 3 && p.gap == 1) p.gap = 12
            // версия 4: затемнение при перемещении теперь только у фона, по умолчанию 40%
            if (ver < 4) p.moveDim = 40
            // версия 5: зазор между «TV Launcher» и временем по умолчанию ещё на 3 dp меньше
            if (ver < 5 && p.clockGap == 29) p.clockGap = 26
            p.order.addAll(o.optJSONArray("order").strings())
            p.favorites.addAll(o.optJSONArray("favorites").strings())
            p.hidden.addAll(o.optJSONArray("hidden").strings())
            val ci = o.optJSONObject("customIcons")
            if (ci != null) {
                val it = ci.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    p.customIcons[k] = ci.getString(k)
                }
            }
            return p
        }
    }
}
