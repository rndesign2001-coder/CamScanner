package uz.kitobskaner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uz.kitobskaner.office.NewDoc
import uz.kitobskaner.office.PageSpec
import java.io.File

/** Play Market nusxasi: ruxsatlar to'g'riligi va do'kon uchun haqiqiy ekran suratlari (1080x2160). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "uz-w360dp-h720dp-xxhdpi")
class StoreShots {
    @get:Rule
    val rule = createEmptyComposeRule()
    private lateinit var sc: ActivityScenario<MainActivity>

    private fun shot(name: String) {
        rule.waitForIdle()
        sc.onActivity { a ->
            val v = a.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File("build/shots").mkdirs()
            File("build/shots/store_$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        }
    }
    private fun has(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private fun wait(t: String) = rule.waitUntil(20000) { has(t) }
    private fun tap(t: String) { wait(t); rule.onAllNodesWithText(t).onFirst().performClick(); rule.waitForIdle() }
    private fun answer(f: File) = sc.onActivity { a ->
        val sh = shadowOf(a); val req = sh.nextStartedActivityForResult
        sh.receiveResult(req.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(f)))
    }

    private fun page(photo: Boolean) = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(if (photo) Color.rgb(226, 222, 210) else Color.WHITE)
        p.color = Color.rgb(30, 34, 40); p.textSize = 54f; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        c.drawText("SHARTNOMA № 12", 380f, 200f, p)
        p.textSize = 32f; p.typeface = android.graphics.Typeface.DEFAULT
        val t = listOf("Toshkent shahri", "", "1. Ijrochi buyurtmachi topshirig‘iga ko‘ra xizmat ko‘rsatadi.", "2. Buyurtmachi bajarilgan ishni qabul qilib, haqini to‘laydi.",
            "3. Tomonlar majburiyatlarini o‘z vaqtida bajaradi.", "4. Nizolar kelishuv yo‘li bilan hal qilinadi.", "5. Shartnoma imzolangan kundan boshlab kuchga kiradi.", "", "", "Buyurtmachi: ____________________", "", "", "Ijrochi: ____________________")
        t.forEachIndexed { i, s -> c.drawText(s, 130f, 330f + i * 74f, p) }
        if (photo) sign(c, 420f, 1130f)
    }
    private fun sign(c: Canvas, x: Float, y: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 58, 170); style = Paint.Style.STROKE; strokeWidth = 8f; strokeCap = Paint.Cap.ROUND }
        c.drawPath(Path().apply {
            moveTo(x, y + 60); cubicTo(x + 60, y - 120, x + 110, y - 90, x + 60, y + 50); cubicTo(x + 40, y + 110, x + 130, y - 40, x + 170, y)
            cubicTo(x + 200, y + 40, x + 210, y - 50, x + 250, y - 10); cubicTo(x + 290, y + 40, x + 300, y - 80, x + 350, y - 20); cubicTo(x + 380, y + 20, x + 420, y - 10, x + 470, y - 40)
        }, p)
    }

    @Test
    fun manifest() {
        val a = App.instance
        val p = a.packageManager.getPackageInfo(a.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertTrue(BuildConfig.PLAY && a.packageName.startsWith("uz.qulayofis"))
        assertFalse(p.requestedPermissions!!.contains("android.permission.MANAGE_EXTERNAL_STORAGE"))
        assertTrue(a.applicationInfo.targetSdkVersion >= 36)
    }

    @Test
    fun store() {
        val app = App.instance
        val dir = app.exporter.exportsDir
        File(dir, "Shartnoma.docx").writeBytes(NewDoc.word(NewDoc.Template.DOC_CONTRACT, PageSpec(), NewDoc.WordStyle(), "uz"))
        File(dir, "Oylik byudjet.xlsx").writeBytes(NewDoc.excel(NewDoc.Template.XLS_BUDGET, PageSpec(), "uz"))
        File(dir, "Xizmat xati.docx").writeBytes(NewDoc.word(NewDoc.Template.DOC_LETTER, PageSpec(), NewDoc.WordStyle(), "uz"))
        app.exporter.refreshFiles()
        fun png(n: String, b: Bitmap) = File(app.cacheDir, n).also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val doc = png("Shartnoma.png", page(false)); val photo = png("imzo.png", Bitmap.createBitmap(page(true), 340, 1000, 640, 250))
        sc = ActivityScenario.launch(MainActivity::class.java)
        wait("Hujjat"); Thread.sleep(500); shot("1_home")
        tap("Fayllar"); wait("Telefon papkalari"); assertFalse(has("Ruxsat berish")); shot("2_files")
        tap("Vositalar"); shot("3_tools")
        rule.onAllNodesWithText("Imzo va muhr").onFirst().performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        tap("Rasmdan ajratish"); tap("Galereya"); answer(photo)
        wait("Imzoni ajratish"); shot("4_region"); tap("Imzoni ajratish")
        rule.waitUntil(20000) { rule.onAllNodes(hasText("Saqlash").and(isEnabled())).fetchSemanticsNodes().isNotEmpty() }; shot("5_extract")
        tap("Saqlash"); rule.waitUntil(20000) { rule.waitForIdle(); app.signatures.items.value.isNotEmpty() }
        tap("Hujjatga imzo/muhr qo‘yish"); answer(doc)
        rule.waitUntil(40000) { rule.onAllNodes(hasContentDescription("1 / 1")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasContentDescription("Imzo")).onFirst().performClick(); rule.waitForIdle(); Thread.sleep(800); rule.waitForIdle(); shot("6_place")
        sc.close()
        sc = ActivityScenario.launch(MainActivity::class.java)
        tap("Sozlamalar"); wait("Umumiy"); shot("7_settings")
        sc.close()
        sc = ActivityScenario.launch(MainActivity::class.java)
        tap("Hujjat"); wait("Yaratish"); shot("8_new")
        sc.close()
    }
}
