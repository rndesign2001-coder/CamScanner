package uz.kitobskaner.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.kitobskaner.data.DeviceFiles
import uz.kitobskaner.office.Fmt
import uz.kitobskaner.office.FormatSniffer
import uz.kitobskaner.office.OfficeConvert
import java.io.File

/** Istalgan hujjatdan (PDF, Word, Excel, PowerPoint, rasm, matn) ishlash uchun PDF: imzo va suv belgisi shu PDF'ga qo'yiladi. */
object PdfSource {
    class PasswordException : Exception()

    /** Vaqtinchalik PDF joyi — nomi asl hujjatniki bo'lib qoladi. */
    fun temp(context: Context, base: String): File {
        val root = File(context.cacheDir, "topdf")
        root.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 6 * 3600_000L }?.forEach { it.deleteRecursively() }
        val safe = base.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").ifBlank { "hujjat" }.take(100)
        return File(File(root, java.lang.Long.toHexString(System.nanoTime())).apply { mkdirs() }, "$safe.pdf")
    }

    /** Asosiy oqimdan chaqiriladi (Word/Excel'ni PDF qilish WebView orqali). */
    suspend fun of(context: Context, uri: Uri): Uri {
        val name = PdfTools.displayName(context, uri)
        val bytes = withContext(Dispatchers.IO) { DeviceFiles.open(context, uri)?.use { it.readBytes() } } ?: throw java.io.IOException("open")
        return when (val fmt = withContext(Dispatchers.Default) { FormatSniffer.detect(bytes, fileName(context, uri) ?: name, context.contentResolver.getType(uri)) }) {
            Fmt.PDF -> when (val r = PdfOpen.prepare(context, uri, name, null)) {
                is PdfOpen.Ready -> r.uri
                is PdfOpen.Password -> throw PasswordException()
                is PdfOpen.Failed -> throw r.error
            }
            Fmt.IMAGE -> temp(context, name).let { out ->
                ImagesToPdf.write(context, listOf(ImagesToPdf.Item(uri, 0)), ImagesToPdf.Size.A4, ImagesToPdf.Orient.AUTO, 0f, ImagesToPdf.Quality.HIGH, out)
                Uri.fromFile(out)
            }
            else -> {
                if (!OfficeConvert.pdfSources(fmt)) throw IllegalArgumentException(fmt.name)
                fromBytes(context, bytes, fmt, name)
            }
        }
    }

    suspend fun fromBytes(context: Context, bytes: ByteArray, fmt: Fmt, name: String): Uri {
        val out = temp(context, name)
        if (!OfficeConvert.toPdf(context, bytes, fmt, name, out)) throw java.io.IOException("pdf")
        return Uri.fromFile(out)
    }

    private fun fileName(context: Context, uri: Uri): String? = if (uri.scheme == "file") uri.lastPathSegment else try {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: Exception) { null }

    /** Birinchi sahifa rasmi (ko'rinish uchun). */
    suspend fun firstPage(context: Context, uri: Uri, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                PdfRenderer(fd).use { r ->
                    r.openPage(0).use { p ->
                        Bitmap.createBitmap(width, (width.toFloat() * p.height / p.width).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            }
        } catch (_: Exception) { null }
    }
}
