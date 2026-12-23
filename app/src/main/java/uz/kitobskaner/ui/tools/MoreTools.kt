package uz.kitobskaner.ui.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.image.ImageUtils
import uz.kitobskaner.image.QrCodes
import uz.kitobskaner.pdf.IdCardPdf
import uz.kitobskaner.pdf.PdfEdit
import uz.kitobskaner.pdf.PdfStamp
import uz.kitobskaner.pdf.PdfTools
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.rememberPageSource
import uz.kitobskaner.ui.components.toast
import uz.kitobskaner.ui.theme.GlassButton
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolFrame(title: String, onBack: () -> Unit, action: String?, enabled: Boolean, onAction: () -> Unit, body: @Composable () -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(title) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            if (action != null) Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                GlassButton(onClick = onAction, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text(action, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { body() }
    }
}

@Composable
private fun <T> Pick(label: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, l) -> FilterChip(v == value, { onPick(v) }, label = { Text(l) }) }
        }
    }
}

/** Guvohnoma: old va orqa tomoni bitta A4 varaqda, haqiqiy o'lchamda. */
@Composable
fun IdCardScreen(onBack: () -> Unit, onDone: (File) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var front by rememberSaveable { mutableStateOf<String?>(null) }
    var back by rememberSaveable { mutableStateOf<String?>(null) }
    var rotF by rememberSaveable { mutableIntStateOf(0) }
    var rotB by rememberSaveable { mutableIntStateOf(0) }
    var side by rememberSaveable { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableStateOf(IdCardPdf.Kind.CARD) }
    var gray by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val err = stringResource(R.string.pdf_edit_error)
    val source = rememberPageSource { uris ->
        if (side == 0) {
            front = uris[0].toString(); rotF = 0
            if (uris.size > 1) { back = uris[1].toString(); rotB = 0 }
        } else { back = uris[0].toString(); rotB = 0 }
    }
    ToolFrame(stringResource(R.string.tool_idcard), onBack, stringResource(R.string.idcard_make), front != null && !busy, {
        busy = true
        scope.launch {
            try {
                val ex = App.instance.exporter
                val out = ex.uniqueFile(ex.safeName(context.getString(R.string.tool_idcard)), "pdf")
                IdCardPdf.write(context, listOfNotNull(front?.let { Uri.parse(it) to rotF }, back?.let { Uri.parse(it) to rotB }), kind, gray, out)
                ex.refreshFiles()
                onDone(out)
            } catch (e: Throwable) {
                toast(context, err)
            } finally {
                busy = false
            }
        }
    }) {
        Text(stringResource(R.string.idcard_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (i in 0..1) {
            val uri = if (i == 0) front else back
            Text(stringResource(if (i == 0) R.string.idcard_front else R.string.idcard_back), style = MaterialTheme.typography.titleSmall)
            Box(
                Modifier.fillMaxWidth().aspectRatio(kind.w / kind.h).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)).clickable { side = i; source.scan() },
                contentAlignment = Alignment.Center,
            ) {
                if (uri == null) Icon(Icons.Rounded.CameraAlt, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                else AsyncImage(Uri.parse(uri), null, Modifier.fillMaxSize().rotate((if (i == 0) rotF else rotB).toFloat()), contentScale = ContentScale.Fit)
            }
            Row {
                TextButton(onClick = { side = i; source.scan() }) { Icon(Icons.Rounded.CameraAlt, null); Text(stringResource(R.string.tool_scan), Modifier.padding(start = 6.dp)) }
                TextButton(onClick = { side = i; source.gallery() }) { Icon(Icons.Rounded.Image, null); Text(stringResource(R.string.from_gallery), Modifier.padding(start = 6.dp)) }
                if (uri != null) IconButton(onClick = { if (i == 0) rotF = (rotF + 90) % 360 else rotB = (rotB + 90) % 360 }) { Icon(Icons.Rounded.RotateRight, stringResource(R.string.orientation)) }
            }
        }
        Pick(stringResource(R.string.page_size), listOf(IdCardPdf.Kind.CARD to stringResource(R.string.idcard_card), IdCardPdf.Kind.PASSPORT to stringResource(R.string.idcard_passport)), kind) { kind = it }
        Pick(stringResource(R.string.idcard_color), listOf(false to stringResource(R.string.idcard_colored), true to stringResource(R.string.idcard_gray)), gray) { gray = it }
    }
    if (busy) ProgressDialog(stringResource(R.string.preparing), null)
}

/** PDF'ga suv belgisi ("watermark") yoki sahifa raqamlari ("numbers"). */
@Composable
fun PdfStampScreen(mode: String, onBack: () -> Unit, onDone: (File) -> Unit, initial: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mark = mode == "watermark"
    var file by rememberSaveable { mutableStateOf(initial) } // doim PDF (Word/Excel/rasm avval PDF'ga aylantiriladi)
    var busy by remember { mutableStateOf(false) }
    val convErr = stringResource(R.string.convert_failed)
    val passMsg = stringResource(R.string.pdf_password_first)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch(Dispatchers.Main) {
            busy = true
            try { file = uz.kitobskaner.pdf.PdfSource.of(context, u).toString() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: uz.kitobskaner.pdf.PdfSource.PasswordException) { toast(context, passMsg) }
            catch (e: Throwable) { toast(context, convErr) }
            finally { busy = false }
        }
    }
    var asked by rememberSaveable { mutableStateOf(initial != null) }
    LaunchedEffect(Unit) { if (!asked) { asked = true; picker.launch(arrayOf("*/*")) } }

    var useImage by rememberSaveable { mutableStateOf(false) }
    var imageUri by rememberSaveable { mutableStateOf<String?>(null) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var imageW by rememberSaveable { mutableFloatStateOf(.5f) }
    var pages by rememberSaveable { mutableIntStateOf(0) }
    var pickSign by remember { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) imageUri = u.toString() }
    LaunchedEffect(imageUri) { image = imageUri?.let { u -> withContext(Dispatchers.IO) { ImageUtils.decodeUri(context, Uri.parse(u), 1200) } } }
    var page by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file) { page = file?.let { uz.kitobskaner.pdf.PdfSource.firstPage(context, Uri.parse(it), 900) } }

    val defText = stringResource(R.string.wm_default)
    var text by rememberSaveable { mutableStateOf(defText) }
    var size by rememberSaveable { mutableFloatStateOf(64f) }
    var opacity by rememberSaveable { mutableFloatStateOf(.2f) }
    var angle by rememberSaveable { mutableFloatStateOf(45f) }
    var tiled by rememberSaveable { mutableStateOf(false) }
    var color by rememberSaveable { mutableIntStateOf(0xE5484D) }

    var style by rememberSaveable { mutableStateOf("1") }
    var pos by rememberSaveable { mutableStateOf("bc") }
    var start by rememberSaveable { mutableStateOf("1") }
    var skip by rememberSaveable { mutableStateOf(false) }

    fun markOf() = PdfStamp.Mark(text.trim(), if (tiled) size * .45f else size, opacity, angle, tiled, color, if (useImage) image else null, imageW, pages)

    val err = stringResource(R.string.pdfop_error)
    val title = stringResource(if (mark) R.string.tool_watermark else R.string.tool_numbers)
    ToolFrame(title, onBack, stringResource(R.string.save), file != null && !busy && (if (mark) (if (useImage) image != null else text.isNotBlank()) else start.toIntOrNull() != null), {
        busy = true
        scope.launch {
            try {
                val u = Uri.parse(file)
                val ex = App.instance.exporter
                val out = ex.uniqueFile(ex.safeName(PdfTools.displayName(context, u) + " ($title)"), "pdf")
                PdfEdit.stamp(
                    context, u,
                    if (mark) markOf() else null,
                    if (mark) null else PdfStamp.Numbers(style, pos, 11f, start.toInt(), skip), out,
                )
                ex.refreshFiles()
                onDone(out)
            } catch (e: Throwable) {
                toast(context, err)
            } finally {
                busy = false
            }
        }
    }) {
        GlassButton(onClick = { picker.launch(arrayOf("*/*")) }, filled = false, modifier = Modifier.fillMaxWidth()) {
            Text(file?.let { PdfTools.displayName(context, Uri.parse(it)) } ?: stringResource(R.string.choose_document), maxLines = 1)
        }
        if (mark) {
            // jonli ko'rinish: hujjatning birinchi sahifasi ustida, PDF'ga yoziladigan hisob bilan
            val pg = page
            val pw = 595f; val ph = if (pg != null) pw * pg.height / pg.width else 842f
            val tf = remember { try { android.graphics.Typeface.createFromAsset(context.assets, "fonts/NotoSans-Bold.ttf") } catch (_: Exception) { android.graphics.Typeface.DEFAULT_BOLD } }
            val m = markOf()
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth(if (ph > pw) .62f else .95f).aspectRatio(pw / ph).clip(RoundedCornerShape(6.dp)).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))) {
                    val c = drawContext.canvas.nativeCanvas
                    if (pg != null) c.drawBitmap(pg, null, android.graphics.RectF(0f, 0f, this.size.width, this.size.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    if (!useImage || image != null) if (pages != 2) PdfStamp.preview(c, pw, ph, this.size.width / pw, tf, m)
                }
            }
            Pick(stringResource(R.string.wm_kind), listOf(false to stringResource(R.string.wm_kind_text), true to stringResource(R.string.wm_kind_image)), useImage) { useImage = it }
            if (useImage) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, filled = image == null, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.wm_pick_image)) }
                    GlassButton(onClick = { pickSign = true }, filled = false, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.sign_kind_stamp)) }
                }
                Text(stringResource(R.string.size_label) + "  ${(imageW * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                Slider(imageW, { imageW = it }, valueRange = .1f..1f)
            } else OutlinedTextField(text, { text = it.replace("\n", " ").take(60) }, label = { Text(stringResource(R.string.wm_text)) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            Pick(stringResource(R.string.wm_pages), listOf(0 to stringResource(R.string.on_all_pages), 1 to stringResource(R.string.wm_first), 2 to stringResource(R.string.wm_not_first)), pages) { pages = it }
            Pick(stringResource(R.string.wm_layout), listOf(false to stringResource(R.string.wm_single), true to stringResource(R.string.wm_tiled)), tiled) { tiled = it }
            Pick(stringResource(R.string.wm_angle), listOf(0f to "0°", 30f to "30°", 45f to "45°", 90f to "90°"), angle) { angle = it }
            if (!useImage) {
                Text(stringResource(R.string.text_size) + "  ${size.toInt()}", style = MaterialTheme.typography.labelLarge)
                Slider(size, { size = it }, valueRange = 24f..140f)
            }
            Text(stringResource(R.string.wm_opacity) + "  ${(opacity * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            Slider(opacity, { opacity = it }, valueRange = .05f..1f)
            if (!useImage) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (c in listOf(0xE5484D, 0x2563EB, 0x16A36A, 0x858B98, 0x17191F)) Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF000000.toInt() or c)).border(if (c == color) 4.dp else 0.dp, if (c == color) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, CircleShape).clickable { color = c },
                )
            }
        } else {
            Pick(stringResource(R.string.pn_style), listOf("1" to "1", "1/n" to "1 / 12", "-1-" to "– 1 –"), style) { style = it }
            Pick(stringResource(R.string.pn_bottom), listOf("bl" to stringResource(R.string.pn_left), "bc" to stringResource(R.string.pn_center), "br" to stringResource(R.string.pn_right)), pos) { pos = it }
            Pick(stringResource(R.string.pn_top), listOf("tl" to stringResource(R.string.pn_left), "tc" to stringResource(R.string.pn_center), "tr" to stringResource(R.string.pn_right)), pos) { pos = it }
            OutlinedTextField(start, { t -> start = t.filter { it.isDigit() }.take(5) }, label = { Text(stringResource(R.string.pn_start)) }, singleLine = true, shape = RoundedCornerShape(18.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pn_skip_first), Modifier.weight(1f))
                Switch(skip, { skip = it })
            }
        }
    }
    if (pickSign) uz.kitobskaner.ui.sign.SignaturePicker(onDismiss = { pickSign = false }) { f -> pickSign = false; imageUri = Uri.fromFile(f).toString() }
    if (busy) ProgressDialog(stringResource(R.string.preparing), null)
}

/** QR va shtrix-kod: kameradan yoki rasmdan o'qish, matndan QR yasash. Hammasi telefonda, internetsiz. */
@Composable
fun QrScreen(onBack: () -> Unit, onDone: (File) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var make by rememberSaveable { mutableStateOf(false) }
    var found by rememberSaveable { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var qr by remember { mutableStateOf<Bitmap?>(null) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
    val none = stringResource(R.string.qr_none)
    val copied = stringResource(R.string.copied)
    val err = stringResource(R.string.pdfop_error)
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch {
            val r = withContext(Dispatchers.Default) { ImageUtils.decodeUri(context, u, 2000)?.let { QrCodes.read(it) } }
            if (r == null) toast(context, none) else found = r
        }
    }
    LaunchedEffect(text, make) {
        delay(200)
        qr = if (!make || text.isBlank()) null else withContext(Dispatchers.Default) { QrCodes.make(text.trim(), 900) }
    }

    ToolFrame(stringResource(R.string.tool_qr), onBack, if (make) stringResource(R.string.save) else null, qr != null, {
        val b = qr
        if (b != null) scope.launch {
            try {
                val ex = App.instance.exporter
                val f = ex.uniqueFile("QR", "png")
                withContext(Dispatchers.IO) { f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                ex.refreshFiles()
                onDone(f)
            } catch (e: Exception) {
                toast(context, err)
            }
        }
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!make, { make = false }, label = { Text(stringResource(R.string.qr_read)) })
            FilterChip(make, { make = true }, label = { Text(stringResource(R.string.qr_make)) })
        }
        if (make) {
            OutlinedTextField(text, { text = it.take(1200) }, label = { Text(stringResource(R.string.qr_text)) }, minLines = 2, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
            qr?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))) }
        } else {
            val res = found
            if (res == null) {
                if (granted) {
                    val executor = remember { Executors.newSingleThreadExecutor() }
                    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
                    DisposableEffect(Unit) { onDispose { provider?.unbindAll(); executor.shutdown() } }
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).also { view ->
                                view.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    try {
                                        val p = future.get()
                                        provider = p
                                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                                        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                                        analysis.setAnalyzer(executor) { img ->
                                            val r = try { QrCodes.read(img) } catch (_: Exception) { null } finally { img.close() }
                                            if (r != null) ContextCompat.getMainExecutor(ctx).execute { if (found == null) found = r }
                                        }
                                        p.unbindAll()
                                        p.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                                    } catch (_: Exception) {
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)),
                    )
                    Text(stringResource(R.string.qr_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else GlassButton(onClick = { permission.launch(Manifest.permission.CAMERA) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.qr_camera)) }
                GlassButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, filled = false, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Image, null)
                    Text(stringResource(R.string.from_gallery), Modifier.padding(start = 8.dp))
                }
            } else {
                Text(stringResource(R.string.qr_result), style = MaterialTheme.typography.titleMedium)
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp)) { SelectionContainer { Text(res) } }
                val link = res.trim().takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                if (link != null) GlassButton(onClick = {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { toast(context, err) }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_link)) }
                GlassButton(onClick = {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("QR", res))
                    toast(context, copied)
                }, filled = false, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.copy)) }
                GlassButton(onClick = {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, res), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, filled = false, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share)) }
                TextButton(onClick = { found = null }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.qr_again)) }
            }
        }
    }
}
