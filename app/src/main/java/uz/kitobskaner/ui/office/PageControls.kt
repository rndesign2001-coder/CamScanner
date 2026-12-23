package uz.kitobskaner.ui.office

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.kitobskaner.R
import uz.kitobskaner.office.Margins
import uz.kitobskaner.office.PageSpec
import uz.kitobskaner.office.Paper
import uz.kitobskaner.ui.theme.GlassButton
import kotlin.math.abs

/** Tanlov tugmachasi (sokin uslub: tanlangani asosiy rang chegarasi bilan). */
@Composable
internal fun Choice(text: String, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = if (on) c.primary else c.onSurface, maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (on) c.primary.copy(alpha = .08f) else c.surface)
            .border(1.dp, if (on) c.primary else c.outlineVariant, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
internal fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, selected: T?, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, l) -> Choice(l, v == selected) { onPick(v) } }
        }
    }
}

@Composable
internal fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(on, onChange)
    }
}

private fun near(a: Margins, b: Margins) = abs(a.left - b.left) < 1.1 && abs(a.right - b.right) < 1.1 && abs(a.top - b.top) < 1.1 && abs(a.bottom - b.bottom) < 1.1

/** Yo'nalish, qog'oz, hoshiyalar va qo'shimcha sozlamalar — yangi hujjatda ham, tahrirda ham bir xil. [original] — hujjatning hozirgi hoshiyasi. */
@Composable
internal fun PageControls(spec: PageSpec, sheet: Boolean, original: Margins? = null, onSpec: (PageSpec) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.orientation), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OrientationCard(false, !spec.landscape, stringResource(R.string.orient_portrait), Modifier.weight(1f)) { onSpec(spec.copy(landscape = false)) }
                OrientationCard(true, spec.landscape, stringResource(R.string.orient_landscape), Modifier.weight(1f)) { onSpec(spec.copy(landscape = true)) }
            }
        }
        ChoiceRow(
            stringResource(R.string.paper_size),
            (if (spec.paper == null) listOf<Pair<Paper?, String>>(null to stringResource(R.string.current_value)) else emptyList()) +
                Paper.entries.map { it to "${it.label}  ${mm(it.w)}×${mm(it.h)}" },
            spec.paper,
        ) { onSpec(spec.copy(paper = it)) }
        val presets = if (sheet) listOf(
            Margins.SHEET to stringResource(R.string.margin_normal), Margins.SHEET_NARROW to stringResource(R.string.margin_narrow), Margins.SHEET_WIDE to stringResource(R.string.margin_wide),
        ) else listOf(
            Margins.OFFICIAL to stringResource(R.string.margin_official), Margins.NORMAL to stringResource(R.string.margin_normal),
            Margins.NARROW to stringResource(R.string.margin_narrow), Margins.WIDE to stringResource(R.string.margin_wide),
        )
        val custom = original?.takeIf { o -> presets.none { near(it.first, o) } }
        val sel = presets.firstOrNull { near(it.first, spec.margins) }?.first ?: custom
        ChoiceRow(stringResource(R.string.margins), (if (custom != null) listOf(custom to stringResource(R.string.current_value)) else emptyList()) + presets, sel) { onSpec(spec.copy(margins = it)) }
        Text(
            spec.margins.let { stringResource(R.string.margins_mm, mm(it.left), mm(it.right), mm(it.top), mm(it.bottom)) },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column {
            SwitchRow(stringResource(R.string.page_numbers), spec.numbers == true) { onSpec(spec.copy(numbers = it)) }
            if (sheet) {
                SwitchRow(stringResource(R.string.fit_width), spec.fitWidth) { onSpec(spec.copy(fitWidth = it)) }
                SwitchRow(stringResource(R.string.print_grid), spec.gridlines) { onSpec(spec.copy(gridlines = it)) }
            }
        }
    }
}

internal fun mm(v: Double): String = if (abs(v - Math.round(v)) < .06) Math.round(v).toString() else String.format(java.util.Locale.US, "%.1f", v)

@Composable
private fun OrientationCard(land: Boolean, on: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) c.primary.copy(alpha = .08f) else c.surface)
            .border(if (on) 1.5.dp else 1.dp, if (on) c.primary else c.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(50.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(if (land) 48.dp else 34.dp, if (land) 34.dp else 48.dp).background(Color.White, RoundedCornerShape(3.dp))
                    .border(1.5.dp, if (on) c.primary else c.outline, RoundedCornerShape(3.dp)),
            )
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) c.primary else c.onSurface, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Varaqning kichik ko'rinishi: haqiqiy nisbat, hoshiya chiziqlari va mazmun chizgisi ([content] — hoshiya ichidagi maydon). */
@Composable
internal fun PagePreview(wMm: Double, hMm: Double, m: Margins?, numbers: Boolean, box: Dp, content: DrawScope.(Offset, Size) -> Unit) {
    val k = box.value / maxOf(wMm, hMm)
    val primary = MaterialTheme.colorScheme.primary
    Box(Modifier.size((wMm * k).dp, (hMm * k).dp).background(Color.White, RoundedCornerShape(3.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp))) {
        Canvas(Modifier.matchParentSize()) {
            val s = size.width / wMm.toFloat()
            val o = if (m == null) Offset.Zero else Offset(m.left.toFloat() * s, m.top.toFloat() * s)
            val a = if (m == null) size else Size((size.width - (m.left + m.right).toFloat() * s).coerceAtLeast(4f), (size.height - (m.top + m.bottom).toFloat() * s).coerceAtLeast(4f))
            if (m != null) drawRect(primary.copy(alpha = .45f), o, a, style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
            content(o, a)
            if (numbers) drawCircle(Color(0xFF858B98), 2.5f * density, Offset(size.width / 2, size.height - (m?.bottom ?: 12.0).toFloat() * s / 2))
        }
    }
}

/** Tahrirdagi hujjatning sahifa sozlamalari (hozirgi qiymatlardan boshlanadi). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageSetupSheet(initial: PageSpec, sheet: Boolean, onDismiss: () -> Unit, onApply: (PageSpec) -> Unit) {
    var spec by remember(initial) { mutableStateOf(initial) }
    var header by remember(initial) { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.page_setup), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            PageControls(spec, sheet, initial.margins) { spec = it }
            OutlinedTextField(header, { header = it }, label = { Text(stringResource(R.string.header_text)) }, placeholder = { Text(stringResource(R.string.header_keep)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(stringResource(if (sheet) R.string.page_note_xlsx else R.string.page_note_docx), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            GlassButton(onClick = {
                onApply(spec.copy(numbers = if (spec.numbers == initial.numbers) null else spec.numbers, header = header.trim().ifEmpty { null }))
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.apply), fontWeight = FontWeight.SemiBold) }
        }
    }
}
