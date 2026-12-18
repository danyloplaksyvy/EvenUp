package com.dps.setry.core.designsystem.api

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Figma: design system › Controls (`docs/design/figma/design-system/controls.png`).

/** Button styles from the Figma `Button` component. One Primary per screen. */
enum class SetryButtonStyle { Primary, Secondary, Inverse, Text }

/** L (56 dp) for page actions, M (44 dp) inside cards and rows. */
enum class SetryButtonSize(val height: Dp, val horizontalPadding: Dp) {
    L(56.dp, 24.dp),
    M(44.dp, 20.dp),
}

private data class SetryButtonColors(val container: Color, val content: Color)

@Composable
private fun buttonColors(style: SetryButtonStyle, enabled: Boolean, pressed: Boolean): SetryButtonColors {
    val c = SetryTheme.colors
    if (!enabled) {
        val container = if (style == SetryButtonStyle.Text) Color.Transparent else c.actionDisabled
        return SetryButtonColors(container, c.textDisabled)
    }
    return when (style) {
        SetryButtonStyle.Primary ->
            SetryButtonColors(if (pressed) c.actionPrimaryPressed else c.actionPrimary, c.textInverse)
        SetryButtonStyle.Secondary ->
            SetryButtonColors(if (pressed) c.bgBrandSoft else c.actionSecondary, c.textPrimary)
        SetryButtonStyle.Inverse ->
            SetryButtonColors(if (pressed) c.bgBrandSoft else c.bgSurface, c.textPrimary)
        SetryButtonStyle.Text ->
            SetryButtonColors(if (pressed) c.bgBrandSoft else Color.Transparent, c.textLink)
    }
}

/** The v2 button. Labels start with a verb. */
@Composable
fun SetryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SetryButtonStyle = SetryButtonStyle.Primary,
    size: SetryButtonSize = SetryButtonSize.L,
    enabled: Boolean = true,
    leadingIcon: SetryIcon? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val colors = buttonColors(style, enabled, pressed)
    val container by animateColorAsState(colors.container, label = "buttonContainer")
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = size.height)
            .clip(SetryTheme.shapes.button)
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = size.horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            SetryIconImage(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.content)
        }
        Text(
            text = text,
            style = if (size == SetryButtonSize.L) SetryTheme.typography.labelButton else SetryTheme.typography.labelButtonS,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Icon button styles from the Figma `Icon button` component. */
enum class SetryIconButtonStyle { Subtle, Surface, Plain, Primary, Inverse }

/**
 * 44 dp circular icon button; the touch target is at least 48 dp. [badgeCount] above 0 shows
 * a [SetryCountBadge] on the corner; include the count in [contentDescription].
 */
@Composable
fun SetryIconButton(
    icon: SetryIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SetryIconButtonStyle = SetryIconButtonStyle.Subtle,
    enabled: Boolean = true,
    badgeCount: Int = 0,
) {
    if (badgeCount > 0) {
        Box(modifier) {
            SetryIconButton(icon, contentDescription, onClick, Modifier, style, enabled)
            SetryCountBadge(
                count = badgeCount,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp),
            )
        }
        return
    }
    val c = SetryTheme.colors
    val (container, content) = when (style) {
        SetryIconButtonStyle.Subtle -> c.actionSecondary to c.textPrimary
        SetryIconButtonStyle.Surface -> c.bgSurface to c.textPrimary
        SetryIconButtonStyle.Plain -> Color.Transparent to c.textPrimary
        SetryIconButtonStyle.Primary -> c.actionPrimary to c.textInverse
        SetryIconButtonStyle.Inverse -> c.bgInverse to c.textInverse
    }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        SetryIconImage(
            icon = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) content else c.textDisabled,
        )
    }
}

/** Square checkbox: several can be on. Use [SetryRadio] for one choice. */
@Composable
fun SetryCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = SetryTheme.colors
    val shape = RoundedCornerShape(6.dp)
    val toggle = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    } else {
        Modifier
    }
    Box(modifier = modifier.then(toggle), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(shape)
                .background(if (checked) c.actionPrimary else c.bgSurface)
                .border(if (checked) BorderStroke(0.dp, Color.Transparent) else BorderStroke(1.5.dp, c.borderStrong), shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                SetryIconImage(SetryIcon.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.textInverse)
            }
        }
    }
}

/** Round radio: one choice from a list. Use [SetryCheckbox] when several can be on. */
@Composable
fun SetryRadio(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = SetryTheme.colors
    val select = if (onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    } else {
        Modifier
    }
    Box(modifier = modifier.then(select), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(BorderStroke(if (selected) 2.dp else 1.5.dp, if (selected) c.actionPrimary else c.borderStrong), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(c.actionPrimary))
            }
        }
    }
}

/** 52 × 32 switch. */
@Composable
fun SetrySwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = SetryTheme.colors
    val track by animateColorAsState(if (checked) c.actionPrimary else c.borderStrong, label = "switchTrack")
    val thumbOffset by animateDpAsState(if (checked) 22.dp else 2.dp, label = "switchThumb")
    val toggle = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    } else {
        Modifier
    }
    Box(modifier = modifier.then(toggle), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 32.dp)
                .clip(CircleShape)
                .background(track),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .offset(x = thumbOffset)
                    .size(28.dp)
                    .setryShadow(SetryTheme.elevation.card, CircleShape)
                    .clip(CircleShape)
                    .background(c.textInverse),
            )
        }
    }
}

/** Filter or choice chip, 40 dp high. */
@Composable
fun SetryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SetryTheme.colors
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(CircleShape)
            .background(if (selected) c.actionPrimary else c.bgSurface)
            .border(BorderStroke(1.dp, if (selected) c.actionPrimary else c.borderSubtle), CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = SetryTheme.spacing.space16),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = SetryTheme.typography.labelButtonS,
            color = if (selected) c.textInverse else c.textPrimary,
            maxLines = 1,
        )
    }
}

/** Segmented control with 2 to 4 options, 48 dp high. */
@Composable
fun SetrySegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SetryTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(c.actionSecondary)
            .padding(4.dp),
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .then(if (selected) Modifier.setryShadow(SetryTheme.elevation.card, CircleShape) else Modifier)
                    .clip(CircleShape)
                    .background(if (selected) c.bgSurface else Color.Transparent)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    style = SetryTheme.typography.labelButtonS,
                    color = if (selected) c.textPrimary else c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Status pill types. Status is always a word plus color, never color alone. */
enum class SetryStatus { Owed, Owe, Settled, Pro, Danger }

@Composable
fun SetryStatusPill(
    text: String,
    status: SetryStatus,
    modifier: Modifier = Modifier,
) {
    val c = SetryTheme.colors
    val (container, content) = when (status) {
        SetryStatus.Owed -> c.statusOwedBg to c.statusOwed
        SetryStatus.Owe -> c.statusOweBg to c.statusOwe
        SetryStatus.Settled -> c.bgSubtle to c.textSecondary
        SetryStatus.Pro -> c.statusPro to c.textOnAccent
        SetryStatus.Danger -> c.statusDangerBg to c.statusDanger
    }
    Text(
        text = text,
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = SetryTheme.typography.captionStrong,
        color = content,
        maxLines = 1,
    )
}

/** Expense categories from the Figma `Category tile` component. */
enum class SetryCategory(val icon: SetryIcon) {
    Food(SetryIcon.Utensils),
    Transport(SetryIcon.Car),
    Tickets(SetryIcon.Ticket),
    Groceries(SetryIcon.Cart),
    Trip(SetryIcon.Plane),
    Gift(SetryIcon.Gift),
    Party(SetryIcon.Cake),
    Home(SetryIcon.Home),
    Other(SetryIcon.Receipt),
}

@Composable
private fun SetryCategory.tint(): Color {
    val c = SetryTheme.colors
    return when (this) {
        SetryCategory.Food -> c.tintOrange
        SetryCategory.Transport -> c.tintBlue
        SetryCategory.Tickets -> c.tintPurple
        SetryCategory.Groceries -> c.tintGreen
        SetryCategory.Trip -> c.tintSky
        SetryCategory.Gift -> c.tintPink
        SetryCategory.Party -> c.tintYellow
        SetryCategory.Home -> c.tintRed
        SetryCategory.Other -> c.tintGreen
    }
}

/** Tinted square with the category icon; 48 dp by default. Decorative. */
@Composable
fun SetryCategoryTile(
    category: SetryCategory,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(SetryTheme.shapes.small)
            .background(category.tint()),
        contentAlignment = Alignment.Center,
    ) {
        SetryIconImage(category.icon, contentDescription = null, modifier = Modifier.size(size / 2))
    }
}

/**
 * Text input with the label always visible above the field.
 * When [error] is set it replaces [helper]; errors explain the fix.
 */
@Composable
fun SetryInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val c = SetryTheme.colors
    var focused by remember { mutableStateOf(false) }
    val shape = SetryTheme.shapes.input
    val border = when {
        !enabled -> BorderStroke(0.dp, Color.Transparent)
        error != null -> BorderStroke(1.5.dp, c.statusDanger)
        focused -> BorderStroke(1.5.dp, c.borderFocus)
        else -> BorderStroke(1.dp, c.borderSubtle)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        Text(text = label, style = SetryTheme.typography.captionStrong, color = c.textPrimary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            textStyle = SetryTheme.typography.bodyL.copy(color = if (enabled) c.textPrimary else c.textDisabled),
            cursorBrush = SolidColor(c.actionPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .onFocusChanged { focused = it.isFocused }
                .semantics { if (error != null) error(error) },
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(shape)
                        .background(if (enabled) c.bgSurface else c.bgSubtle)
                        .border(border, shape)
                        .padding(horizontal = SetryTheme.spacing.space16, vertical = SetryTheme.spacing.space16),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(text = placeholder, style = SetryTheme.typography.bodyL, color = c.textDisabled)
                    }
                    inner()
                }
            },
        )
        val supporting = error ?: helper
        if (supporting != null) {
            Text(
                text = supporting,
                style = SetryTheme.typography.captionRegular,
                color = if (error != null) c.statusDanger else c.textSecondary,
            )
        }
    }
}

/** One digit cell of a verification code, 56 × 64 dp. Display only. */
@Composable
fun SetryCodeCell(
    digit: String,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    error: Boolean = false,
) {
    val c = SetryTheme.colors
    val shape = SetryTheme.shapes.input
    val border = when {
        error -> BorderStroke(1.5.dp, c.statusDanger)
        focused -> BorderStroke(1.5.dp, c.borderFocus)
        else -> BorderStroke(1.dp, c.borderSubtle)
    }
    Box(
        modifier = modifier
            .size(width = 56.dp, height = 64.dp)
            .clip(shape)
            .background(c.bgSurface)
            .border(border, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = digit, style = SetryTheme.typography.headingM, color = c.textPrimary)
    }
}

/** Keys of [SetryKeypad]. */
sealed interface SetryKey {
    data class Digit(val value: Int) : SetryKey
    data object Decimal : SetryKey
    data object Backspace : SetryKey
}

/**
 * Numeric keypad (3 × 4) for amounts and codes. Set [showDecimal] to false for codes.
 * The decimal key shows [decimalSymbol] so callers can pass the locale separator.
 */
@Composable
fun SetryKeypad(
    onKey: (SetryKey) -> Unit,
    backspaceContentDescription: String,
    modifier: Modifier = Modifier,
    showDecimal: Boolean = true,
    decimalSymbol: String = ".",
) {
    val rows = listOf(
        listOf<SetryKey?>(SetryKey.Digit(1), SetryKey.Digit(2), SetryKey.Digit(3)),
        listOf(SetryKey.Digit(4), SetryKey.Digit(5), SetryKey.Digit(6)),
        listOf(SetryKey.Digit(7), SetryKey.Digit(8), SetryKey.Digit(9)),
        listOf(if (showDecimal) SetryKey.Decimal else null, SetryKey.Digit(0), SetryKey.Backspace),
    )
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { key -> KeypadKey(key, onKey, backspaceContentDescription, decimalSymbol) }
            }
        }
    }
}

@Composable
private fun RowScope.KeypadKey(
    key: SetryKey?,
    onKey: (SetryKey) -> Unit,
    backspaceContentDescription: String,
    decimalSymbol: String,
) {
    val keyModifier = Modifier
        .weight(1f)
        .height(60.dp)
    if (key == null) {
        Box(keyModifier)
        return
    }
    Box(
        modifier = keyModifier
            .clip(SetryTheme.shapes.input)
            .clickable(role = Role.Button) { onKey(key) },
        contentAlignment = Alignment.Center,
    ) {
        when (key) {
            is SetryKey.Digit -> KeyLabel(key.value.toString())
            SetryKey.Decimal -> KeyLabel(decimalSymbol)
            SetryKey.Backspace -> SetryIconImage(
                SetryIcon.Backspace,
                contentDescription = backspaceContentDescription,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun KeyLabel(text: String) {
    Text(
        text = text,
        style = SetryTheme.typography.headingM,
        color = SetryTheme.colors.textPrimary,
        textAlign = TextAlign.Center,
    )
}
