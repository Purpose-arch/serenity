package com.serenity.vpn.ui.components

import java.util.Locale

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Rect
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
import java.util.EnumMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Pure open-source (Apache-2.0 ZXing Core) QR code share dialog (`P5-03`).
 * Generates QR bitmaps off the main thread with zero Play Services dependency,
 * morphs cleanly from the triggering `qr` button, and uses concentric Liquid Glass geometry.
 */
@Composable
fun QrShareDialog(
    title: String,
    payload: String,
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val context = LocalContext.current
    val notice = LocalSereneNotice.current
    val reducedMotion = rememberPrefersReducedMotion()
    var qrBitmap by remember(payload) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(payload) { mutableStateOf(false) }
    var copied by remember(payload) { mutableStateOf(false) }

    val hostBadge = remember(payload) {
        runCatching { java.net.URI(payload).host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } }.getOrNull()
            ?: payload.substringBefore("://").lowercase(Locale.ROOT).takeIf { it.isNotBlank() && it.length <= 12 }
    }

    LaunchedEffect(payload) {
        failed = false
        qrBitmap = withContext(Dispatchers.Default) {
            generateQrBitmap(payload, sizePx = 576)
        }
        if (qrBitmap == null) failed = true
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800L)
            copied = false
        }
    }

    SereneMorphDialog(
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title.ifBlank { stringResource(R.string.qr_title) }.lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                if (hostBadge != null) {
                    DialogMiniActionPill(
                        label = hostBadge,
                        onClick = null,
                        accent = palette.accent,
                        active = true,
                    )
                }
            }

            // Concentric QR frame (16dp inside 28dp outer dialog) with smooth reveal animation
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(SereneDialogTokens.SectionShape)
                    .background(androidx.compose.ui.graphics.Color.White)
                    .border(
                        width = 0.75.dp,
                        color = palette.rimTop.copy(alpha = 0.45f),
                        shape = SereneDialogTokens.SectionShape,
                    )
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = Triple(qrBitmap != null, failed, qrBitmap),
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            (fadeIn(tween(240, easing = SereneMotion.ButterEase)) +
                                scaleIn(
                                    spring(dampingRatio = 0.80f, stiffness = 360f),
                                    initialScale = 0.90f,
                                )) togetherWith
                                (fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f))
                        }
                    },
                    label = "QrBitmapReveal",
                ) { (ready, isError, bmp) ->
                    when {
                        ready && bmp != null -> Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.qr_title),
                            modifier = Modifier.size(192.dp),
                        )
                        isError -> Text(
                            text = stringResource(R.string.qr_invalid).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.danger,
                        )
                        else -> CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                    }
                }
            }

            // Tidy inset payload card with inline copy action
            DialogInsetCard(
                contentPadding = 12.dp,
                contentSpacing = 0.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = payload,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily),
                        color = palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    DialogMiniActionPill(
                        label = stringResource(if (copied) R.string.qr_copied else R.string.action_copy).lowercase(Locale.ROOT),
                        accent = if (copied) palette.connected else palette.accent,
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
                                notice?.show(
                                    context.getString(R.string.qr_copied).lowercase(Locale.ROOT),
                                    SereneNoticeKind.SUCCESS,
                                )
                            }
                        },
                    )
                }
            }

            // Single balanced footer row matching all other dialogs in the app
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.FooterButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_close).lowercase(Locale.ROOT),
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { dismissWithMorph() },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.qr_share).lowercase(Locale.ROOT),
                    enabled = payload.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, payload)
                        }
                        val chooser = Intent.createChooser(sendIntent, title.ifBlank { null })
                        val activity = context.findHostActivity()
                        runCatching {
                            if (activity != null) {
                                activity.startActivity(chooser)
                            } else {
                                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(chooser)
                            }
                        }
                    },
                )
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext?.findHostActivity()
    else -> null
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
