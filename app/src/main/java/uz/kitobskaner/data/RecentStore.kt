package uz.kitobskaner.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Oxirgi ochilgan hujjatlar, sevimlilar va qo'shilgan papkalar (SAF ruxsatlari bilan). */
@Serializable
data class RecentDoc(val uri: String, val name: String, val time: Long, val size: Long = -1, val fav: Boolean = false)

@Serializable
data class SavedFolder(val uri: String, val name: String)

@Serializable
private data class RecentData(val recent: List<RecentDoc> = emptyList(), val folders: List<SavedFolder> = emptyList())

class RecentStore(private val context: Context) {
    private val file = java.io.File(context.filesDir, "recent.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val _recent = MutableStateFlow<List<RecentDoc>>(emptyList())
    val recent: StateFlow<List<RecentDoc>> = _recent.asStateFlow()
    private val _folders = MutableStateFlow<List<SavedFolder>>(emptyList())
    val folders: StateFlow<List<SavedFolder>> = _folders.asStateFlow()

    init {
        try {
            if (file.exists()) json.decodeFromString<RecentData>(file.readText()).let { _recent.value = it.recent; _folders.value = it.folders }
        } catch (_: Exception) {
        }
    }

    private fun persist() {
        try {
            val tmp = java.io.File(file.parentFile, "recent.tmp")
            tmp.writeText(json.encodeToString(RecentData(_recent.value, _folders.value)))
            if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
        } catch (_: Exception) {
        }
    }

    /** Vaqtinchalik ruxsat bilan ochilgan fayllar (Telegram va h.k.) nusxasi: asl URI → ilova ichidagi fayl. */
    private val aliases = HashMap<String, java.io.File>()
    private val inbox get() = java.io.File(context.filesDir, "inbox")

    /** URI uchun doimiy ruxsat olishga urinadi; muvaffaqiyatli bo'lsa (yoki allaqachon bo'lsa) true. */
    private fun persist(uri: Uri): Boolean {
        if (uri.scheme != "content") return true
        if (uri.authority == context.packageName + ".files") return true
        val cr = context.contentResolver
        try {
            cr.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            return true
        } catch (_: Exception) {
        }
        try {
            cr.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return true
        } catch (_: Exception) {
        }
        // qo'shilgan papka (SAF daraxti) ichidagi fayl: ruxsat papkaning o'ziga berilgan
        return try {
            cr.persistedUriPermissions.any { p ->
                p.isReadPermission && (p.uri == uri ||
                    (p.uri.authority == uri.authority && (p.uri.encodedPath ?: "\u0000").let { tp -> uri.encodedPath?.startsWith("$tp/") == true }))
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun safeFileName(name: String, ext: String?): String {
        var n = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifEmpty { "hujjat" }.take(120)
        if (ext != null && !n.contains('.')) n = "$n.$ext"
        return n
    }

    /**
     * Ochilgan hujjatni ro'yxatga qo'shadi. Agar manba keyin qayta ochib bo'lmaydigan bo'lsa
     * (doimiy ruxsat berilmagan — masalan Telegram, pochta, brauzer yuklamalari), fayl ilova
     * xotirasiga nusxalanadi va ro'yxatga shu nusxa yoziladi. Qaytaradi: ro'yxatdagi URI.
     */
    fun opened(uri: Uri, name: String, size: Long, bytes: ByteArray? = null, ext: String? = null): Uri {
        val key0 = uri.toString()
        var stored = uri
        if (!persist(uri)) {
            val copy = try { localCopy(uri, name, bytes, ext) } catch (_: Throwable) { null }
            if (copy != null) {
                synchronized(this) { aliases[key0] = copy }
                stored = Uri.fromFile(copy)
            }
        }
        record(stored, name, if (size > 0) size else (if (stored.scheme == "file") java.io.File(stored.path!!).length() else size), key0)
        return stored
    }

    private fun localCopy(uri: Uri, name: String, bytes: ByteArray?, ext: String?): java.io.File? {
        val md = java.security.MessageDigest.getInstance("SHA-1")
        val tmp = java.io.File(inbox, ".tmp_${System.nanoTime()}")
        inbox.mkdirs()
        try {
            if (bytes != null) { md.update(bytes); tmp.writeBytes(bytes) }
            else {
                val ins = context.contentResolver.openInputStream(uri) ?: return null
                ins.use { i ->
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = i.read(buf); if (n < 0) break
                            md.update(buf, 0, n); o.write(buf, 0, n); total += n
                            if (total > 400L * 1024 * 1024) return null
                        }
                    }
                }
            }
            val hash = md.digest().joinToString("") { "%02x".format(it) }.take(16)
            val dir = java.io.File(inbox, hash).apply { mkdirs() }
            val target = java.io.File(dir, safeFileName(name, ext))
            // shu mazmun allaqachon saqlangan bo'lsa — o'sha nusxa (tahrirlangan bo'lishi mumkin) qoladi
            val existing = dir.listFiles()?.firstOrNull { it.isFile }
            if (existing != null) return existing
            if (!tmp.renameTo(target)) { tmp.copyTo(target, true) }
            return target
        } finally {
            tmp.delete()
        }
    }

    /** Asl URI uchun ilova ichidagi nusxa (agar yaratilgan bo'lsa). */
    @Synchronized
    fun localCopyOf(uri: Uri): java.io.File? = aliases[uri.toString()]?.takeIf { it.exists() }

    /** Tahrirdan so'ng ilova ichidagi nusxani ham yangilaydi — ro'yxatdan qayta ochilganda o'zgarishlar ko'rinadi. */
    fun syncCopy(uri: Uri, bytes: ByteArray) {
        val f = localCopyOf(uri) ?: return
        try {
            val tmp = java.io.File(f.parentFile, ".w_${System.nanoTime()}")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) { f.writeBytes(bytes); tmp.delete() }
            record(Uri.fromFile(f), _recent.value.firstOrNull { it.uri == Uri.fromFile(f).toString() }?.name ?: f.name, f.length(), null)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun record(stored: Uri, name: String, size: Long, original: String?) {
        val key = stored.toString()
        val old = _recent.value.firstOrNull { it.uri == key || it.uri == original }
        _recent.value = (listOf(RecentDoc(key, name, System.currentTimeMillis(), size, old?.fav ?: false)) +
            _recent.value.filter { it.uri != key && it.uri != original }).take(200)
        persist()
    }

    /** Ro'yxatdagi yozuvni hozir ochib bo'ladimi (fayl o'chirilgan yoki ruxsat tugagan emasmi). */
    fun readable(uri: Uri): Boolean = try {
        if (uri.scheme == "file") java.io.File(uri.path ?: "").canRead()
        else context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun toggleFav(uri: String) {
        _recent.value = _recent.value.map { if (it.uri == uri) it.copy(fav = !it.fav) else it }
        persist()
    }

    @Synchronized
    fun setFav(uri: Uri, name: String, fav: Boolean) {
        val key = uri.toString()
        _recent.value = if (_recent.value.any { it.uri == key }) _recent.value.map { if (it.uri == key) it.copy(fav = fav) else it }
        else _recent.value + RecentDoc(key, name, 0L, -1, fav)
        persist()
    }

    fun isFav(uri: Uri) = _recent.value.any { it.uri == uri.toString() && it.fav }

    @Synchronized
    fun remove(uri: String) {
        _recent.value = _recent.value.filter { it.uri != uri }
        persist()
        // ilova ichidagi (inbox) nusxa bo'lsa — uni ham o'chiramiz
        try {
            val u = Uri.parse(uri)
            if (u.scheme == "file") java.io.File(u.path ?: "").let { f ->
                if (f.canonicalPath.startsWith(inbox.canonicalPath + java.io.File.separator)) { f.delete(); f.parentFile?.delete() }
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun renamed(old: String, new: String, name: String) {
        _recent.value = _recent.value.map { if (it.uri == old) it.copy(uri = new, name = name) else it }
        persist()
    }

    @Synchronized
    fun addFolder(uri: Uri, name: String) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: Exception) {
        }
        _folders.value = (_folders.value.filter { it.uri != uri.toString() } + SavedFolder(uri.toString(), name))
        persist()
    }

    /** Ochilgan fayllar tarixini tozalaydi; sevimlilar qoladi. Boshqa ilovadan ochilgan fayllarning ichki nusxasi ham o'chadi (telefondagi fayllar emas). */
    @Synchronized
    fun clearHistory() {
        _recent.value.filter { !it.fav }.forEach { remove(it.uri) }
        _recent.value = _recent.value.map { it.copy(time = 0) }
        persist()
    }

    @Synchronized
    fun removeFolder(uri: String) {
        try { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
        _folders.value = _folders.value.filter { it.uri != uri }
        persist()
    }
}
