package uz.kitobskaner.ui.sign

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.image.ImageUtils
import uz.kitobskaner.image.InkColor
import uz.kitobskaner.image.InkExtractor
import uz.kitobskaner.pdf.PdfSigner
import uz.kitobskaner.pdf.PdfTools
import uz.kitobskaner.pdf.Placement
import uz.kitobskaner.ui.components.ConfirmDialog
import uz.kitobskaner.ui.components.EmptyState
import uz.kitobskaner.ui.components.GradientIcon
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.toast
import uz.kitobskaner.ui.theme.GlassButton
import uz.kitobskaner.ui.theme.GlassCard
import uz.kitobskaner.ui.theme.brandGradient

private class Placed(val file: File, val aspect: Float, val page: Int) {
    var cx by mutableFloatStateOf(0.5f)
    var cy by mutableFloatStateOf(0.75f)
    var w by mutableFloatStateOf(0.32f)
    var rot by mutableFloatStateOf(0f)
    var alpha by mutableFloatStateOf(1f)
    /** Hamma sahifaga qo'yiladi. */
    var all by mutableStateOf(false)

    fun dump() = listOf(file.path, aspect, page, cx, cy, w, rot, alpha, all).joinToString("\n")
    fun copyTo(page: Int) = Placed(file, aspect, page).also { it.cx = cx; it.cy = cy; it.w = w; it.rot = rot; it.alpha = alpha }

    companion object {
        fun load(s: String): Placed? {
            val v = s.split("\n"); if (v.size != 9 || !File(v[0]).exists()) return null
            return Placed(File(v[0]), v[1].toFloat(), v[2].toInt()).apply { cx = v[3].toFloat(); cy = v[4].toFloat(); w = v[5].toFloat(); rot = v[6].toFloat(); alpha = v[7].toFloat(); all = v[8].toBoolean() }
        }
    }
}

/** Matn yoki sanani shaffof rasm qilib tayyorlaydi — u ham imzo kabi istalgan joyga qo'yiladi. */
private fun textStamp(context: android.content.Context, text: String, rgb: Int): File {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = try { android.graphics.Typeface.createFromAsset(context.assets, "fonts/NotoSans-Regular.ttf") } catch (_: Exception) { android.graphics.Typeface.DEFAULT }
        textSize = 120f; color = rgb
    }
    val fm = p.fontMetrics
    val b = Bitmap.createBitmap((p.measureText(text) + 24).toInt().coerceIn(8, 6000), (fm.descent - fm.ascent + 8).toInt(), Bitmap.Config.ARGB_8888)
    Canvas(b).drawText(text, 12f, 4 - fm.ascent, p)
    // keshda emas: ekran qayta ochilganda ham topilsin
    val f = File(File(context.filesDir, "textstamps").apply { mkdirs(); listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() } }, "${System.nanoTime()}.png")
    f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return f
}

/** Imzo, muhr, matn va sanani hujjat (PDF) sahifalariga joylash. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceScreen(src: Uri, onBack: () -> Unit, onDone: (File) -> Unit, onExtract: () -> Unit = {}, onDraw: () -> Unit = {}) {
    val context = LocalContext.current
    val app = App.instance
    val items by app.signatures.items.collectAsState()
    val scope = rememberCoroutineScope()
    var pageCount by remember { mutableIntStateOf(0) }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    var pageBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    // yangi imzo qo'shishga o'tib qaytilganda ham joylashganlar saqlanib qoladi
    val placed = rememberSaveable(saver = listSaver(save = { l -> l.map { it.dump() } }, restore = { l -> mutableStateListOf<Placed>().apply { addAll(l.mapNotNull { Placed.load(it) }) } })) { mutableStateListOf<Placed>() }
    var selected by remember { mutableStateOf<Placed?>(null) }
    var textDialog by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val name = remember(src) { PdfTools.displayName(context, src) }

    val renderer = remember(src) {
        try {
            val fd: ParcelFileDescriptor? = context.contentResolver.openFileDescriptor(src, "r")
            fd?.let { it to PdfRenderer(it) }
        } catch (e: Exception) {
            null
        }
    }
    DisposableEffect(renderer) { onDispose { renderer?.let { (fd, r) -> synchronized(r) { r.close(); fd.close() } } } }
    LaunchedEffect(renderer) { pageCount = renderer?.second?.pageCount ?: 0 }
    LaunchedEffect(renderer, pageIndex) {
        val r = renderer?.second ?: return@LaunchedEffect
        pageBmp = withContext(Dispatchers.IO) {
            try {
                synchronized(r) {
                    r.openPage(pageIndex).use { p ->
                        val k = 1400f / p.width
                        val b = Bitmap.createBitmap(1400, (p.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        b.eraseColor(android.graphics.Color.WHITE)
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        b.asImageBitmap()
                    }
                }
            } catch (_: IllegalStateException) { null } // ekran yopilgan
        }
    }
    val err = stringResource(R.string.error)
    val signedSuffix = stringResource(R.string.signed_suffix)
    fun add(f: File, aspect: Float, w: Float) { val p = Placed(f, aspect, pageIndex); p.w = w; placed += p; selected = p }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (pageCount > 0) "${pageIndex + 1} / $pageCount" else stringResource(R.string.sign_place_doc)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val s = selected
                if (s != null) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (pageCount > 1) FilterChip(s.all, { s.all = !s.all }, label = { Text(stringResource(R.string.on_all_pages)) })
                        FilterChip(false, { val c = s.copyTo(pageIndex); c.cy = (c.cy - .08f).coerceAtLeast(0f); placed += c; selected = c }, label = { Text(stringResource(R.string.duplicate)) }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)) })
                        FilterChip(false, { placed.remove(s); selected = null }, label = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)) })
                    }
                    LabeledSlider(stringResource(R.string.size_label), s.w, .04f..1f) { s.w = it }
                    LabeledSlider(stringResource(R.string.rotate), ((s.rot + 180f) % 360f + 360f) % 360f - 180f, -180f..180f) { s.rot = if (kotlin.math.abs(it) < 3f) 0f else it }
                    LabeledSlider(stringResource(R.string.wm_opacity), s.alpha, .1f..1f) { s.alpha = it }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(items, key = { it.absolutePath }) { f ->
                        val bmp = rememberFileBitmap(f)
                        GlassCard(modifier = Modifier.size(width = 92.dp, height = 60.dp), onClick = { bmp?.let { add(f, it.width.toFloat() / it.height, if (app.signatures.isStamp(f)) .24f else .3f) } }) {
                            if (bmp != null) Image(bmp, null, Modifier.fillMaxSize().background(Color.White).padding(6.dp), contentScale = ContentScale.Fit)
                        }
                    }
                    item { AddTile(Icons.Rounded.Today, stringResource(R.string.add_date)) { textDialog = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.US).format(java.util.Date()) } }
                    item { AddTile(Icons.Rounded.TextFields, stringResource(R.string.add_text)) { textDialog = "" } }
                    item { AddTile(Icons.Rounded.CameraAlt, stringResource(R.string.sign_new_photo), onExtract) }
                    item { AddTile(Icons.Rounded.Draw, stringResource(R.string.sign_new_draw), onDraw) }
                }
                GlassButton(
                    onClick = {
                        busy = true
                        scope.launch(Dispatchers.Main) {
                            try {
                                val out = app.exporter.uniqueFile(app.exporter.safeName("$name ($signedSuffix)"), "pdf")
                                val list = placed.flatMap { p -> (if (p.all) (0 until pageCount).toList() else listOf(p.page)).map { Placement(it, p.file, p.cx, p.cy, p.w, p.aspect, p.rot, p.alpha) } }
                                PdfSigner.apply(context, src, list, out)
                                app.exporter.refreshFiles()
                                onDone(out)
                            } catch (e: Throwable) {
                                toast(context, err + ": " + (e.message ?: ""))
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = placed.isNotEmpty() && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.save), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
            val bmp = pageBmp
            if (renderer == null) Text(stringResource(R.string.err_pdf))
            else if (bmp == null) CircularProgressIndicator()
            else BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                val aspect = bmp.width.toFloat() / bmp.height
                val density = LocalDensity.current
                val boxW = min(maxWidth.value, maxHeight.value * aspect)
                // tortish davomida ekran o'lchami o'zgarsa ham (asboblar paneli ochilganda) yangi qiymat ishlatiladi
                val pw by androidx.compose.runtime.rememberUpdatedState(with(density) { boxW.dp.toPx() })
                val ph by androidx.compose.runtime.rememberUpdatedState(with(density) { boxW.dp.toPx() } / aspect)
                Box(Modifier.size(boxW.dp, (boxW / aspect).dp).background(Color.White).pointerInput(Unit) { detectTapGestures { selected = null } }) {
                    Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    placed.filter { it.page == pageIndex || it.all }.forEach { pl ->
                        val sb = rememberFileBitmap(pl.file)
                        val iw = pl.w * pw
                        val ih = iw / pl.aspect
                        Box(
                            Modifier
                                .offset { IntOffset((pl.cx * pw - iw / 2).roundToInt(), (pl.cy * ph - ih / 2).roundToInt()) }
                                .size(with(density) { iw.toDp() }, with(density) { ih.toDp() })
                                .graphicsLayer { rotationZ = pl.rot }
                                .then(if (selected === pl) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)) else Modifier)
                                .pointerInput(pl) { detectTapGestures { selected = pl } }
                                .pointerInput(pl) {
                                    detectTransformGestures { _, pan, zoom, rotation ->
                                        selected = pl
                                        // barmoq siljishi burilgan rasm o'qlarida keladi — sahifa o'qlariga qaytaramiz
                                        val a = Math.toRadians(pl.rot.toDouble()); val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
                                        pl.cx = (pl.cx + (pan.x * c - pan.y * s) / pw).coerceIn(0f, 1f)
                                        pl.cy = (pl.cy + (pan.x * s + pan.y * c) / ph).coerceIn(0f, 1f)
                                        pl.w = (pl.w * zoom).coerceIn(0.04f, 1f)
                                        pl.rot += rotation
                                    }
                                }
                        ) { if (sb != null) Image(sb, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, alpha = pl.alpha) }
                    }
                }
            }
            if (pageCount > 1) {
                IconButton(onClick = { if (pageIndex > 0) { pageIndex--; selected = null } }, enabled = pageIndex > 0, modifier = Modifier.align(Alignment.CenterStart)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null) }
                IconButton(onClick = { if (pageIndex < pageCount - 1) { pageIndex++; selected = null } }, enabled = pageIndex < pageCount - 1, modifier = Modifier.align(Alignment.CenterEnd)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }
            }
        }
    }
    textDialog?.let { start ->
        var t by remember(start) { mutableStateOf(start) }
        var blue by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { textDialog = null },
            title = { Text(stringResource(R.string.add_text)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(t, { t = it.replace("\n", " ").take(80) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(blue, { blue = true }, label = { Text(stringResource(R.string.ink_blue)) })
                        FilterChip(!blue, { blue = false }, label = { Text(stringResource(R.string.ink_black)) })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = t.isNotBlank(), onClick = {
                    val f = textStamp(context, t.trim(), if (blue) 0xFF1834A8.toInt() else 0xFF121216.toInt())
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
                    val a = o.outWidth.toFloat() / o.outHeight
                    add(f, a, (a * .035f).coerceIn(.06f, .9f))
                    textDialog = null
                }) { Text(stringResource(R.string.add)) }
            },
            dismissButton = { TextButton(onClick = { textDialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (busy) ProgressDialog(stringResource(R.string.preparing), null)
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(84.dp), maxLines = 1)
        Slider(value.coerceIn(range), onChange, valueRange = range, modifier = Modifier.weight(1f).height(32.dp))
    }
}

@Composable
private fun AddTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    GlassCard(Modifier.size(92.dp, 60.dp), onClick = onClick) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
