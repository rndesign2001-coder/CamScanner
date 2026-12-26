package uz.kitobskaner.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class PageSize(val label: String, val widthPt: Float, val heightPt: Float) {
    A4("A4", 595f, 842f),
    B5("B5", 499f, 709f),
    A5("A5", 420f, 595f),
    BOOK("6×9\"", 432f, 648f),
}

@Serializable
enum class FontChoice(val label: String) { SERIF("Serif (kitob)"), SANS("Sans (zamonaviy)") }

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
enum class Palette { INDIGO, OCEAN, EMERALD, SUNSET, ROSE, GRAPHITE, DYNAMIC }

@Serializable
enum class ScanMode { SINGLE, SPREAD }

@Serializable
enum class ImageFilter(val label: String) {
    ORIGINAL("Asl"),
    ENHANCED("Yorqin"),
    GRAY("Kulrang"),
    BW("Oq-qora"),
}

@Serializable
enum class ImageQuality(val label: String, val maxSide: Int, val jpeg: Int) {
    HIGH("Yuqori", 2600, 88),
    MEDIUM("O'rta", 1900, 80),
    LOW("Ixcham", 1400, 70),
}

@Serializable
data class AppSettings(
    val defaultLanguage: String = "auto",
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.INDIGO,
    /** Ilova interfeysi tili: "system", "uz", "ru", "en". */
    val appLanguage: String = "system",
    val scanMode: ScanMode = ScanMode.SINGLE,
    // OCR
    val removeHeaders: Boolean = true,
    val keepImages: Boolean = true,
    val fixUzbekApostrophe: Boolean = true,
    /** Qalin matn sezgirligi: 0 (kam) .. 1 (ko'p). */
    val boldSensitivity: Float = 0.5f,
    // Kitob PDF
    val pageSize: PageSize = PageSize.A5,
    val font: FontChoice = FontChoice.SERIF,
    val fontSize: Float = 11f,
    val lineSpacing: Float = 1.3f,
    val titlePage: Boolean = true,
    val pageNumbers: Boolean = true,
    val tableOfContents: Boolean = true,
    // Rasmli PDF
    val imageFilter: ImageFilter = ImageFilter.ENHANCED,
    val imageQuality: ImageQuality = ImageQuality.MEDIUM,
    // Skaner
    val autoCrop: Boolean = true,
    val autoOcr: Boolean = false,
    /** Teskari olingan sahifalarni o'zi to'g'rilaydi. */
    val autoRotate: Boolean = true,
    val shutterSound: Boolean = true,
    // Umumiy
    /** 0 — bosh sahifa, 1 — fayllar. */
    val startTab: Int = 0,
    val keepScreenOn: Boolean = false,
    // Xavfsizlik
    val appLock: Boolean = false,
    val lockAfterMin: Int = 1,
    val secureScreen: Boolean = false,
    /** Sozlamalar avlodi: standart qiymat o'zgarganda eski saqlangan nusxani bir marta yangilash uchun. */
    val rev: Int = 0,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val value: AppSettings get() = _state.value

    private fun load(): AppSettings = try {
        prefs.getString("json", null)?.let { migrate(json.decodeFromString<AppSettings>(it)) } ?: AppSettings(rev = REV)
    } catch (e: Exception) {
        AppSettings(rev = REV)
    }

    /** 1-avlod: skandan keyin matn olish endi o'zi boshlanmaydi (xohlagan foydalanuvchi sozlamadan yoqadi). */
    private fun migrate(s: AppSettings) = if (s.rev >= REV) s else s.copy(autoOcr = false, rev = REV)

    fun dump(): String = json.encodeToString(AppSettings.serializer(), _state.value)

    /** Zaxiradan tiklash; qulf sozlamalari shu telefonnikicha qoladi. */
    fun restore(s: String) {
        val r = try { migrate(json.decodeFromString<AppSettings>(s)) } catch (_: Exception) { return }
        update { r.copy(appLock = it.appLock, lockAfterMin = it.lockAfterMin, secureScreen = it.secureScreen) }
    }

    fun update(block: (AppSettings) -> AppSettings) {
        val next = block(_state.value)
        _state.value = next
        prefs.edit().putString("json", json.encodeToString(AppSettings.serializer(), next)).apply()
    }

    private companion object { const val REV = 1 }
}
