package com.serenity.vpn.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import java.util.EnumMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure open-source (Apache-2.0 ZXing Core) QR code share dialog (`P5-03`).
 * Generates QR bitmaps off the main thread with zero Play Services dependency.
 */
@Composable
fun QrShareDialog(
    title: String,
    payload: String,
    onDismiss: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val context = LocalContext.current
    var qrBitmap by remember(payload) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(payload) { mutableStateOf(false) }
    var copied by remember(payload) { mutableStateOf(false) }

    LaunchedEffect(payload) {
        failed = false
        qrBitmap = withContext(Dispatchers.Default) {
            generateQrBitmap(payload, sizePx = 512)
        }
        if (qrBitmap == null) failed = true
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title.ifBlank { stringResource(R.string.qr_title) }.lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(SereneShapes.Outer)
                    .background(androidx.compose.ui.graphics.Color.White)
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = qrBitmap
                when {
                    bmp != null -> Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.qr_title),
                        modifier = Modifier.size(196.dp),
                    )
                    failed -> Text(
                        text = stringResource(R.string.qr_invalid).lowercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.danger,
                    )
                    else -> Text(
                        text = stringResource(R.string.status_loading).lowercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                }
            }

            Text(
                text = payload,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogMiniActionPill(
                    label = stringResource(if (copied) R.string.qr_copied else R.string.action_copy).lowercase(),
                    accent = palette.accent,
                    active = copied,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (cm != null) {
                            val clip = ClipData.newPlainText("serenity_qr", payload)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                clip.description.extras = PersistableBundle().apply {
                                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                }
                            }
                            cm.setPrimaryClip(clip)
                            copied = true
                        }
                    },
                )
                DialogMiniActionPill(
                    label = stringResource(R.string.qr_share).lowercase(),
                    accent = palette.connected,
                    active = true,
                    onClick = {
                        runCatching {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, payload)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, null))
                        }
                    },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.End,
            ) {
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_close).lowercase(),
                    enabled = true,
                    onClick = { dismissWithMorph() },
                )
            }
        }
    }
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
    if (content.isBlank()) return null
    return runCatching {
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
            put(EncodeHintType.CHARACTER_SET, "UTF-8")
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
            put(EncodeHintType.MARGIN, 1)
        }
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }.getOrNull()
}
