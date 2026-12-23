package uz.kitobskaner.ui.office

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.office.Margins
import uz.kitobskaner.office.NewDoc
import uz.kitobskaner.office.PageSpec
import uz.kitobskaner.office.Paper
import uz.kitobskaner.ui.components.AppIcon
import uz.kitobskaner.ui.components.AppIconView
import uz.kitobskaner.ui.components.toast
import uz.kitobskaner.ui.theme.GlassButton

/** Oxirgi tanlangan sozlamalar keyingi safar uchun eslab qolinadi. */
internal class NewDocPrefs(c: Context) {
    private val p = c.getSharedPreferences("newdoc", Context.MODE_PRIVATE)
    fun spec(kind: String): PageSpec {
        val sheet = kind == "xlsx"
        val m = p.getString("$kind.m", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 4 }
        return PageSpec(
            Paper.entries.firstOrNull { it.name == p.getString("$kind.paper", null) } ?: Paper.A4, p.getBoolean("$kind.land", false),
            m?.let { Margins(it[0], it[1], it[2], it[3]) } ?: if (sheet) Margins.SHEET else Margins.OFFICIAL,
            p.getBoolean("$kind.num", false), null, p.getBoolean("$kind.fit", true), p.getBoolean("$kind.grid", false),
        )
    }
    fun save(kind: String, s: PageSpec) = p.edit().putString("$kind.paper", s.paper?.name).putBoolean("$kind.land", s.landscape)
        .putString("$kind.m", listOf(s.margins.top, s.margins.right, s.margins.bottom, s.margins.left).joinToString(",")).putBoolean("$kind.num", s.numbers == true)
        .putBoolean("$kind.fit", s.fitWidth).putBoolean("$kind.grid", s.gridlines).apply()
    var font: String
        get() = p.getString("font", null) ?: "Times New Roman"
        set(v) = p.edit().putString("font", v).apply()
    var size: Float
        get() = p.getFloat("size", 14f)
        set(v) = p.edit().putFloat("size", v).apply()
    var line: Float
        get() = p.getFloat("line", 1.15f)
        set(v) = p.edit().putFloat("line", v).apply()
    var slide: String
        get() = p.getString("slide", null) ?: "WIDE"
        set(v) = p.edit().putString("slide", v).apply()
}

private val INK = Color(0xFFB9C0CC)

/** Yangi hujjat: tur, blanka, qog'oz va yo'nalish tanlanadi — fayl faqat "Yaratish" bosilganda paydo bo'ladi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewDocScreen(startKind: String, startTemplate: String = "", onBack: () -> Unit, onCreated: (Uri) -> Unit) {
    val context = LocalContext.current
    val app = App.instance
    val scope = rememberCoroutineScope()
    val prefs = remember { NewDocPrefs(context) }
    var kind by rememberSaveable { mutableStateOf(startKind.takeIf { it in setOf("docx", "xlsx", "pptx") } ?: "docx") }
    var name by rememberSaveable { mutableStateOf("") }
    var tplName by rememberSaveable { mutableStateOf(startTemplate) }
    val templates = NewDoc.Template.entries.filter { it.kind == kind }
    val tpl = templates.firstOrNull { it.name == tplName } ?: templates.firstOrNull()
    var word by remember { mutableStateOf(prefs.spec("docx")) }
    var excel by remember { mutableStateOf(prefs.spec("xlsx").let { if (startTemplate == NewDoc.Template.XLS_ATTENDANCE.name) it.copy(landscape = true, fitWidth = true) else it }) }
    val spec = if (kind == "xlsx") excel else word
    var font by rememberSaveable { mutableStateOf(prefs.font) }
    var size by rememberSaveable { mutableStateOf(prefs.size) }
    var line by rememberSaveable { mutableStateOf(prefs.line) }
    var sheets by rememberSaveable { mutableIntStateOf(1) }
    var slide by rememberSaveable { mutableStateOf(prefs.slide) }
    var busy by remember { mutableStateOf(false) }
    val defName = stringResource(R.string.new_doc_name)
    val fail = stringResource(R.string.op_failed)
    val tplTitle = tpl?.let { stringResource(title(it)) } ?: ""

    fun create() {
        if (busy) return
        busy = true
        scope.launch(Dispatchers.Main) {
            try {
                val lang = context.resources.configuration.locales[0].language.let { if (it == "ru" || it == "en") it else "uz" }
                val f = withContext(Dispatchers.IO) {
                    val bytes = when (kind) {
                        "xlsx" -> NewDoc.excel(tpl ?: NewDoc.Template.XLS_BLANK, excel, lang, sheets)
                        // 16:9 shablon (python-pptx standart shabloni asosida, MIT)
                        "pptx" -> NewDoc.slides(context.assets.open("templates/blank.pptx").use { it.readBytes() }, NewDoc.Slide.valueOf(slide))
                        else -> NewDoc.word(tpl ?: NewDoc.Template.DOC_BLANK, word, NewDoc.WordStyle(font, size.toDouble(), Math.round(line * 100) / 100.0), lang)
                    }
                    val ex = app.exporter
                    val auto = if (tpl == null || tpl.name.endsWith("BLANK")) defName else tplTitle
                    ex.uniqueFile(ex.safeName(name.trim().removeSuffix(".$kind").ifBlank { auto }), kind).also { it.writeBytes(bytes) }
                }
                if (kind != "pptx") prefs.save(kind, spec)
                prefs.font = font; prefs.size = size; prefs.line = line; prefs.slide = slide
                app.exporter.refreshFiles()
                onCreated(Uri.fromFile(f))
            } catch (e: Exception) {
                android.util.Log.e("NewDoc", "create", e)
                toast(context, fail)
                busy = false
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(stringResource(R.string.new_document), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().imePadding()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GlassButton(onClick = { create() }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.create), fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Triple("docx", AppIcon.WORD, R.string.cat_word), Triple("xlsx", AppIcon.EXCEL, R.string.cat_excel), Triple("pptx", AppIcon.PPT, R.string.cat_ppt)).forEach { (k, ic, l) ->
                    val on = kind == k
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
                            .border(if (on) 1.5.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .clickable { kind = k; tplName = "" }.padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AppIconView(ic, 32.dp)
                        Text(stringResource(l), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            // ko'rinish
            Box(
                Modifier.fillMaxWidth().height(184.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (kind == "pptx") {
                    val s = NewDoc.Slide.valueOf(slide)
                    PagePreview(s.cx / 36000.0, s.cy / 36000.0, null, false, 160.dp) { _, _ -> }
                } else {
                    val p = spec.paper ?: Paper.A4
                    PagePreview(if (spec.landscape) p.h else p.w, if (spec.landscape) p.w else p.h, spec.margins, spec.numbers == true, 162.dp) { o, a -> if (tpl != null) sketch(tpl, o, a) }
                }
            }
            OutlinedTextField(
                name, { name = it }, label = { Text(stringResource(R.string.file_name)) }, singleLine = true, shape = RoundedCornerShape(10.dp),
                placeholder = { Text(if (tpl == null || tpl.name.endsWith("BLANK")) defName else tplTitle) }, suffix = { Text(".$kind") }, modifier = Modifier.fillMaxWidth(),
            )
            if (tpl != null) ChoiceRow(stringResource(R.string.blank_type), templates.map { it to stringResource(title(it)) }, tpl) {
                tplName = it.name
                // davomat jadvali 31 kunlik — yotiq varaqqa mos
                if (it == NewDoc.Template.XLS_ATTENDANCE) excel = excel.copy(landscape = true, fitWidth = true)
            }
            if (kind == "pptx") ChoiceRow(
                stringResource(R.string.slide_size),
                listOf("WIDE" to stringResource(R.string.slide_wide), "STANDARD" to stringResource(R.string.slide_std), "A4_LAND" to stringResource(R.string.slide_a4l), "A4_PORT" to stringResource(R.string.slide_a4p)), slide,
            ) { slide = it }
            else PageControls(spec, kind == "xlsx") { if (kind == "xlsx") excel = it else word = it }
            if (kind == "docx") {
                ChoiceRow(stringResource(R.string.font), listOf("Times New Roman", "Calibri", "Arial", "Georgia", "Tahoma").map { it to it }, font) { font = it }
                ChoiceRow(stringResource(R.string.font_size), listOf(11f, 12f, 13f, 14f, 16f).map { it to mm(it.toDouble()) }, size) { size = it }
                ChoiceRow(stringResource(R.string.line_spacing), listOf(1f to "1.0", 1.15f to "1.15", 1.5f to "1.5", 2f to "2.0"), line) { line = it }
            }
            if (kind == "xlsx" && tpl == NewDoc.Template.XLS_BLANK) ChoiceRow(stringResource(R.string.sheet_count), listOf(1, 2, 3, 5).map { it to "$it" }, sheets) { sheets = it }
            Text(stringResource(if (kind == "pptx") R.string.new_note_ppt else R.string.new_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun title(t: NewDoc.Template) = when (t) {
    NewDoc.Template.DOC_BLANK, NewDoc.Template.XLS_BLANK -> R.string.tpl_blank
    NewDoc.Template.DOC_APPLICATION -> R.string.tpl_application
    NewDoc.Template.DOC_LETTER -> R.string.tpl_letter
    NewDoc.Template.DOC_RESUME -> R.string.tpl_resume
    NewDoc.Template.DOC_CONTRACT -> R.string.tpl_contract
    NewDoc.Template.XLS_BUDGET -> R.string.tpl_budget
    NewDoc.Template.XLS_INVOICE -> R.string.tpl_invoice
    NewDoc.Template.XLS_ATTENDANCE -> R.string.tpl_attendance
}

@Composable
internal fun templateTitle(t: NewDoc.Template) = stringResource(title(t))

/** Rangli hoshiyali kichik blanka ko'rinishi; [t] null bo'lsa — bo'sh slayd. */
@Composable
internal fun TemplateThumb(t: NewDoc.Template?, modifier: Modifier) {
    val c = when (t?.kind) { "docx" -> Color(0xFF2F7BF6); "xlsx" -> Color(0xFF10B06B); else -> Color(0xFFFF8A1F) }
    Box(modifier.height(140.dp).background(c.copy(alpha = if (t?.kind == "docx") .22f else .85f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        if (t == null) PagePreview(160.0, 90.0, null, false, 92.dp) { o, a ->
            drawRect(Color(0xFFFFB36B), Offset(o.x + a.width * .2f, o.y + a.height * .36f), Size(a.width * .6f, a.height * .1f))
            drawRect(INK, Offset(o.x + a.width * .3f, o.y + a.height * .56f), Size(a.width * .4f, a.height * .05f))
        }
        else PagePreview(210.0, 297.0, if (t.kind == "xlsx") Margins.SHEET else Margins(18.0, 16.0, 18.0, 16.0), false, 120.dp) { o, a -> sketch(t, o, a) }
    }
}

/** Blanka tuzilishining soddalashtirilgan chizmasi. */
private fun DrawScope.sketch(t: NewDoc.Template, o: Offset, a: Size) {
    val u = 5f * density
    fun ln(x: Float, y: Float, w: Float, bold: Boolean = false) {
        if (y + u < a.height) drawRect(if (bold) Color(0xFF7C8596) else INK, Offset(o.x + a.width * x, o.y + y), Size(a.width * w, if (bold) 2.4f * density else 1.4f * density))
    }
    fun grid(top: Float, cols: Int, rows: Int, first: Float = .1f) {
        val h = minOf(a.height - top, rows * 2 * u); if (h <= u) return
        val n = (h / (2 * u)).toInt().coerceAtLeast(1)
        drawRect(Color(0xFFE6ECF8), Offset(o.x, o.y + top), Size(a.width, 2 * u))
        for (r in 0..n) drawLine(INK, Offset(o.x, o.y + top + r * 2 * u), Offset(o.x + a.width, o.y + top + r * 2 * u), .8f * density)
        for (c in 0..cols) { val x = if (c == 0) 0f else first + (1 - first) * (c - 1f) / (cols - 1).coerceAtLeast(1); drawLine(INK, Offset(o.x + a.width * x, o.y + top), Offset(o.x + a.width * x, o.y + top + n * 2 * u), .8f * density) }
        drawLine(INK, Offset(o.x + a.width, o.y + top), Offset(o.x + a.width, o.y + top + n * 2 * u), .8f * density)
    }
    when (t) {
        NewDoc.Template.DOC_BLANK -> drawLine(Color(0xFF2563EB), o, Offset(o.x, o.y + 2.4f * u), 1.4f * density)
        NewDoc.Template.XLS_BLANK -> grid(0f, 6, 60, .17f)
        NewDoc.Template.DOC_APPLICATION -> { for (i in 0..3) ln(.52f, i * 1.5f * u, .48f); ln(.38f, 8 * u, .24f, true); for (i in 0..3) ln(if (i == 0) .1f else 0f, (10.5f + i * 1.5f) * u, if (i == 3) .5f else if (i == 0) .9f else 1f); ln(0f, 19 * u, .2f); ln(.7f, 19 * u, .3f) }
        NewDoc.Template.DOC_LETTER -> { ln(.2f, 0f, .6f, true); ln(0f, 3 * u, .3f); ln(.6f, 3 * u, .4f); for (i in 0..7) ln(if (i == 0) .1f else 0f, (7 + i * 1.5f) * u, if (i == 7) .4f else if (i == 0) .9f else 1f); ln(0f, 22 * u, .4f) }
        NewDoc.Template.DOC_RESUME -> { ln(0f, 0f, .5f, true); ln(0f, 1.8f * u, .7f); for (s in 0..3) { ln(0f, (5 + s * 6) * u, .3f, true); for (i in 1..2) ln(0f, (5 + s * 6 + i * 1.6f) * u, .8f) } }
        NewDoc.Template.DOC_CONTRACT -> { ln(.3f, 0f, .4f, true); ln(0f, 2.5f * u, .25f); ln(.75f, 2.5f * u, .25f); for (s in 0..3) { ln(.35f, (5 + s * 6) * u, .3f, true); for (i in 1..3) ln(0f, (5 + s * 6 + i * 1.4f) * u, 1f) } }
        NewDoc.Template.XLS_BUDGET -> { ln(.3f, 0f, .4f, true); grid(3 * u, 4, 14, .4f) }
        NewDoc.Template.XLS_INVOICE -> { ln(.3f, 0f, .4f, true); for (i in 1..3) ln(0f, i * 1.5f * u, .45f); grid(7 * u, 6, 12) }
        NewDoc.Template.XLS_ATTENDANCE -> { ln(.35f, 0f, .3f, true); grid(3 * u, 20, 16, .22f) }
    }
}
