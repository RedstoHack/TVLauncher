package tv.launcher.priv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File

enum class Kind(val title: String, val mime: String, val exts: Set<String>) {
    IMAGE("Картинка", "image/*", setOf("jpg", "jpeg", "png", "webp", "bmp")),
    GIF("GIF-анимация", "image/gif", setOf("gif")),
    VIDEO("Видео", "video/*", setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v", "ts")),
    AUDIO("Звук", "audio/*", setOf("mp3", "m4a", "aac", "ogg", "wav", "flac", "opus"))
}

/** Результат выбора: файл на диске либо адрес из системного выбора. */
class Picked(val ext: String, val file: File?, val uri: Uri?)

/**
 * Выбор файла. Основной способ — встроенный простой файловый менеджер (сторонние приложения не нужны).
 * Дополнительно в нём есть строка «Системный выбор файлов…».
 */
object FilePicker {
    const val REQ_PICK = 4711
    const val REQ_PERM = 4712
    private var pending: ((Picked) -> Unit)? = null
    private var pendingKind: Kind = Kind.IMAGE

    fun pick(host: HomeActivity, kind: Kind, cb: (Picked) -> Unit) {
        pending = cb
        pendingKind = kind
        host.showFileBrowser(kind)
    }

    /** Системный выбор документов (если на устройстве он есть). */
    fun pickSystem(host: HomeActivity, kind: Kind) {
        pendingKind = kind
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = kind.mime
            host.startActivityForResult(i, REQ_PICK)
        } catch (e: Exception) {
            Toast.makeText(host, tr("Недоступно"), Toast.LENGTH_SHORT).show()
        }
    }

    fun onResult(host: HomeActivity, code: Int, ok: Boolean, data: Intent?) {
        if (code != REQ_PICK) return
        val cb = pending
        val uri = data?.data
        if (ok && uri != null && cb != null) {
            var ext = uriExt(host, uri)
            if (ext.isEmpty()) ext = pendingKind.exts.first()
            host.closeFileBrowser()
            cb(Picked(ext, null, uri))
        }
    }

    private fun uriExt(host: HomeActivity, uri: Uri): String {
        var name: String? = null
        try {
            val c = host.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            c?.use { if (it.moveToFirst()) name = it.getString(0) }
        } catch (e: Exception) { }
        val n = name ?: uri.lastPathSegment ?: ""
        val dot = n.lastIndexOf('.')
        return if (dot >= 0) n.substring(dot + 1).lowercase() else ""
    }

    private fun permFor(kind: Kind): String {
        if (Build.VERSION.SDK_INT >= 33) {
            return when (kind) {
                Kind.VIDEO -> Manifest.permission.READ_MEDIA_VIDEO
                Kind.AUDIO -> Manifest.permission.READ_MEDIA_AUDIO
                else -> Manifest.permission.READ_MEDIA_IMAGES
            }
        }
        return Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun hasStorageAccess(host: HomeActivity, kind: Kind): Boolean {
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) return true
        return ContextCompat.checkSelfPermission(host, permFor(kind)) == PackageManager.PERMISSION_GRANTED
    }

    /** Обычный запрос разрешения на чтение файлов нужного типа. */
    fun requestMediaAccess(host: HomeActivity, kind: Kind) {
        ActivityCompat.requestPermissions(host, arrayOf(permFor(kind)), REQ_PERM)
    }

    /** Полный доступ ко всем файлам (Android 11+), если устройство даёт такой экран настроек. */
    fun requestFullAccess(host: HomeActivity) {
        if (Build.VERSION.SDK_INT < 30) { requestMediaAccess(host, pendingKind); return }
        try {
            val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            i.data = Uri.parse("package:" + host.packageName)
            host.startActivity(i)
        } catch (e: Exception) {
            try {
                host.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (e2: Exception) {
                Toast.makeText(host, tr("Выдайте доступ к файлам в настройках приложения"), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun deliver(f: File, ext: String) {
        pending?.invoke(Picked(ext, f, null))
    }
}

/** Очень простой файловый менеджер: диски, папки, файлы нужного типа. */
object FileBrowser {
    private const val MAX_ITEMS = 500

    fun roots(): List<File> {
        val out = ArrayList<File>()
        val ext = Environment.getExternalStorageDirectory()
        if (ext != null && ext.exists()) out.add(ext)
        try {
            val st = File("/storage")
            st.listFiles()?.forEach {
                if (it.isDirectory && it.name != "emulated" && it.name != "self" && it.canRead()) out.add(it)
            }
        } catch (e: Exception) { }
        return out
    }

    private fun folderRow(host: HomeActivity, title: String, sub: String?, onClick: () -> Unit): PanelRow {
        val row = PanelRow(host)
        row.set(title, sub)
        row.setLeadingView(Ui.icon(host, R.drawable.ic_folder, 24, Ui.TEXT_DIM), 36)
        row.click(onClick)
        return row
    }

    fun build(host: HomeActivity, kind: Kind, dir: File?, panel: SidePanel): Page {
        val title = if (dir == null) "Выберите файл" else dir.name.ifEmpty { dir.absolutePath }
        val page = Page(host, title)

        if (!FilePicker.hasStorageAccess(host, kind)) {
            page.add(PanelRow(host).set("Нет доступа к файлам", "Нажмите, чтобы выдать доступ, затем вернитесь сюда").click {
                FilePicker.requestMediaAccess(host, kind)
            })
            if (Build.VERSION.SDK_INT >= 30) {
                page.add(PanelRow(host).set("Полный доступ к файлам").click { FilePicker.requestFullAccess(host) })
            }
            page.add(PanelRow(host).set("Системный выбор файлов…", "Если выдача доступа не открывается — используйте системный выбор").click {
                FilePicker.pickSystem(host, kind)
            })
            page.add(PanelRow(host).set("Обновить").click { panel.replaceCurrent(build(host, kind, dir, panel)) })
            // после возвращения из настроек страница обновится сама
            page.onRefresh = { panel.replaceCurrent(build(host, kind, dir, panel)) }
            return page
        }

        if (dir == null) {
            val ext = Environment.getExternalStorageDirectory()
            for (r in roots()) {
                val label = if (r == ext) tr("Память устройства") else tr("Накопитель") + " " + r.name
                page.add(folderRow(host, label, r.absolutePath) { panel.push(build(host, kind, r, panel)) })
            }
            for (n in listOf("Download", "Movies", "Pictures", "Music", "DCIM")) {
                val d = File(ext, n)
                if (d.isDirectory) page.add(folderRow(host, n, d.absolutePath) { panel.push(build(host, kind, d, panel)) })
            }
            page.add(PanelRow(host).set("Системный выбор файлов…").click { FilePicker.pickSystem(host, kind) })
            return page
        }

        val files = try { dir.listFiles() } catch (e: Exception) { null }
        if (files == null) {
            page.add(PanelRow(host).set("Папка недоступна"))
            return page
        }
        val dirs = files.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
        val matched = files.filter { it.isFile && kind.exts.contains(it.extension.lowercase()) }
            .sortedBy { it.name.lowercase() }
        var shown = 0
        for (d in dirs) {
            if (shown++ >= MAX_ITEMS) break
            page.add(folderRow(host, d.name, null) { panel.push(build(host, kind, d, panel)) })
        }
        for (f in matched) {
            if (shown++ >= MAX_ITEMS) break
            val mb = f.length() / (1024 * 1024)
            val row = PanelRow(host)
            row.set(f.name, null, "$mb " + tr("МБ"))
            row.setLeadingView(Ui.icon(host, R.drawable.ic_file, 24, Ui.ACCENT), 36)
            row.click {
                host.closeFileBrowser()
                FilePicker.deliver(f, f.extension.lowercase())
            }
            page.add(row)
        }
        if (dirs.isEmpty() && matched.isEmpty()) page.add(PanelRow(host).set("Нет подходящих файлов"))
        else if (shown > MAX_ITEMS) page.add(PanelRow(host).set("Показаны первые 500 элементов"))
        return page
    }
}
