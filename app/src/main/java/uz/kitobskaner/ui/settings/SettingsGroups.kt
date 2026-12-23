package uz.kitobskaner.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import uz.kitobskaner.BuildConfig
import uz.kitobskaner.R
import uz.kitobskaner.data.AppSettings
import uz.kitobskaner.data.Backup
import uz.kitobskaner.data.ImageFilter
import uz.kitobskaner.data.ImageQuality
import uz.kitobskaner.ui.components.ProgressDialog
import uz.kitobskaner.ui.components.formatSize
import uz.kitobskaner.ui.components.shareFile
import uz.kitobskaner.ui.components.toast
import uz.kitobskaner.ui.files.cleanCache
import uz.kitobskaner.ui.files.rememberFileAccess
import uz.kitobskaner.ui.office.NewDocPrefs
import uz.kitobskaner.ui.office.ReaderPrefs
import java.io.File

private val store get() = App.instance.settingsStore

@Composable
private fun current(): AppSettings { val s by store.state.collectAsState(); return s }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, l) -> FilterChip(v == value, { onPick(v) }, label = { Text(l) }) }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun GeneralGroup() {
    val s = current()
    Group(stringResource(R.string.set_general)) {
        Choice(stringResource(R.string.set_start), listOf(0 to stringResource(R.string.set_start_home), 1 to stringResource(R.string.set_start_files)), s.startTab) { v -> store.update { it.copy(startTab = v) } }
        Toggle(stringResource(R.string.set_keep_on), stringResource(R.string.set_keep_on_sub), s.keepScreenOn) { v -> store.update { it.copy(keepScreenOn = v) } }
    }
}

@Composable
internal fun ScanGroup() {
    val s = current()
    Group(stringResource(R.string.sec_scan)) {
        Toggle(stringResource(R.string.set_autocrop), stringResource(R.string.set_autocrop_sub), s.autoCrop) { v -> store.update { it.copy(autoCrop = v) } }
        Toggle(stringResource(R.string.set_autoocr), stringResource(R.string.set_autoocr_sub), s.autoOcr) { v -> store.update { it.copy(autoOcr = v) } }
        Toggle(stringResource(R.string.set_shutter), stringResource(R.string.set_shutter_sub), s.shutterSound) { v -> store.update { it.copy(shutterSound = v) } }
        Choice(
            stringResource(R.string.image_filter),
            listOf(ImageFilter.ORIGINAL to R.string.f_original, ImageFilter.ENHANCED to R.string.f_enhanced, ImageFilter.GRAY to R.string.f_gray, ImageFilter.BW to R.string.f_bw).map { it.first to stringResource(it.second) },
            s.imageFilter,
        ) { v -> store.update { it.copy(imageFilter = v) } }
        Choice(
            stringResource(R.string.set_quality),
            listOf(ImageQuality.HIGH to R.string.set_q_high, ImageQuality.MEDIUM to R.string.set_q_mid, ImageQuality.LOW to R.string.set_q_low).map { it.first to stringResource(it.second) },
            s.imageQuality,
        ) { v -> store.update { it.copy(imageQuality = v) } }
    }
}

@Composable
internal fun SignGroup(onSignatures: () -> Unit) {
    val items by App.instance.signatures.items.collectAsState()
    Group(stringResource(R.string.sign_title)) {
        Action(Icons.Rounded.Approval, stringResource(R.string.sign_library), stringResource(R.string.set_sign_count, items.size), onSignatures)
    }
}

@Composable
internal fun ReadingGroup() {
    val context = LocalContext.current
    val prefs = remember { ReaderPrefs(context) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var doc by remember { mutableStateOf(prefs.view("doc")) }
    var speed by remember { mutableStateOf(prefs.speed) }
    Group(stringResource(R.string.set_reading)) {
        Choice(
            stringResource(R.string.background),
            listOf("" to R.string.set_bg_white, "sepia" to R.string.set_bg_sepia, "green" to R.string.set_bg_green, "dark" to R.string.set_bg_dark).map { it.first to stringResource(it.second) }, theme,
        ) { theme = it; prefs.theme = it }
        Choice(stringResource(R.string.set_word_view), listOf("desktop" to stringResource(R.string.view_a4), "mobile" to stringResource(R.string.view_mobile)), doc) { doc = it; prefs.setView("doc", it) }
        Choice(stringResource(R.string.set_speech), listOf(.75f, 1f, 1.25f, 1.5f, 2f).map { it to "${it}×" }, speed) { speed = it; prefs.speed = it }
    }
}

@Composable
internal fun NewDocGroup() {
    val context = LocalContext.current
    val prefs = remember { NewDocPrefs(context) }
    var font by remember { mutableStateOf(prefs.font) }
    var size by remember { mutableStateOf(prefs.size) }
    var line by remember { mutableStateOf(prefs.line) }
    Group(stringResource(R.string.set_newdoc)) {
        Choice(stringResource(R.string.font_family), listOf("Times New Roman", "Calibri", "Arial", "Georgia", "Tahoma").map { it to it }, font) { font = it; prefs.font = it }
        Choice(stringResource(R.string.font_size), listOf(11f, 12f, 13f, 14f, 16f).map { it to it.toInt().toString() }, size) { size = it; prefs.size = it }
        Choice(stringResource(R.string.line_spacing), listOf(1f to "1.0", 1.15f to "1.15", 1.5f to "1.5", 2f to "2.0"), line) { line = it; prefs.line = it }
    }
}

@Composable
internal fun SecurityGroup() {
    val context = LocalContext.current
    val s = current()
    val noLock = stringResource(R.string.set_lock_none)
    Group(stringResource(R.string.set_security)) {
        Toggle(stringResource(R.string.set_lock), stringResource(R.string.set_lock_sub), s.appLock) { v ->
            if (v && !AppLock.available(context)) toast(context, noLock) else store.update { it.copy(appLock = v) }
        }
        if (s.appLock) Choice(
            stringResource(R.string.set_lock_after),
            listOf(0 to stringResource(R.string.set_lock_now), 1 to stringResource(R.string.set_minutes, 1), 5 to stringResource(R.string.set_minutes, 5), 15 to stringResource(R.string.set_minutes, 15)), s.lockAfterMin,
        ) { v -> store.update { it.copy(lockAfterMin = v) } }
        Toggle(stringResource(R.string.set_secure), stringResource(R.string.set_secure_sub), s.secureScreen) { v -> store.update { it.copy(secureScreen = v) } }
    }
}

private fun sizeOf(f: File): Long = f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

@Composable
internal fun DataGroup() {
    val context = LocalContext.current
    val app = App.instance
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val (access, askAccess) = rememberFileAccess()
    val sizes by produceState<Pair<Long, Long>?>(null, tick) {
        value = withContext(Dispatchers.IO) { listOf("exports", "projects", "signatures").sumOf { sizeOf(File(context.filesDir, it)) } to sizeOf(context.cacheDir) }
    }
    val fail = stringResource(R.string.error)

    fun work(block: suspend (Context) -> String) = scope.launch(Dispatchers.Main) {
        busy = true
        try { toast(context, block(context)) }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) { toast(context, fail + ": " + (e.message ?: e.javaClass.simpleName)) }
        finally { busy = false; tick++ }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
        if (u != null) work { c -> c.getString(R.string.backup_done, Backup.write(c, u)) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) work { c -> c.getString(R.string.restore_done, try { Backup.read(c, u) } catch (e: IllegalArgumentException) { throw IllegalArgumentException(c.getString(R.string.restore_bad)) }) }
    }

    Group(stringResource(R.string.set_data)) {
        if (uz.kitobskaner.data.DeviceFiles.canAsk) Action(Icons.Rounded.Folder, stringResource(R.string.set_access), stringResource(if (access) R.string.set_access_on else R.string.set_access_off)) { askAccess() }
        Action(Icons.Rounded.Backup, stringResource(R.string.set_backup), stringResource(R.string.set_backup_sub, formatSize(sizes?.first ?: 0L))) {
            save.launch("QulayOfis-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".zip")
        }
        Action(Icons.Rounded.Unarchive, stringResource(R.string.set_restore), stringResource(R.string.set_restore_sub)) { open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
        Action(Icons.Rounded.CleaningServices, stringResource(R.string.set_cache), formatSize(sizes?.second ?: 0L)) {
            work { c -> val n = withContext(Dispatchers.IO) { cleanCache(c) }; if (n > 0) c.getString(R.string.cleaned, formatSize(n)) else c.getString(R.string.nothing_to_clean) }
        }
        Action(Icons.Rounded.History, stringResource(R.string.set_history), stringResource(R.string.set_history_sub)) { confirm = "history" }
        Action(Icons.Rounded.RestartAlt, stringResource(R.string.set_reset), stringResource(R.string.set_reset_sub)) { confirm = "reset" }
        Action(Icons.Rounded.IosShare, stringResource(R.string.set_share), stringResource(if (BuildConfig.PLAY) R.string.set_share_link else R.string.set_share_sub)) {
            // Play Market ilovani bo'laklab o'rnatadi — APK nusxasi boshqa telefonda ishlamaydi, havola yuboriladi
            if (BuildConfig.PLAY) {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, context.getString(R.string.app_name) + "\nhttps://play.google.com/store/apps/details?id=" + context.packageName)
                try { context.startActivity(android.content.Intent.createChooser(i, null)) } catch (_: Exception) { toast(context, fail) }
                return@Action
            }
            scope.launch(Dispatchers.Main) {
                try {
                    val f = withContext(Dispatchers.IO) {
                        File(context.cacheDir, "share/QulayOfis-${BuildConfig.VERSION_NAME}.apk").also { it.parentFile?.mkdirs(); File(context.applicationInfo.sourceDir).copyTo(it, true) }
                    }
                    shareFile(context, f, "application/vnd.android.package-archive")
                } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(context, fail) }
            }
        }
    }

    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(if (what == "reset") R.string.set_reset else R.string.set_history)) },
            text = { Text(stringResource(if (what == "reset") R.string.set_reset_sub else R.string.set_history_sub)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    // til va qulf o'zgarmaydi: aks holda foydalanuvchi begona tilda yoki himoyasiz qoladi
                    if (what == "reset") store.update { AppSettings(appLanguage = it.appLanguage, appLock = it.appLock, lockAfterMin = it.lockAfterMin, secureScreen = it.secureScreen) }
                    else app.recents.clearHistory()
                }) { Text(stringResource(R.string.set_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (busy) ProgressDialog(stringResource(R.string.preparing), null)
}

/** Maxfiylik siyosati va litsenziyalar: matnlar ilova ichida, internetsiz ochiladi. */
@Composable
internal fun LegalGroup() {
    val context = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    Group(stringResource(R.string.set_legal)) {
        Action(Icons.Rounded.PrivacyTip, stringResource(R.string.set_privacy), stringResource(R.string.set_privacy_sub)) { open = "privacy" }
        Action(Icons.Rounded.Code, stringResource(R.string.set_licenses), stringResource(R.string.set_licenses_sub)) { open = "licenses" }
    }
    open?.let { what ->
        val text = remember(what) {
            if (what == "privacy") context.getString(R.string.privacy_body)
            else try { context.assets.open("licenses.txt").use { it.readBytes().toString(Charsets.UTF_8) } } catch (_: Exception) { "" }
        }
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(stringResource(if (what == "privacy") R.string.set_privacy else R.string.set_licenses)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text, style = MaterialTheme.typography.bodyMedium) } },
            confirmButton = { TextButton(onClick = { open = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}
