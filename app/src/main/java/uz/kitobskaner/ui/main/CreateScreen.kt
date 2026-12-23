package uz.kitobskaner.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.kitobskaner.R
import uz.kitobskaner.office.NewDoc
import uz.kitobskaner.ui.components.AppGlyph
import uz.kitobskaner.ui.components.AppIcon
import uz.kitobskaner.ui.components.BrandCard
import uz.kitobskaner.ui.components.foldCorner
import uz.kitobskaner.ui.files.ListCard
import uz.kitobskaner.ui.files.PlaceRow
import uz.kitobskaner.ui.files.RowLine
import uz.kitobskaner.ui.files.SectionBar
import uz.kitobskaner.ui.office.TemplateThumb
import uz.kitobskaner.ui.office.templateTitle
import uz.kitobskaner.ui.theme.GlassCard

/** Yaratish amallari: bosh sahifa, "Yaratish" bo'limi va pastki oyna bir xil ishlaydi. */
class CreateActions(
    /** tur (docx/xlsx/pptx) va blanka nomi (bo'sh — oddiy) */
    val doc: (String, String) -> Unit,
    val txt: () -> Unit,
    val scan: () -> Unit,
    val imagesPdf: () -> Unit,
    val filePdf: () -> Unit,
)

private class CreateItem(val icon: AppIcon, val title: Int, val sub: Int, val act: () -> Unit)

@Composable
private fun CreateCard(it: CreateItem, modifier: Modifier) {
    GlassCard(modifier.foldCorner(MaterialTheme.colorScheme.primary)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = it.act).padding(vertical = 14.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AppGlyph(it.icon, 44.dp)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(it.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(it.sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CreateGrid(a: CreateActions, onPdf: () -> Unit, modifier: Modifier = Modifier) {
    val items = listOf(
        CreateItem(AppIcon.WORD, R.string.chip_doc, R.string.q_document) { a.doc("docx", "") },
        CreateItem(AppIcon.PPT, R.string.chip_ppt, R.string.q_slides) { a.doc("pptx", "") },
        CreateItem(AppIcon.EXCEL, R.string.chip_xls, R.string.q_sheet) { a.doc("xlsx", "") },
        CreateItem(AppIcon.PDF, R.string.cat_pdf, R.string.pdf_create_sub, onPdf),
        CreateItem(AppIcon.RESUME, R.string.tpl_resume, R.string.resume_sub) { a.doc("docx", NewDoc.Template.DOC_RESUME.name) },
        CreateItem(AppIcon.TXT, R.string.chip_txt, R.string.txt_sub, a.txt),
        CreateItem(AppIcon.SCAN, R.string.scanner, R.string.scanner_sub, a.scan),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.take(6).chunked(3).forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { CreateCard(it, Modifier.weight(1f)) } }
        }
        val s = items.last()
        GlassCard(Modifier.fillMaxWidth()) { PlaceRow(s.icon, stringResource(s.title), stringResource(s.sub), onClick = s.act) }
    }
}

/** PDF qanday yaratilishi: rasmlardan, fayldan yoki skanerlab. */
@Composable
private fun PdfChoices(a: CreateActions) = ListCard {
    PlaceRow(AppIcon.GALLERY, stringResource(R.string.tool_images_pdf), stringResource(R.string.tool_images_pdf_sub), onClick = a.imagesPdf)
    RowLine()
    PlaceRow(AppIcon.CONVERT, stringResource(R.string.pdf_from_file), stringResource(R.string.pdf_from_file_sub), onClick = a.filePdf)
    RowLine()
    PlaceRow(AppIcon.SCAN, stringResource(R.string.pdf_from_scan), stringResource(R.string.pdf_from_scan_sub), onClick = a.scan)
}

/** "Nima yaratamiz?" pastki oynasi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSheet(a: CreateActions, startPdf: Boolean = false, onDismiss: () -> Unit) {
    var pdf by remember { mutableStateOf(startPdf) }
    fun then(f: () -> Unit): () -> Unit = { onDismiss(); f() }
    val w = CreateActions({ k, t -> onDismiss(); a.doc(k, t) }, then(a.txt), then(a.scan), then(a.imagesPdf), then(a.filePdf))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 18.dp).navigationBarsPadding()) {
            Text(stringResource(if (pdf) R.string.pdf_how else R.string.create_what), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp))
            if (pdf) PdfChoices(w) else CreateGrid(w, onPdf = { pdf = true })
        }
    }
}

/** "Yaratish" bo'limi: turlar, fayldan PDF va tayyor blankalar. */
@Composable
fun CreateTab(a: CreateActions, onPdf: () -> Unit) {
    var all by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                Text(stringResource(R.string.create), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.create_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { CreateGrid(a, onPdf, Modifier.padding(horizontal = 16.dp)) }
        item {
            BrandCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.pdf_from_file), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.pdf_from_file_sub), style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(.62f))
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable(onClick = a.filePdf).padding(horizontal = 18.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.pick_file), color = Color(0xFF049A78), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        item { SectionBar(stringResource(R.string.templates), stringResource(if (all) R.string.show_less else R.string.see_all_short)) { all = !all } }
        val list: List<NewDoc.Template?> = listOf(NewDoc.Template.DOC_RESUME, null, NewDoc.Template.XLS_BUDGET) +
            if (all) listOf(NewDoc.Template.DOC_APPLICATION, NewDoc.Template.DOC_LETTER, NewDoc.Template.DOC_CONTRACT, NewDoc.Template.XLS_INVOICE, NewDoc.Template.XLS_ATTENDANCE) else emptyList()
        list.chunked(3).forEach { r ->
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    r.forEach { t ->
                        // null — bo'sh taqdimot
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { if (t == null) a.doc("pptx", "") else a.doc(t.kind, t.name) }) {
                            TemplateThumb(t, Modifier.fillMaxWidth())
                            Text(if (t == null) stringResource(R.string.q_slides) else templateTitle(t), style = MaterialTheme.typography.labelLarge, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(4.dp))
                        }
                    }
                    repeat(3 - r.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
