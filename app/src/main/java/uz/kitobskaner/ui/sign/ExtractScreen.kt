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

/** Rasm ichida to'liq sig'adigan joylashuv (Fit). */
private fun fit(box: Size, w: Int, h: Int): Rect {
    val k = min(box.width / w, box.height / h)
    val iw = w * k; val ih = h * k
    return Rect(Offset((box.width - iw) / 2, (box.height - ih) / 2), Size(iw, ih))
}

/**
 * Imzo yoki muhrni suratdan ajratish: surat → kerakli joyni belgilash → fonni olib tashlash → qoldiqlarni o'chirg'ich bilan tozalash.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtractScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = App.instance.signatures
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var region by remember { mutableStateOf(Rect(.06f, .06f, .94f, .94f)) } // 0..1
    var picking by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var stamp by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(InkColor.ORIGINAL) }
    var sensitivity by remember { mutableFloatStateOf(0.5f) }
    var clean by remember { mutableFloatStateOf(0.4f) }
    var eraser by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val badImage = stringResource(R.string.err_images)
    val nothing = stringResource(R.string.sign_nothing)
    val saved = stringResource(R.string.saved_ok)

    fun load(uri: Uri) {
        scope.launch {
            busy = true
            // katta o'lcham: hujjat suratidagi kichkina imzo ham aniq chiqadi
            val b = withContext(Dispatchers.IO) { ImageUtils.decodeUri(context, uri, 3200) }
            busy = false
            if (b == null) toast(context, badImage) else { source = b; result = null; region = Rect(.06f, .06f, .94f, .94f); picking = true; eraser = false }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) load(u) }
    val camera = uz.kitobskaner.ui.components.rememberPhotoTaker { load(it) }

    LaunchedEffect(source, picking, stamp, color, sensitivity, clean) {
        val s = source ?: return@LaunchedEffect
        if (picking) return@LaunchedEffect
        delay(120)
        busy = true
        result = withContext(Dispatchers.Default) { InkExtractor.extract(cropRegion(s, region), sensitivity, stamp, color, clean).copy(Bitmap.Config.ARGB_8888, true) }
        rev++
        busy = false
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { IconButton(onClick = { if (source != null && !picking) picking = true else onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(stringResource(R.string.sign_extract)) },
                actions = {
                    if (source != null && picking) IconButton(onClick = { source = source?.let { ImageUtils.rotate(it, 90f) }; region = Rect(.06f, .06f, .94f, .94f) }) { Icon(Icons.Rounded.RotateRight, stringResource(R.string.rotate)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            if (source != null) Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                if (picking) GlassButton(onClick = { picking = false }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.AutoFixHigh, null); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sign_do_extract), fontWeight = FontWeight.Bold)
                } else GlassButton(
                    onClick = {
                        val r = result ?: return@GlassButton
                        scope.launch(Dispatchers.Main) {
                            val t = withContext(Dispatchers.Default) { InkExtractor.trim(r) }
                            if (t == null) { toast(context, nothing); return@launch }
                            store.save(t, if (stamp) "stamp" else "sign")
                            toast(context, saved)
                            onBack()
                        }
                    },
                    enabled = result != null && !busy, modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.save), fontWeight = FontWeight.Bold) }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val src = source
            GlassCard(Modifier.fillMaxWidth().weight(1f)) {
                Box(Modifier.fillMaxSize().padding(8.dp).clip(RoundedCornerShape(10.dp)).then(if (src != null && picking) Modifier.background(Color(0xFF1C1F24)) else Modifier.checkerboard()), contentAlignment = Alignment.Center) {
                    val r = result
                    when {
                        src == null -> Text(stringResource(R.string.sign_extract_hint), style = MaterialTheme.typography.bodyMedium, color = Color(0xFF5B6472), modifier = Modifier.padding(24.dp))
                        picking -> RegionBox(src, region) { region = it }
                        r != null -> ResultBox(r, eraser, rev) { rev++ }
                    }
                    if (busy) CircularProgressIndicator()
                }
            }
            if (src != null && picking) Text(stringResource(R.string.sign_region_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (src == null || picking) Row(Modifier.padding(bottom = if (src == null) 16.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.weight(1f), filled = src == null) {
                    Icon(Icons.Rounded.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.src_gallery_short))
                }
                GlassButton(onClick = { camera() }, modifier = Modifier.weight(1f), filled = src == null) {
                    Icon(Icons.Rounded.CameraAlt, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.src_camera))
                }
            }
            if (src != null && !picking) Column(Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !stamp, onClick = { stamp = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.sign_kind_sign)) }
                    SegmentedButton(selected = stamp, onClick = { stamp = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.sign_kind_stamp)) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = eraser, onClick = { eraser = !eraser }, label = { Text(stringResource(R.string.sign_eraser)) })
                    listOf(
                        InkColor.ORIGINAL to R.string.f_original, InkColor.BLUE to R.string.ink_blue,
                        InkColor.BLACK to R.string.ink_black, InkColor.RED to R.string.ink_red, InkColor.PURPLE to R.string.ink_purple,
                    ).forEach { (c, l) -> FilterChip(selected = color == c, onClick = { color = c }, label = { Text(stringResource(l)) }) }
                }
                Text(stringResource(R.string.sign_sensitivity), style = MaterialTheme.typography.labelLarge)
                Slider(value = sensitivity, onValueChange = { sensitivity = it })
                Text(stringResource(R.string.sign_clean), style = MaterialTheme.typography.labelLarge)
                Slider(value = clean, onValueChange = { clean = it })
            }
        }
    }
}

/** Belgilangan joy nusxasi (asl surat o'zgarmaydi), ajratish uchun qulay o'lchamda. */
internal fun cropRegion(src: Bitmap, r: Rect): Bitmap {
    val x = (r.left * src.width).toInt().coerceIn(0, src.width - 2)
    val y = (r.top * src.height).toInt().coerceIn(0, src.height - 2)
    val w = (r.width * src.width).toInt().coerceIn(2, src.width - x)
    val h = (r.height * src.height).toInt().coerceIn(2, src.height - y)
    val k = min(1f, 1500f / max(w, h))
    val m = android.graphics.Matrix().apply { setScale(k, k) }
    return Bitmap.createBitmap(src, x, y, w, h, m, true)
}

/** Surat ustida ramka: burchagidan o'lchami, ichidan joyi o'zgaradi; ramkadan tashqarida yangi ramka chiziladi. */
@Composable
private fun RegionBox(src: Bitmap, region: Rect, onRegion: (Rect) -> Unit) {
    val img = remember(src) { src.asImageBitmap() }
    val cur by androidx.compose.runtime.rememberUpdatedState(region)
    val primary = MaterialTheme.colorScheme.primary
    Canvas(
        Modifier.fillMaxSize().pointerInput(src) {
            var mode = 0 // 1 — surish, 2 — burchak yoki yangi ramka
            var anchor = Offset.Zero // qarama-qarshi burchak, 0..1
            fun norm(p: Offset): Offset { val f = fit(Size(size.width.toFloat(), size.height.toFloat()), src.width, src.height); return Offset(((p.x - f.left) / f.width).coerceIn(0f, 1f), ((p.y - f.top) / f.height).coerceIn(0f, 1f)) }
            detectDragGestures(
                onDragStart = { p ->
                    val f = fit(Size(size.width.toFloat(), size.height.toFloat()), src.width, src.height)
                    fun px(o: Offset) = Offset(f.left + o.x * f.width, f.top + o.y * f.height)
                    val c = listOf(cur.topLeft, cur.topRight, cur.bottomRight, cur.bottomLeft)
                    val near = c.indices.minBy { (px(c[it]) - p).getDistance() }
                    val n = norm(p)
                    if ((px(c[near]) - p).getDistance() < 36.dp.toPx()) { mode = 2; anchor = c[(near + 2) % 4] }
                    else if (cur.contains(n)) mode = 1
                    else { mode = 2; anchor = n }
                },
                onDrag = { ch, d ->
                    ch.consume()
                    if (mode == 1) {
                        val f = fit(Size(size.width.toFloat(), size.height.toFloat()), src.width, src.height)
                        val dx = (d.x / f.width).coerceIn(-cur.left, 1 - cur.right); val dy = (d.y / f.height).coerceIn(-cur.top, 1 - cur.bottom)
                        onRegion(cur.translate(dx, dy))
                    } else {
                        val n = norm(ch.position)
                        val r = Rect(min(anchor.x, n.x), min(anchor.y, n.y), max(anchor.x, n.x), max(anchor.y, n.y))
                        if (r.width > .02f && r.height > .02f) onRegion(r)
                    }
                },
            )
        }
    ) {
        val f = fit(size, src.width, src.height)
        drawImage(img, dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()), dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()))
        val r = Rect(f.left + region.left * f.width, f.top + region.top * f.height, f.left + region.right * f.width, f.top + region.bottom * f.height)
        val shade = Color.Black.copy(alpha = .5f)
        drawRect(shade, f.topLeft, Size(f.width, r.top - f.top)); drawRect(shade, Offset(f.left, r.bottom), Size(f.width, f.bottom - r.bottom))
        drawRect(shade, Offset(f.left, r.top), Size(r.left - f.left, r.height)); drawRect(shade, Offset(r.right, r.top), Size(f.right - r.right, r.height))
        drawRect(primary, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
        listOf(r.topLeft, r.topRight, r.bottomRight, r.bottomLeft).forEach { drawCircle(Color.White, 8.dp.toPx(), it); drawCircle(primary, 6.dp.toPx(), it) }
    }
}

/** Ajratilgan imzo; o'chirg'ich yoqilganda barmoq tekkan joy shaffof bo'ladi. */
@Composable
private fun ResultBox(b: Bitmap, eraser: Boolean, rev: Int, onErased: () -> Unit) {
    val img = remember(b) { b.asImageBitmap() }
    Canvas(
        Modifier.fillMaxSize().padding(10.dp).then(if (!eraser) Modifier else Modifier.pointerInput(b) {
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
            detectDragGestures { ch, d ->
                ch.consume()
                val f = fit(Size(size.width.toFloat(), size.height.toFloat()), b.width, b.height)
                val k = b.width / f.width
                p.strokeWidth = 22.dp.toPx() * k
                val to = ch.position; val from = to - d
                c.drawLine((from.x - f.left) * k, (from.y - f.top) * k, (to.x - f.left) * k + .1f, (to.y - f.top) * k, p)
                onErased()
            }
        })
    ) {
        if (rev >= 0) { // rev o'zgarganda qayta chiziladi
            val f = fit(size, b.width, b.height)
            drawImage(img, dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()), dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()))
        }
    }
}
