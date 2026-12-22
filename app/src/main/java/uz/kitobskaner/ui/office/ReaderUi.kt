package uz.kitobskaner.ui.office

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import uz.kitobskaner.R
import java.util.Locale

/** Mundarija bandi: [block] — hujjatdagi blok raqami (yoki PDF sahifasi). */
class TocItem(val title: String, val level: Int, val block: Int, val page: Int)

/** O'qish uchun matn bo'lagi. */
class SayItem(val block: Int, val text: String)

internal fun jsonList(s: String?): List<JsonObject> = try {
    (Json.parseToJsonElement(s ?: "[]") as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
} catch (_: Exception) {
    emptyList()
}

internal fun JsonObject.int(k: String, def: Int = 0) = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: def
internal fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""

/** O'qilgan joy va ko'rinish sozlamalari (faqat shu qurilmada). */
class ReaderPrefs(context: Context) {
    private val p = context.getSharedPreferences("reader", Context.MODE_PRIVATE)
    var theme: String get() = p.getString("theme", "") ?: ""; set(v) { p.edit().putString("theme", v).apply() }
    var zoom: Float get() = p.getFloat("zoom", 1f); set(v) { p.edit().putFloat("zoom", v).apply() }
    var speed: Float get() = p.getFloat("speed", 1f); set(v) { p.edit().putFloat("speed", v).apply() }
    fun view(kind: String): String = p.getString("view_$kind", "desktop") ?: "desktop"
    fun setView(kind: String, v: String) = p.edit().putString("view_$kind", v).apply()
    private fun key(uri: String) = "pos_" + Integer.toHexString(uri.hashCode()) + "_" + uri.length
    fun pos(uri: String): Int = p.getInt(key(uri), 0)
    fun setPos(uri: String, b: Int) {
        val e = p.edit()
        if (b <= 0) e.remove(key(uri)) else e.putInt(key(uri), b)
        // eski yozuvlar cheksiz to'planmasin
        val all = p.all.keys.filter { it.startsWith("pos_") }
        if (all.size > 400) all.take(100).forEach { e.remove(it) }
        e.apply()
    }
}

/**
 * Hujjatni ovoz chiqarib o'qish (Android TextToSpeech). O'zbekcha ovoz telefonda o'rnatilmagan bo'lsa,
 * eng yaqin mavjud ovoz (turkcha) tanlanadi; kirill matn uchun — ruscha.
 */
class SpeechReader(private val context: Context, private val onItem: (Int) -> Unit) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var items: List<SayItem> = emptyList()
    private val main = Handler(Looper.getMainLooper())
    private var gen = 0
    var active by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var index by mutableIntStateOf(0)
    var speed by mutableFloatStateOf(1f)
    /** "uz" — haqiqiy o'zbek ovozi; aks holda ishlatilayotgan til kodi. */
    var voice by mutableStateOf("")
    var failed by mutableStateOf(false)
    val count get() = items.size

    fun start(list: List<SayItem>, from: Int) {
        items = list
        index = list.indexOfFirst { it.block >= from }.coerceAtLeast(0)
        active = true; failed = false
        if (tts == null) {
            tts = TextToSpeech(context.applicationContext) { st ->
                main.post {
                    ready = st == TextToSpeech.SUCCESS
                    if (!ready) { failed = true; playing = false } else {
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) { main.post { done(id) } }
                            @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { done(id) } }
                        })
                        pickVoice(); speak()
                    }
                }
            }
        } else if (ready) { pickVoice(); speak() }
    }

    private fun pickVoice() {
        val t = tts ?: return
        val sample = items.drop(index).take(20).joinToString(" ") { it.text }.take(3000)
        val cyr = sample.count { it in 'А'..'я' || it in "ўқғҳЎҚҒҲёЁ" }
        val lat = sample.count { it in 'a'..'z' || it in 'A'..'Z' }
        val words = sample.lowercase().split(Regex("[^\\p{L}'’ʻʼ‘`]+"))
        val en = words.count { it in setOf("the", "of", "and", "to", "in", "is", "for", "with", "that", "this") }
        val uz = words.count { it in setOf("va", "bilan", "uchun", "bu", "bir", "ham", "deb", "yoki", "bo'lgan", "boʻlgan", "ва", "билан", "учун", "ҳам", "бўлган", "бир") }
        val prefer = when {
            cyr > lat && (uz > 0 || sample.any { it in "ўқғҳЎҚҒҲ" }) -> listOf("uz", "ru")
            cyr > lat -> listOf("ru")
            en > uz && en > 2 -> listOf("en")
            else -> listOf("uz", "tr", "az", Locale.getDefault().language, "en")
        }
        voice = ""
        for (l in prefer) {
            val r = try { t.setLanguage(Locale(l)) } catch (_: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
            if (r >= TextToSpeech.LANG_AVAILABLE) { voice = l; break }
        }
        if (voice.isEmpty()) failed = true
    }

    private fun parts(s: String): List<String> {
        val max = 900
        if (s.length <= max) return listOf(s)
        val out = ArrayList<String>()
        var rest = s
        while (rest.length > max) {
            val cut = listOf(". ", "! ", "? ", "; ", ", ", " ").firstNotNullOfOrNull { d -> rest.lastIndexOf(d, max).takeIf { it > max / 3 } } ?: max
            out += rest.substring(0, (cut + 1).coerceAtMost(rest.length)); rest = rest.substring((cut + 1).coerceAtMost(rest.length))
        }
        if (rest.isNotBlank()) out += rest
        return out
    }

    private fun speak() {
        val t = tts ?: return
        val it = items.getOrNull(index)
        if (it == null || !ready || failed) { playing = false; return }
        gen++
        playing = true
        t.setSpeechRate(speed)
        val ps = parts(it.text)
        ps.forEachIndexed { i, s -> t.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "$gen:${if (i == ps.size - 1) "last" else "part"}") }
        onItem(it.block)
    }

    private fun done(id: String?) {
        if (id != "$gen:last" || !playing) return
        if (index + 1 < items.size) { index++; speak() } else playing = false
    }

    fun toggle() { if (playing) { playing = false; gen++; tts?.stop() } else speak() }
    fun move(d: Int) { index = (index + d).coerceIn(0, (items.size - 1).coerceAtLeast(0)); speak() }
    fun rate(v: Float) { speed = v; if (playing) speak() }
    fun stop() { active = false; playing = false; gen++; tts?.stop(); onItem(-1) }
    fun release() { gen++; playing = false; try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}; tts = null; ready = false }
}

/** Pastki panel tugmasi. */
class BarItem(val icon: ImageVector, val label: String, val selected: Boolean = false, val onClick: () -> Unit)

@Composable
fun ReaderBar(items: List<BarItem>) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, shadowElevation = 12.dp, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp)) {
            for (it in items) Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = it.onClick).padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val c = if (it.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                Icon(it.icon, it.label, tint = c, modifier = Modifier.size(23.dp))
                Spacer(Modifier.height(3.dp))
                Text(it.label, fontSize = 11.sp, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (it.selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

/** "3 / 12" — joriy sahifa; bosilsa sahifaga o'tish oynasi ochiladi. */
@Composable
fun PagePill(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Surface(color = Color(0xCC17191F), shape = CircleShape, modifier = modifier.then(if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick) else Modifier)) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
    }
}

@Composable
fun GoToPageDialog(count: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var v by remember { mutableStateOf("") }
    val n = v.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.go_to_page)) },
        text = {
            OutlinedTextField(v, { t -> v = t.filter { it.isDigit() }.take(5) }, singleLine = true, label = { Text("1 – $count") }, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(enabled = n != null && n in 1..count, onClick = { onGo(n!!) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentsSheet(items: List<TocItem>, onDismiss: () -> Unit, onPick: (TocItem) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Text(stringResource(R.string.contents), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp))
        if (items.isEmpty()) Text(stringResource(R.string.contents_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(22.dp))
        val low = items.minOfOrNull { it.level } ?: 1
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp).navigationBarsPadding()) {
            items(items) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(t) }.padding(start = (22 + (t.level - low).coerceIn(0, 5) * 16).dp, end = 22.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = if (t.level == low) FontWeight.SemiBold else FontWeight.Normal)
                    if (t.page > 0) { Spacer(Modifier.width(10.dp)); Text("${t.page}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), modifier = Modifier.padding(horizontal = 22.dp))
            }
        }
    }
}

/** Ko'rinish oynasi: rejim (A4 varaq / Mobil / Jadval), fon mavzusi, matn o'lchami. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisplaySheet(
    modes: List<Pair<String, String>>, mode: String, onMode: (String) -> Unit,
    theme: String, onTheme: (String) -> Unit,
    zoom: Float, onZoom: (Float) -> Unit,
    onFull: () -> Unit, onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 22.dp).navigationBarsPadding().padding(bottom = 18.dp)) {
            if (modes.size > 1) {
                Label(stringResource(R.string.view_mode))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)).padding(4.dp)) {
                    for ((k, l) in modes) Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (k == mode) MaterialTheme.colorScheme.primary else Color.Transparent).clickable { onMode(k) }.padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(l, color = if (k == mode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, maxLines = 1) }
                }
            }
            Label(stringResource(R.string.background))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for ((k, bg, fg) in listOf(Triple("", Color.White, Color(0xFF17191F)), Triple("sepia", Color(0xFFF8F0DC), Color(0xFF3B2F1E)), Triple("green", Color(0xFFDCEBD8), Color(0xFF1E2F1E)), Triple("dark", Color(0xFF15171B), Color(0xFFD5D8DF))))
                    Box(
                        Modifier.size(50.dp).clip(CircleShape).background(bg)
                            .border(BorderStroke(if (k == theme) 3.dp else 1.dp, if (k == theme) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant), CircleShape)
                            .clickable { onTheme(k) },
                        contentAlignment = Alignment.Center,
                    ) { Text("Aa", color = fg, fontWeight = FontWeight.SemiBold) }
            }
            if (mode == "mobile") {
                Label(stringResource(R.string.text_size) + "  ${(zoom * 100).toInt()}%")
                var z by remember(zoom) { mutableFloatStateOf(zoom) }
                Slider(z, { z = it }, valueRange = .7f..2f, steps = 12, onValueChangeFinished = { onZoom(Math.round(z * 10) / 10f) })
            }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onFull, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.full_screen)) }
        }
    }
}

@Composable
private fun Label(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp))

/** Ovozli o'qish boshqaruvi. */
@Composable
fun SpeechBar(r: SpeechReader, onSpeed: (Float) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (r.failed) Text(stringResource(R.string.tts_missing), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp))
            else if (r.voice.isNotEmpty() && r.voice != "uz") Text(stringResource(R.string.tts_voice, Locale(r.voice).getDisplayLanguage(Locale.getDefault())),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${(r.index + 1).coerceAtMost(r.count)} / ${r.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(74.dp).padding(start = 8.dp))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { r.move(-1) }) { Icon(Icons.Rounded.SkipPrevious, null) }
                    Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable { r.toggle() }, contentAlignment = Alignment.Center) {
                        Icon(if (r.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.read_aloud), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    IconButton(onClick = { r.move(1) }) { Icon(Icons.Rounded.SkipNext, null) }
                }
                TextButton(onClick = {
                    val l = listOf(.75f, 1f, 1.25f, 1.5f, 2f)
                    onSpeed(l[(l.indexOf(r.speed) + 1) % l.size])
                }) { Text("${if (r.speed % 1f == 0f) r.speed.toInt().toString() else r.speed.toString()}×") }
                IconButton(onClick = { r.stop() }) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
            }
        }
    }
}
