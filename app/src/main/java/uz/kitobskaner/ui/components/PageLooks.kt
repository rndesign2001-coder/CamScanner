package uz.kitobskaner.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.kitobskaner.App
import uz.kitobskaner.R
import uz.kitobskaner.data.ImageFilter
import uz.kitobskaner.data.PageInfo
import java.io.File

val FILTERS = listOf(
    ImageFilter.ORIGINAL to R.string.f_original,
    ImageFilter.ENHANCED to R.string.f_enhanced,
    ImageFilter.GRAY to R.string.f_gray,
    ImageFilter.BW to R.string.f_bw,
)

/** Fayl nomi o'zgarmay, mazmuni almashganda ham rasm yangilanishi uchun kalitga [revision] qo'shiladi. */
@Composable
fun revisionImage(file: File, revision: Int): ImageRequest {
    val context = LocalContext.current
    return remember(file, revision) { ImageRequest.Builder(context).data(file).memoryCacheKey("${file.path}#$revision").build() }
}

/** To'rt xil ko'rinish — shu sahifaning o'zida namuna bilan: foydalanuvchi natijani bosishdan oldin ko'radi. */
@Composable
fun LookPicker(projectId: String, sample: PageInfo, selected: ImageFilter?, enabled: Boolean, onPick: (ImageFilter) -> Unit) {
    val repo = App.instance.repository
    var previews by remember(sample.id) { mutableStateOf<Map<ImageFilter, Bitmap>>(emptyMap()) }
    LaunchedEffect(sample.id, sample.quad, sample.rotation) {
        previews = withContext(Dispatchers.Default) {
            try {
                val base = repo.render(projectId, sample.copy(brightness = 0f, contrast = 1f), 420, ImageFilter.ORIGINAL) ?: return@withContext emptyMap()
                FILTERS.associate { (f, _) -> f to uz.kitobskaner.image.ImageProcessing.applyFilter(base, f) }
            } catch (e: OutOfMemoryError) { emptyMap() }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FILTERS.forEach { (f, label) ->
            val on = selected == f
            Surface(
                onClick = { onPick(f) }, enabled = enabled, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        previews[f]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                        if (on) Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Text(
                        stringResource(label), style = MaterialTheme.typography.labelSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp, bottom = 2.dp),
                    )
                }
            }
        }
    }
}
