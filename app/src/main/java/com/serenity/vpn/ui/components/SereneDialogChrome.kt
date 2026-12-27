package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

/**
 * Shared concentric shapes & sleek inset surfaces matching Apple iOS HIG modal spacing:
 * Outer dialog = `28.dp` -> section card = `16.dp` -> inner control/field = `10.dp`.
 * 20pt modal margin, 16pt section gap, 16pt card padding, 12pt control spacing,
 * 44pt minimum touch height, and 12pt action button gap.
 */
internal object SereneDialogTokens {
    val SectionRadius = com.serenity.vpn.theme.SereneShapes.InnerRadius
    val FieldRadius = 999.dp
    val SectionShape = RoundedCornerShape(SectionRadius)
    val FieldShape = SereneShapes.Capsule
    val SectionPadding = 12.dp
    val SectionGap = 12.dp
    val ItemGap = 10.dp
    val FooterTopGap = 4.dp
    val FooterButtonGap = 10.dp
    val DividerAlpha = 0.40f
}

/**
 * Matte grouped inset card matching the iOS/Craft design language.
 */
@Composable
internal fun DialogInsetCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    fillColor: Color? = null,
    contentPadding: Dp = SereneDialogTokens.SectionPadding,
    contentSpacing: Dp = SereneDialogTokens.ItemGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalSerenePalette.current
    val resolvedFill = fillColor ?: palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.74f else 0.80f)
    val resolvedBorder = borderColor ?: palette.rimTop.copy(alpha = if (palette.isDark) 0.28f else 0.55f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(resolvedFill, SereneDialogTokens.SectionShape)
            .border(0.6.dp, resolvedBorder, SereneDialogTokens.SectionShape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(contentSpacing),
        content = content,
    )
}

/**
 * Crisp 0.5dp horizontal separator inside grouped dialog cards.
 */
@Composable
internal fun DialogHairlineDivider(
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(palette.rimTop.copy(alpha = SereneDialogTokens.DividerAlpha)),
    )
}

/**
 * Ultra-responsive, lag-free inset text field (zero heavy Material floating-label recomposition).
 * Features a subtle focus ring, clean placeholder, and optional leading dot or trailing action.
 */
@Composable
internal fun DialogInsetTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 46.dp,
    maxLines: Int = if (singleLine) 1 else 5,
    isError: Boolean = false,
    accentColor: Color? = null,
    textStyle: TextStyle? = null,
    leadingDotColor: Color? = null,
    shape: androidx.compose.ui.graphics.Shape = SereneDialogTokens.FieldShape,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val palette = LocalSerenePalette.current
    var focused by remember { mutableStateOf(false) }
    val activeAccent = when {
        isError -> palette.danger
        else -> accentColor ?: palette.accent
    }
    val border by animateColorAsState(
        targetValue = when {
            isError -> palette.danger.copy(alpha = 0.75f)
            focused -> activeAccent.copy(alpha = 0.72f)
            else -> palette.rimTop.copy(alpha = if (palette.isDark) 0.40f else 0.65f)
        },
        animationSpec = SereneMotion.ColorTween,
        label = "DialogFieldBorder",
    )
    val bg by animateColorAsState(
        targetValue = if (palette.isDark) {
            if (focused) palette.background.copy(alpha = 0.65f) else palette.background.copy(alpha = 0.42f)
        } else {
            if (focused) Color.White else Color.White.copy(alpha = 0.72f)
        },
        animationSpec = SereneMotion.ColorTween,
        label = "DialogFieldBg",
    )
    val focusRequester = remember { FocusRequester() }
    val resolvedStyle = (textStyle ?: MaterialTheme.typography.bodyMedium).copy(
        color = palette.textPrimary,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(bg, shape)
            .border(if (focused || isError) 1.dp else 0.65.dp, border, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { runCatching { focusRequester.requestFocus() } }
            .padding(
                horizontal = if (shape == SereneShapes.Capsule && singleLine) 18.dp else 14.dp,
                vertical = if (singleLine) 10.dp else 12.dp,
            ),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leadingDotColor != null) {
            Box(
                modifier = Modifier
                    .padding(top = if (singleLine) 0.dp else 5.dp)
                    .size(7.dp)
                    .clip(SereneShapes.Capsule)
                    .background(leadingDotColor),
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = resolvedStyle.copy(color = palette.textSecondary.copy(alpha = 0.82f)),
                    maxLines = if (singleLine) 1 else 2,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = maxLines,
                textStyle = resolvedStyle,
                cursorBrush = SolidColor(activeAccent),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * [androidx.compose.ui.text.input.TextFieldValue] variant for cursor-aware insertion
 * (e.g., template variable chips in cleanup & badge rule editors).
 */
@Composable
internal fun DialogInsetTextFieldValue(
    value: androidx.compose.ui.text.input.TextFieldValue,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 46.dp,
    maxLines: Int = if (singleLine) 1 else 5,
    isError: Boolean = false,
    accentColor: Color? = null,
    textStyle: TextStyle? = null,
) {
    val palette = LocalSerenePalette.current
    var focused by remember { mutableStateOf(false) }
    val activeAccent = if (isError) palette.danger else accentColor ?: palette.accent
    val border by animateColorAsState(
        targetValue = when {
            isError -> palette.danger.copy(alpha = 0.75f)
            focused -> activeAccent.copy(alpha = 0.72f)
            else -> palette.rimTop.copy(alpha = if (palette.isDark) 0.40f else 0.65f)
        },
        animationSpec = SereneMotion.ColorTween,
        label = "DialogFieldValueBorder",
    )
    val bg by animateColorAsState(
        targetValue = if (palette.isDark) {
            if (focused) palette.background.copy(alpha = 0.65f) else palette.background.copy(alpha = 0.42f)
        } else {
            if (focused) Color.White else Color.White.copy(alpha = 0.72f)
        },
        animationSpec = SereneMotion.ColorTween,
        label = "DialogFieldValueBg",
    )
    val focusRequester = remember { FocusRequester() }
    val resolvedStyle = (textStyle ?: MaterialTheme.typography.bodyMedium).copy(color = palette.textPrimary)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(SereneDialogTokens.FieldShape)
            .background(bg, SereneDialogTokens.FieldShape)
            .border(if (focused || isError) 1.dp else 0.65.dp, border, SereneDialogTokens.FieldShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { runCatching { focusRequester.requestFocus() } }
            .padding(horizontal = if (singleLine) 18.dp else 14.dp, vertical = if (singleLine) 10.dp else 12.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = resolvedStyle.copy(color = palette.textSecondary.copy(alpha = 0.72f)),
                    maxLines = if (singleLine) 1 else 2,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = maxLines,
                textStyle = resolvedStyle,
                cursorBrush = SolidColor(activeAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
    }
}

/**
 * Tactile mini pill action inside dialog headers or text fields (e.g., paste, clear, reset).
 */
@Composable
internal fun DialogMiniActionPill(
    label: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalSerenePalette.current
    val resolvedAccent = accent ?: palette.accent
    val isInteractive = onClick != null && enabled
    val bg by animateColorAsState(
        targetValue = if (active) resolvedAccent.copy(alpha = 0.20f) else palette.surfaceRow.copy(alpha = 0.85f),
        animationSpec = SereneMotion.ColorTween,
        label = "MiniPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) resolvedAccent else palette.textSecondary,
        animationSpec = SereneMotion.ColorTween,
        label = "MiniPillFg",
    )
    val border by animateColorAsState(
        targetValue = if (active) resolvedAccent.copy(alpha = 0.48f) else palette.rimTop.copy(alpha = 0.65f),
        animationSpec = SereneMotion.ColorTween,
        label = "MiniPillBorder",
    )
    Box(
        modifier = modifier
            .then(
                if (isInteractive) {
                    Modifier.sereneTactileCapsule(
                        shape = SereneShapes.Capsule,
                        pressScale = 1.07f,
                        glowColor = resolvedAccent,
                        glowAlpha = 0.16f,
                    )
                } else {
                    Modifier
                },
            )
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                borderColor = border,
                borderWidth = 0.65.dp,
            )
            .then(
                if (onClick != null) {
                    Modifier
                        .semantics { role = Role.Button }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = enabled,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            )
            .graphicsLayer { alpha = if (enabled) 1f else 0.48f }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
        )
    }
}

/**
 * Clean ghost text action for dialog footers (cancel / delete) with tactile feedback.
 */
@Composable
internal fun DialogFooterGhostButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.04f,
                glowColor = color,
                glowAlpha = 0.14f,
            )
            .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.85f else 0.90f), SereneShapes.Capsule)
            .clip(SereneShapes.Capsule)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
        )
    }
}

/**
 * Primary action wrapper matching [SereneGlassPrimaryButton] with smooth disabled dimming.
 */
@Composable
internal fun DialogFooterPrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = modifier.graphicsLayer { alpha = if (enabled) 1f else 0.42f },
    ) {
        SereneGlassPrimaryButton(
            text = text,
            onClick = { if (enabled) onClick() },
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            containerColor = if (enabled) palette.accent else palette.surfaceSubtle,
            contentColor = if (enabled) (if (palette.isDark) Color(0xFF19142B) else Color.White) else palette.textSecondary,
        )
    }
}
