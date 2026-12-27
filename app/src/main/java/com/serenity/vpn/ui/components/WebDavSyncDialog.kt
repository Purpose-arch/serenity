package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.backup.EncryptedBackupCrypto
import com.serenity.vpn.data.WebDavClient
import com.serenity.vpn.data.WebDavConfig
import com.serenity.vpn.theme.LocalSerenePalette
import kotlinx.coroutines.launch

/**
 * Manual WebDAV backup sync dialog supporting AES-256-GCM encryption before upload (`P5-01`).
 * Never persists raw credentials in plain text on disk unless the user explicitly enters them for the session.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebDavSyncDialog(
    onExportJson: () -> String,
    onImportJson: (String) -> Result<Int>,
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val scope = rememberCoroutineScope()

    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var encryptionPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val okUpload = stringResource(R.string.webdav_upload_ok).lowercase(Locale.ROOT)
    val okTest = stringResource(R.string.webdav_test_ok).lowercase(Locale.ROOT)
    val okDownloadPrefix = stringResource(R.string.webdav_download_ok).lowercase(Locale.ROOT)
    val errWrongPwd = stringResource(R.string.backup_wrong_password).lowercase(Locale.ROOT)

    SereneMorphDialog(
        onDismiss = { if (!busy) onDismiss() },
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Text(
                text = stringResource(R.string.webdav_title).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            DialogInsetCard(contentSpacing = SereneDialogTokens.ItemGap) {
                DialogInsetTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = stringResource(R.string.webdav_url_hint).lowercase(Locale.ROOT),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DialogInsetTextField(
                        value = username,
                        onValueChange = { username = it },
                        placeholder = stringResource(R.string.webdav_user_hint).lowercase(Locale.ROOT),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    )
                    DialogInsetTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = stringResource(R.string.webdav_pass_hint).lowercase(Locale.ROOT),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                    )
                }
                DialogInsetTextField(
                    value = encryptionPassword,
                    onValueChange = { encryptionPassword = it },
                    placeholder = stringResource(R.string.webdav_encrypt_hint).lowercase(Locale.ROOT),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogMiniActionPill(
                    label = stringResource(R.string.webdav_test).lowercase(Locale.ROOT),
                    accent = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = if (busy) null else {
                        {
                            busy = true
                            statusText = null
                            scope.launch {
                                val cfg = WebDavConfig(url.trim(), username.trim(), password)
                                WebDavClient.testConnection(cfg).fold(
                                    onSuccess = { code ->
                                        statusIsError = false
                                        statusText = "$okTest ($code)"
                                    },
                                    onFailure = { e ->
                                        statusIsError = true
                                        statusText = e.message?.lowercase(Locale.ROOT) ?: "error"
                                    },
                                )
                                busy = false
                            }
                        }
                    },
                )
                DialogMiniActionPill(
                    label = stringResource(R.string.webdav_upload).lowercase(Locale.ROOT),
                    accent = palette.accent,
                    active = true,
                    modifier = Modifier.weight(1f),
                    onClick = if (busy) null else {
                        {
                            busy = true
                            statusText = null
                            scope.launch {
                                val cfg = WebDavConfig(url.trim(), username.trim(), password)
                                val plain = onExportJson()
                                val payloadRes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    com.serenity.vpn.core.util.runCatchingNonCancelable {
                                        if (encryptionPassword.isNotEmpty()) {
                                            EncryptedBackupCrypto.encrypt(plain, encryptionPassword)
                                        } else {
                                            plain
                                        }
                                    }
                                }
                                payloadRes.fold(
                                    onSuccess = { payload ->
                                        WebDavClient.uploadBackup(cfg, payload).fold(
                                            onSuccess = {
                                                statusIsError = false
                                                statusText = okUpload
                                            },
                                            onFailure = { e ->
                                                statusIsError = true
                                                statusText = e.message?.lowercase(Locale.ROOT) ?: "error"
                                            },
                                        )
                                    },
                                    onFailure = { e ->
                                        statusIsError = true
                                        statusText = e.message?.lowercase(Locale.ROOT) ?: "error"
                                    },
                                )
                                busy = false
                            }
                        }
                    },
                )
                DialogMiniActionPill(
                    label = stringResource(R.string.webdav_download).lowercase(Locale.ROOT),
                    accent = palette.connected,
                    active = true,
                    modifier = Modifier.weight(1f),
                    onClick = if (busy) null else {
                        {
                            busy = true
                            statusText = null
                            scope.launch {
                                val cfg = WebDavConfig(url.trim(), username.trim(), password)
                                WebDavClient.downloadBackup(cfg).fold(
                                    onSuccess = { raw ->
                                        val plainRes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                            if (raw.trimStart().startsWith("serenity-backup-v1:")) {
                                                EncryptedBackupCrypto.decrypt(raw, encryptionPassword)
                                            } else {
                                                Result.success(raw)
                                            }
                                        }
                                        plainRes.fold(
                                            onSuccess = { plain ->
                                                onImportJson(plain).fold(
                                                    onSuccess = { count ->
                                                        statusIsError = false
                                                        statusText = "$okDownloadPrefix ($count)"
                                                    },
                                                    onFailure = { e ->
                                                        statusIsError = true
                                                        statusText = e.message?.lowercase(Locale.ROOT) ?: "error"
                                                    },
                                                )
                                            },
                                            onFailure = {
                                                statusIsError = true
                                                statusText = errWrongPwd
                                            },
                                        )
                                    },
                                    onFailure = { e ->
                                        statusIsError = true
                                        statusText = e.message?.lowercase(Locale.ROOT) ?: "error"
                                    },
                                )
                                busy = false
                            }
                        }
                    },
                )
            }

            if (!statusText.isNullOrBlank()) {
                Text(
                    text = statusText.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (statusIsError) palette.danger else palette.connected,
                )
            }

            DialogFooterPrimaryButton(
                text = stringResource(R.string.action_close).lowercase(Locale.ROOT),
                enabled = !busy,
                onClick = { dismissWithMorph() },
                modifier = Modifier.fillMaxWidth(),
                fillWidth = true,
            )
        }
    }
}
