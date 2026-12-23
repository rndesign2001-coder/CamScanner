package uz.kitobskaner.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.MergeType
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Yagona ikonkalar to'plami: hujjat turlari (harfli varaq) va amallar (och rangli katakdagi belgi). */
enum class AppIcon(val glyph: ImageVector? = null, val letter: String = "", val color: Color) {
    WORD(letter = "W", color = Color(0xFF2F7BF6)),
    EXCEL(letter = "#", color = Color(0xFF10B06B)),
    PPT(letter = "P", color = Color(0xFFFF8A1F)),
    PDF(letter = "PDF", color = Color(0xFFF0403F)),
    TXT(letter = "TXT", color = Color(0xFF64748B)),
    FILE(letter = "", color = Color(0xFF94A0AE)),
    IMAGES(Icons.Outlined.Image, color = Color(0xFF8B5CF6)),
    FOLDER(Icons.Outlined.Folder, color = Color(0xFF2F9BF6)),
    SCAN(Icons.Outlined.DocumentScanner, color = Color(0xFF0BB07B)),
    BOOK(Icons.Outlined.AutoStories, color = Color(0xFF0EA5A0)),
    IDCARD(Icons.Outlined.Badge, color = Color(0xFFF59E0B)),
    QR(Icons.Outlined.QrCode2, color = Color(0xFF334155)),
    GALLERY(Icons.Outlined.PhotoLibrary, color = Color(0xFF8B5CF6)),
    CAMERA(Icons.Outlined.CameraAlt, color = Color(0xFF0BB07B)),
    OCR(Icons.AutoMirrored.Outlined.TextSnippet, color = Color(0xFF0BA574)),
    SIGN(Icons.Outlined.Draw, color = Color(0xFF2F7BF6)),
    PAGES(Icons.Outlined.ViewCarousel, color = Color(0xFFF0403F)),
    ANNOTATE(Icons.Outlined.Edit, color = Color(0xFFEC4899)),
    MERGE(Icons.AutoMirrored.Outlined.MergeType, color = Color(0xFFF0403F)),
    WATERMARK(Icons.Outlined.WaterDrop, color = Color(0xFF0EA5E9)),
    NUMBERS(Icons.Outlined.FormatListNumbered, color = Color(0xFF6366F1)),
    COMPRESS(Icons.Outlined.Compress, color = Color(0xFF10B06B)),
    LOCK(Icons.Outlined.Lock, color = Color(0xFFF59E0B)),
    CONVERT(Icons.Outlined.SwapHoriz, color = Color(0xFF8B4DF0)),
    PICTURES(Icons.Outlined.Collections, color = Color(0xFF8B5CF6)),
    DOWNLOADS(Icons.Outlined.FileDownload, color = Color(0xFF2F7BF6)),
    PHONE(Icons.Outlined.PhoneAndroid, color = Color(0xFF0BA574)),
    SD(Icons.Outlined.SdStorage, color = Color(0xFF64748B)),
    CLOUD(Icons.Outlined.CloudDownload, color = Color(0xFF0EA5E9)),
    ADD_FOLDER(Icons.Outlined.CreateNewFolder, color = Color(0xFF0BA574)),
    WARNING(Icons.Outlined.WarningAmber, color = Color(0xFFF0403F)),
    HEART(Icons.Rounded.Favorite, color = Color(0xFFFF4D73)),
    RESUME(Icons.Rounded.Person, color = Color(0xFF14B8A6)),
    TEMPLATES(Icons.AutoMirrored.Outlined.Article, color = Color(0xFF0BB07B)),
    MORE(Icons.Rounded.GridView, color = Color(0xFF7A8594)),
}

/** Och rangli yumaloq katak ichidagi ikonka. */
@Composable
fun AppIconView(icon: AppIcon, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val dark = uz.kitobskaner.ui.theme.LocalBrand.current.isDark
    Box(modifier.size(size).background(icon.color.copy(alpha = if (dark) .22f else .14f), RoundedCornerShape(size * .26f)), contentAlignment = Alignment.Center) {
        AppGlyph(icon, size * if (icon.glyph != null) .56f else .62f)
    }
}

/** Kataksiz ikonka (yaratish kartalari uchun). */
@Composable
fun AppGlyph(icon: AppIcon, size: Dp, modifier: Modifier = Modifier) {
    val g = icon.glyph
    if (g != null) { Icon(g, null, tint = icon.color, modifier = modifier.size(size)); return }
    // burchagi qayrilgan varaq va tur harfi
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width * .8f; val h = this.size.height
            val x = (this.size.width - w) / 2; val y = 0f
            val f = w * .3f; val r = w * .13f
            val body = Path().apply {
                moveTo(x + r, y); lineTo(x + w - f, y); lineTo(x + w, y + f); lineTo(x + w, y + h - r)
                quadraticTo(x + w, y + h, x + w - r, y + h); lineTo(x + r, y + h)
                quadraticTo(x, y + h, x, y + h - r); lineTo(x, y + r); quadraticTo(x, y, x + r, y); close()
            }
            drawPath(body, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(icon.color, Color.White, .12f), icon.color)))
            drawPath(Path().apply { moveTo(x + w - f, y); lineTo(x + w - f, y + f - r * .6f); quadraticTo(x + w - f, y + f, x + w - f + r * .6f, y + f); lineTo(x + w, y + f); close() }, Color.White.copy(alpha = .45f))
            if (icon.letter.isEmpty()) for (i in 0..2) drawRoundRect(Color.White.copy(alpha = .85f), Offset(x + w * .22f, y + h * (.45f + i * .15f)), Size(w * (if (i == 2) .34f else .56f), h * .05f), CornerRadius(4f))
            if (icon.letter == "#") {
                // jadval belgisi
                val gx = x + w * .2f; val gy = y + h * .46f; val gw = w * .6f; val gh = h * .34f; val t = h * .05f
                val st = androidx.compose.ui.graphics.drawscope.Stroke(t)
                drawRoundRect(Color.White, Offset(gx, gy), Size(gw, gh), CornerRadius(t), style = st)
                drawLine(Color.White, Offset(gx, gy + gh / 2), Offset(gx + gw, gy + gh / 2), t)
                drawLine(Color.White, Offset(gx + gw * .4f, gy), Offset(gx + gw * .4f, gy + gh), t)
            }
        }
        if (icon.letter.isNotEmpty() && icon.letter != "#") {
            val k = if (icon.letter.length > 1) .25f else .44f
            // tizim shrifti kattalashtirilganda ham belgi ichida qoladi
            val fs = with(androidx.compose.ui.platform.LocalDensity.current) { (size * k).toSp() }
            Text(icon.letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = fs, lineHeight = fs, letterSpacing = 0.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(top = size * .24f))
        }
    }
}

/** Ikki qatlamli rangli papka. */
@Composable
fun FolderArt(color: Color, size: Dp) = Canvas(Modifier.size(size)) {
    val w = this.size.width; val h = this.size.height; val r = CornerRadius(w * .1f)
    drawRoundRect(color, Offset(w * .04f, h * .12f), Size(w * .44f, h * .4f), r)
    drawRoundRect(color, Offset(w * .04f, h * .22f), Size(w * .92f, h * .62f), r)
    drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(color, Color.White, .62f), androidx.compose.ui.graphics.lerp(color, Color.White, .22f)), startY = h * .34f, endY = h * .88f), Offset(w * .04f, h * .34f), Size(w * .92f, h * .54f), r)
}

/** Brend kartasi: yashil gradient va o'ngda yarim shaffof logotip. */
@Composable
fun BrandCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.background(uz.kitobskaner.ui.theme.brandGradient, RoundedCornerShape(18.dp))) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(uz.kitobskaner.R.drawable.logo_mark), null, alpha = .34f,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(112.dp),
        )
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) { content() }
    }
}

/** Karta burchagidagi "qayrilgan varaq" bezagi (brend belgisi). */
fun Modifier.foldCorner(color: Color, fold: Dp = 20.dp): Modifier = drawWithContent {
    drawContent()
    val f = fold.toPx()
    val r = 14.dp.toPx() // karta burchagi yumaloqligi
    drawPath(Path().apply { moveTo(size.width - f, 0f); lineTo(size.width - r, 0f); quadraticTo(size.width, 0f, size.width, r); lineTo(size.width, f); close() }, color.copy(alpha = .16f))
}
