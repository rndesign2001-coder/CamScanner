package uz.kitobskaner.ui.main

import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.data.Project
import uz.kitobskaner.data.ScanMode
import uz.kitobskaner.pdf.PdfTools
import uz.kitobskaner.pdf.mimeOf
import uz.kitobskaner.ui.components.ConfirmDialog
import uz.kitobskaner.ui.components.AppIcon
import uz.kitobskaner.ui.components.AppIconView
import uz.kitobskaner.ui.files.ListCard
import uz.kitobskaner.ui.files.PlaceRow
import uz.kitobskaner.ui.files.RowLine
import uz.kitobskaner.ui.components.Languages
import uz.kitobskaner.ui.components.Pill
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.RenameDialog
import uz.kitobskaner.ui.components.SourceSheet
import uz.kitobskaner.ui.components.formatSize
import uz.kitobskaner.ui.components.rememberPageSource
import uz.kitobskaner.ui.components.shareFile
import uz.kitobskaner.ui.components.toast
import uz.kitobskaner.ui.theme.Emerald
import uz.kitobskaner.ui.theme.GlassCard
import uz.kitobskaner.ui.theme.LocalBrand
import uz.kitobskaner.ui.theme.glass
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private class Tool(val icon: AppIcon, val title: Int, val subtitle: Int, val group: Int, val action: () -> Unit)

@Composable
fun MainScreen(
    onOpenProject: (String) -> Unit,
    onOpenFile: (File) -> Unit,
    onSettings: () -> Unit,
    onCompress: () -> Unit,
    onConvert: (String?) -> Unit,
    onOpenDoc: (android.net.Uri) -> Unit,
    onSign: () -> Unit,
    onCamera: (String) -> Unit,
    onPdfOp: (String) -> Unit,
    onNewDoc: (String, String) -> Unit,
    onEditDoc: (android.net.Uri) -> Unit,
) {
    val context = LocalContext.current
    val app = App.instance
    val repo = app.repository
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(App.instance.settings.value.startTab.coerceIn(0, 1)) }
    var creating by remember { mutableStateOf("") } // "all" yoki "pdf"
    var toolGroup by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var crash by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val f = app.crashFile
        if (f.exists()) { crash = try { f.readText() } catch (e: Exception) { null }; f.delete() }
    }

    val errPdf = stringResource(R.string.err_pdf)

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = 0 to 1
            val p = repo.createFromPdf(uri, PdfTools.displayName(context, uri)) { d, t -> importing = d to t }
            importing = null
            if (p != null) { uz.kitobskaner.ocr.OcrWorker.start(context, p.id); onOpenProject(p.id) } else toast(context, errPdf)
        }
    }
    val openPdf = { pdfPicker.launch(arrayOf("application/pdf")) }
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onOpenDoc(uri) }
    val openDoc = {
        // barcha fayllar: format mazmunidan aniqlanadi (Word, Excel, PowerPoint, PDF, ODF, RTF, EPUB, rasm, matn...)
        docPicker.launch(arrayOf("*/*"))
    }

    val tools = listOf(
        Tool(AppIcon.SCAN, R.string.tool_scan, R.string.tool_scan_sub, 0) { onCamera("doc") },
        Tool(AppIcon.BOOK, R.string.src_bookcam, R.string.src_bookcam_hint, 0) { onCamera("book") },
        Tool(AppIcon.IDCARD, R.string.tool_idcard, R.string.tool_idcard_sub, 0) { onPdfOp("idcard") },
        Tool(AppIcon.QR, R.string.tool_qr, R.string.tool_qr_sub, 0) { onPdfOp("qr") },
        Tool(AppIcon.GALLERY, R.string.tool_images_pdf, R.string.tool_images_pdf_sub, 0) { onPdfOp("images") },
        Tool(AppIcon.OCR, R.string.tool_pdf_ocr, R.string.tool_pdf_ocr_sub, 0) { openPdf() },
        Tool(AppIcon.WORD, R.string.new_word, R.string.new_word_sub, 1) { onNewDoc("docx", "") },
        Tool(AppIcon.EXCEL, R.string.new_excel, R.string.new_excel_sub, 1) { onNewDoc("xlsx", "") },
        Tool(AppIcon.PPT, R.string.new_ppt, R.string.new_ppt_sub, 1) { onNewDoc("pptx", "") },
        Tool(AppIcon.FOLDER, R.string.tool_open_doc, R.string.tool_open_doc_sub, 1) { openDoc() },
        Tool(AppIcon.SIGN, R.string.tool_sign, R.string.tool_sign_sub, 1, onSign),
        Tool(AppIcon.PAGES, R.string.pdf_pages, R.string.pdf_pages_sub, 1) { onPdfOp("pages") },
        Tool(AppIcon.ANNOTATE, R.string.pdf_annotate, R.string.pdf_annotate_sub, 1) { onPdfOp("annotate") },
        Tool(AppIcon.MERGE, R.string.tool_merge, R.string.tool_merge_sub, 1) { onPdfOp("merge") },
        Tool(AppIcon.WATERMARK, R.string.tool_watermark, R.string.tool_watermark_sub, 1) { onPdfOp("watermark") },
        Tool(AppIcon.NUMBERS, R.string.tool_numbers, R.string.tool_numbers_sub, 1) { onPdfOp("numbers") },
        Tool(AppIcon.COMPRESS, R.string.tool_compress, R.string.tool_compress_sub, 1, onCompress),
        Tool(AppIcon.LOCK, R.string.tool_protect, R.string.tool_protect_sub, 1) { onPdfOp("protect") },
        Tool(AppIcon.CONVERT, R.string.file_converter, R.string.file_converter_sub, 2) { onPdfOp("convert") },
        Tool(AppIcon.WORD, R.string.tool_pdf_word, R.string.tool_pdf_word_sub, 2) { onConvert("docx") },
        Tool(AppIcon.EXCEL, R.string.tool_pdf_excel, R.string.tool_pdf_excel_sub, 2) { onConvert("xlsx") },
        Tool(AppIcon.IMAGES, R.string.tool_pdf_jpg, R.string.tool_pdf_jpg_sub, 2) { onConvert("jpg") },
        Tool(AppIcon.TXT, R.string.tool_pdf_txt, R.string.tool_pdf_txt_sub, 2) { onConvert("txt") },
    )

    val defName = stringResource(R.string.new_doc_name)
    val fail = stringResource(R.string.op_failed)
    val create = CreateActions(
        doc = onNewDoc,
        txt = {
            scope.launch(Dispatchers.Main) {
                val f = withContext(Dispatchers.IO) { try { app.exporter.uniqueFile(app.exporter.safeName(defName), "txt").also { it.writeText("") } } catch (_: Exception) { null } }
                app.exporter.refreshFiles()
                if (f != null) onEditDoc(android.net.Uri.fromFile(f)) else toast(context, fail)
            }
        },
        scan = { onCamera("doc") },
        imagesPdf = { onPdfOp("images") },
        filePdf = { onPdfOp("convert") },
    )
    fun showTools(g: Int) { toolGroup = g; tab = 2 }

    androidx.activity.compose.BackHandler(enabled = tab != 0) { tab = 0 }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(targetState = tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
            when (t) {
                0 -> HomeTab(
                    quick = listOf(
                        Quick(AppIcon.SCAN, R.string.scanner) { onCamera("doc") },
                        Quick(AppIcon.PDF, R.string.cat_pdf) { showTools(1) },
                        Quick(AppIcon.WORD, R.string.q_document) { onNewDoc("docx", "") },
                        Quick(AppIcon.EXCEL, R.string.q_sheet) { onNewDoc("xlsx", "") },
                        Quick(AppIcon.PPT, R.string.q_slides) { onNewDoc("pptx", "") },
                        Quick(AppIcon.CONVERT, R.string.q_convert) { onPdfOp("convert") },
                        Quick(AppIcon.TEMPLATES, R.string.templates) { tab = 3 },
                        Quick(AppIcon.MORE, R.string.cat_all) { showTools(0) },
                    ),
                    tools = tools, onOpenProject = onOpenProject, onOpenDoc = onOpenDoc, onPick = openDoc, onAllFiles = { tab = 1 }, onAllTools = { showTools(0) },
                )
                1 -> uz.kitobskaner.ui.files.FilesScreen(onOpen = onOpenDoc, bottomPadding = 170.dp)
                3 -> CreateTab(create) { creating = "pdf" }
                else -> ToolsTab(tools, toolGroup)
            }
        }
        if (tab == 1) Row(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 84.dp)
                .shadow(8.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(uz.kitobskaner.ui.theme.brandGradient)
                .clickable { creating = "all" }.padding(start = 16.dp, end = 20.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Add, null, tint = Color.White)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.create), color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        TabBar(tab, onTab = { toolGroup = 0; tab = it }, onScan = { onCamera("doc") }, onSettings = onSettings, modifier = Modifier.align(Alignment.BottomCenter))
    }

    if (creating.isNotEmpty()) CreateSheet(create, creating == "pdf") { creating = "" }
    importing?.let { (d, t) -> ProgressDialog(stringResource(R.string.preparing_pages), if (t > 0) d.toFloat() / t else null, "$d / $t") }
    crash?.let { text ->
        AlertDialog(
            onDismissRequest = { crash = null },
            icon = { AppIconView(AppIcon.WARNING, 44.dp) },
            title = { Text(stringResource(R.string.crash_title)) },
            text = { Text(stringResource(R.string.crash_text)) },
            confirmButton = {
                TextButton(onClick = {
                    val f = File(context.cacheDir, "share/QulayOfis-xatolik.txt").apply { parentFile?.mkdirs(); writeText(text) }
                    shareFile(context, f, "text/plain")
                    crash = null
                }) { Text(stringResource(R.string.share)) }
            },
            dismissButton = { TextButton(onClick = { crash = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---------------------------------------------------------------- pastki panel (iOS tab bar)

@Composable
private fun TabBar(tab: Int, onTab: (Int) -> Unit, onScan: () -> Unit, onSettings: () -> Unit, modifier: Modifier) {
    val brand = LocalBrand.current
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(top = 14.dp).fillMaxWidth().shadow(12.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(if (brand.isDark) Color(0xFF1A1C21) else Color.White, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
        ) {
            Row(Modifier.navigationBarsPadding().height(62.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TabItem(Icons.Rounded.Home, stringResource(R.string.tab_home), tab == 0, Modifier.weight(1f)) { onTab(0) }
                TabItem(Icons.Rounded.Folder, stringResource(R.string.tab_files), tab == 1, Modifier.weight(1f)) { onTab(1) }
                Spacer(Modifier.weight(1f))
                TabItem(Icons.Rounded.GridView, stringResource(R.string.tab_tools), tab == 2, Modifier.weight(1f)) { onTab(2) }
                TabItem(Icons.Rounded.Settings, stringResource(R.string.settings), false, Modifier.weight(1f), onSettings)
            }
        }
        val label = stringResource(R.string.tool_scan)
        Box(
            Modifier.align(Alignment.TopCenter).size(62.dp).shadow(8.dp, CircleShape, spotColor = Color(0xFF049A78)).clip(CircleShape)
                .background(uz.kitobskaner.ui.theme.brandGradient).clickable(onClick = onScan).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Image(painterResource(R.drawable.logo_mark), null, Modifier.offset(x = 1.5.dp).size(36.dp)) /* ✓ o'ngga chiqib turadi — ko'zga markazda ko'rinishi uchun */ }
    }
}

@Composable
private fun TabItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxHeight().clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// ---------------------------------------------------------------- Asosiy

private class DocEntry(val uri: android.net.Uri, val name: String, val time: Long, val size: Long, val fav: Boolean)

private class Quick(val icon: AppIcon, val title: Int, val act: () -> Unit)

@Composable
private fun HomeTab(
    quick: List<Quick>,
    tools: List<Tool>,
    onOpenProject: (String) -> Unit,
    onOpenDoc: (android.net.Uri) -> Unit,
    onPick: () -> Unit,
    onAllFiles: () -> Unit,
    onAllTools: () -> Unit,
) {
    val app = App.instance
    val repo = app.repository
    val context = LocalContext.current
    val projects by repo.projects.collectAsState()
    val files by app.exporter.files.collectAsState()
    val recents by app.recents.recent.collectAsState()
    val scope = rememberCoroutineScope()
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { app.exporter.refreshFiles() }

    // oxirgi ochilganlar + ilova hujjatlari (takrorlanmasdan)
    val entries = remember(files, recents) {
        val seen = HashSet<String>()
        val list = ArrayList<DocEntry>()
        recents.filter { it.time > 0 }.forEach { r -> if (seen.add(r.uri)) list += DocEntry(android.net.Uri.parse(r.uri), r.name, r.time, r.size, r.fav) }
        files.forEach { f -> val u = android.net.Uri.fromFile(f); if (seen.add(u.toString())) list += DocEntry(u, f.name, f.lastModified(), f.length(), false) }
        list.sortedByDescending { it.time }
    }
    val q = query.trim()
    // qidiruv: oxirgi hujjatlar va telefondagi fayllar (ruxsat berilgan bo'lsa)
    var phone by remember { mutableStateOf<List<DocEntry>>(emptyList()) }
    LaunchedEffect(q) {
        if (q.length < 2) { phone = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        phone = withContext(Dispatchers.IO) {
            if (uz.kitobskaner.ui.files.FilesState.docs.isEmpty() && uz.kitobskaner.data.DeviceFiles.hasAccess(context)) uz.kitobskaner.ui.files.FilesState.docs = uz.kitobskaner.data.DeviceFiles.documents(context)
            uz.kitobskaner.ui.files.FilesState.docs.filter { it.name.contains(q, true) }.take(100).map { DocEntry(android.net.Uri.fromFile(it), it.name, it.lastModified(), it.length(), false) }
        }
    }
    val shown = if (q.isEmpty()) entries.take(8) else (entries.filter { it.name.contains(q, true) } + phone).distinctBy { it.uri.toString() }
    val foundTools = if (q.isEmpty()) emptyList() else tools.filter { stringResource(it.title).contains(q, true) || stringResource(it.subtitle).contains(q, true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 18.dp, end = 14.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(44.dp))
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append("Qulay")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.primary)); append("Ofis"); pop()
                        },
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    )
                    Text(stringResource(R.string.app_slogan), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onPick) { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.open_from_phone), tint = MaterialTheme.colorScheme.onSurface) }
            }
        }
        item {
            GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
                androidx.compose.material3.TextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_all_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, null) } },
                    colors = androidx.compose.material3.TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (q.isEmpty()) {
            item { uz.kitobskaner.ui.files.SectionBar(stringResource(R.string.quick_tools), stringResource(R.string.see_all_short), onAllTools) }
            item {
                Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    quick.chunked(4).forEach { row ->
                        Row {
                            row.forEach { t ->
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = t.act).padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    AppIconView(t.icon, 56.dp)
                                    Spacer(Modifier.height(7.dp))
                                    Text(stringResource(t.title), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            item { uz.kitobskaner.ui.files.SectionBar(stringResource(R.string.recent_files), stringResource(R.string.see_all_long), onAllFiles) }
        } else {
            if (foundTools.isNotEmpty()) item {
                ListCard(Modifier.padding(horizontal = 16.dp)) {
                    foundTools.take(6).forEachIndexed { i, t ->
                        if (i > 0) RowLine()
                        PlaceRow(t.icon, stringResource(t.title), stringResource(t.subtitle), onClick = t.action)
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.search_results), shown.size.toString()) }
        }
        if (shown.isEmpty()) item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (q.isEmpty()) R.string.no_recent_docs else R.string.nothing_found), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onPick, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.open_from_phone)) }
            }
        }
        items(shown, key = { "d" + it.uri }) { e -> DocRow(e, onOpenDoc) }
        if (q.isEmpty() && projects.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.my_books), projects.size.toString()) }
            items(projects, key = { it.id }) { p ->
                ProjectCard(p, onClick = { onOpenProject(p.id) }, onRename = { renameTarget = p }, onDelete = { deleteTarget = p })
            }
        }
    }

    renameTarget?.let { p ->
        RenameDialog(p.title, stringResource(R.string.book_name), onDismiss = { renameTarget = null }) { title ->
            scope.launch { repo.rename(p.id, title) }
            renameTarget = null
        }
    }
    deleteTarget?.let { p ->
        ConfirmDialog(
            stringResource(R.string.delete_q), stringResource(R.string.delete_book_text, p.title),
            stringResource(R.string.delete), destructive = true, onDismiss = { deleteTarget = null }
        ) { scope.launch { repo.delete(p.id) } }
    }
}

@Composable
private fun SectionTitle(title: String, badge: String? = null) {
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
        if (badge != null) Text(badge, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DocRow(e: DocEntry, onOpen: (android.net.Uri) -> Unit) {
    val app = App.instance
    val context = LocalContext.current
    var m by remember { mutableStateOf(false) }
    val type = e.name.substringAfterLast('.', "").uppercase()
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable { onOpen(e.uri) }.padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                uz.kitobskaner.ui.files.TypeIcon(e.name, 44.dp)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
listOfNotNull(type.ifEmpty { null }, if (e.size > 0) formatSize(e.size) else null, uz.kitobskaner.ui.files.niceDate(e.time)).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                if (e.fav) Icon(Icons.Rounded.Star, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                IconButton(onClick = { m = true }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd)) { DropdownMenu(expanded = m, onDismissRequest = { m = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.open)) }, onClick = { m = false; onOpen(e.uri) })
            DropdownMenuItem(text = { Text(stringResource(if (e.fav) R.string.unfavorite else R.string.add_favorite)) }, onClick = { m = false; app.recents.setFav(e.uri, e.name, !e.fav) })
            DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = {
                m = false
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType(uz.kitobskaner.pdf.mimeOf(File(e.name)))
                    .putExtra(android.content.Intent.EXTRA_STREAM, if (e.uri.scheme == "file") androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", File(e.uri.path!!)) else e.uri)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try { context.startActivity(android.content.Intent.createChooser(i, e.name)) } catch (_: Exception) {}
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.remove_from_list)) }, onClick = { m = false; app.recents.remove(e.uri.toString()) })
        } }
    }
}

// ---------------------------------------------------------------- Asboblar

@Composable
private fun ToolsTab(tools: List<Tool>, start: Int) {
    // sarlavha + har guruh uchun ikki element
    val state = androidx.compose.foundation.lazy.rememberLazyListState(if (start > 0) 1 + start * 2 else 0)
    val groups = listOf(R.string.sec_scan, R.string.sec_pdf, R.string.sec_convert)
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(stringResource(R.string.tab_tools), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 4.dp, top = 12.dp))
        }
        groups.forEachIndexed { g, title ->
            item { Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
            item {
                ListCard {
                    tools.filter { it.group == g }.forEachIndexed { i, t ->
                        if (i > 0) RowLine()
                        PlaceRow(t.icon, stringResource(t.title), stringResource(t.subtitle), onClick = t.action)
                    }
                }
            }
        }
    }
}

@Composable
fun FileTypeIcon(f: File, size: Dp = 48.dp) = uz.kitobskaner.ui.files.TypeIcon(f.name, size)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(project: Project, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val repo = App.instance.repository
    var menu by remember { mutableStateOf(false) }
    val first = project.pages.firstOrNull()
    GlassCard(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true }),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(66.dp)
                    .aspectRatio(0.72f)
                                        .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
            ) {
                if (first != null) AsyncImage(
                    model = uz.kitobskaner.ui.components.revisionImage(repo.thumbFile(project.id, first.id), first.revision), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(project.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.n_pages, project.pages.size) + " • " +
                        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(project.updatedAt)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(
                        Languages.short(project.effectiveLanguage ?: project.language),
                        MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    val done = project.ocrDoneCount
                    val total = project.pages.size
                    if (total > 0 && done == total) {
                        Pill(stringResource(R.string.text_ready).uppercase(), Emerald.copy(alpha = 0.16f), Emerald)
                    } else if (done > 0) {
                        LinearProgressIndicator(
                            progress = { done.toFloat() / total },
                            modifier = Modifier
                                .width(70.dp)
                                .clip(CircleShape)
                        )
                        Text("$done/$total", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                        onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

