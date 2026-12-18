package com.serenity.vpn.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.Locale

private data class FlagAsset(
    val image: ImageBitmap,
    val aspectRatio: Float,
    val leftEdge: Color?,
    val rightEdge: Color?,
)

private val flagAssetCache = LruCache<String, FlagAsset>(96)

/**
 * Short localized overrides for countries where JDK `Locale.getDisplayCountry`
 * returns a verbose official name (e.g. "Соединенные Штаты" -> "сша").
 */
@StringRes
fun countryNameRes(iso: String?): Int? = when (iso?.uppercase()) {
    "RU" -> R.string.country_ru
    "DE" -> R.string.country_de
    "NL" -> R.string.country_nl
    "FI" -> R.string.country_fi
    "SE" -> R.string.country_se
    "KZ" -> R.string.country_kz
    "TR" -> R.string.country_tr
    "PL" -> R.string.country_pl
    "GB" -> R.string.country_gb
    "US" -> R.string.country_us
    "FR" -> R.string.country_fr
    "CH" -> R.string.country_ch
    "EE" -> R.string.country_ee
    "LV" -> R.string.country_lv
    "LT" -> R.string.country_lt
    "SG" -> R.string.country_sg
    "JP" -> R.string.country_jp
    "HK" -> R.string.country_hk
    "AE" -> R.string.country_ae
    "AT" -> R.string.country_at
    "CZ" -> R.string.country_cz
    "IT" -> R.string.country_it
    "ES" -> R.string.country_es
    "CA" -> R.string.country_ca
    else -> null
}

/**
 * Returns the localized lowercase country name for ALL 250+ ISO-3166 codes
 * following the app's active locale (`LocalConfiguration`).
 */
@Composable
fun localizedCountryName(iso: String?): String? {
    val code = iso?.trim()?.uppercase()?.takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }
        ?: return null
    val overrideRes = countryNameRes(code)
    if (overrideRes != null) {
        return stringResource(overrideRes).lowercase()
    }
    val activeLocale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    return remember(code, activeLocale) {
        val raw = runCatching { Locale("", code).getDisplayCountry(activeLocale) }.getOrNull().orEmpty()
        raw.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }?.lowercase(activeLocale)
    }
}

private fun sampleEdgeColor(bitmap: Bitmap, x: Int, y: Int): Color? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    val safeX = x.coerceIn(0, bitmap.width - 1)
    val safeY = y.coerceIn(0, bitmap.height - 1)
    val argb = bitmap.getPixel(safeX, safeY)
    val alpha = android.graphics.Color.alpha(argb)
    return if (alpha >= 220) Color(argb) else null
}

/**
 * Rounded-rectangle official flag badge supporting ALL 252 ISO-3166 countries offline
 * from bundled `assets/flags/<iso>.png` (`w160`, vibrant accurate official colors & emblems).
 *
 * Non-3:2 square/tall flags (e.g. Switzerland `CH` 1:1, Vatican `VA` 1:1, Nepal `NP`,
 * Belgium `BE`, Monaco `MC`, Denmark `DK`) are rendered with `ContentScale.Fit` on top
 * of their sampled left/right edge colors so crosses and emblems keep exact proportions.
 */
@Composable
fun CountryFlagBadge(
    countryCode: String?,
    height: Dp = 20.dp,
    cornerRadius: Dp = 5.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    val code = countryCode?.trim()?.lowercase()?.takeIf { it.length == 2 && it.all { ch -> ch in 'a'..'z' } }
    val width = height * 1.5f
    val shape = RoundedCornerShape(cornerRadius)

    val asset = remember(code, context) {
        if (code == null) return@remember null
        flagAssetCache.get(code) ?: runCatching {
            context.assets.open("flags/$code.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.let { bmp ->
                    val ratio = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 1.5f
                    val midY = bmp.height / 2
                    val inset = (bmp.width / 16).coerceAtLeast(1)
                    val left = if (ratio < 1.38f) sampleEdgeColor(bmp, inset, midY) else null
                    val right = if (ratio < 1.38f) sampleEdgeColor(bmp, bmp.width - 1 - inset, midY) else null
                    FlagAsset(
                        image = bmp.asImageBitmap(),
                        aspectRatio = ratio,
                        leftEdge = left,
                        rightEdge = right,
                    )
                }
            }
        }.getOrNull()?.also { loaded ->
            flagAssetCache.put(code, loaded)
        }
    }

    val rimBrush = remember(palette.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (palette.isDark) 0.28f else 0.55f),
                Color.Black.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
            ),
        )
    }

    if (asset == null) {
        Box(
            modifier = modifier
                .width(width)
                .height(height)
                .clip(shape)
                .background(palette.surfaceSubtle)
                .border(0.65.dp, rimBrush, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SereneIcons.Servers,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(height * 0.65f),
            )
        }
        return
    }

    val needsFit = asset.aspectRatio < 1.38f
    if (needsFit) {
        val leftFill = asset.leftEdge ?: palette.surfaceSubtle
        val rightFill = asset.rightEdge ?: leftFill
        Box(
            modifier = modifier
                .width(width)
                .height(height)
                .clip(shape)
                .border(0.65.dp, rimBrush, shape),
            contentAlignment = Alignment.Center,
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(leftFill))
                Box(modifier = Modifier.weight(1f).fillMaxHeight().background(rightFill))
            }
            Image(
                bitmap = asset.image,
                contentDescription = code?.uppercase(),
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        Image(
            bitmap = asset.image,
            contentDescription = code?.uppercase(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = modifier
                .width(width)
                .height(height)
                .clip(shape)
                .border(0.65.dp, rimBrush, shape),
        )
    }
}

/**
 * Strips Unicode regional-indicator flag pairs and common flag emojis from a server name
 * so the rounded-rectangle [CountryFlagBadge] is never duplicated by an inline emoji flag.
 */
fun stripFlagEmojis(raw: String): String {
    if (raw.isEmpty()) return raw
    val sb = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
        val cp = raw.codePointAt(i)
        val charCount = Character.charCount(cp)
        val isRegionalIndicator = cp in 0x1F1E6..0x1F1FF
        val isTagChar = cp in 0xE0020..0xE007F
        val isCommonFlag = cp == 0x1F3F3 || cp == 0x1F3F4 || cp == 0x1F3C1 || cp == 0x1F6A9 || cp == 0x1F38C
        val isJoinerOrSelector = cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || cp == 0x2620
        if (!isRegionalIndicator && !isTagChar && !isCommonFlag && !isJoinerOrSelector) {
            sb.appendCodePoint(cp)
        }
        i += charCount
    }
    return sb.toString()
        .replace(Regex("\\s{2,}"), " ")
        .trim()
        .trimStart('-', '|', '·', '—', '–', '•', ':')
        .trim()
}
