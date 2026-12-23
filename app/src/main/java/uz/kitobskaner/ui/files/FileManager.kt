package uz.kitobskaner.ui.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import uz.kitobskaner.ui.components.FolderArt
import uz.kitobskaner.ui.components.AppGlyph
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.items
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.data.DeviceFiles
import uz.kitobskaner.pdf.mimeOf
import uz.kitobskaner.ui.components.AppIcon
import uz.kitobskaner.ui.components.AppIconView
import uz.kitobskaner.ui.components.findActivity
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.formatSize
import uz.kitobskaner.ui.components.toast
import uz.kitobskaner.ui.theme.GlassButton
import uz.kitobskaner.ui.theme.GlassCard
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- fayl tizimi abstraksiyasi

/**
 * Fayl yoki papka: xotirada (File), foydalanuvchi bergan papkada (SAF) yoki tur bo'yicha yig'ma ro'yxat.
 * Nom, hajm va sana bir marta (fonda) o'qiladi — ro'yxatni saralash va chizish faylga qayta murojaat qilmaydi.
 */
sealed class Node(val name: String, val isDir: Boolean, val size: Long, val modified: Long) {
    abstract val uri: Uri

    class Local(val file: File, title: String? = null) : Node(title ?: file.name, file.isDirectory, if (file.isDirectory) -1 else file.length(), file.lastModified()) {
        override val uri: Uri = Uri.fromFile(file)
    }

    class Saf(override val uri: Uri, name: String, isDir: Boolean, size: Long, modified: Long) : Node(name, isDir, size, modified)

    /** Tanlangan (sevimli) fayllar. */
    class Favs(title: String) : Node(title, true, -1, 0) {
        override val uri: Uri = Uri.parse("qo:favs")
    }
}

private fun safRoot(tree: Uri, name: String) = Node.Saf(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), name, true, -1, 0)

private fun list(context: Context, dir: Node): List<Node> = when (dir) {
    is Node.Local -> (dir.file.listFiles() ?: throw java.io.IOException("list")).filter { !it.name.endsWith(".tmp") && !it.name.startsWith(".") }.map { Node.Local(it) }
    is Node.Favs -> App.instance.recents.recent.value.filter { it.fav }.map { r ->
        val u = Uri.parse(r.uri)
        if (u.scheme == "file") Node.Local(File(u.path!!)) else Node.Saf(u, r.name, false, r.size, r.time)
    }
    is Node.Saf -> {
        // papkadagi hamma fayl bitta so'rov bilan olinadi
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(dir.uri, DocumentsContract.getDocumentId(dir.uri))
        val out = ArrayList<Node>()
        val c = context.contentResolver.query(kids, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        ), null, null, null) ?: throw java.io.IOException("query")
        c.use {
            while (it.moveToNext()) {
                val n = it.getString(1) ?: continue
                if (n.isEmpty() || n.startsWith(".")) continue
                val d = it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                out += Node.Saf(DocumentsContract.buildDocumentUriUsingTree(dir.uri, it.getString(0)), n, d, if (d || it.isNull(3)) -1 else it.getLong(3), if (it.isNull(4)) 0 else it.getLong(4))
            }
        }
        out
    }
}

/** Ekrandan chiqib qaytilganda (hujjat ochib-yopilganda) turgan papka va ro'yxat saqlanib qoladi. */
internal object FilesState {
    val stack = mutableStateListOf<Node>()
    val items = mutableStateListOf<Node>()
    var docs: List<File> = emptyList()
    /** Har skanerlashdan keyin oshadi — ekranlar ro'yxatni yangilaydi. */
    var version by mutableIntStateOf(0)
    var chip by mutableIntStateOf(0)
    var allPlaces by mutableStateOf(false)
    var scanning by mutableStateOf(false)
    var sort by mutableStateOf(Sort.DATE)
    var grid by mutableStateOf(false)
}

private fun mimeFor(name: String): String = mimeOf(File(name))

private fun createSaf(context: Context, dir: Node.Saf, mime: String, name: String): Uri? =
    DocumentsContract.createDocument(context.contentResolver, dir.uri, mime, name)

private fun copyInto(context: Context, src: Node, dstDir: Node): Boolean {
    if (dstDir is Node.Favs) return false
    if (src.isDir) {
        // papkani o'zining ichiga nusxalash cheksiz takrorlanardi
        if (src is Node.Local && dstDir is Node.Local && (dstDir.file.canonicalPath + "/").startsWith(src.file.canonicalPath + "/")) return false
        if (src is Node.Saf && dstDir is Node.Saf && (dstDir.uri == src.uri || dstDir.uri.toString().startsWith(src.uri.toString() + "%2F"))) return false
        val children = list(context, src)
        val target: Node = when (dstDir) {
            is Node.Local -> Node.Local(uniqueLocal(dstDir.file, src.name).also { it.mkdirs() })
            is Node.Saf -> Node.Saf(createSaf(context, dstDir, DocumentsContract.Document.MIME_TYPE_DIR, src.name) ?: return false, src.name, true, -1, 0)
            is Node.Favs -> return false
        }
        return children.all { copyInto(context, it, target) }
    }
    val input = context.contentResolver.openInputStream(src.uri) ?: return false
    input.use { i ->
        when (dstDir) {
            is Node.Local -> {
                val f = uniqueLocal(dstDir.file, src.name)
                try { f.outputStream().use { i.copyTo(it) } } catch (e: Exception) { f.delete(); throw e }
                android.media.MediaScannerConnection.scanFile(context, arrayOf(f.path), null, null)
            }
            is Node.Saf -> {
                val u = createSaf(context, dstDir, mimeFor(src.name), src.name) ?: return false
                context.contentResolver.openOutputStream(u)?.use { i.copyTo(it) } ?: return false
            }
            is Node.Favs -> return false
        }
    }
    return true
}

private fun move(context: Context, src: Node, dstDir: Node): Boolean {
    if (src is Node.Local && dstDir is Node.Local) {
        if (src.file.parentFile?.canonicalPath == dstDir.file.canonicalPath) return true // shu papkaning o'zi
        if (src.isDir && (dstDir.file.canonicalPath + "/").startsWith(src.file.canonicalPath + "/")) return false
        val t = uniqueLocal(dstDir.file, src.name)
        if (src.file.renameTo(t)) { android.media.MediaScannerConnection.scanFile(context, arrayOf(src.file.path, t.path), null, null); return true }
    }
    return copyInto(context, src, dstDir) && delete(context, src)
}

private fun uniqueLocal(dir: File, name: String): File {
    var f = File(dir, name)
    var i = 2
    val base = name.substringBeforeLast('.', name)
    val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
    while (f.exists()) { f = File(dir, "$base ($i)$ext"); i++ }
    return f
}

private fun delete(context: Context, n: Node): Boolean = when (n) {
    is Node.Local -> n.file.deleteRecursively().also { android.media.MediaScannerConnection.scanFile(context, arrayOf(n.file.path), null, null) }
    is Node.Saf -> DocumentsContract.deleteDocument(context.contentResolver, n.uri)
    is Node.Favs -> false
}

/** Qaytaradi: yangi manzil yoki null. */
private fun rename(context: Context, n: Node, newName: String): Uri? = when (n) {
    is Node.Local -> {
        val t = File(n.file.parentFile, newName)
        if (!t.exists() && n.file.renameTo(t)) { android.media.MediaScannerConnection.scanFile(context, arrayOf(n.file.path, t.path), null, null); Uri.fromFile(t) } else null
    }
    is Node.Saf -> DocumentsContract.renameDocument(context.contentResolver, n.uri, newName) ?: n.uri
    is Node.Favs -> null
}

private fun shareNode(context: Context, n: Node) {
    val uri = when (n) {
        is Node.Local -> androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", n.file)
        else -> n.uri
    }
    val i = Intent(Intent.ACTION_SEND).setType(mimeFor(n.name)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(i, n.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Fayl kengaytmasi bo'yicha tur belgisi. */
fun typeIcon(name: String, dir: Boolean = false): AppIcon {
    if (dir) return AppIcon.FOLDER
    return when (name.substringAfterLast('.', "").lowercase()) {
        "doc", "docx", "docm", "dotx", "rtf", "odt" -> AppIcon.WORD
        "xls", "xlsx", "xlsm", "xltx", "csv", "ods" -> AppIcon.EXCEL
        "ppt", "pptx", "pptm", "ppsx", "pps", "odp" -> AppIcon.PPT
        "pdf" -> AppIcon.PDF
        "jpg", "jpeg", "png", "webp", "bmp", "gif", "heic" -> AppIcon.IMAGES
        "txt", "md", "log", "json", "xml", "html", "htm", "epub" -> AppIcon.TXT
        else -> AppIcon.FILE
    }
}

@Composable
fun TypeIcon(name: String, size: Dp, dir: Boolean = false) = AppIconView(typeIcon(name, dir), size)

private fun date(t: Long): String = if (t <= 0) "" else SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(t))

// ---------------------------------------------------------------- ekran

internal enum class Sort { NAME, DATE, SIZE }

/**
 * Fayl menejeri: telefon xotirasi (Yuklamalar, Hujjatlar, Telegram, SD karta), turlar bo'yicha hujjatlar, ilova hujjatlari
 * va qo'shilgan papkalar; saralash, to'r/ro'yxat, qidirish, nusxalash/ko'chirish, nomlash, o'chirish, ulashish.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(onOpen: (Uri) -> Unit, bottomPadding: Dp = 110.dp) {
    val context = LocalContext.current
    val app = App.instance
    val scope = rememberCoroutineScope()
    val folders by app.recents.folders.collectAsState()
    val recent by app.recents.recent.collectAsState()
    val stack = FilesState.stack
    val items = FilesState.items
    var reload by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val sort = FilesState.sort
    val grid = FilesState.grid
    var clip by remember { mutableStateOf<Pair<Node, Boolean>?>(null) } // (manba, ko'chirishmi)
    var dialog by remember { mutableStateOf<Pair<String, Node?>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Node>?>(null) }
    val done = stringResource(R.string.done)
    val fail = stringResource(R.string.op_failed)
    val folderFail = stringResource(R.string.folder_no_access)
    val (access, askAccess) = rememberFileAccess()
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) {
            val d = DocumentFile.fromTreeUri(context, u)
            app.recents.addFolder(u, d?.name ?: u.lastPathSegment ?: context.getString(R.string.folder))
        }
    }
    fun pickFolder() {
        // Android 11+ "Yuklamalar" ildizini tanlashga ruxsat bermaydi — Hujjatlardan boshlanadi
        try { treePicker.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")) } catch (_: Exception) { toast(context, fail) }
    }
    val cur = stack.lastOrNull()
    fun up() { query = ""; searching = false; stack.removeAt(stack.size - 1) }
    fun enter(n: Node) { query = ""; searching = false; items.clear(); stack.add(n) }
    BackHandler(enabled = stack.isNotEmpty() || searching) { if (searching) { searching = false; query = "" } else up() }

    // telefondagi hujjatlar ro'yxati (fonda)
    LaunchedEffect(access, reload) {
        if (access) {
            FilesState.scanning = true
            val l = withContext(Dispatchers.IO) { DeviceFiles.documents(context) }
            FilesState.docs = l
            FilesState.version++
            FilesState.scanning = false
        }
    }
    LaunchedEffect(cur, reload, if (cur is Node.Favs) recent else null) {
        val c = cur ?: run { items.clear(); return@LaunchedEffect }
        loading = items.isEmpty()
        val l = withContext(Dispatchers.IO) { try { list(context, c) } catch (_: Exception) { null } }
        listError = l == null
        items.clear(); items.addAll(l ?: emptyList())
        loading = false
    }
    // qidirish: ildizda — telefondagi hamma hujjat, xotira papkasida — ichma-ich
    LaunchedEffect(query, cur) {
        val q = query.trim()
        if (q.length < 2) { found = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        found = when (cur) {
            null -> (FilesState.docs + (app.exporter.exportsDir.listFiles()?.toList() ?: emptyList())).distinctBy { it.path }.filter { it.name.contains(q, true) }.take(300).map { Node.Local(it) }
            is Node.Local -> withContext(Dispatchers.IO) { DeviceFiles.search(cur.file, q).map { Node.Local(it) } }
            else -> null
        }
    }

    fun op(block: suspend () -> Boolean) {
        scope.launch {
            busy = true
            val ok = try { withContext(Dispatchers.IO) { block() } } catch (_: Exception) { false }
            busy = false
            toast(context, if (ok) done else fail)
            app.exporter.refreshFiles()
            reload++
        }
    }

    fun act(a: String, n: Node) {
        when (a) {
            "copy" -> clip = n to false
            "move" -> clip = n to true
            "share" -> try { shareNode(context, n) } catch (_: Exception) { toast(context, fail) }
            "fav" -> app.recents.setFav(n.uri, n.name, !recent.any { it.uri == n.uri.toString() && it.fav })
            else -> dialog = a to n
        }
    }

    val shown = remember(items.toList(), found, query, sort) {
        (found ?: items.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) })
            .sortedWith(compareByDescending<Node> { it.isDir }.then(
                when (sort) {
                    Sort.NAME -> compareBy { it.name.lowercase() }
                    Sort.DATE -> compareByDescending { it.modified }
                    Sort.SIZE -> compareByDescending { it.size }
                }
            ))
    }

    Column(Modifier.fillMaxSize()) {
        // sarlavha
        Row(Modifier.statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 6.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cur != null) IconButton(onClick = { up() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
            Column(Modifier.weight(1f).padding(start = if (cur == null) 12.dp else 0.dp)) {
                Text(cur?.name ?: stringResource(R.string.tab_files), style = if (cur == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (stack.size > 1) Text(stack.joinToString(" › ") { it.name }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (cur == null) {
                RoundButton(Icons.Rounded.Search, stringResource(R.string.search_files)) { searching = !searching; if (!searching) query = "" }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.padding(end = 8.dp)) {
                    var m by remember { mutableStateOf(false) }
                    RoundButton(Icons.Rounded.MoreHoriz, stringResource(R.string.more)) { m = true }
                    DropdownMenu(expanded = m, onDismissRequest = { m = false }) {
                        listOf(Sort.DATE to R.string.sort_date, Sort.NAME to R.string.sort_name, Sort.SIZE to R.string.sort_size).forEach { (s, l) ->
                            DropdownMenuItem(text = { Text(stringResource(l) + if (sort == s) "  ✓" else "") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, null) }, onClick = { FilesState.sort = s; m = false })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.add_device_folder)) }, leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) }, onClick = { m = false; pickFolder() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.refresh)) }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) }, onClick = { m = false; reload++ })
                    }
                }
            } else IconButton(onClick = { searching = !searching; if (!searching) query = "" }) { Icon(Icons.Rounded.Search, stringResource(R.string.search_files)) }
            if (cur != null) {
                Box {
                    var m by remember { mutableStateOf(false) }
                    IconButton(onClick = { m = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.sort)) }
                    DropdownMenu(expanded = m, onDismissRequest = { m = false }) {
                        listOf(Sort.NAME to R.string.sort_name, Sort.DATE to R.string.sort_date, Sort.SIZE to R.string.sort_size).forEach { (s, l) ->
                            DropdownMenuItem(text = { Text(stringResource(l) + if (sort == s) "  ✓" else "") }, onClick = { FilesState.sort = s; m = false })
                        }
                        DropdownMenuItem(text = { Text(stringResource(if (grid) R.string.view_list else R.string.view_grid)) },
                            leadingIcon = { Icon(if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, null) }, onClick = { FilesState.grid = !grid; m = false })
                    }
                }
                if (cur !is Node.Favs) IconButton(onClick = { dialog = "mkdir" to null }) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.new_folder)) }
            }
        }
        if (searching) OutlinedTextField(
            query, { query = it }, singleLine = true, placeholder = { Text(stringResource(if (cur == null) R.string.search_device else R.string.search_files)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        clip?.let { (src, move) ->
            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (move) R.string.moving_x else R.string.copying_x, src.name), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(enabled = cur != null && cur !is Node.Favs, onClick = {
                        val dst = cur ?: return@TextButton
                        clip = null
                        op { if (move) move(context, src, dst) else copyInto(context, src, dst) }
                    }) { Icon(Icons.Rounded.ContentPaste, null); Text(" " + stringResource(R.string.paste_here)) }
                    IconButton(onClick = { clip = null }) { Icon(Icons.Rounded.Close, null) }
                }
            }
        }

        if (cur == null && found == null) {
            val favs = recent.filter { it.fav }
            val places = remember(access) { if (access) DeviceFiles.places(context) else emptyList() }
            var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
            val own by app.exporter.files.collectAsState()
            LaunchedEffect(places, own, FilesState.version) {
                counts = withContext(Dispatchers.IO) { (places.map { it.dir } + app.exporter.exportsDir).associate { d -> d.path to (d.listFiles()?.count { !it.name.startsWith(".") } ?: 0) } }
            }
            val all = remember(FilesState.version, own, FilesState.chip, sort) {
                val ext = chips[FilesState.chip].third
                (own + FilesState.docs).distinctBy { it.path }.filter { f -> ext.isEmpty() || f.extension.lowercase() in ext }.map { Node.Local(it) }.let { l ->
                    when (sort) { Sort.NAME -> l.sortedBy { it.name.lowercase() }; Sort.DATE -> l.sortedByDescending { it.modified }; Sort.SIZE -> l.sortedByDescending { it.size } }
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chips.size) { i -> KindChip(chips[i].first, stringResource(chips[i].second), FilesState.chip == i) { FilesState.chip = i } }
                    }
                }
                if (!access) item {
                    GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val ask = DeviceFiles.canAsk
                            Text(stringResource(if (ask) R.string.access_title else R.string.folders_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(if (ask) R.string.access_text else R.string.folders_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            GlassButton(onClick = { if (ask) askAccess() else pickFolder() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(if (ask) R.string.access_grant else R.string.add_device_folder), fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                if (FilesState.chip == 0) {
                    val full = FilesState.allPlaces
                    item { SectionBar(stringResource(R.string.folders), stringResource(if (full) R.string.show_less else R.string.see_all_short)) { FilesState.allPlaces = !full } }
                    item {
                        val t = stringResource(R.string.my_documents)
                        FolderCard({ FolderArt(Color(0xFF7CC142), 42.dp) }, t, stringResource(R.string.n_files, counts[app.exporter.exportsDir.path] ?: 0)) { enter(Node.Local(app.exporter.exportsDir, t)) }
                    }
                    items(places.filter { full || it.title == R.string.place_downloads || it.title == R.string.place_telegram }) { p ->
                        val t = stringResource(p.title) + if (p.title == R.string.place_sd) " (${p.dir.name})" else ""
                        FolderCard({
                            when (p.title) {
                                R.string.place_internal -> AppIconView(AppIcon.PHONE, 42.dp)
                                R.string.place_sd -> AppIconView(AppIcon.SD, 42.dp)
                                R.string.place_telegram -> FolderArt(Color(0xFF29A9EA), 42.dp)
                                R.string.place_whatsapp -> FolderArt(Color(0xFF22C55E), 42.dp)
                                R.string.place_documents -> FolderArt(Color(0xFFFFB020), 42.dp)
                                else -> FolderArt(Color(0xFF2F8BF6), 42.dp)
                            }
                        }, t, stringResource(R.string.n_items, counts[p.dir.path] ?: 0)) { enter(Node.Local(p.dir, t)) }
                    }
                    item {
                        val t = stringResource(R.string.favorites)
                        FolderCard({ AppIconView(AppIcon.HEART, 42.dp) }, t, stringResource(R.string.n_files, favs.size)) { enter(Node.Favs(t)) }
                    }
                    if (full || !DeviceFiles.canAsk) items(folders, key = { "f" + it.uri }) { f ->
                        var m by remember { mutableStateOf(false) }
                        Box {
                            FolderCard({ FolderArt(Color(0xFF8B9BB0), 42.dp) }, f.name, stringResource(R.string.device_folder), onLong = { m = true }) {
                                val tree = Uri.parse(f.uri)
                                if (context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }) enter(safRoot(tree, f.name)) else toast(context, folderFail)
                            }
                            DropdownMenu(expanded = m, onDismissRequest = { m = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.remove_from_list)) }, leadingIcon = { Icon(Icons.Rounded.Close, null) }, onClick = { m = false; app.recents.removeFolder(f.uri) })
                            }
                        }
                    }
                    if (full) item { FolderCard({ AppIconView(AppIcon.ADD_FOLDER, 42.dp) }, stringResource(R.string.add_device_folder), stringResource(R.string.add_device_folder_sub)) { pickFolder() } }
                    item { StorageCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                }
                item { SectionBar(stringResource(if (FilesState.chip == 0) R.string.all_files else R.string.found_files, all.size), null) {} }
                if (all.isEmpty()) item {
                    if (FilesState.scanning) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
                    else Text(stringResource(R.string.empty_folder), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
                }
                items(all, key = { "a" + it.uri }) { n ->
                    NodeRow(n, recent.any { it.uri == n.uri.toString() && it.fav }, null, Modifier.padding(horizontal = 16.dp), { onOpen(n.uri) }) { a -> act(a, n) }
                }
            }
        } else {
            if (loading) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
            else if (shown.isEmpty()) Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (listError) R.string.folder_no_access else if (query.isNotBlank()) R.string.search_empty else R.string.empty_folder), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (listError && !access && DeviceFiles.canAsk) androidx.compose.material3.TextButton(onClick = askAccess) { Text(stringResource(R.string.access_grant)) }
            }
            LazyVerticalGrid(
                if (grid) GridCells.Adaptive(108.dp) else GridCells.Fixed(1),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(if (grid) 10.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown, key = { it.uri.toString() }) { n ->
                    val fav = recent.any { it.uri == n.uri.toString() && it.fav }
                    val open: () -> Unit = { if (n.isDir) enter(n) else onOpen(n.uri) }
                    val parent = if (n is Node.Local && found != null) n.file.parentFile?.name else null
                    if (grid) NodeTile(n, fav, open) { a -> act(a, n) } else NodeRow(n, fav, parent, Modifier, open) { a -> act(a, n) }
                }
            }
        }
    }

    when (dialog?.first) {
        "mkdir" -> NameDialog(stringResource(R.string.new_folder), "", onDismiss = { dialog = null }) { name ->
            dialog = null
            val c = cur ?: return@NameDialog
            op {
                when (c) {
                    is Node.Local -> File(c.file, name).let { !it.exists() && it.mkdirs() }
                    is Node.Saf -> createSaf(context, c, DocumentsContract.Document.MIME_TYPE_DIR, name) != null
                    is Node.Favs -> false
                }
            }
        }
        "rename" -> dialog?.second?.let { n ->
            NameDialog(stringResource(R.string.rename), n.name, onDismiss = { dialog = null }) { name ->
                dialog = null
                // kengaytma yozilmagan bo'lsa, eskisini saqlaymiz
                val ext = n.name.substringAfterLast('.', "")
                val finalName = if (!n.isDir && ext.isNotEmpty() && !name.contains('.')) "$name.$ext" else name
                op { rename(context, n, finalName)?.also { app.recents.renamed(n.uri.toString(), it.toString(), finalName) } != null }
            }
        }
        "delete" -> dialog?.second?.let { n ->
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.delete_q)) },
                text = { Text(n.name) },
                confirmButton = { TextButton(onClick = { dialog = null; op { delete(context, n).also { if (it) app.recents.remove(n.uri.toString()) } } }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        "info" -> dialog?.second?.let { n ->
            var size by remember(n) { mutableStateOf<Long?>(null) }
            LaunchedEffect(n) { size = withContext(Dispatchers.IO) { if (n is Node.Local && n.isDir) n.file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else n.size } }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.file_info)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoRow(stringResource(R.string.info_name), n.name)
                        InfoRow(stringResource(R.string.info_type), if (n.isDir) stringResource(R.string.folder) else mimeFor(n.name))
                        InfoRow(stringResource(R.string.info_size), size?.let { if (it >= 0) formatSize(it) else "—" } ?: "…")
                        InfoRow(stringResource(R.string.info_modified), date(n.modified).ifEmpty { "—" })
                        InfoRow(stringResource(R.string.info_location), if (n is Node.Local) n.file.parent ?: "" else (stack.joinToString("/") { it.name }))
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.close)) } },
            )
        }
    }
    if (busy) ProgressDialog(stringResource(R.string.preparing), null)
}

@Composable
private fun InfoRow(k: String, v: String) {
    Column { Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(v, style = MaterialTheme.typography.bodyMedium) }
}

private val chips = listOf(
    Triple<AppIcon?, Int, Set<String>>(null, R.string.cat_all, emptySet()),
    Triple(AppIcon.WORD, R.string.chip_doc, DeviceFiles.Kind.WORD.ext),
    Triple(AppIcon.PPT, R.string.chip_ppt, DeviceFiles.Kind.SLIDES.ext),
    Triple(AppIcon.EXCEL, R.string.chip_xls, DeviceFiles.Kind.EXCEL.ext),
    Triple(AppIcon.PDF, R.string.cat_pdf, DeviceFiles.Kind.PDF.ext),
    Triple(AppIcon.TXT, R.string.chip_txt, DeviceFiles.Kind.TEXT.ext),
    Triple(AppIcon.IMAGES, R.string.cat_images, setOf("jpg", "jpeg", "png", "webp")),
)

@Composable
private fun KindChip(icon: AppIcon?, text: String, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val sh = RoundedCornerShape(50)
    Row(
        Modifier.clip(sh).then(if (on) Modifier.background(uz.kitobskaner.ui.theme.brandGradient) else Modifier.background(c.surface).border(1.dp, c.outlineVariant, sh))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon == null) Icon(Icons.Rounded.GridView, null, tint = if (on) Color.White else c.primary, modifier = Modifier.size(18.dp)) else AppGlyph(icon, 18.dp)
        Spacer(Modifier.width(7.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else c.onSurface)
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).shadow(2.dp, CircleShape, spotColor = Color(0x22000000), ambientColor = Color(0x22000000)).clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface) }
}

/** Bo'lim sarlavhasi va o'ngdagi yashil havola. */
@Composable
fun SectionBar(title: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
        if (action != null) Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(icon: @Composable () -> Unit, title: String, sub: String, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f))
        }
    }
}

/** "Bugun, 14:20", "Kecha, 18:05" yoki sana. */
@Composable
fun niceDate(t: Long): String {
    if (t <= 0) return ""
    val now = java.util.Calendar.getInstance()
    val c = java.util.Calendar.getInstance().apply { timeInMillis = t }
    fun f(p: String) = SimpleDateFormat(p, Locale.getDefault()).format(Date(t))
    val same = c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
    val d = now.get(java.util.Calendar.DAY_OF_YEAR) - c.get(java.util.Calendar.DAY_OF_YEAR)
    return when {
        same && d == 0 -> stringResource(R.string.today) + ", " + f("HH:mm")
        same && d == 1 -> stringResource(R.string.yesterday) + ", " + f("HH:mm")
        same -> f("dd.MM, HH:mm")
        else -> f("dd.MM.yyyy")
    }
}

@Composable
private fun NodeMenu(n: Node, fav: Boolean, open: Boolean, onClose: () -> Unit, onAct: (String) -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onClose) {
        @Composable
        fun entry(t: Int, i: androidx.compose.ui.graphics.vector.ImageVector, a: String, red: Boolean = false) {
            val c = if (red) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            DropdownMenuItem(text = { Text(stringResource(t), color = c) }, leadingIcon = { Icon(i, null, tint = c) }, onClick = { onClose(); onAct(a) })
        }
        if (!n.isDir) entry(R.string.share, Icons.Rounded.IosShare, "share")
        if (!n.isDir) entry(if (fav) R.string.unfavorite else R.string.add_favorite, if (fav) Icons.Rounded.StarBorder else Icons.Rounded.Star, "fav")
        entry(R.string.rename, Icons.Rounded.Edit, "rename")
        entry(R.string.copy_cells, Icons.Rounded.ContentCopy, "copy")
        entry(R.string.move_to, Icons.AutoMirrored.Rounded.DriveFileMove, "move")
        entry(R.string.file_info, Icons.Rounded.Info, "info")
        entry(R.string.delete, Icons.Rounded.Delete, "delete", true)
    }
}

@Composable
private fun NodeIcon(n: Node, size: Dp) = if (n.isDir) FolderArt(Color(0xFF2F8BF6), size) else TypeIcon(n.name, size)

/** Bitta fayl qatori (karta). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeRow(n: Node, fav: Boolean, parent: String?, modifier: Modifier, onOpen: () -> Unit, onAct: (String) -> Unit) {
    var m by remember { mutableStateOf(false) }
    Box(modifier) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { m = true }).padding(start = 12.dp, top = 9.dp, bottom = 9.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NodeIcon(n, 42.dp)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.name, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(if (n.isDir) null else n.name.substringAfterLast('.', "").uppercase().ifEmpty { null }, if (n.isDir || n.size < 0) null else formatSize(n.size), niceDate(n.modified).ifEmpty { null }, parent).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (fav) Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFB020), modifier = Modifier.size(18.dp))
                IconButton(onClick = { m = true }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd)) { NodeMenu(n, fav, m, { m = false }, onAct) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeTile(n: Node, fav: Boolean, onOpen: () -> Unit, onAct: (String) -> Unit) {
    var m by remember { mutableStateOf(false) }
    Box {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { m = true }).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                NodeIcon(n, 50.dp)
                Spacer(Modifier.height(6.dp))
                Text(n.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        NodeMenu(n, fav, m, { m = false }, onAct)
    }
}

/** Xotira holati; "Tozalash" ilovaning vaqtinchalik fayllarini o'chiradi (hujjatlarga tegmaydi). */
@Composable
fun StorageCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val stat = remember(tick) { try { android.os.StatFs(DeviceFiles.internal.path) } catch (_: Exception) { try { android.os.StatFs(context.filesDir.path) } catch (_: Exception) { null } } }
    val total = stat?.totalBytes ?: 0L
    val free = stat?.availableBytes ?: 0L
    val used = (total - free).coerceAtLeast(0)
    AppCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp)) {
            Text(stringResource(R.string.storage), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(formatSize(used), style = MaterialTheme.typography.titleLarge)
                Text(" / " + formatSize(total), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 2.dp))
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(.6f).height(6.dp).background(Color.White.copy(alpha = .35f), RoundedCornerShape(3.dp))) {
                Box(Modifier.fillMaxWidth(if (total > 0) (used.toFloat() / total).coerceIn(0.01f, 1f) else .01f).height(6.dp).background(Color.White, RoundedCornerShape(3.dp)))
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.storage_free, formatSize(free)), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable {
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { cleanCache(context) }
                        tick++
                        toast(context, if (n > 0) context.getString(R.string.cleaned, formatSize(n)) else context.getString(R.string.nothing_to_clean))
                    }
                }.padding(horizontal = 18.dp, vertical = 8.dp),
            ) { Text(stringResource(R.string.clean), color = Color(0xFF049A78), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun AppCard(modifier: Modifier, content: @Composable () -> Unit) = uz.kitobskaner.ui.components.BrandCard(modifier, content)

/** Keshdagi bir soatdan eski vaqtinchalik nusxalar o'chiriladi; bo'shagan hajm qaytadi. */
internal fun cleanCache(c: Context): Long {
    val old = System.currentTimeMillis() - 3600_000L
    var n = 0L
    c.cacheDir.walkBottomUp().forEach { f ->
        if (f == c.cacheDir) return@forEach
        if (f.isFile && f.lastModified() < old) { val l = f.length(); if (f.delete()) n += l }
        else if (f.isDirectory && f.lastModified() < old && f.listFiles()?.isEmpty() == true) f.delete()
    }
    return n
}

/** Bitta karta ichidagi ro'yxat. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    GlassCard(modifier.fillMaxWidth()) { Column { content() } }
}

@Composable
fun RowLine() = androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaceRow(icon: AppIcon, title: String, sub: String?, onLong: (() -> Unit)? = null, trailing: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconView(icon, 36.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f), modifier = Modifier.size(20.dp))
    }
}

/** Telefon fayllariga ruxsat holati va uni so'rash. Sozlamalardan qaytganda holat yangilanadi. */
@Composable
fun rememberFileAccess(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    var ok by remember { mutableStateOf(DeviceFiles.hasAccess(context)) }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { ok = DeviceFiles.hasAccess(context) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ok = DeviceFiles.hasAccess(context)
        // "boshqa so'ralmasin" tanlangan bo'lsa, oyna chiqmaydi — ilova sozlamalari ochiladi
        val act = context.findActivity()
        if (!ok && act != null && !act.shouldShowRequestPermissionRationale(android.Manifest.permission.READ_EXTERNAL_STORAGE))
            try { settings.launch(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))) } catch (_: Exception) {}
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { ok = DeviceFiles.hasAccess(context); onPauseOrDispose { } }
    val ask: () -> Unit = {
        if (android.os.Build.VERSION.SDK_INT < 30) perms.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
        else DeviceFiles.accessIntents(context).any { i -> try { settings.launch(i); true } catch (_: Exception) { false } }
    }
    return ok to ask
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    val bad = v.isBlank() || v.any { it in "\\/:*?\"<>|" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, singleLine = true, isError = bad && v.isNotEmpty()) },
        confirmButton = { TextButton(onClick = { onOk(v.trim()) }, enabled = !bad) { Text(stringResource(R.string.apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
