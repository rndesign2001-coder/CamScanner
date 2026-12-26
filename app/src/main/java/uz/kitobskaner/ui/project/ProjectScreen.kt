package uz.kitobskaner.ui.project

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import uz.kitobskaner.App
import uz.kitobskaner.data.PageInfo
import uz.kitobskaner.ocr.OcrWorker
import uz.kitobskaner.ui.components.LanguageDialog
import uz.kitobskaner.ui.components.Languages
import uz.kitobskaner.ui.components.Pill
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.SourceSheet
import uz.kitobskaner.ui.components.rememberPageSource
import uz.kitobskaner.ui.components.RenameDialog
import uz.kitobskaner.R
import androidx.compose.ui.res.stringResource
import uz.kitobskaner.ui.theme.brandGradient
import uz.kitobskaner.ui.theme.Emerald

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ProjectScreen(
    projectId: String,
    onBack: () -> Unit,
    onOpenPage: (Int) -> Unit,
    onExport: () -> Unit,
    onBookCam: () -> Unit,
) {
    val context = LocalContext.current
    val repo = App.instance.repository
    val project by remember(projectId) { repo.projectFlow(projectId) }.collectAsState(initial = repo.get(projectId))
    val scope = rememberCoroutineScope()
    val workState by remember(projectId) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(OcrWorker.workName(projectId))
            .map { list -> list.firstOrNull { !it.state.isFinished } }
    }.collectAsState(initial = null)
    val running = workState != null
    val runningState = workState?.state

    var showSource by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showLanguage by remember { mutableStateOf(false) }
    var pendingLanguage by remember { mutableStateOf<String?>(null) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var confirmRerun by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(setOf<String>()) }

    val p = project
    if (p == null) {
        LaunchedEffect(Unit) { repo.ensureLoaded() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val source = rememberPageSource { uris ->
        scope.launch {
            importing = 0 to uris.size
            val added = repo.addPages(projectId, uris, splitSpreads = App.instance.settings.value.scanMode == uz.kitobskaner.data.ScanMode.SPREAD) { d, t -> importing = d to t }
            importing = null
            if (added > 0) { if (App.instance.settings.value.autoOcr) OcrWorker.start(context, projectId) }
            else android.widget.Toast.makeText(context, context.getString(R.string.err_images), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    // yangi loyiha ochilganda OCR avtomatik boshlanadi
    LaunchedEffect(projectId) {
        val cur = repo.get(projectId)
        if (App.instance.settings.value.autoOcr && cur != null && cur.pages.any { !it.ocrDone }) OcrWorker.start(context, projectId)
    }
    // teskari olingan sahifalar jimgina, bittalab to'g'rilanadi (matn olinayotgan bo'lsa buni OCR ishi o'zi qiladi)
    LaunchedEffect(projectId, p.pages.size, running) {
        if (running || !App.instance.settings.value.autoRotate) return@LaunchedEffect
        val orienter = lazy { uz.kitobskaner.ocr.Orienter(context.applicationContext) }
        try {
            while (true) {
                val next = repo.get(projectId)?.pages?.firstOrNull { !it.upright } ?: break
                OcrWorker.fixOrientation(repo, projectId, next, orienter)
            }
        } finally { if (orienter.isInitialized()) orienter.value.close() }
    }

    val busyText = stringResource(R.string.act_applying)
    var busy by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val cropDone = stringResource(R.string.crop_done); val cropNone = stringResource(R.string.crop_none)
    /** Amal tanlangan sahifalarga, tanlov bo'lmasa — hammasiga. */
    val targets = if (selection.isEmpty()) p.pages else p.pages.filter { it.id in selection }
    fun batch(block: suspend (List<String>, (Int, Int) -> Unit) -> Unit) {
        if (busy != null || targets.isEmpty()) return
        val ids = targets.map { it.id }
        busy = 0 to ids.size
        scope.launch { try { block(ids) { d, t -> busy = d to t } } finally { busy = null } }
    }
    fun reread(lost: Int) { if (lost > 0 && App.instance.settings.value.autoOcr) OcrWorker.start(context, projectId) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selection.isNotEmpty()) {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Rounded.Close, null) } },
                    title = { Text(stringResource(R.string.n_selected, selection.size)) },
                    actions = {
                        TextButton(onClick = { selection = p.pages.map { it.id }.toSet() }) { Text(stringResource(R.string.select_all)) }
                        IconButton(onClick = {
                            val ids = selection
                            selection = emptySet()
                            scope.launch { repo.resetOcr(projectId, ids); OcrWorker.start(context, projectId) }
                        }) { Icon(Icons.Rounded.TextSnippet, stringResource(R.string.act_text)) }
                        IconButton(onClick = {
                            val ids = selection
                            selection = emptySet()
                            scope.launch {
                                var any = false
                                ids.forEach { if (repo.splitPage(projectId, it)) any = true }
                                if (any && App.instance.settings.value.autoOcr) OcrWorker.start(context, projectId)
                            }
                        }) { Icon(Icons.Rounded.AutoStories, stringResource(R.string.split_page)) }
                        IconButton(onClick = {
                            val ids = selection
                            selection = emptySet()
                            scope.launch { repo.deletePages(projectId, ids) }
                        }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    },
                    title = {
                        Text(
                            p.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { showRename = true }
                        )
                    },
                    actions = {
                        IconButton(onClick = { showLanguage = true }) { Icon(Icons.Rounded.Translate, stringResource(R.string.book_language)) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.rename)) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                    onClick = { menu = false; showRename = true })
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.rerecognize_all)) },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                    onClick = { menu = false; confirmRerun = true })
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete_book)) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                    onClick = { menu = false; showDelete = true })
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                )
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { showSource = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.page_short))
                    }
                    Button(
                        onClick = onExport,
                        enabled = p.pages.isNotEmpty(),
                        modifier = Modifier
                            .weight(1.6f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (p.pages.isNotEmpty()) brandGradient else androidx.compose.ui.graphics.SolidColor(Color.Gray)),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Rounded.IosShare, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.pdf_save_btn), fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 4.dp,
                bottom = pad.calculateBottomPadding() + 16.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (p.pages.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (selection.isEmpty()) stringResource(R.string.look_all) else stringResource(R.string.look_sel, selection.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val used = targets.map { repo.filterOf(it) }.distinct()
                    uz.kitobskaner.ui.components.LookPicker(projectId, targets.firstOrNull() ?: p.pages.first(), used.singleOrNull(), busy == null) { f ->
                        batch { ids, prog -> repo.setFilter(projectId, ids, f, prog) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val cropped = targets.isNotEmpty() && targets.all { it.quad != null }
                        ActionTile(if (cropped) Icons.Rounded.CropFree else Icons.Rounded.Crop, stringResource(if (cropped) R.string.act_uncrop else R.string.act_crop), Modifier.weight(1f)) {
                            batch { ids, prog ->
                                if (cropped) reread(repo.uncropPages(projectId, ids, prog)) else {
                                    val n = repo.autoCropPages(projectId, ids, prog)
                                    reread(n)
                                    uz.kitobskaner.ui.components.toast(context, if (n > 0) cropDone.format(n, ids.size) else cropNone)
                                }
                            }
                        }
                        ActionTile(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.act_rotate), Modifier.weight(1f)) {
                            batch { ids, prog -> reread(repo.rotatePages(projectId, ids, 90, prog)) }
                        }
                        if (selection.isEmpty() && !running && p.ocrDoneCount < p.pages.size) ActionTile(Icons.Rounded.TextSnippet, stringResource(R.string.act_text), Modifier.weight(1f)) {
                            OcrWorker.start(context, projectId)
                        }
                    }
                }
            }
            // matn kartasi faqat kerak bo'lganda: matn olinayotganda yoki olingan bo'lsa
            if (running || p.ocrDoneCount > 0 || p.pages.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                StatusCard(
                    language = p.effectiveLanguage ?: p.language,
                    auto = p.language == "auto",
                    done = p.ocrDoneCount,
                    total = p.pages.size,
                    running = running,
                    enqueued = runningState == WorkInfo.State.ENQUEUED || runningState == WorkInfo.State.BLOCKED,
                    onLanguage = { showLanguage = true },
                    onStart = { OcrWorker.start(context, projectId) },
                    onStop = { OcrWorker.cancel(context, projectId) },
                )
            }
            if (p.pages.size > 1 && selection.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.select_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(p.pages, key = { _, it -> it.id }) { index, page ->
                PageThumb(
                    projectId = projectId,
                    page = page,
                    index = index,
                    running = running,
                    selected = page.id in selection,
                    onClick = {
                        if (selection.isNotEmpty()) {
                            selection = if (page.id in selection) selection - page.id else selection + page.id
                        } else onOpenPage(index)
                    },
                    onLongClick = { selection = selection + page.id },
                )
            }
        }
    }

    if (showSource) SourceSheet(source, onDismiss = { showSource = false }, onBookCam = onBookCam)
    busy?.let { (d, t) -> if (t > 2) ProgressDialog(busyText, if (t > 0) d.toFloat() / t else null, "$d / $t") }
    importing?.let { (d, t) -> ProgressDialog(stringResource(R.string.adding_pages), if (t > 0) d.toFloat() / t else null, "$d / $t") }
    if (showRename) RenameDialog(p.title, stringResource(R.string.book_name), onDismiss = { showRename = false }) {
        scope.launch { repo.rename(projectId, it) }
        showRename = false
    }
    if (showLanguage) LanguageDialog(p.language, onDismiss = { showLanguage = false }) { lang ->
        showLanguage = false
        if (lang != p.language) {
            if (p.ocrDoneCount > 0) pendingLanguage = lang
            else scope.launch {
                if (running) OcrWorker.cancel(context, projectId)
                repo.setLanguage(projectId, lang)
                if (running) OcrWorker.start(context, projectId)
            }
        }
    }
    pendingLanguage?.let { lang ->
        AlertDialog(
            onDismissRequest = { pendingLanguage = null },
            title = { Text(stringResource(R.string.lang_changed)) },
            text = { Text(stringResource(R.string.lang_changed_text, Languages.label(lang))) },
            confirmButton = {
                TextButton(onClick = {
                    pendingLanguage = null
                    scope.launch {
                        OcrWorker.cancel(context, projectId)
                        repo.setLanguage(projectId, lang)
                        repo.resetOcr(projectId, p.pages.map { it.id })
                        OcrWorker.start(context, projectId)
                    }
                }) { Text(stringResource(R.string.yes_rerecognize)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingLanguage = null
                    scope.launch { repo.setLanguage(projectId, lang) }
                }) { Text(stringResource(R.string.only_new_pages)) }
            },
        )
    }
    if (confirmRerun) AlertDialog(
        onDismissRequest = { confirmRerun = false },
        title = { Text(stringResource(R.string.rerecognize)) },
        text = { Text(stringResource(R.string.rerecognize_all_text)) },
        confirmButton = {
            TextButton(onClick = {
                confirmRerun = false
                scope.launch {
                    OcrWorker.cancel(context, projectId)
                    repo.resetOcr(projectId, p.pages.map { it.id })
                    OcrWorker.start(context, projectId)
                }
            }) { Text(stringResource(R.string.start)) }
        },
        dismissButton = { TextButton(onClick = { confirmRerun = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (showDelete) AlertDialog(
        onDismissRequest = { showDelete = false },
        icon = { Icon(Icons.Rounded.Delete, null) },
        title = { Text(stringResource(R.string.delete_q)) },
        text = { Text(stringResource(R.string.delete_book_text, p.title)) },
        confirmButton = {
            TextButton(onClick = {
                showDelete = false
                OcrWorker.cancel(context, projectId)
                scope.launch { repo.delete(projectId) }
                onBack()
            }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { showDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ActionTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(vertical = 9.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(3.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatusCard(
    language: String,
    auto: Boolean,
    done: Int,
    total: Int,
    running: Boolean,
    enqueued: Boolean,
    onLanguage: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(brandGradient),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.TextSnippet, null, tint = Color.White) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            total == 0 -> stringResource(R.string.add_pages)
                            done == total -> stringResource(R.string.text_ready)
                            running && enqueued -> stringResource(R.string.queued)
                            running -> stringResource(R.string.recognizing)
                            else -> stringResource(R.string.not_recognized)
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        stringResource(R.string.ocr_status_sub, done, total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (total > 0 && done == total) Icon(Icons.Rounded.CheckCircle, null, tint = Emerald)
            }
            if (total > 0 && done < total) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // tugma doim to'liq sig'adi, til nomi esa qolgan joyga qisqaradi
                Box(Modifier.weight(1f)) { Surface(
                    onClick = onLanguage,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Translate, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            (if (auto) stringResource(R.string.lang_auto) + ": " else "") + Languages.label(if (auto && language == "auto") null else language),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                } }
                if (total > 0 && done < total) {
                    if (running) {
                        FilledTonalButton(onClick = onStop, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.stop), maxLines = 1, softWrap = false)
                        }
                    } else {
                        Button(onClick = onStart, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.recognize), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageThumb(
    projectId: String,
    page: PageInfo,
    index: Int,
    running: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val repo = App.instance.repository
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .then(
                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                    else Modifier
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            AsyncImage(
                model = uz.kitobskaner.ui.components.revisionImage(repo.thumbFile(projectId, page.id), page.revision),
                contentDescription = stringResource(R.string.page_n, index + 1),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                when {
                    page.ocrDone -> Icon(
                        Icons.Rounded.CheckCircle, null,
                        tint = Emerald,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    running -> Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.HourglassTop, null, Modifier.size(14.dp), tint = Color(0xFF6B7280)) }
                }
            }
            if (selected) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Pill(
                "${index + 1}",
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
