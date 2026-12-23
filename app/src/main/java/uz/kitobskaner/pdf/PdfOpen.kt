package uz.kitobskaner.pdf

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.kitobskaner.data.DeviceFiles
import java.io.File

/** PDF'ni ko'rishga tayyorlaydi: bulut fayllari, parolli va biroz buzilgan fayllar ham ochiladi. */
object PdfOpen {
    sealed interface Result
    class Ready(val uri: Uri) : Result
    class Password(val wrong: Boolean) : Result
    class Failed(val error: Throwable) : Result

    private fun probe(fd: ParcelFileDescriptor?) {
        fd ?: throw java.io.IOException("fd")
        try {
            PdfRenderer(fd).use { require(it.pageCount > 0) }
        } catch (e: Throwable) {
            try { fd.close() } catch (_: Exception) {}
            throw e
        }
    }

    private fun safe(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").ifBlank { "hujjat" }.take(100).let { if (it.endsWith(".pdf", true)) it else "$it.pdf" }

    suspend fun prepare(context: Context, uri: Uri, name: String, password: String?): Result = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "pdfview")
        try {
            if (password == null) {
                try {
                    probe(context.contentResolver.openFileDescriptor(uri, "r"))
                    return@withContext Ready(uri)
                } catch (e: SecurityException) {
                    // ruxsat yo'qligi emas, parol: faylning o'zi o'qiladimi — tekshiramiz
                    DeviceFiles.open(context, uri)?.use { it.read() } ?: throw e
                    return@withContext Password(false)
                } catch (_: Exception) {
                    // ketma-ket oqim (bulut) yoki nuqsonli fayl — nusxasi orqali davom etamiz
                }
            }
            // kesh cheksiz o'smasin
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 6 * 3600_000L }?.forEach { it.deleteRecursively() }
            val work = File(dir, java.lang.Long.toHexString(System.nanoTime())).apply { mkdirs() }
            val copy = File(work, safe(name))
            (DeviceFiles.open(context, uri) ?: throw java.io.IOException("open")).use { i -> copy.outputStream().use { i.copyTo(it) } }
            if (password == null) try {
                probe(ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY))
                return@withContext Ready(Uri.fromFile(copy))
            } catch (e: SecurityException) {
                copy.delete()
                return@withContext Password(false)
            } catch (_: Exception) {
            }
            // parolni olib tashlash yoki tuzilmani tiklab qayta yozish (faqat vaqtinchalik nusxada)
            PDFBoxResourceLoader.init(context.applicationContext)
            val out = File(work, "o_" + safe(name))
            PDDocument.load(copy, password ?: "", MemoryUsageSetting.setupMixed(64L * 1024 * 1024).setTempDir(context.cacheDir)).use { d ->
                d.isAllSecurityToBeRemoved = true
                d.save(out)
            }
            copy.delete()
            val fin = File(work, safe(name))
            if (!out.renameTo(fin)) out.copyTo(fin, true)
            probe(ParcelFileDescriptor.open(fin, ParcelFileDescriptor.MODE_READ_ONLY))
            Ready(Uri.fromFile(fin))
        } catch (e: InvalidPasswordException) {
            Password(password != null)
        } catch (e: Throwable) {
            Failed(e)
        }
    }
}
