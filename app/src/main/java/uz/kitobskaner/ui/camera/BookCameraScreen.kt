package uz.kitobskaner.ui.camera

import android.Manifest
import uz.kitobskaner.ui.components.rememberPageSource
import uz.kitobskaner.image.PageAdjust
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.content.pm.PackageManager
import android.media.MediaActionSound
import android.net.Uri
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.data.ScanMode
import uz.kitobskaner.ocr.OcrWorker
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.toast
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Kadrdagi varaq burchaklari (tik holatda, 0..1) va kadrning eni/bo'yi nisbati. */
private class LiveQuad(val q: FloatArray, val aspect: Float)

/**
 * Kamera kadrlarini tahlil qilib, "avtokadr" qarorini qabul qiladi.
 *
 * - Harakat: ketma-ket kichik kadrlar farqi. Kamera va varaq qimirlamay turgan payt kutiladi.
 * - Aniqlik: markaziy hududdagi gradientlar yig'indisi (xira kadr olinmaydi).
 * - Varaq o'girilishi: suratdan keyin katta harakat bo'lmaguncha yangi kadr olinmaydi —
 *   shu tufayli bir sahifa ikki marta tushmaydi, varaqlaganingiz sari o'zi davom etadi.
 */
private class AutoShot(private val onProgress: (Float) -> Unit, private val onQuad: (LiveQuad?) -> Unit, private val onFire: () -> Unit) : ImageAnalysis.Analyzer {
    /** Hujjat rejimi: varaq chegarasi jonli ko'rsatiladi, avtokadr faqat varaq topilganda oladi. */
    @Volatile var document = false
    private var lastFind = 0L
    private var misses = 0
    private var found = false

    /** Yorug'lik kadridan varaqni qidiradi (sekundiga 5–6 marta). */
    private fun search(image: ImageProxy) {
        if (!document) { if (found) { found = false; onQuad(null) }; return }
        val now = System.currentTimeMillis()
        if (now - lastFind < 170) return
        val plane = image.planes[0]; val buf = plane.buffer; val rs = plane.rowStride
        val step = max(1, max(image.width, image.height) / 256)
        val w = image.width / step; val h = image.height / step
        val y = FloatArray(w * h) { i -> (buf.get(i / w * step * rs + i % w * step).toInt() and 0xFF).toFloat() }
        val r = uz.kitobskaner.image.DocDetect.find(uz.kitobskaner.image.DocDetect.Planes(w, h, arrayOf(y)), refine = false)
        lastFind = System.currentTimeMillis()
        if (r != null) {
            misses = 0; found = true
            val turned = image.imageInfo.rotationDegrees
            val side = turned % 180 != 0
            onQuad(LiveQuad(PageAdjust.rotateQuad(r.quad, turned), if (side) h.toFloat() / w else w.toFloat() / h))
        } else if (++misses >= 3 && found) { found = false; onQuad(null) }
    }

    @Volatile var enabled = true
    @Volatile var busy = false
    private var prev: FloatArray? = null
    private var still = 0
    private var armed = true
    private var moving = 0
    private var lastShot = 0L
    private var bestSharp = 0f

    fun shotTaken() {
        armed = false
        moving = 0
        still = 0
        lastShot = System.currentTimeMillis()
        onProgress(0f)
    }

    override fun analyze(image: ImageProxy) {
        try {
            search(image)
            val plane = image.planes[0]
            val buf = plane.buffer
            val rs = plane.rowStride
            val w = image.width
            val h = image.height
            val gw = 48
            val gh = 36
            val cur = FloatArray(gw * gh)
            var mean = 0f
            for (gy in 0 until gh) for (gx in 0 until gw) {
                val x = gx * w / gw
                val y = gy * h / gh
                val v = (buf.get(y * rs + x).toInt() and 0xFF).toFloat()
                cur[gy * gw + gx] = v
                mean += v
            }
            mean /= cur.size
            // aniqlik: markazdagi 60% hududda qo'shni piksellar farqi
            var sharp = 0f
            var n = 0
            val x0 = w / 5; val x1 = w * 4 / 5; val y0 = h / 5; val y1 = h * 4 / 5
            var y = y0
            while (y < y1 - 1) {
                var x = x0
                while (x < x1 - 1) {
                    val a = buf.get(y * rs + x).toInt() and 0xFF
                    val b = buf.get(y * rs + x + 1).toInt() and 0xFF
                    val c = buf.get((y + 1) * rs + x).toInt() and 0xFF
                    sharp += abs(a - b) + abs(a - c)
                    n++
                    x += 3
                }
                y += 3
            }
            sharp = if (n > 0) sharp / n / max(20f, mean) else 0f
            val p = prev
            val motion = if (p == null) 99f else {
                var d = 0f
                for (i in cur.indices) d += abs(cur[i] - p[i])
                d / cur.size
            }
            prev = cur
            bestSharp = max(bestSharp * 0.995f, sharp)

            if (!armed) {
                if (motion > 7f) moving++ else if (moving > 0 && motion < 3f) {
                    // harakat tugadi — yangi varaq tayyor
                    if (moving >= 2 && System.currentTimeMillis() - lastShot > 900) armed = true
                }
                onProgress(0f)
                return
            }
            if (motion < 2.2f) still++ else still = 0
            val need = 9
            onProgress((still.toFloat() / need).coerceAtMost(1f))
            if (enabled && !busy && (!document || found) && still >= need && sharp >= bestSharp * 0.72f && mean > 35f) {
                busy = true
                onFire()
            }
        } finally {
            image.close()
        }
    }
}

@Composable
fun BookCameraScreen(projectId: String?, onBack: () -> Unit, onDone: (String) -> Unit, startMode: String = "book", onOther: (String) -> Unit = {}) {
    // "doc" — bir varaqli hujjat (avtomatik kesish), "book" — kitob (avtokadr, yoyilma)
    var mode by rememberSaveable { mutableStateOf(startMode) }
    var crop by rememberSaveable { mutableStateOf(App.instance.settings.value.autoCrop) }
    var live by remember { mutableStateOf<LiveQuad?>(null) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val app = App.instance
    val scope = rememberCoroutineScope()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
    }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    val shots = remember { mutableStateListOf<Uri>() }
    var auto by remember { mutableStateOf(startMode == "book") }
    var flash by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var flashAnim by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(0 to 0) }
    val settings by app.settings.collectAsState()
    val spread = mode == "book" && settings.scanMode == ScanMode.SPREAD
    val ring by animateFloatAsState(progress, label = "ring")
    val shutterAlpha by animateFloatAsState(if (flashAnim) 0.75f else 0f, label = "flash")

    val executor = remember { Executors.newSingleThreadExecutor() }
    val sound = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }
    val capture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
    }
    lateinit var analyzer: AutoShot
    fun takePhoto() {
        val f = File(context.cacheDir, "bookcam/${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
        capture.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        if (app.settings.value.shutterSound) sound.play(MediaActionSound.SHUTTER_CLICK)
        flashAnim = true
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(f).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    flashAnim = false
                    shots += Uri.fromFile(f) // asl surat; kesish loyihaga qo'shilganda, qaytarsa bo'ladigan qilib bajariladi
                    analyzer.shotTaken()
                    analyzer.busy = false
                }

                override fun onError(exception: ImageCaptureException) {
                    flashAnim = false
                    analyzer.busy = false
                }
            }
        )
    }
    analyzer = remember {
        AutoShot(onProgress = { progress = it }, onQuad = { live = it }, onFire = { ContextCompat.getMainExecutor(context).execute { takePhoto() } })
    }
    LaunchedEffect(auto) { analyzer.enabled = auto }
    LaunchedEffect(mode, crop) { analyzer.document = mode == "doc" && crop; if (mode != "doc" || !crop) live = null }
    DisposableEffect(Unit) { onDispose { executor.shutdown(); sound.release() } }

    val defaultTitle = stringResource(if (mode == "doc") R.string.default_scan_title else R.string.default_book_title)
    val errImages = stringResource(R.string.err_images)
    fun finish() {
        if (shots.isEmpty()) return
        saving = true
        scope.launch {
            val id = if (projectId == null) {
                app.repository.createProject(shots.toList(), spread, defaultTitle, if (mode == "doc") crop else app.settings.value.autoCrop) { d, t -> step = d to t }?.id
            } else {
                if (app.repository.addPages(projectId, shots.toList(), spread, if (mode == "doc") crop else app.settings.value.autoCrop) { d, t -> step = d to t } > 0) projectId else null
            }
            saving = false
            if (id != null) {
                if (app.settings.value.autoOcr) OcrWorker.start(context, id)
                onDone(id)
            } else toast(context, errImages)
        }
    }

    // aqlli skaner va galereya rasmlari shu yerdagi suratlarga qo'shiladi
    val source = rememberPageSource { shots += it }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (granted) AndroidView(
            factory = { ctx ->
                PreviewView(ctx).also { view ->
                    view.scaleType = PreviewView.ScaleType.FIT_CENTER
                    val future = ProcessCameraProvider.getInstance(ctx)
                    future.addListener({
                        val provider = future.get()
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                        val analysis = ImageAnalysis.Builder()
                            .setResolutionSelector(
                                ResolutionSelector.Builder().setResolutionStrategy(
                                    ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                                ).build()
                            )
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build().also { it.setAnalyzer(executor, analyzer) }
                        try {
                            provider.unbindAll()
                            provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                        } catch (_: Exception) {
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // topilgan varaq chegarasi: ko'rish oynasi FIT_CENTER, kadr nisbati esa ma'lum
        live?.let { lq ->
            Canvas(Modifier.fillMaxSize()) {
                val fw = min(size.width, size.height * lq.aspect); val fh = fw / lq.aspect
                val ox = (size.width - fw) / 2; val oy = (size.height - fh) / 2
                val path = androidx.compose.ui.graphics.Path()
                for (i in 0 until 4) { val x = ox + lq.q[2 * i] * fw; val y = oy + lq.q[2 * i + 1] * fh; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                path.close()
                drawPath(path, GREEN.copy(alpha = .18f))
                drawPath(path, GREEN, style = Stroke(3.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }

        // ramka: yashil burchaklar (2 betli rejimda o'rtada bo'g'in chizig'i)
        if (live == null) Canvas(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 26.dp, end = 26.dp, top = 78.dp, bottom = 268.dp)) {
            val l = 34.dp.toPx(); val r = 14.dp.toPx(); val st = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
            for (sx in 0..1) for (sy in 0..1) {
                val x = size.width * sx; val y = size.height * sy
                val dx = if (sx == 0) 1f else -1f; val dy = if (sy == 0) 1f else -1f
                drawPath(androidx.compose.ui.graphics.Path().apply {
                    moveTo(x, y + dy * l); lineTo(x, y + dy * r); quadraticTo(x, y, x + dx * r, y); lineTo(x + dx * l, y)
                }, GREEN, style = st)
            }
            if (spread) drawLine(Color.White.copy(alpha = 0.45f), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f)))
        }
        if (!granted) Column(Modifier.align(Alignment.Center).padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.cam_permission), color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            GlassPill(stringResource(R.string.access_grant), true) { permission.launch(Manifest.permission.CAMERA) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = shutterAlpha))
        )

        // yuqori panel
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIcon(onClick = onBack) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel), tint = Color.White) }
            Text(stringResource(R.string.scanner), color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
            GlassIcon(onClick = { flash = !flash }) {
                Icon(if (flash) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, stringResource(R.string.flash), tint = if (flash) GREEN else Color.White)
            }
        }

        // pastki panel
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .55f)).navigationBarsPadding().padding(top = 12.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == "doc") {
                    GlassPill(stringResource(if (crop) R.string.crop_on else R.string.crop_off), crop) { crop = !crop }
                    GlassPill(stringResource(if (auto) R.string.cam_auto_on else R.string.cam_auto_off), auto) { auto = !auto }
                }
                else {
                    GlassPill(stringResource(if (auto) R.string.cam_auto_on else R.string.cam_auto_off), auto) { auto = !auto }
                    GlassPill(stringResource(if (spread) R.string.mode_spread else R.string.mode_single), false) {
                        app.settingsStore.update { it.copy(scanMode = if (spread) ScanMode.SINGLE else ScanMode.SPREAD) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(if (mode == "doc") (if (live != null) R.string.doc_found else R.string.cam_hint_doc) else if (auto) R.string.cam_hint_auto else R.string.cam_hint_manual),
                color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .16f)).clickable { source.gallery() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PhotoLibrary, stringResource(R.string.src_gallery), tint = Color.White)
                }
                // tutqich: avtokadr tayyorligi halqa sifatida
                val shoot = stringResource(R.string.take_photo)
                Box(
                    Modifier.size(84.dp).clip(CircleShape).clickable(enabled = granted) { if (!analyzer.busy) { analyzer.busy = true; takePhoto() } }.semantics { contentDescription = shoot },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 4.dp.toPx()
                        drawCircle(Color.White, radius = size.minDimension / 2 - w / 2, style = Stroke(w))
                        if (auto) drawArc(GREEN, -90f, 360f * ring, false, topLeft = Offset(w / 2, w / 2), size = GSize(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Box(Modifier.size(66.dp).clip(CircleShape).background(uz.kitobskaner.ui.theme.brandGradient), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PhotoCamera, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
                // oxirgi surat; bosilsa — saqlash va davom etish
                Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    val done = stringResource(R.string.done)
                    if (shots.isNotEmpty()) Box(
                        Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(GREEN).clickable { finish() }.border(2.dp, GREEN, RoundedCornerShape(16.dp)).semantics { contentDescription = done },
                        contentAlignment = Alignment.Center,
                    ) {
                        shots.lastOrNull()?.let { coil.compose.AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop, alpha = .55f) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Text("${shots.size}", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(R.string.q_document, mode == "doc") { mode = "doc"; auto = false }
                ModeChip(R.string.default_book_title, mode == "book") { mode = "book"; auto = true }
                ModeChip(R.string.src_scanner, false) { source.scan() }
                if (projectId == null && shots.isEmpty()) {
                    ModeChip(R.string.mode_id, false) { onOther("idcard") }
                    ModeChip(R.string.tool_qr, false) { onOther("qr") }
                }
            }
        }
    }
    if (saving) ProgressDialog(stringResource(R.string.preparing_pages), if (step.second > 0) step.first.toFloat() / step.second else null, if (step.second > 0) "${step.first} / ${step.second}" else null)
}

private val GREEN = Color(0xFF17C98B)

@Composable
private fun ModeChip(text: Int, on: Boolean, onClick: () -> Unit) {
    Text(
        stringResource(text), color = Color.White, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFF0BA574) else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

@Composable
private fun GlassIcon(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.3f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center
    ) { IconButton(onClick = onClick) { content() } }
}

@Composable
private fun GlassPill(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Color(0xFF22C55E).copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.3f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) { Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge) }
}
