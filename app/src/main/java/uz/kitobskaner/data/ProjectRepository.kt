package uz.kitobskaner.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import uz.kitobskaner.image.ImageUtils
import uz.kitobskaner.image.PageAdjust
import uz.kitobskaner.image.SpreadSplitter
import kotlin.math.max
import kotlin.math.min
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class ProjectRepository(private val context: Context, private val settings: SettingsStore) {

    private val root = File(context.filesDir, "projects").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    /** OCR natijasi o'zgarganda oshadi (UI matnni qayta o'qishi uchun). */
    private val _ocrRevision = MutableStateFlow(0L)
    val ocrRevision: StateFlow<Long> = _ocrRevision.asStateFlow()

    private var loaded = false

    /** Zaxira tiklangandan keyin ro'yxatni diskdan qayta o'qish. */
    suspend fun reload() { mutex.withLock { loaded = false }; ensureLoaded() }

    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loaded) return@withLock
            val list = root.listFiles()?.mapNotNull { dir ->
                val f = File(dir, "project.json")
                if (!f.exists()) null else try {
                    json.decodeFromString(Project.serializer(), f.readText())
                } catch (e: Exception) {
                    null
                }
            } ?: emptyList()
            _projects.value = list.sortedByDescending { it.updatedAt }
            loaded = true
        }
    }

    fun projectFlow(id: String): Flow<Project?> = projects.map { list -> list.find { it.id == id } }
    fun get(id: String): Project? = _projects.value.find { it.id == id }

    fun projectDir(id: String) = File(root, id)
    /** Sahifaning ASL surati (hech qachon o'zgarmaydi). Ko'rsatish uchun — [render], OCR uchun — [baseFile]. */
    fun pageFile(projectId: String, pageId: String) = File(projectDir(projectId), "pages/$pageId.jpg")
    fun thumbFile(projectId: String, pageId: String) = File(projectDir(projectId), "thumbs/$pageId.jpg")
    fun ocrFile(projectId: String, pageId: String) = File(projectDir(projectId), "ocr/$pageId.json")
    fun imagesDir(projectId: String) = File(projectDir(projectId), "images")

    private fun save(p: Project) {
        val dir = projectDir(p.id).apply { mkdirs() }
        val tmp = File(dir, "project.json.tmp")
        tmp.writeText(json.encodeToString(Project.serializer(), p))
        val target = File(dir, "project.json")
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    private suspend fun mutate(id: String, block: (Project) -> Project): Project? = mutex.withLock {
        val cur = _projects.value.find { it.id == id } ?: return@withLock null
        val next = block(cur).copy(updatedAt = System.currentTimeMillis())
        withContext(Dispatchers.IO) { save(next) }
        _projects.value = (_projects.value.filter { it.id != id } + next).sortedByDescending { it.updatedAt }
        next
    }

    /**
     * Rasmlardan yangi loyiha.
     * @param splitSpreads har bir surat kitob yoyilmasi — ikki sahifaga ajratiladi
     * @return yangi loyiha yoki null — birorta ham rasm o'qilmasa
     */
    suspend fun createProject(
        uris: List<Uri>,
        splitSpreads: Boolean = false,
        titlePrefix: String = "Kitob",
        crop: Boolean = settings.value.autoCrop,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): Project? = createFrom(titlePrefix) { id -> importPages(id, uris, splitSpreads, crop, onProgress) }

    /** PDF fayldan loyiha (har bir sahifa rasm sifatida — keyin OCR qilinadi). */
    suspend fun createFromPdf(uri: Uri, title: String, onProgress: (Int, Int) -> Unit = { _, _ -> }): Project? =
        createFrom(title, exactTitle = true) { id -> importPdfPages(id, uri, onProgress) }

    private suspend fun createFrom(title: String, exactTitle: Boolean = false, pagesOf: suspend (String) -> List<PageInfo>): Project? {
        ensureLoaded()
        val now = System.currentTimeMillis()
        val name = if (exactTitle) title else title + " " + SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(now))
        val p = Project(
            id = UUID.randomUUID().toString().take(12),
            title = name,
            createdAt = now,
            updatedAt = now,
            language = settings.value.defaultLanguage,
        )
        val pages = pagesOf(p.id)
        if (pages.isEmpty()) {
            withContext(Dispatchers.IO) { projectDir(p.id).deleteRecursively() }
            return null
        }
        val full = p.copy(pages = pages)
        mutex.withLock {
            withContext(Dispatchers.IO) { save(full) }
            _projects.value = (listOf(full) + _projects.value).sortedByDescending { it.updatedAt }
        }
        return full
    }

    /** @return qo'shilgan sahifalar soni */
    suspend fun addPages(
        id: String,
        uris: List<Uri>,
        splitSpreads: Boolean = false,
        crop: Boolean = settings.value.autoCrop,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): Int {
        val pages = importPages(id, uris, splitSpreads, crop, onProgress)
        if (pages.isNotEmpty()) mutate(id) { it.copy(pages = it.pages + pages) }
        return pages.size
    }

    /** Asl suratni saqlaydi, retsept bo'yicha kichik ko'rinishini chizadi. */
    private fun savePage(projectId: String, bmp: Bitmap, crop: Boolean, filter: ImageFilter, upright: Boolean): PageInfo {
        val pageId = UUID.randomUUID().toString().take(12)
        ImageUtils.saveJpeg(bmp, pageFile(projectId, pageId), 93)
        val page = PageInfo(pageId, quad = if (crop) PageAdjust.document(bmp)?.toList() else null, filter = filter, upright = upright)
        writeThumb(projectId, page, bmp)
        return page
    }

    /** Bitmapni saqlaydi; kerak bo'lsa yoyilmani ikki sahifaga ajratadi. */
    private fun saveMaybeSplit(projectId: String, bmp: Bitmap, split: Boolean, crop: Boolean, filter: ImageFilter, upright: Boolean): List<PageInfo> {
        if (!split) return listOf(savePage(projectId, bmp, crop, filter, upright))
        // avval butun yoyilma stoldan kesib olinadi (ikki bet ham sig'gani aniq bo'lsa), keyin o'rtasidan bo'linadi
        val cut = if (crop) PageAdjust.document(bmp)?.let { PageAdjust.warp(bmp, it) } else null
        val flat = if (cut != null && SpreadSplitter.looksLikeSpread(cut)) cut else bmp
        val (l, r) = SpreadSplitter.split(flat)
        val out = listOf(l, r).map { savePage(projectId, it, false, filter, upright) }
        l.recycle(); r.recycle()
        if (cut != null && cut !== bmp) cut.recycle()
        return out
    }

    private suspend fun importPages(
        projectId: String,
        uris: List<Uri>,
        split: Boolean,
        crop: Boolean,
        onProgress: (Int, Int) -> Unit,
    ): List<PageInfo> = parallel(uris, onProgress) { uri ->
        val sides = if (split) intArrayOf(MAX_SPREAD_SIDE, 3000) else intArrayOf(MAX_PAGE_SIDE, 2200)
        for (side in sides) try {
            val bmp = ImageUtils.decodeUri(context, uri, side) ?: return@parallel emptyList()
            val pages = saveMaybeSplit(projectId, bmp, split, crop, settings.value.imageFilter, !settings.value.autoRotate)
            if (!bmp.isRecycled) bmp.recycle()
            return@parallel pages
        } catch (e: OutOfMemoryError) {
            System.gc() // kichikroq o'lchamda qayta urinamiz
        } catch (e: Exception) {
            break // o'qib bo'lmaydigan rasm o'tkazib yuboriladi
        }
        emptyList()
    }.flatten()

    /** Ro'yxatni xotiraga qarab 1–3 oqimda ishlaydi, natija tartibi saqlanadi. */
    private suspend fun <A, R> parallel(items: List<A>, onProgress: (Int, Int) -> Unit, block: suspend (A) -> R): List<R> {
        val mb = Runtime.getRuntime().maxMemory() / (1024 * 1024)
        val threads = when { mb >= 500 -> 3; mb >= 250 -> 2; else -> 1 }.coerceAtMost(Runtime.getRuntime().availableProcessors())
        val gate = Semaphore(threads)
        val done = AtomicInteger(0)
        onProgress(0, items.size)
        return coroutineScope {
            items.map { a ->
                async(Dispatchers.IO) { gate.withPermit { block(a).also { onProgress(done.incrementAndGet(), items.size) } } }
            }.awaitAll()
        }
    }

    // ---------------------------------------------------------------- ko'rinish (retsept)

    fun filterOf(page: PageInfo): ImageFilter = page.filter ?: settings.value.imageFilter

    /**
     * Sahifaning tayyor ko'rinishi: kesilgan, burilgan va [filter] qo'llangan. Uzun tomoni taxminan [maxSide].
     * Natijani chaqiruvchi o'chiradi.
     */
    fun render(projectId: String, page: PageInfo, maxSide: Int, filter: ImageFilter = filterOf(page)): Bitmap? {
        val q = page.quad?.toFloatArray()
        // kesilgan qismi kichik bo'lsa asl surat kattaroq o'qiladi — sifat yo'qolmaydi
        val part = if (q == null) 1f else max(span(q, 0), span(q, 1)).coerceIn(.2f, 1f)
        val src = ImageUtils.decodeFile(pageFile(projectId, page.id), min(MAX_SPREAD_SIDE.toFloat(), maxSide / part).toInt()) ?: return null
        val out = PageAdjust.full(src, q, page.rotation, page.brightness, page.contrast, filter)
        if (out !== src) src.recycle()
        return ImageUtils.scaleDown(out, maxSide)
    }

    private fun span(q: FloatArray, axis: Int): Float {
        var lo = 1f; var hi = 0f
        for (i in 0 until 4) { lo = min(lo, q[2 * i + axis]); hi = max(hi, q[2 * i + axis]) }
        return hi - lo
    }

    private fun writeThumb(projectId: String, page: PageInfo, src: Bitmap? = null) {
        val t = if (src != null) {
            val k = min(1f, THUMB_SIDE * 2f / max(src.width, src.height))
            val s = if (k >= 1f) src else Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
            val o = PageAdjust.full(s, page.quad?.toFloatArray(), page.rotation, page.brightness, page.contrast, page.filter ?: ImageFilter.ORIGINAL)
            if (s !== src && o !== s) s.recycle()
            o
        } else render(projectId, page, THUMB_SIDE, page.filter ?: ImageFilter.ORIGINAL) ?: return
        val small = if (max(t.width, t.height) > THUMB_SIDE) {
            val k = THUMB_SIDE.toFloat() / max(t.width, t.height)
            Bitmap.createScaledBitmap(t, (t.width * k).toInt().coerceAtLeast(1), (t.height * k).toInt().coerceAtLeast(1), true)
        } else t
        ImageUtils.saveJpeg(small, thumbFile(projectId, page.id), 85)
        if (small !== t) small.recycle()
        if (t !== src) t.recycle()
    }

    /**
     * OCR uchun fayl: faqat kesilgan va burilgan, filtrsiz (aniqlik uchun). Sahifaga tegilmagan bo'lsa — asl surat.
     * Kesh papkasida saqlanadi, retsept o'zgarsa qayta chiziladi.
     */
    fun baseFile(projectId: String, page: PageInfo): File {
        val src = pageFile(projectId, page.id)
        if (page.untouched) return src
        val dir = File(context.cacheDir, "render/$projectId")
        val f = File(dir, "${page.id}_${(page.quad to page.rotation).hashCode().toUInt()}.jpg")
        if (f.exists() && f.length() > 0) return f
        val bmp = render(projectId, page.copy(brightness = 0f, contrast = 1f), MAX_PAGE_SIDE, ImageFilter.ORIGINAL) ?: return src
        dir.listFiles()?.filter { it.name.startsWith("${page.id}_") }?.forEach { it.delete() }
        ImageUtils.saveJpeg(bmp, f, 93)
        bmp.recycle()
        return f
    }

    /**
     * Bir yoki bir nechta sahifaning retseptini o'zgartiradi. Kesish yoki burish o'zgarsa, eski matn
     * o'chiriladi (boshqa rasmga tegishli); filtr va yorqinlik matnga ta'sir qilmaydi.
     * @return matni o'chirilgan sahifalar soni
     */
    suspend fun updatePages(id: String, pageIds: Collection<String>, onProgress: (Int, Int) -> Unit = { _, _ -> }, change: suspend (PageInfo) -> PageInfo): Int {
        val set = pageIds.toSet()
        val lost = AtomicInteger(0)
        val pages = get(id)?.pages?.filter { it.id in set } ?: return 0
        val next = parallel(pages, onProgress) { old ->
            try {
                val n = change(old)
                if (n == old) null else {
                    val moved = n.quad != old.quad || n.rotation != old.rotation
                    writeThumb(id, n)
                    if (moved) {
                        if (old.ocrDone) lost.incrementAndGet()
                        clearOcr(id, old.id)
                    }
                    old to n.copy(revision = old.revision + 1, ocrDone = n.ocrDone && !moved, confidence = if (moved) -1 else n.confidence)
                }
            } catch (e: OutOfMemoryError) { System.gc(); null }
        }.filterNotNull().associateBy { it.first.id }
        if (next.isEmpty()) return 0
        mutate(id) { p ->
            p.copy(pages = p.pages.map { cur ->
                val (old, n) = next[cur.id] ?: return@map cur
                val moved = n.quad != old.quad || n.rotation != old.rotation
                // shu orada OCR tugagan bo'lsa, uning natijasi yo'qolmasin
                if (moved) n else n.copy(ocrDone = cur.ocrDone, confidence = cur.confidence)
            })
        }
        _ocrRevision.value++
        return lost.get()
    }

    private fun clearOcr(id: String, pageId: String) {
        ocrFile(id, pageId).delete()
        imagesDir(id).listFiles()?.filter { it.name.startsWith("${pageId}_") }?.forEach { it.delete() }
    }

    suspend fun setFilter(id: String, ids: Collection<String>, filter: ImageFilter, onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        updatePages(id, ids, onProgress) { it.copy(filter = filter) }

    suspend fun rotatePages(id: String, ids: Collection<String>, degrees: Int, onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        updatePages(id, ids, onProgress) { it.copy(rotation = ((it.rotation + degrees) % 360 + 360) % 360, upright = true) }

    /** Varaq chetlarini qayta topadi. Topilmagan sahifa o'zgarmaydi. @return kesilgan sahifalar soni */
    suspend fun autoCropPages(id: String, ids: Collection<String>, onProgress: (Int, Int) -> Unit = { _, _ -> }): Int {
        val found = AtomicInteger(0)
        updatePages(id, ids, onProgress) { p ->
            val src = ImageUtils.decodeFile(pageFile(id, p.id), 1400) ?: return@updatePages p
            val q = PageAdjust.document(src)
            src.recycle()
            if (q == null) p else { found.incrementAndGet(); p.copy(quad = q.toList()) }
        }
        return found.get()
    }

    /** Kesishni bekor qilib, asl suratga qaytaradi. */
    suspend fun uncropPages(id: String, ids: Collection<String>, onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        updatePages(id, ids, onProgress) { it.copy(quad = null) }

    /** Matn yo'nalishi tekshirildi; [turn] — qancha burish kerakligi. */
    suspend fun setUpright(id: String, page: PageInfo, turn: Int) {
        val cur = get(id)?.pages?.find { it.id == page.id } ?: return
        if (turn != 0 && cur.rotation == page.rotation && cur.quad == page.quad) rotatePages(id, listOf(page.id), turn)
        else mutate(id) { p -> p.copy(pages = p.pages.map { if (it.id == page.id) it.copy(upright = true) else it }) }
    }

    private suspend fun importPdfPages(projectId: String, uri: Uri, onProgress: (Int, Int) -> Unit): List<PageInfo> =
        withContext(Dispatchers.IO) {
            val result = ArrayList<PageInfo>()
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        val n = renderer.pageCount
                        for (i in 0 until n) {
                            onProgress(i, n)
                            renderer.openPage(i).use { page ->
                                // ~300 dpi, lekin uzun tomoni 3400 px dan oshmaydi
                                val k = min(300f / 72f, MAX_PAGE_SIDE.toFloat() / max(page.width, page.height))
                                val bmp = Bitmap.createBitmap(
                                    (page.width * k).toInt().coerceAtLeast(1),
                                    (page.height * k).toInt().coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888
                                )
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                result += savePage(projectId, bmp, false, ImageFilter.ORIGINAL, true)
                                bmp.recycle()
                            }
                        }
                        onProgress(n, n)
                    }
                }
            } catch (e: Throwable) {
                // shifrlangan yoki buzilgan PDF
            }
            result
        }

    /** Mavjud sahifani (yoyilmani) ikkiga bo'ladi. */
    suspend fun splitPage(id: String, pageId: String): Boolean {
        val newPages = withContext(Dispatchers.IO) {
            val page = get(id)?.pages?.find { it.id == pageId } ?: return@withContext null
            val bmp = render(id, page.copy(brightness = 0f, contrast = 1f), MAX_SPREAD_SIDE, ImageFilter.ORIGINAL) ?: return@withContext null
            val pages = saveMaybeSplit(id, bmp, true, false, filterOf(page), page.upright)
            bmp.recycle()
            pages
        } ?: return false
        mutate(id) { p ->
            val list = p.pages.toMutableList()
            val i = list.indexOfFirst { it.id == pageId }
            if (i < 0) return@mutate p
            list.removeAt(i)
            list.addAll(i, newPages)
            p.copy(pages = list)
        }
        withContext(Dispatchers.IO) {
            pageFile(id, pageId).delete(); thumbFile(id, pageId).delete(); ocrFile(id, pageId).delete()
        }
        _ocrRevision.value++
        return true
    }

    suspend fun rename(id: String, title: String) {
        mutate(id) { it.copy(title = title.trim().ifEmpty { it.title }) }
    }

    suspend fun setLanguage(id: String, language: String) {
        mutate(id) { it.copy(language = language) }
    }

    suspend fun setDetectedLanguage(id: String, language: String) {
        mutate(id) { it.copy(detectedLanguage = language) }
    }

    suspend fun delete(id: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) { projectDir(id).deleteRecursively(); File(context.cacheDir, "render/$id").deleteRecursively() }
            _projects.value = _projects.value.filter { it.id != id }
        }
    }

    suspend fun deletePages(id: String, pageIds: Set<String>) {
        mutate(id) { p -> p.copy(pages = p.pages.filter { it.id !in pageIds }) }
        withContext(Dispatchers.IO) {
            pageIds.forEach { pid ->
                pageFile(id, pid).delete(); thumbFile(id, pid).delete(); ocrFile(id, pid).delete()
                imagesDir(id).listFiles()?.filter { it.name.startsWith("${pid}_") }?.forEach { it.delete() }
            }
        }
        _ocrRevision.value++
    }

    suspend fun movePage(id: String, pageId: String, delta: Int) {
        mutate(id) { p ->
            val list = p.pages.toMutableList()
            val i = list.indexOfFirst { it.id == pageId }
            val j = i + delta
            if (i < 0 || j < 0 || j >= list.size) return@mutate p
            val item = list.removeAt(i)
            list.add(j, item)
            p.copy(pages = list)
        }
    }

    suspend fun resetOcr(id: String, pageIds: Collection<String>) {
        withContext(Dispatchers.IO) {
            pageIds.forEach { pid ->
                ocrFile(id, pid).delete()
                imagesDir(id).listFiles()?.filter { it.name.startsWith("${pid}_") }?.forEach { it.delete() }
            }
        }
        val set = pageIds.toSet()
        mutate(id) { p -> p.copy(pages = p.pages.map { if (it.id in set) it.copy(ocrDone = false, confidence = -1) else it }) }
        _ocrRevision.value++
    }

    suspend fun loadOcr(projectId: String, pageId: String): OcrPage? = withContext(Dispatchers.IO) {
        val f = ocrFile(projectId, pageId)
        if (!f.exists()) null else try {
            json.decodeFromString(OcrPage.serializer(), f.readText())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun saveOcr(projectId: String, pageId: String, page: OcrPage) {
        withContext(Dispatchers.IO) {
            val f = ocrFile(projectId, pageId)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.encodeToString(OcrPage.serializer(), page))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
        mutate(projectId) { p ->
            p.copy(pages = p.pages.map { if (it.id == pageId) it.copy(ocrDone = true, confidence = page.confidence) else it })
        }
        _ocrRevision.value++
    }

    companion object {
        const val MAX_PAGE_SIDE = 3400
        const val MAX_SPREAD_SIDE = 5000
        const val THUMB_SIDE = 480
    }
}
