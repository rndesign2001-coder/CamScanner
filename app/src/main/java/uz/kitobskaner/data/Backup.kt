package uz.kitobskaner.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Zaxira: ilova ichidagi hujjatlar, imzolar, skanlar va sozlamalar bitta ZIP faylda. */
object Backup {
    private val dirs = listOf("exports", "signatures", "projects")

    /** Qaytaradi: yozilgan fayllar soni. */
    suspend fun write(context: Context, to: Uri): Int = withContext(Dispatchers.IO) {
        (context.contentResolver.openOutputStream(to, "wt") ?: throw java.io.IOException("open")).use { write(context.filesDir, App.instance.settingsStore.dump(), it) }
    }

    fun write(root: File, settings: String, os: java.io.OutputStream): Int {
        var n = 0
        ZipOutputStream(os.buffered()).use { z ->
            z.setLevel(1) // hujjat va rasmlar allaqachon siqilgan
            z.putNextEntry(ZipEntry("settings.json")); z.write(settings.toByteArray()); z.closeEntry()
            for (d in dirs) File(root, d).walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { f ->
                z.putNextEntry(ZipEntry(f.relativeTo(root).invariantSeparatorsPath).apply { time = f.lastModified() })
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry(); n++
            }
        }
        return n
    }

    suspend fun read(context: Context, from: Uri): Int = withContext(Dispatchers.IO) {
        val app = App.instance
        val n = (context.contentResolver.openInputStream(from) ?: throw java.io.IOException("open")).use { read(context.filesDir, it) { s -> app.settingsStore.restore(s) } }
        app.repository.reload()
        app.signatures.refresh()
        app.exporter.refreshFiles()
        n
    }

    /** Mavjud fayllar ustidan yozilmaydi: hujjat boshqa nom oladi, bir xil fayl esa o'tkazib yuboriladi. */
    fun read(root: File, input: java.io.InputStream, onSettings: (String) -> Unit): Int {
        var n = 0
        var known = false
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                if (e.name == "settings.json") { known = true; onSettings(z.readBytes().toString(Charsets.UTF_8)); continue }
                val top = e.name.substringBefore('/')
                val f = File(root, e.name)
                // arxivdagi yo'l ilova papkasidan tashqariga chiqmasligi shart
                if (top !in dirs || !f.canonicalPath.startsWith(File(root, top).canonicalPath + File.separator)) continue
                known = true
                f.parentFile?.mkdirs()
                val tmp = File(root, "restore.tmp")
                tmp.outputStream().use { z.copyTo(it) }
                var dst = f
                if (f.exists()) {
                    if (top != "exports" || f.length() == tmp.length() && f.readBytes().contentEquals(tmp.readBytes())) { tmp.delete(); continue }
                    var i = 2
                    while (dst.exists()) { dst = File(f.parentFile, "${f.nameWithoutExtension} ($i).${f.extension}"); i++ }
                }
                if (!tmp.renameTo(dst)) { tmp.copyTo(dst, true); tmp.delete() }
                if (e.time > 0) dst.setLastModified(e.time)
                n++
            }
        }
        require(known) { "format" }
        return n
    }
}
