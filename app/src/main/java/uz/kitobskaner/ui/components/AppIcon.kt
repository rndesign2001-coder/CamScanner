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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** Yagona, sokin ikonkalar to'plami: hujjat turlari (harfli varaq) va amallar (bir rangli chiziqli belgi). */
enum class AppIcon(val glyph: ImageVector? = null, val letter: String = "", val color: Color = Color.Unspecified) {
    WORD(letter = "W", color = Color(0xFF2B5FC7)),
    EXCEL(letter = "X", color = Color(0xFF1D7A48)),
    PPT(letter = "P", color = Color(0xFFC4532D)),
    PDF(letter = "PDF", color = Color(0xFFCF3B3F)),
    TXT(letter = "TXT", color = Color(0xFF5B6472)),
    FILE(letter = "", color = Color(0xFF8B93A1)),
    IMAGES(Icons.Outlined.Image),
    FOLDER(Icons.Outlined.Folder),
    SCAN(Icons.Outlined.DocumentScanner),
    BOOK(Icons.Outlined.AutoStories),
    IDCARD(Icons.Outlined.Badge),
    QR(Icons.Outlined.QrCode2),
    GALLERY(Icons.Outlined.PhotoLibrary),
    CAMERA(Icons.Outlined.CameraAlt),
    OCR(Icons.AutoMirrored.Outlined.TextSnippet),
    SIGN(Icons.Outlined.Draw),
    PAGES(Icons.Outlined.ViewCarousel),
    ANNOTATE(Icons.Outlined.Edit),
    MERGE(Icons.AutoMirrored.Outlined.MergeType),
    WATERMARK(Icons.Outlined.WaterDrop),
    NUMBERS(Icons.Outlined.FormatListNumbered),
    COMPRESS(Icons.Outlined.Compress),
    LOCK(Icons.Outlined.Lock),
    CONVERT(Icons.Outlined.SwapHoriz),
    PICTURES(Icons.Outlined.Collections),
    DOWNLOADS(Icons.Outlined.FileDownload),
    PHONE(Icons.Outlined.PhoneAndroid),
    SD(Icons.Outlined.SdStorage),
    CLOUD(Icons.Outlined.CloudDownload),
    ADD_FOLDER(Icons.Outlined.CreateNewFolder),
    WARNING(Icons.Outlined.WarningAmber),
}

@Composable
fun AppIconView(icon: AppIcon, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val g = icon.glyph
    if (g != null) {
        Box(modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(size * .24f)), contentAlignment = Alignment.Center) {
            Icon(g, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f), modifier = Modifier.size(size * .54f))
        }
        return
    }
    // burchagi qayrilgan varaq va tur harfi
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width * .74f; val h = this.size.height * .92f
            val x = (this.size.width - w) / 2; val y = (this.size.height - h) / 2
            val f = w * .28f; val r = w * .1f
            val body = Path().apply {
                moveTo(x + r, y); lineTo(x + w - f, y); lineTo(x + w, y + f); lineTo(x + w, y + h - r)
                quadraticTo(x + w, y + h, x + w - r, y + h); lineTo(x + r, y + h)
                quadraticTo(x, y + h, x, y + h - r); lineTo(x, y + r); quadraticTo(x, y, x + r, y); close()
            }
            drawPath(body, icon.color)
            drawPath(Path().apply { moveTo(x + w - f, y); lineTo(x + w - f, y + f); lineTo(x + w, y + f); close() }, Color.White.copy(alpha = .38f))
            if (icon.letter.isEmpty()) for (i in 0..2) drawRoundRect(Color.White.copy(alpha = .8f), Offset(x + w * .22f, y + h * (.45f + i * .15f)), Size(w * (if (i == 2) .34f else .56f), h * .05f), CornerRadius(4f))
        }
        if (icon.letter.isNotEmpty()) {
            val k = if (icon.letter.length > 1) .23f else .42f
            Text(icon.letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * k).sp, lineHeight = (size.value * k).sp, maxLines = 1, modifier = Modifier.padding(top = size * .14f))
        }
    }
}
