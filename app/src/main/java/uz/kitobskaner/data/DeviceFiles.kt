package uz.kitobskaner.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import uz.kitobskaner.R
import java.io.File
import java.io.InputStream

/** Telefon xotirasidagi hujjatlar: ruxsat, asosiy papkalar, turlar bo'yicha ro'yxat va qidiruv. */
object DeviceFiles {
    enum class Kind(val title: Int, val ext: Set<String>) {
        WORD(R.string.cat_word, setOf("doc", "docx", "docm", "dotx", "rtf", "odt")),
        EXCEL(R.string.cat_excel, setOf("xls", "xlsx", "xlsm", "xltx", "csv", "ods")),
        SLIDES(R.string.cat_ppt, setOf("ppt", "pptx", "pptm", "ppsx", "pps", "odp")),
        PDF(R.string.cat_pdf, setOf("pdf")),
        TEXT(R.string.cat_text, setOf("txt", "epub", "html", "htm", "md", "xml", "json", "log")),
    }

    class Place(val title: Int, val dir: File)

    /** Telefon xotirasiga umumiy ruxsat so'rash mumkinmi: Play Market nusxasi Android 11+ da faqat tanlangan papkalar bilan ishlaydi. */
    val canAsk: Boolean get() = Build.VERSION.SDK_INT < 30 || !uz.kitobskaner.BuildConfig.PLAY

    /** Android 11+: "Barcha fayllarga kirish"; undan oldin oddiy xotira ruxsati. */
    fun hasAccess(c: Context): Boolean =
        if (!canAsk) false
        else if (Build.VERSION.SDK_INT >= 30) try { Environment.isExternalStorageManager() } catch (_: Exception) { false }
        else ContextCompat.checkSelfPermission(c, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Android 11+ uchun tizim sozlamalari oynasi (birinchisi ishlamasa, umumiy ro'yxat). */
    fun accessIntents(c: Context): List<Intent> = if (Build.VERSION.SDK_INT < 30) emptyList() else listOf(
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + c.packageName)),
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName)),
    )

    @Suppress("DEPRECATION")
    val internal: File get() = Environment.getExternalStorageDirectory()

    fun places(c: Context): List<Place> {
        val r = internal
        val out = ArrayList<Place>()
        fun add(title: Int, vararg p: String) { p.map { File(r, it) }.firstOrNull { it.isDirectory }?.let { out += Place(title, it) } }
        add(R.string.place_downloads, "Download", "Downloads")
        add(R.string.place_documents, "Documents")
        add(R.string.place_telegram, "Android/media/org.telegram.messenger/Telegram/Telegram Documents", "Telegram/Telegram Documents", "Download/Telegram")
        add(R.string.place_whatsapp, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents", "WhatsApp/Media/WhatsApp Documents")
        out += Place(R.string.place_internal, r)
        // SD karta va USB: .../<xotira>/Android/data/<paket>/files yo'lidan ildiz olinadi
        try {
            c.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { f ->
                val root = File(f.absolutePath.substringBefore("/Android/"))
                if (root.canRead()) out += Place(R.string.place_sd, root)
            }
        } catch (_: Exception) {
        }
        return out
    }

    /** Telefondagi barcha hujjatlar (media bazasi + tez-tez ishlatiladigan papkalarni bevosita ko'rish). */
    fun documents(c: Context): List<File> {
        val ext = Kind.entries.flatMap { it.ext }.toSet() - setOf("xml", "json", "log", "html", "htm", "md")
        val found = LinkedHashMap<String, File>()
        fun add(f: File) {
            if (f.extension.lowercase() in ext && !f.path.contains("/.")) found.putIfAbsent(f.path, f)
        }
        try {
            @Suppress("DEPRECATION") val data = MediaStore.Files.FileColumns.DATA
            val sel = ext.joinToString(" OR ") { "$data LIKE ?" }
            c.contentResolver.query(MediaStore.Files.getContentUri("external"), arrayOf(data), sel, ext.map { "%.$it" }.toTypedArray(), null)?.use { q ->
                while (q.moveToNext()) q.getString(0)?.let { add(File(it)) }
            }
        } catch (_: Exception) {
        }
        for (p in places(c)) {
            val depth = if (p.title == R.string.place_internal || p.title == R.string.place_sd) 2 else 5
            try {
                p.dir.walkTopDown().maxDepth(depth).onEnter { !it.name.startsWith(".") && it.name != "Android" || it == p.dir }.filter { it.isFile }.take(20000).forEach { add(it) }
            } catch (_: Exception) {
            }
        }
        return found.values.filter { it.isFile && it.length() > 0 }.sortedByDescending { it.lastModified() }
    }

    /** Papka ichidan (ichma-ich) nomi bo'yicha qidirish. */
    fun search(dir: File, q: String, max: Int = 300): List<File> = try {
        dir.walkTopDown().maxDepth(10).onEnter { !it.name.startsWith(".") }.filter { it != dir && !it.name.startsWith(".") && it.name.contains(q, true) }.take(max).toList()
    } catch (_: Exception) {
        emptyList()
    }

    /** Oddiy yoki "virtual" (Google Docs kabi, faqat eksport qilinadigan) faylni o'qish uchun ochadi. */
    fun open(c: Context, uri: Uri): InputStream? {
        val cr = c.contentResolver
        return try {
            cr.openInputStream(uri)
        } catch (e: Exception) {
            val types = try { cr.getStreamTypes(uri, "*/*")?.toList() } catch (_: Exception) { null } ?: throw e
            val t = types.firstOrNull { it.contains("openxmlformats") } ?: types.firstOrNull { it == "application/pdf" } ?: types.firstOrNull() ?: throw e
            cr.openTypedAssetFileDescriptor(uri, t, null)?.createInputStream() ?: throw e
        }
    }
}
