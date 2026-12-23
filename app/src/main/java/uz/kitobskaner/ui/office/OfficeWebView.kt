package uz.kitobskaner.ui.office

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/** WebView'ni tashqaridan boshqarish: qidirish, chop etish (PDF'ga saqlash). */
class WebController {
    var view: WebView? = null

    /** Sahifa to'liq yuklanganda chaqiriladi (ko'rinish rejimi, tahrirlashni qayta yoqish). */
    var onLoaded: (() -> Unit)? = null

    /** Varaqlash (sahifa ko'rsatkichi uchun). */
    var onScroll: (() -> Unit)? = null

    /** Hujjatdagi tashqi havola bosilganda. */
    var onLink: ((String) -> Unit)? = null

    /** JavaScript bajaradi; natija JSON qatori ko'rinishida (evaluateJavascript). */
    fun eval(js: String, cb: ((String?) -> Unit)? = null) {
        val v = view
        if (v == null) { cb?.invoke(null); return }
        v.evaluateJavascript(js) { cb?.invoke(it) }
    }

    fun find(q: String) {
        view?.findAllAsync(q)
    }

    fun next(forward: Boolean) {
        view?.findNext(forward)
    }

    fun clearFind() {
        view?.clearMatches()
    }

    /** Android chop etish oynasi — u yerdan "PDF sifatida saqlash" ham mumkin. Varaqlar ekrandagi A4 ko'rinishining o'zi. */
    fun print(context: Context, name: String, onDone: () -> Unit = {}) {
        val v = view ?: return
        val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        v.evaluateJavascript("(function(){try{return window.QV?QV.prep():''}catch(e){return ''}})()") { r ->
            v.postDelayed({
                val media = uz.kitobskaner.office.OfficeConvert.mediaOf(r)
                val inner = v.createPrintDocumentAdapter(name)
                val adapter = object : android.print.PrintDocumentAdapter() {
                    override fun onStart() = inner.onStart()
                    override fun onLayout(o: PrintAttributes?, n: PrintAttributes?, c: android.os.CancellationSignal?, cb: android.print.PrintDocumentAdapter.LayoutResultCallback?, e: android.os.Bundle?) = inner.onLayout(o, n, c, cb, e)
                    override fun onWrite(p: Array<out android.print.PageRange>?, d: android.os.ParcelFileDescriptor?, c: android.os.CancellationSignal?, cb: android.print.PrintDocumentAdapter.WriteResultCallback?) = inner.onWrite(p, d, c, cb)
                    override fun onFinish() {
                        inner.onFinish()
                        v.post { v.evaluateJavascript("try{if(window.QV)QV.unprep()}catch(e){}", null); onDone() }
                    }
                }
                pm.print(name, adapter, PrintAttributes.Builder().setMediaSize(media).apply { if (r != null && r.length > 6) setMinMargins(PrintAttributes.Margins.NO_MARGINS) }.build())
            }, 350)
        }
    }
}

/** Office hujjatining HTML ko'rinishi: kattalashtirish (chimdish), aylantirish, qidirish. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfficeWebView(htmlFile: File, controller: WebController, modifier: Modifier = Modifier, scripts: Boolean = true) {
    val key = remember(htmlFile) { htmlFile.absolutePath + htmlFile.lastModified() }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                // WRAP_CONTENT bo'lsa WebView sahifa balandligini 0 deb hisoblaydi (100vh = 0) — varaq qisqarib qoladi
                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                // JavaScript faqat o'zimiz yaratgan sahifalar uchun; begona HTML/EPUB — o'chirilgan
                settings.javaScriptEnabled = scripts
                settings.allowFileAccess = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.setSupportZoom(true)
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.blockNetworkLoads = true
                settings.textZoom = 100
                isFocusable = true
                isFocusableInTouchMode = true
                webViewClient = object : WebViewClient() {
                    // hujjat ichidagi havolalar tashqi brauzerda ochilmasin
                    override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                        val u = request?.url
                        if (u != null && u.scheme in setOf("http", "https", "mailto", "tel")) controller.onLink?.invoke(u.toString())
                        return true
                    }
                    override fun onPageFinished(view: WebView?, url: String?) { controller.onLoaded?.invoke() }
                }
                setOnScrollChangeListener { _, _, _, _, _ -> controller.onScroll?.invoke() }
                setBackgroundColor(android.graphics.Color.rgb(233, 235, 240))
                controller.view = this
                tag = key
                loadUrl("file://" + htmlFile.absolutePath)
            }
        },
        update = { wv ->
            controller.view = wv
            wv.settings.javaScriptEnabled = scripts
            if (wv.tag != key) {
                wv.tag = key
                wv.loadUrl("file://" + htmlFile.absolutePath)
            }
        },
        onRelease = { wv -> if (controller.view === wv) controller.view = null; wv.destroy() },
        modifier = modifier,
    )
}

/** Rasm ko'ruvchi uchun: kattalashtirishda aniq ko'rinishi uchun yuqoriroq o'lcham. */
fun encodeImageLarge(bytes: ByteArray, name: String): String? = encodeImageImpl(bytes, name, 3200, allowAll = true)

/** Hujjat ichidagi rasmni data: URI ga aylantiradi; katta rasmlarni kichraytiradi. */
fun encodeImage(bytes: ByteArray, name: String): String? = encodeImageImpl(bytes, name, 1600, allowAll = false)

private fun encodeImageImpl(bytes: ByteArray, name: String, maxSide: Int, allowAll: Boolean): String? {
    val lower = name.lowercase()
    if (!allowAll && (lower.endsWith(".emf") || lower.endsWith(".wmf") || lower.endsWith(".tif") || lower.endsWith(".tiff"))) return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    if (o.outWidth <= 0) return null
    val mime = o.outMimeType ?: "image/png"
    if (max(o.outWidth, o.outHeight) <= maxSide && bytes.size < 1_500_000 && mime in setOf("image/png", "image/jpeg", "image/gif", "image/webp")) {
        return "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
    var s = 1
    while (max(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
    val bos = ByteArrayOutputStream()
    val png = mime == "image/png" && bmp.hasAlpha()
    bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, bos)
    bmp.recycle()
    return "data:${if (png) "image/png" else "image/jpeg"};base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
}
