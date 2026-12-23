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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Shaffof rasm ostidagi shaxmat fon — shaffoflik ko'rinib turishi uchun. */
fun Modifier.checkerboard(): Modifier = drawBehind {
    val s = 10.dp.toPx()
    val light = Color(0xFFF4F4F7)
    val darkC = Color(0xFFE2E3EA)
    drawRect(light)
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) 0f else s
        while (x < size.width) {
            drawRect(darkC, Offset(x, y), androidx.compose.ui.geometry.Size(s, s))
            x += 2 * s
        }
        y += s; row++
    }
}

@Composable
internal fun rememberFileBitmap(file: File): ImageBitmap? {
    var bmp by remember(file.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.absolutePath, file.lastModified()) {
        bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
    }
    return bmp
}

// ---------------------------------------------------------------- kutubxona

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SignaturesScreen(onBack: () -> Unit, onExtract: () -> Unit, onDraw: () -> Unit, onPlace: (Uri) -> Unit) {
    val store = App.instance.signatures
    val items by store.items.collectAsState()
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val fail = stringResource(R.string.convert_failed)
    val passMsg = stringResource(R.string.pdf_password_first)
    // PDF, Word, Excel, PowerPoint yoki rasm: PDF bo'lmasa, avval PDF nusxasi tayyorlanadi
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch(Dispatchers.Main) {
            busy = true
            try { onPlace(uz.kitobskaner.pdf.PdfSource.of(context, u)) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: uz.kitobskaner.pdf.PdfSource.PasswordException) { toast(context, passMsg) }
            catch (e: Throwable) { toast(context, fail) }
            finally { busy = false }
        }
    }
    if (busy) ProgressDialog(stringResource(R.string.preparing), null)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(stringResource(R.string.sign_title)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                GlassButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth(), enabled = items.isNotEmpty()) {
                    Icon(Icons.Rounded.Approval, null)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.sign_place_doc), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(16.dp, pad.calculateTopPadding(), 16.dp, pad.calculateBottomPadding() + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile(Icons.Rounded.PhotoLibrary, stringResource(R.string.sign_extract), stringResource(R.string.sign_extract_sub), Modifier.weight(1f), onExtract)
                    ActionTile(Icons.Rounded.Draw, stringResource(R.string.sign_draw), stringResource(R.string.sign_draw_sub), Modifier.weight(1f), onDraw)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.sign_library), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
            }
            if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Rounded.Approval, stringResource(R.string.sign_empty), stringResource(R.string.sign_empty_hint))
            }
            items(items, key = { it.absolutePath }) { f ->
                val bmp = rememberFileBitmap(f)
                GlassCard(modifier = Modifier.combinedClickable(onClick = { uz.kitobskaner.ui.components.shareFile(context, f, "image/png") }, onLongClick = { deleteTarget = f })) {
                    Column(Modifier.padding(10.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.4f)
                                .clip(RoundedCornerShape(16.dp))
                                .checkerboard(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (bmp != null) Image(bmp, null, Modifier.padding(8.dp), contentScale = ContentScale.Fit)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(if (store.isStamp(f)) R.string.sign_kind_stamp else R.string.sign_kind_sign),
                                style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { uz.kitobskaner.ui.components.shareFile(context, f, "image/png") }) { Icon(Icons.Rounded.IosShare, stringResource(R.string.share)) }
                            IconButton(onClick = { deleteTarget = f }) { Icon(Icons.Rounded.Delete, null) }
                        }
                    }
                }
            }
        }
    }
    deleteTarget?.let { f ->
        ConfirmDialog(stringResource(R.string.delete_q), null, stringResource(R.string.delete), true, onDismiss = { deleteTarget = null }) {
            store.delete(f)
        }
    }
}

@Composable
private fun ActionTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier = modifier, onClick = onClick) {
        Column(Modifier.padding(16.dp)) {
            GradientIcon(icon, brandGradient, 46.dp, 15.dp)
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2)
        }
    }
}

// ---------------------------------------------------------------- barmoq bilan chizish

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrawSignatureScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = App.instance.signatures
    val scope = rememberCoroutineScope()
    val strokes = remember { mutableStateListOf<Pair<List<Offset>, Pair<Color, Float>>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var color by remember { mutableStateOf(Color(0xFF1A3AA8)) }
    var width by remember { mutableFloatStateOf(6f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val saved = stringResource(R.string.saved_ok)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(stringResource(R.string.sign_draw)) },
                actions = {
                    IconButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1) }) { Icon(Icons.Rounded.Undo, null) }
                    IconButton(onClick = { strokes.clear() }) { Icon(Icons.Rounded.Delete, null) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                GlassButton(
                    onClick = {
                        if (strokes.isEmpty() || canvasSize.width == 0) return@GlassButton
                        val bmp = renderStrokes(strokes.toList(), canvasSize)
                        scope.launch { store.save(bmp, "sign"); toast(context, saved); onBack() }
                    },
                    enabled = strokes.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.save), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
            }
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassCard(Modifier.fillMaxWidth().weight(1f)) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(color, width) {
                            detectDragGestures(
                                onDragStart = { current = listOf(it) },
                                onDrag = { ch, _ -> current = current + ch.position },
                                onDragEnd = { strokes += current to (color to width); current = emptyList() },
                                onDragCancel = { current = emptyList() },
                            )
                        }
                ) {
                    // imzo chizig'i
                    drawLine(Color(0x22000000), Offset(24f, size.height * 0.72f), Offset(size.width - 24f, size.height * 0.72f), 2f)
                    val all = strokes.toList() + listOf(current to (color to width))
                    for ((pts, style) in all) {
                        if (pts.size < 2) continue
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) {
                                val m = Offset((pts[i - 1].x + pts[i].x) / 2, (pts[i - 1].y + pts[i].y) / 2)
                                quadraticTo(pts[i - 1].x, pts[i - 1].y, m.x, m.y)
                            }
                        }
                        drawPath(path, style.first, style = Stroke(style.second * density / 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(Color(0xFF1A3AA8), Color(0xFF111114), Color(0xFFC41C24), Color(0xFF5C28A0)).forEach { c ->
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { color = c }
                    )
                }
                Slider(value = width, onValueChange = { width = it }, valueRange = 2f..16f, modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun renderStrokes(strokes: List<Pair<List<Offset>, Pair<Color, Float>>>, size: IntSize): Bitmap {
    val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    var minX = size.width.toFloat(); var minY = size.height.toFloat(); var maxX = 0f; var maxY = 0f
    for ((pts, style) in strokes) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = style.first.toArgb(); this.style = Paint.Style.STROKE
            strokeWidth = style.second * 1.6f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val path = android.graphics.Path()
        pts.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(p.x, p.y) else {
                val q = pts[i - 1]
                path.quadTo(q.x, q.y, (q.x + p.x) / 2, (q.y + p.y) / 2)
            }
            minX = min(minX, p.x); minY = min(minY, p.y); maxX = max(maxX, p.x); maxY = max(maxY, p.y)
        }
        c.drawPath(path, paint)
    }
    val pad = 20
    val x0 = (minX - pad).toInt().coerceIn(0, size.width - 1)
    val y0 = (minY - pad).toInt().coerceIn(0, size.height - 1)
    val x1 = (maxX + pad).toInt().coerceIn(x0 + 1, size.width)
    val y1 = (maxY + pad).toInt().coerceIn(y0 + 1, size.height)
    return Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0)
}

/** Saqlangan imzo yoki muhrni tanlash (Word/PowerPoint tahrirlagichi uchun). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignaturePicker(onDismiss: () -> Unit, onPick: (File) -> Unit) {
    val items by App.instance.signatures.items.collectAsState()
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sign_library), style = MaterialTheme.typography.titleLarge)
            if (items.isEmpty()) Text(stringResource(R.string.sign_none_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.absolutePath }) { f ->
                    val bmp = rememberFileBitmap(f)
                    GlassCard(Modifier.size(130.dp, 90.dp).checkerboard(), onClick = { onPick(f) }) {
                        if (bmp != null) Image(bmp, null, Modifier.fillMaxSize().background(Color.White).padding(8.dp), contentScale = ContentScale.Fit)
                    }
                }
            }
        }
    }
}
