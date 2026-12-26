package uz.kitobskaner

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import uz.kitobskaner.image.PageAdjust
import org.junit.Assert.assertNull
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasSetTextAction
import android.graphics.Path
import android.graphics.Paint
import android.graphics.Color
import android.os.Environment
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uz.kitobskaner.office.NewDoc
import uz.kitobskaner.office.OfficeEditor
import uz.kitobskaner.office.PageSpec
import java.io.File

/** Haqiqiy MainActivity orqali asosiy yo'llar: bosh sahifa, yangi hujjat yaratish, telefon papkalari, asboblar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "uz-w392dp-h820dp-xhdpi")
class ScreensTest {
    @get:Rule
    val rule = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>

    /** Haqiqiy ilovada buni androidx.startup bajaradi; Robolectric'da qo'lda (emulyator sinovi haqiqiysini tekshiradi). */
    @org.junit.Before
    fun workManager() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        if (!androidx.work.WorkManager.isInitialized()) androidx.work.WorkManager.initialize(app, androidx.work.Configuration.Builder().build())
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        scenario.onActivity { a ->
            val v = a.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File("build/shots").mkdirs()
            File("build/shots/$name.jpg").outputStream().use { Bitmap.createScaledBitmap(b, 540, 540 * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 78, it) }
        }
    }

    private fun waitText(t: String, sub: Boolean = false) = rule.waitUntil(20000) { rule.onAllNodesWithText(t, substring = sub).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(t: String, last: Boolean = false) {
        waitText(t)
        val n = rule.onAllNodesWithText(t)
        (if (last) n.onLast() else n.onFirst()).performClick()
        rule.waitForIdle()
    }
    private fun scrollTap(t: String) { rule.onAllNodesWithText(t).onFirst().performScrollTo().performClick(); rule.waitForIdle() }

    @Test
    fun newDocuments() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitText("Hujjat"); shot("01_home")
        tap("Hujjat"); waitText("Yaratish"); shot("02_new_word")
        tap("Albom (yotiq)"); scrollTap("Ariza"); shot("03_new_word_land")
        rule.onAllNodesWithText("Sahifa raqamlari", substring = true).onFirst().performScrollTo(); shot("04_new_word_more")
        rule.onAllNodesWithText("Yo‘nalish, qog‘oz", substring = true).onFirst().performScrollTo(); shot("05_new_word_end")
        tap("Yaratish")
        val dir = App.instance.exporter.exportsDir
        rule.waitUntil(20000) { dir.listFiles()?.any { it.name == "Ariza.docx" } == true }
        val spec = OfficeEditor.readPage(File(dir, "Ariza.docx").readBytes(), "docx")
        assertTrue(spec.landscape)
        waitText("Ariza.docx"); Thread.sleep(1500); shot("06_editor_word")
        // tahrirda sahifa sozlamalari
        tap("Maket"); shot("07_ribbon")
        rule.onAllNodesWithText("Sahifa sozlamalari").onFirst().performScrollTo().performClick()
        waitText("Albom (yotiq)"); waitText("Qo‘llash")
        scenario.close()
    }

    @Test
    fun newExcel() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Jadval"); waitText("Davomat jadvali"); scrollTap("Davomat jadvali"); shot("10_new_excel")
        tap("PowerPoint"); shot("11_new_ppt")
        tap("Excel"); tap("Yaratish")
        val dir = App.instance.exporter.exportsDir
        rule.waitUntil(20000) { dir.listFiles()?.any { it.extension == "xlsx" } == true }
        Thread.sleep(1500); shot("12_editor_excel")
        scenario.close()
    }

    @Test
    fun noAccess() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Fayllar"); waitText(if (BuildConfig.PLAY) "Telefon papkalari" else "Ruxsat berish"); shot("20_files_noaccess")
        tap("Vositalar"); shot("21_tools")
        scenario.close()
    }

    @Test
    @Config(sdk = [29])
    fun phoneFolders() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val root = Environment.getExternalStorageDirectory()
        val dl = File(root, "Download").apply { mkdirs() }
        File(root, "Documents").mkdirs()
        File(dl, "Buyruqlar").mkdirs()
        File(dl, "Buyruqlar/Buyruq 12.docx").writeBytes(NewDoc.word(NewDoc.Template.DOC_LETTER, PageSpec(), NewDoc.WordStyle(), "uz"))
        File(dl, "Hisobot.xlsx").writeBytes(NewDoc.excel(NewDoc.Template.XLS_BUDGET, PageSpec(), "uz"))
        File(dl, "Shartnoma.docx").writeBytes(NewDoc.word(NewDoc.Template.DOC_CONTRACT, PageSpec(), NewDoc.WordStyle(), "uz"))
        File(dl, "buzilgan.pdf").writeText("bu pdf emas")
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Fayllar"); waitText("Yuklab olinganlar"); Thread.sleep(800); shot("30_files")
        tap("Yuklab olinganlar"); waitText("Shartnoma.docx"); shot("31_downloads")
        tap("Buyruqlar"); waitText("Buyruq 12.docx"); shot("32_sub")
        tap("Buyruq 12.docx"); Thread.sleep(2000); shot("33_open")
        assertTrue(rule.onAllNodesWithText("Buyruq 12.docx").fetchSemanticsNodes().isNotEmpty())
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitText("Buyruqlar", true); shot("34_back_same_folder")
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        // PDF deb nomlangan, lekin PDF bo'lmagan fayl — ilova yopilmaydi, sababi ko'rsatiladi
        tap("buzilgan.pdf"); Thread.sleep(1500); shot("35_bad_pdf")
        scenario.close()
    }

    /** "+ Yaratish" tugmasi: nima yaratish so'raladi va har bir tanlov haqiqatan ishlaydi. */
    @Test
    fun createSheet() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Shablonlar"); waitText("Yangi fayl yarating"); shot("40_create_tab")
        tap("Fayllar"); waitText("Yaratish"); tap("Yaratish"); waitText("Nima yaratamiz?"); Thread.sleep(500); shot("41_create_sheet")
        tap("PDF", last = true); waitText("PDF qanday yaratilsin?"); waitText("Rasmlardan PDF"); shot("42_create_pdf")
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        scenario.recreate()
        tap("Fayllar"); tap("Yaratish"); waitText("Nima yaratamiz?"); tap("TXT", last = true)
        val dir = App.instance.exporter.exportsDir
        rule.waitUntil(20000) { dir.listFiles()?.any { it.extension == "txt" } == true }
        Thread.sleep(1200); shot("43_txt")
        rule.waitUntil(20000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        scenario.close()
    }

    @Test
    fun resumeAndScanner() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Shablonlar"); waitText("Yangi fayl yarating")
        tap("Rezyume"); waitText("Yangi hujjat"); shot("44_resume"); tap("Yaratish")
        val dir = App.instance.exporter.exportsDir
        rule.waitUntil(20000) { dir.listFiles()?.any { it.name == "Rezyume.docx" } == true }
        waitText("Rezyume.docx"); Thread.sleep(1000)
        scenario.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitText("Rezyume.docx"); shot("45_home_recent")
        rule.onNodeWithContentDescription("Skanerlash").performClick(); waitText("Hujjatni ramkaga joylashtiring"); shot("46_scanner")
        tap("Kitob"); waitText("Avtokadr: yoqiq"); shot("47_scanner_book")
        scenario.close()
    }

    /** Avtomatik kesish: qorong'i stoldagi qiya varaq topiladi, shubhali rasmga tegilmaydi. */
    @Test
    fun autoCrop() {
        fun img(bg: Int, draw: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(bg); draw(Canvas(b), Paint(Paint.ANTI_ALIAS_FLAG)) }
        val sheet = img(Color.rgb(60, 50, 45)) { c, p ->
            p.color = Color.rgb(240, 240, 235)
            c.drawPath(Path().apply { moveTo(120f, 150f); lineTo(780f, 190f); lineTo(740f, 1060f); lineTo(90f, 1020f); close() }, p)
            p.color = Color.BLACK
            for (y in 300..900 step 60) c.drawRect(200f, y.toFloat(), 650f, y + 14f, p)
        }
        val q = PageAdjust.document(sheet)!!
        val want = floatArrayOf(120f / 900, 150f / 1200, 780f / 900, 190f / 1200, 740f / 900, 1060f / 1200, 90f / 900, 1020f / 1200)
        for (i in 0..7) assertTrue("$i ${q[i]} ${want[i]}", kotlin.math.abs(q[i] - want[i]) < .03f)
        // butun kadrni egallagan varaq va tartibsiz sahna — kesilmaydi
        assertNull(PageAdjust.document(img(Color.WHITE) { c, p -> p.color = Color.BLACK; for (y in 100..1100 step 50) c.drawRect(80f, y.toFloat(), 820f, y + 12f, p) }))
        assertNull(PageAdjust.document(img(Color.DKGRAY) { c, p -> p.color = Color.WHITE; c.drawCircle(200f, 200f, 150f, p); c.drawCircle(700f, 900f, 190f, p); c.drawCircle(650f, 250f, 120f, p) }))
    }

    /** Stol ustidagi qiya varaq surati: soya, matn va ko'k muhr bilan. */
    private fun photo(k: Int, w: Int = 1200, h: Int = 1600): File {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.rgb(96, 72, 52))
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); c.scale(w / 1200f, h / 1600f)
        p.color = Color.rgb(232, 230, 222)
        c.drawPath(Path().apply { moveTo(150f + k, 180f); lineTo(1050f, 220f + k); lineTo(1010f, 1430f); lineTo(120f, 1390f); close() }, p)
        p.color = Color.rgb(25, 25, 30); p.textSize = 40f
        for (i in 0..19) c.drawText("Oddiy daftar varag'i, $k-bet, $i-qator matni", 210f, 330f + i * 50, p)
        p.color = Color.rgb(30, 70, 190); p.style = Paint.Style.STROKE; p.strokeWidth = 8f; c.drawCircle(820f, 1300f, 60f, p); p.style = Paint.Style.FILL
        p.shader = android.graphics.LinearGradient(0f, 0f, 1200f, 0f, 0, 0x70000000, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 1200f, 1600f, p); p.shader = null
        return File.createTempFile("foto$k", ".jpg").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle() }
    }

    private fun white(b: Bitmap): Float { var n = 0; var t = 0; for (y in 0 until b.height step 7) for (x in 0 until b.width step 7) { val c = b.getPixel(x, y); t++; if (Color.red(c) > 225 && Color.green(c) > 225 && Color.blue(c) > 225) n++ }; return n.toFloat() / t }

    /** Oddiy yo'l: suratlar → o'zi kesiladi → hammasiga filtr → skan PDF. Matn olish o'zi boshlanmaydi. */
    @Test
    fun plainScan() {
        val repo = App.instance.repository
        val p = kotlinx.coroutines.runBlocking { repo.createProject((1..4).map { android.net.Uri.fromFile(photo(it)) }, false, "Daftar") }!!
        assertTrue("kesildi", p.pages.all { it.quad != null })
        assertTrue("asl surat butun", p.pages.all { pg -> android.graphics.BitmapFactory.decodeFile(repo.pageFile(p.id, pg.id).path).let { it.width == 1200 && it.height == 1600 } })
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap(p.title); waitText("Ko‘rinish — hamma sahifaga"); Thread.sleep(2500); shot("50_scan_project")
        assertTrue("matn olish o'zi boshlanmasin", rule.onAllNodesWithText("Matn aniqlanmoqda", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(androidx.work.WorkManager.getInstance(App.instance).getWorkInfosForUniqueWork(uz.kitobskaner.ocr.OcrWorker.workName(p.id)).get().isEmpty())
        tap("Oq-qora"); rule.waitUntil(30000) { repo.get(p.id)!!.pages.all { it.filter == uz.kitobskaner.data.ImageFilter.BW } }; Thread.sleep(800); shot("51_scan_all_bw")
        // oq-qora natija: faqat ikki rang atrofida, qog'oz oq
        val bw = repo.render(p.id, repo.get(p.id)!!.pages[0], 1200)!!
        assertTrue("oq ${white(bw)}", white(bw) > .8f)
        tap("Burish"); rule.waitUntil(30000) { repo.get(p.id)!!.pages.all { it.rotation == 90 } }
        repeat(3) { r -> tap("Burish"); rule.waitUntil(30000) { repo.get(p.id)!!.pages.all { it.rotation == (180 + r * 90) % 360 } }; rule.waitForIdle() }
        tap("Kesmaslik"); rule.waitUntil(30000) { repo.get(p.id)!!.pages.all { it.quad == null } }
        tap("Avto-kesish"); rule.waitUntil(30000) { repo.get(p.id)!!.pages.all { it.quad != null } }
        tap("Rangli skan"); rule.waitUntil(30000) { repo.get(p.id)!!.pages.all { it.filter == uz.kitobskaner.data.ImageFilter.ENHANCED } }
        tap("PDF saqlash"); waitText("Skan PDF"); Thread.sleep(2500); shot("52_export")
        rule.onAllNodesWithText("Word").onFirst().performClick(); waitText("Bu format uchun matn olinadi", true); shot("53_export_word")
        rule.onAllNodesWithText("PDF").onFirst().performClick(); waitText("Skan PDF")
        rule.onAllNodesWithText("Hujjatlar", substring = true).let { }
        scenario.close()
        // faylning o'zi: 4 sahifa
        val r = kotlinx.coroutines.runBlocking { App.instance.exporter.export(repo.get(p.id)!!, uz.kitobskaner.pdf.ExportFormat.IMAGE_PDF, App.instance.settings.value) {} }
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(r.file).use { d -> org.junit.Assert.assertEquals(4, d.numberOfPages) }
    }

    @Test
    fun pageEditKeepsOriginal() {
        val repo = App.instance.repository
        val p = kotlinx.coroutines.runBlocking { repo.createProject(listOf(android.net.Uri.fromFile(photo(1)), android.net.Uri.fromFile(photo(2))), false, "Tahrir") }!!
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap(p.title); waitText("PDF saqlash"); Thread.sleep(800)
        rule.onNodeWithContentDescription("Sahifa 1").performClick(); waitText("Matn"); Thread.sleep(1500); shot("54_page")
        tap("Matn"); waitText("Bu sahifadan hali matn olinmagan."); shot("55_page_notext")
        rule.onNodeWithContentDescription("Sahifani tahrirlash").performClick(); waitText("Filtrni hamma sahifaga"); Thread.sleep(1500); shot("56_page_edit")
        scenario.close()
        // burish retseptda: asl surat o'zgarmaydi, ko'rinish yonboshlaydi va qayta tiklanadi
        val a = repo.render(p.id, p.pages[0], 900)!!
        kotlinx.coroutines.runBlocking { repo.rotatePages(p.id, listOf(p.pages[0].id), 90) }
        val b = repo.render(p.id, repo.get(p.id)!!.pages[0], 900)!!
        assertTrue(a.height > a.width && b.width > b.height)
        val base = repo.baseFile(p.id, repo.get(p.id)!!.pages[0])
        assertTrue("OCR fayli kesilgan nusxa", base != repo.pageFile(p.id, p.pages[0].id) && base.length() > 0)
    }

    /** 50 varaqli daftar: qo'shish va hammasini birdan filtrlash qotib qolmaydi, sahifalar tartibi saqlanadi. */
    @Test
    fun fiftyPages() {
        val repo = App.instance.repository
        val files = (1..5).map { android.net.Uri.fromFile(photo(it, 1800, 2400)) }
        val t0 = System.currentTimeMillis()
        val p = kotlinx.coroutines.runBlocking { repo.createProject(List(50) { files[it % 5] }, false, "Ellik") }!!
        val t1 = System.currentTimeMillis()
        org.junit.Assert.assertEquals(50, p.pages.size)
        kotlinx.coroutines.runBlocking { repo.setFilter(p.id, p.pages.map { it.id }, uz.kitobskaner.data.ImageFilter.BW) }
        val t2 = System.currentTimeMillis()
        File("build/shots").mkdirs(); File("build/shots/ellik.txt").writeText("ELLIK qo'shish ${t1 - t0} ms, filtr ${t2 - t1} ms\n")
        val n = repo.get(p.id)!!.pages
        org.junit.Assert.assertEquals(p.pages.map { it.id }, n.map { it.id })
        assertTrue(n.all { it.filter == uz.kitobskaner.data.ImageFilter.BW && it.quad != null })
    }

    /** Eski foydalanuvchining saqlangan sozlamasi: matn olish bir marta o'chadi, keyin tanlovi saqlanadi; eski loyihalar o'qiladi. */
    @Test
    fun migration() {
        val store = App.instance.settingsStore
        val old = """{"autoOcr":true,"imageFilter":"GRAY"}"""
        store.restore(old); assertTrue(!store.state.value.autoOcr && store.state.value.imageFilter == uz.kitobskaner.data.ImageFilter.GRAY)
        store.update { it.copy(autoOcr = true) }
        val again = kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(uz.kitobskaner.data.AppSettings.serializer(), store.state.value)
        store.restore(again); assertTrue(store.state.value.autoOcr)
        val pg = kotlinx.serialization.json.Json.decodeFromString(uz.kitobskaner.data.PageInfo.serializer(), """{"id":"x"}""")
        assertTrue(pg.untouched && pg.filter == null && pg.upright)
        // burchaklarni burish: to'rt marta 90° — o'ziga qaytadi
        val q = floatArrayOf(.1f, .2f, .9f, .1f, .8f, .9f, .2f, .8f)
        var t = q; repeat(4) { t = PageAdjust.rotateQuad(t, 90) }
        for (i in 0..7) assertTrue(kotlin.math.abs(q[i] - t[i]) < 1e-4)
        assertTrue(PageAdjust.rotateQuad(q, 90).let { it[0] < it[2] && it[1] < it[7] })
    }

    /** Tanlash oynasi (galereya, fayl) javobini beradi. */
    private fun answer(f: File) = scenario.onActivity { a ->
        val sh = shadowOf(a)
        val req = sh.nextStartedActivityForResult
        sh.receiveResult(req.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(f)))
    }

    /** Notekis yoritilgan qog'ozdagi ko'k imzo, yonida bosma matn va dog'lar. */
    private fun signPhoto() = Bitmap.createBitmap(1000, 700, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 1000f, 700f, Color.rgb(235, 232, 220), Color.rgb(170, 168, 160), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1000f, 700f, p); p.shader = null
        p.color = Color.BLACK; p.textSize = 40f; c.drawText("Direktor A. Karimov", 40f, 90f, p)
        p.color = Color.rgb(30, 60, 170); p.style = Paint.Style.STROKE; p.strokeWidth = 9f
        c.drawPath(Path().apply { moveTo(300f, 420f); cubicTo(380f, 200f, 420f, 560f, 500f, 380f); cubicTo(560f, 260f, 600f, 520f, 760f, 340f) }, p)
        p.style = Paint.Style.FILL; p.color = Color.rgb(60, 60, 60)
        c.drawCircle(620f, 560f, 3f, p); c.drawCircle(340f, 300f, 2.5f, p)
    }

    @Test
    fun signatureExtract() {
        val b = signPhoto()
        val cut = uz.kitobskaner.ui.sign.cropRegion(b, androidx.compose.ui.geometry.Rect(.2f, .25f, .85f, .9f))
        val out = uz.kitobskaner.image.InkExtractor.extract(cut, .5f, false, uz.kitobskaner.image.InkColor.ORIGINAL, .4f)
        val px = IntArray(out.width * out.height).also { out.getPixels(it, 0, out.width, 0, 0, out.width, out.height) }
        val ink = px.count { it ushr 24 > 128 }
        assertTrue("imzo $ink", ink in 3000..12000)
        assertTrue("fon", px.count { it ushr 24 == 0 } > px.size * .8)
        // dog'lar kesimni kengaytirmagan: rasm faqat chiziq atrofida
        assertTrue("o'lcham ${out.width}x${out.height}", out.width in 455..500 && out.height in 100..230)
        val mid = px.first { it ushr 24 > 240 }
        assertTrue("ko'k", Color.blue(mid) > Color.red(mid) + 40)
        File("build/shots").mkdirs()
        val sheet = Bitmap.createBitmap(out.width, out.height, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); Canvas(it).drawBitmap(out, 0f, 0f, null) }
        File("build/shots/50_ink.jpg").outputStream().use { sheet.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    /** Rasmdan imzo: tanlash → joyni belgilash → ajratish → saqlash → hujjatga qo'yish oynasi. */
    @Test
    fun signatureFlow() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val photo = File(app.cacheDir, "sign.png").also { f -> f.outputStream().use { signPhoto().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Vositalar"); rule.onAllNodesWithText("Imzo va muhr").onFirst().performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitText("Rasmdan ajratish"); shot("51_sign"); tap("Rasmdan ajratish")
        tap("Galereya"); answer(photo)
        waitText("Imzoni ajratish"); shot("52_region"); tap("Imzoni ajratish")
        rule.waitUntil(20000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Saqlash").and(androidx.compose.ui.test.isEnabled())).fetchSemanticsNodes().isNotEmpty() }; shot("53_extracted")
        tap("Saqlash")
        rule.waitUntil(20000) { rule.waitForIdle(); App.instance.signatures.items.value.isNotEmpty() }
        waitText("Hujjatga imzo/muhr qo‘yish"); shot("54_library"); tap("Hujjatga imzo/muhr qo‘yish"); answer(photo)
        waitText("1 / 1"); tap("Sana")
        rule.waitUntil(40000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("1 / 1")).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(20000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Imzo")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Imzo")).onFirst().performClick(); shot("55_place")
        tap("Saqlash")
        val dir = App.instance.exporter.exportsDir
        rule.waitUntil(20000) { rule.waitForIdle(); dir.listFiles()?.any { it.name.endsWith("(imzolangan).pdf") } == true }
        waitText("(imzolangan).pdf", true); shot("57_signed")
        scenario.close()
    }

    private fun blankPdf(n: Int): File {
        val app = ApplicationProvider.getApplicationContext<Application>()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(app)
        val f = File(app.cacheDir, "blank$n.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { d -> repeat(n) { d.addPage(com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4)) }; d.save(f) }
        return f
    }
    private fun page(f: File, i: Int): Bitmap = com.tom_roush.pdfbox.pdmodel.PDDocument.load(f).use { com.tom_roush.pdfbox.rendering.PDFRenderer(it).renderImage(i, 1f) }
    /** Chizilgan joy chegarasi (0..1): chap, tepa, o'ng, past; bo'sh sahifa — null. */
    private fun bounds(b: Bitmap): FloatArray? {
        var x0 = b.width; var y0 = b.height; var x1 = -1; var y1 = -1
        for (y in 0 until b.height) for (x in 0 until b.width) { val c = b.getPixel(x, y); if (Color.red(c) < 235 || Color.green(c) < 235) { x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y) } }
        return if (x1 < 0) null else floatArrayOf(x0.toFloat() / b.width, y0.toFloat() / b.height, x1.toFloat() / b.width, y1.toFloat() / b.height)
    }

    /** Imzo va suv belgisi PDF ichida aynan ko'rsatilgan joyga tushadi. */
    @Test
    fun signAndWatermarkPdf() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val src = blankPdf(3)
        val sign = File(app.cacheDir, "s.png").also { f -> f.outputStream().use { Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val out = File(app.cacheDir, "signed.pdf")
        uz.kitobskaner.pdf.PdfSigner.apply(app, android.net.Uri.fromFile(src), listOf(0, 2).map { uz.kitobskaner.pdf.Placement(it, sign, .7f, .8f, .2f, 2f, 0f, .5f) }, out)
        val r = bounds(page(out, 0))!!
        val hh = .2f * 595.28f / 2 / 841.89f / 2
        for ((got, want) in r.toList().zip(listOf(.6f, .8f - hh, .8f, .8f + hh))) assertTrue("$got $want", kotlin.math.abs(got - want) < .01f)
        assertNull(bounds(page(out, 1)))
        assertTrue(bounds(page(out, 2)) != null)

        val logo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        fun mark(img: Bitmap?, tiled: Boolean, pages: Int) = uz.kitobskaner.pdf.PdfStamp.Mark("MAXFIY", 60f, .5f, 45f, tiled, 0xE5484D, img, .4f, pages)
        val wm = File(app.cacheDir, "wm.pdf")
        for ((n, m) in listOf("text" to mark(null, false, 0), "tiled" to mark(null, true, 0), "logo" to mark(logo, false, 0), "logos" to mark(logo, true, 0))) {
            uz.kitobskaner.pdf.PdfEdit.stamp(app, android.net.Uri.fromFile(src), m, null, wm)
            // shaffoflik PDF'ning o'ziga yozilgan
            com.tom_roush.pdfbox.pdmodel.PDDocument.load(wm).use { d -> val r = d.getPage(0).resources; assertTrue(r.extGStateNames.any { r.getExtGState(it).nonStrokingAlphaConstant == .5f }) }
            // rasm ranglari almashmagan (qizil — qizil)
            if (m.image != null) com.tom_roush.pdfbox.pdmodel.PDDocument.load(wm).use { d ->
                val r = d.getPage(0).resources
                val im = r.xObjectNames.map { r.getXObject(it) }.filterIsInstance<com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject>().first()
                val raw = im.createInputStream().use { it.readBytes() }
                assertTrue("rang ${raw.take(6)} ${im.colorSpace.name}", raw[0] == (-1).toByte() && raw[1] == 0.toByte() && raw[2] == 0.toByte())
            }
            val real = page(wm, 0)
            // jonli ko'rinish PDF'dagi bilan mos
            val prev = Bitmap.createBitmap(real.width, real.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            uz.kitobskaner.pdf.PdfStamp.preview(Canvas(prev), 595.28f, 841.89f, real.width / 595.28f, android.graphics.Typeface.createFromAsset(app.assets, "fonts/NotoSans-Bold.ttf"), m)
            val a = bounds(real)!!; val b = bounds(prev)!!
            for (i in 0..3) assertTrue("$n $i ${a[i]} ${b[i]}", kotlin.math.abs(a[i] - b[i]) < .02f)
            val both = Bitmap.createBitmap(real.width * 2 + 10, real.height, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawColor(Color.GRAY); drawBitmap(real, 0f, 0f, null); drawBitmap(prev, real.width + 10f, 0f, null) } }
            File("build/shots").mkdirs(); File("build/shots/56_wm_$n.jpg").outputStream().use { both.compress(Bitmap.CompressFormat.JPEG, 70, it) }
        }
        uz.kitobskaner.pdf.PdfEdit.stamp(app, android.net.Uri.fromFile(src), mark(logo, false, 1), null, wm)
        assertTrue(bounds(page(wm, 0)) != null); assertNull(bounds(page(wm, 1)))
        uz.kitobskaner.pdf.PdfEdit.stamp(app, android.net.Uri.fromFile(src), mark(null, false, 2), null, wm)
        assertNull(bounds(page(wm, 0))); assertTrue(bounds(page(wm, 1)) != null)
    }

    @Test
    fun backup() {
        val base = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "bk")
        val a = File(base, "a"); val b = File(base, "b")
        File(a, "exports/Papka").mkdirs(); File(a, "exports/Papka/x.docx").writeText("bir"); File(a, "exports/y.pdf").writeText("ikki")
        File(a, "signatures").mkdirs(); File(a, "signatures/sign_1.png").writeText("imzo")
        val zip = java.io.ByteArrayOutputStream()
        assertTrue(uz.kitobskaner.data.Backup.write(a, "{}", zip) == 3)
        File(b, "exports").mkdirs(); File(b, "exports/y.pdf").writeText("boshqa")
        var set = ""
        assertTrue(uz.kitobskaner.data.Backup.read(b, zip.toByteArray().inputStream()) { set = it } == 3)
        assertTrue(set == "{}" && File(b, "exports/Papka/x.docx").readText() == "bir" && File(b, "signatures/sign_1.png").exists())
        assertTrue(File(b, "exports/y.pdf").readText() == "boshqa" && File(b, "exports/y (2).pdf").readText() == "ikki")
        // begona arxiv va papkadan tashqariga chiqadigan yo'l rad etiladi
        val evil = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(evil).use { it.putNextEntry(java.util.zip.ZipEntry("exports/../../evil.txt")); it.write(1); it.closeEntry() }
        assertTrue(runCatching { uz.kitobskaner.data.Backup.read(b, evil.toByteArray().inputStream()) {} }.isFailure)
        assertTrue(!File(base, "evil.txt").exists())
    }

    @Test
    fun settings() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("Sozlamalar"); waitText("Umumiy"); shot("60_settings")
        fun to(t: String) { rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText(t)); rule.waitForIdle() }
        to("Imzo va muhr"); shot("61_settings"); to("Ilova qulfi"); shot("62_settings")
        val lock = { rule.onAllNodesWithText("Ilova qulfi").onFirst().performScrollTo() }
        // telefonda ekran qulfi yo'q — ilova qulfi yoqilmaydi
        lock(); rule.onNode(androidx.compose.ui.test.isToggleable().and(androidx.compose.ui.test.hasContentDescription("Ilova qulfi"))).performClick(); rule.waitForIdle()
        assertTrue(!App.instance.settings.value.appLock)
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(true)
        rule.onNode(androidx.compose.ui.test.isToggleable().and(androidx.compose.ui.test.hasContentDescription("Ilova qulfi"))).performClick(); rule.waitForIdle()
        assertTrue(App.instance.settings.value.appLock)
        to("Ilovani ulashish"); shot("63_settings")
        App.instance.settingsStore.update { it.copy(lockAfterMin = 0) }
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); Thread.sleep(30); scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitText("Ilova qulflangan"); shot("64_locked")
        // qulf oynasi ortidagi ma'lumot ko'rinmaydi: chap yuqori sarlavha joyi bir xil rangda
        scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); val c = b.getPixel(20, v.height / 2); for (y in 100 until v.height - 100 step 3) for (x in 20 until v.width / 5 step 3) assertTrue(b.getPixel(x, y) == c) }
        scenario.close()
        uz.kitobskaner.ui.settings.AppLock.unlock()
        App.instance.settingsStore.update { uz.kitobskaner.data.AppSettings(startTab = 1) }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitText(if (BuildConfig.PLAY) "Telefon papkalari" else "Ruxsat berish")
        scenario.close()
        App.instance.settingsStore.update { uz.kitobskaner.data.AppSettings() }
    }
}
