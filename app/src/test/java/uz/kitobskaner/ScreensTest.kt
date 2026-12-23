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
        tap("Fayllar"); waitText("Ruxsat berish"); shot("20_files_noaccess")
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
}
