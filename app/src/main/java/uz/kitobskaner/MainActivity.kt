package uz.kitobskaner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import uz.kitobskaner.data.ScanMode
import uz.kitobskaner.ui.export.ExportScreen
import uz.kitobskaner.ui.main.MainScreen
import uz.kitobskaner.ui.page.PageScreen
import uz.kitobskaner.ui.project.ProjectScreen
import uz.kitobskaner.ui.result.ResultScreen
import uz.kitobskaner.ui.settings.SettingsScreen
import uz.kitobskaner.ui.office.DocumentScreen
import uz.kitobskaner.ui.camera.BookCameraScreen
import uz.kitobskaner.ui.sign.DrawSignatureScreen
import uz.kitobskaner.ui.sign.ExtractScreen
import uz.kitobskaner.ui.sign.PlaceScreen
import uz.kitobskaner.ui.sign.SignaturesScreen
import uz.kitobskaner.ui.theme.KitobTheme
import uz.kitobskaner.ui.tools.CompressScreen
import uz.kitobskaner.ui.tools.ConvertScreen

object Routes {
    // Yo'l va URI'lar Base64 bilan uzatiladi: navigatsiya %-kodlangan belgilarni ikki marta
    // ochib yuborib, content:// manzillarini (primary%3ADownload%2F...) buzmasligi uchun.
    fun enc(s: String): String =
        android.util.Base64.encodeToString(s.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)

    fun dec(s: String): String = try {
        if (s.isEmpty()) "" else String(android.util.Base64.decode(s, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING))
    } catch (e: Exception) {
        ""
    }

    fun project(id: String) = "project/$id"
    fun page(id: String, index: Int) = "page/$id/$index"
    fun export(id: String) = "export/$id"
    fun result(path: String) = "result?path=" + Routes.enc(path)
    fun compress(path: String? = null) = "compress" + (path?.let { "?path=" + Routes.enc(it) } ?: "")
    fun convert(target: String? = null) = "convert" + (target?.let { "?target=$it" } ?: "")
    fun doc(uri: Uri, edit: Boolean = false) = "doc?uri=" + Routes.enc(uri.toString()) + if (edit) "&edit=1" else ""
    fun place(uri: Uri) = "sign/place?uri=" + Routes.enc(uri.toString())
}

class MainActivity : ComponentActivity() {

    private val openProject = MutableStateFlow<String?>(null)
    private val openDoc = MutableStateFlow<Uri?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val app = application as App
        lifecycleScope.launch { app.repository.ensureLoaded() }
        app.exporter.refreshFiles()
        if (savedInstanceState == null) handleShare(intent)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        setContent {
            val settings by app.settings.collectAsState()
            LaunchedEffect(settings.secureScreen) {
                val f = android.view.WindowManager.LayoutParams.FLAG_SECURE
                if (settings.secureScreen) window.addFlags(f) else window.clearFlags(f)
            }
            KitobTheme(settings.theme, settings.palette) {
                val nav = rememberNavController()
                val pending by openProject.collectAsState()
                LaunchedEffect(pending) {
                    pending?.let {
                        nav.navigate(Routes.project(it))
                        openProject.value = null
                    }
                }
                val pendingDoc by openDoc.collectAsState()
                LaunchedEffect(pendingDoc) {
                    pendingDoc?.let {
                        nav.navigate(Routes.doc(it))
                        openDoc.value = null
                    }
                }
                NavHost(
                    navController = nav,
                    startDestination = "main",
                    enterTransition = { slideInHorizontally { it / 6 } + fadeIn() },
                    exitTransition = { fadeOut() },
                    popEnterTransition = { fadeIn() },
                    popExitTransition = { slideOutHorizontally { it / 6 } + fadeOut() },
                ) {
                    composable("main") {
                        MainScreen(
                            onOpenProject = { nav.navigate(Routes.project(it)) },
                            onOpenFile = { nav.navigate(Routes.result(it.absolutePath)) },
                            onSettings = { nav.navigate("settings") },
                            onCompress = { nav.navigate(Routes.compress()) },
                            onConvert = { nav.navigate(Routes.convert(it)) },
                            onOpenDoc = { nav.navigate(Routes.doc(it)) },
                            onNewDoc = { kind, tpl -> nav.navigate("newdoc/$kind?tpl=$tpl") },
                            onEditDoc = { u -> nav.navigate(Routes.doc(u, edit = true)) },
                            onSign = { nav.navigate("sign") },
                            onCamera = { mode -> nav.navigate("bookcam?mode=$mode") },
                            onPdfOp = { m ->
                                when (m) {
                                    "pages" -> nav.navigate("pdfpages")
                                    "annotate" -> nav.navigate("pdfannot")
                                    "images" -> nav.navigate("imagespdf")
                                    "convert" -> nav.navigate("fileconvert")
                                    else -> nav.navigate("pdfops/$m")
                                }
                            },
                        )
                    }
                    composable("newdoc/{kind}?tpl={tpl}", arguments = listOf(navArgument("tpl") { type = NavType.StringType; defaultValue = "" })) {
                        uz.kitobskaner.ui.office.NewDocScreen(
                            startKind = it.arguments?.getString("kind") ?: "docx",
                            startTemplate = it.arguments?.getString("tpl") ?: "",
                            onBack = { nav.popBackStack() },
                            onCreated = { u -> nav.navigate(Routes.doc(u, edit = true)) { popUpTo("main") } },
                        )
                    }
                    composable("project/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        val id = it.arguments?.getString("id") ?: return@composable
                        ProjectScreen(
                            projectId = id,
                            onBack = { nav.popBackStack() },
                            onOpenPage = { index -> nav.navigate(Routes.page(id, index)) },
                            onExport = { nav.navigate(Routes.export(id)) },
                            onBookCam = { nav.navigate("bookcam?project=$id") },
                        )
                    }
                    composable(
                        "page/{id}/{index}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                            navArgument("index") { type = NavType.IntType },
                        )
                    ) {
                        val id = it.arguments?.getString("id") ?: return@composable
                        val index = it.arguments?.getInt("index") ?: 0
                        PageScreen(projectId = id, startIndex = index, onBack = { nav.popBackStack() }, onEditImage = { pid -> nav.navigate("pageedit/$id/$pid") })
                    }
                    composable("export/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        val id = it.arguments?.getString("id") ?: return@composable
                        ExportScreen(
                            projectId = id,
                            onBack = { nav.popBackStack() },
                            onDone = { file -> nav.navigate(Routes.result(file.absolutePath)) },
                        )
                    }
                    composable(
                        "result?path={path}",
                        arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" })
                    ) {
                        val path = Routes.dec(it.arguments?.getString("path") ?: "")
                        ResultScreen(
                            path = path,
                            onClose = { nav.popBackStack() },
                            onHome = { nav.popBackStack("main", inclusive = false) },
                            onCompress = { p -> nav.navigate(Routes.compress(p)) },
                            onSign = { p -> nav.navigate(Routes.place(Uri.fromFile(java.io.File(p)))) },
                            onOpenInApp = { p -> nav.navigate(Routes.doc(Uri.fromFile(java.io.File(p)))) },
                        )
                    }
                    composable(
                        "compress?path={path}",
                        arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" })
                    ) {
                        val path = Routes.dec(it.arguments?.getString("path") ?: "")
                        CompressScreen(
                            initialPath = path.ifEmpty { null },
                            onBack = { nav.popBackStack() },
                            onDone = { f -> nav.navigate(Routes.result(f.absolutePath)) { popUpTo("main") } },
                        )
                    }
                    composable(
                        "convert?target={target}",
                        arguments = listOf(navArgument("target") { type = NavType.StringType; defaultValue = "" })
                    ) {
                        ConvertScreen(
                            initialTarget = it.arguments?.getString("target")?.ifEmpty { null },
                            onBack = { nav.popBackStack() },
                            onOpenFile = { f -> nav.navigate(Routes.result(f.absolutePath)) },
                            onOpenProject = { id -> nav.navigate(Routes.project(id)) { popUpTo("main") } },
                        )
                    }
                    composable(
                        "bookcam?project={project}&mode={mode}",
                        arguments = listOf(
                            navArgument("project") { type = NavType.StringType; defaultValue = "" },
                            navArgument("mode") { type = NavType.StringType; defaultValue = "book" },
                        )
                    ) {
                        val pid = it.arguments?.getString("project")?.ifEmpty { null }
                        BookCameraScreen(
                            projectId = pid,
                            startMode = it.arguments?.getString("mode") ?: "book",
                            onOther = { m -> nav.navigate("pdfops/$m") { popUpTo("main") } },
                            onBack = { nav.popBackStack() },
                            onDone = { id ->
                                nav.popBackStack()
                                if (pid == null) nav.navigate(Routes.project(id))
                            },
                        )
                    }
                    composable("pdfpages?uri={uri}", arguments = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })) {
                        val raw = Routes.dec(it.arguments?.getString("uri") ?: "")
                        uz.kitobskaner.ui.pdf.PdfPagesScreen(
                            initial = raw.takeIf { s -> s.isNotEmpty() }?.let { s -> Uri.parse(s) },
                            onBack = { nav.popBackStack() },
                            onDone = { f -> nav.navigate(Routes.result(f.absolutePath)) },
                        )
                    }
                    composable("pdfannot?uri={uri}", arguments = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })) {
                        val raw = Routes.dec(it.arguments?.getString("uri") ?: "")
                        uz.kitobskaner.ui.pdf.PdfAnnotateScreen(
                            initial = raw.takeIf { s -> s.isNotEmpty() }?.let { s -> Uri.parse(s) },
                            onBack = { nav.popBackStack() },
                            onDone = { f -> nav.navigate(Routes.result(f.absolutePath)) },
                        )
                    }
                    composable("pageedit/{project}/{page}") {
                        uz.kitobskaner.ui.page.PageEditScreen(
                            projectId = it.arguments?.getString("project") ?: return@composable,
                            pageId = it.arguments?.getString("page") ?: return@composable,
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable("fileconvert") {
                        uz.kitobskaner.ui.tools.FileConvertScreen(
                            onBack = { nav.popBackStack() },
                            onDone = { f -> nav.navigate(Routes.result(f.absolutePath)) },
                            onPdfConvert = { t -> nav.navigate(Routes.convert(t)) },
                            onImagesPdf = { nav.navigate("imagespdf") },
                        )
                    }
                    composable("imagespdf") {
                        uz.kitobskaner.ui.tools.ImagesToPdfScreen(
                            onBack = { nav.popBackStack() },
                            onDone = { f -> nav.navigate(Routes.result(f.absolutePath)) { popUpTo("main") } },
                        )
                    }
                    composable("pdfops/{mode}?uri={uri}", arguments = listOf(navArgument("mode") { type = NavType.StringType }, navArgument("uri") { type = NavType.StringType; defaultValue = "" })) {
                        val m = it.arguments?.getString("mode") ?: "merge"
                        val back: () -> Unit = { nav.popBackStack() }
                        val done: (java.io.File) -> Unit = { f -> nav.navigate(Routes.result(f.absolutePath)) { popUpTo("main") } }
                        when (m) {
                            "idcard" -> uz.kitobskaner.ui.tools.IdCardScreen(back, done)
                            "watermark", "numbers" -> uz.kitobskaner.ui.tools.PdfStampScreen(m, back, done, Routes.dec(it.arguments?.getString("uri") ?: "").ifEmpty { null })
                            "qr" -> uz.kitobskaner.ui.tools.QrScreen(back, done)
                            else -> uz.kitobskaner.ui.tools.PdfOpsScreen(mode = m, onBack = back, onDone = done)
                        }
                    }
                    composable("sign") {
                        SignaturesScreen(
                            onBack = { nav.popBackStack() },
                            onExtract = { nav.navigate("sign/extract") },
                            onDraw = { nav.navigate("sign/draw") },
                            onPlace = { nav.navigate(Routes.place(it)) },
                        )
                    }
                    composable("sign/extract") { ExtractScreen(onBack = { nav.popBackStack() }) }
                    composable("sign/draw") { DrawSignatureScreen(onBack = { nav.popBackStack() }) }
                    composable(
                        "sign/place?uri={uri}",
                        arguments = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })
                    ) {
                        val u = Uri.parse(Routes.dec(it.arguments?.getString("uri") ?: ""))
                        PlaceScreen(src = u, onBack = { nav.popBackStack() }, onDone = { f -> nav.navigate(Routes.result(f.absolutePath)) }, onExtract = { nav.navigate("sign/extract") }, onDraw = { nav.navigate("sign/draw") })
                    }
                    composable(
                        "doc?uri={uri}&edit={edit}",
                        arguments = listOf(
                            navArgument("uri") { type = NavType.StringType; defaultValue = "" },
                            navArgument("edit") { type = NavType.StringType; defaultValue = "" },
                        )
                    ) {
                        val u = Uri.parse(Routes.dec(it.arguments?.getString("uri") ?: ""))
                        DocumentScreen(
                            uri = u,
                            onBack = { nav.popBackStack() },
                            onOpenFile = { f -> nav.navigate(Routes.result(f.absolutePath)) },
                            onSign = { nav.navigate(Routes.place(it)) },
                            onWatermark = { u -> nav.navigate("pdfops/watermark?uri=" + Routes.enc(u.toString())) },
                            onCompress = { p -> nav.navigate(Routes.compress(p)) },
                            startEditing = it.arguments?.getString("edit") == "1",
                            onPdfPages = { u -> nav.navigate("pdfpages?uri=" + Routes.enc(u.toString())) },
                            onPdfAnnotate = { u -> nav.navigate("pdfannot?uri=" + Routes.enc(u.toString())) },
                            onEditCopy = { c -> nav.popBackStack(); nav.navigate(Routes.doc(c, edit = true)) },
                        )
                    }
                    composable("settings") {
                        SettingsScreen(onBack = { nav.popBackStack() }, onLanguageChanged = { recreate() }, onSignatures = { nav.navigate("sign") })
                    }
                }
                val locked by uz.kitobskaner.ui.settings.AppLock.locked.collectAsState()
                if (locked) uz.kitobskaner.ui.settings.LockScreen()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        uz.kitobskaner.ui.settings.AppLock.onStart(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) uz.kitobskaner.ui.settings.AppLock.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { openDoc.value = it }
            return
        }
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList()
            else -> emptyList()
        }
        if (uris.isEmpty()) return
        // hujjat ulashilgan bo'lsa (rasm yoki PDF emas) — ko'ruvchida ochamiz
        val type = intent.type ?: ""
        if (intent.action == Intent.ACTION_SEND && !type.startsWith("image/") && type != "application/pdf") {
            openDoc.value = uris.first()
            return
        }
        val app = application as App
        lifecycleScope.launch {
            val isPdf = intent.type == "application/pdf"
            val p = if (isPdf) {
                app.repository.createFromPdf(uris.first(), uz.kitobskaner.pdf.PdfTools.displayName(this@MainActivity, uris.first()))
            } else {
                app.repository.createProject(
                    uris,
                    splitSpreads = app.settings.value.scanMode == ScanMode.SPREAD,
                    titlePrefix = getString(R.string.default_scan_title),
                )
            }
            if (p != null) openProject.value = p.id
            else uz.kitobskaner.ui.components.toast(this@MainActivity, getString(if (isPdf) R.string.err_pdf else R.string.err_images))
        }
    }
}
