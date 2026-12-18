package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// Figma: ui v2 › 10 New expense, amount. Entry controls for the Add expense flow.

/**
 * Action chip, 40 dp high, with an optional leading and trailing icon: "Scan receipt",
 * "Today", or a "USD ⌄" picker. Use [SetryChip] for filters and choices.
 */
@Composable
fun SetryActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: SetryIcon? = null,
    trailingIcon: SetryIcon? = null,
    clickLabel: String? = null,
    /** Extra content after the text, such as a PRO pill (Figma 13) or uses left. */
    badge: (@Composable () -> Unit)? = null,
) {
    val c = SetryTheme.colors
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(CircleShape)
            .background(c.bgSurface)
            .border(BorderStroke(1.dp, c.borderSubtle), CircleShape)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .padding(horizontal = SetryTheme.spacing.space16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        if (leadingIcon != null) {
            SetryIconImage(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Text(text = text, style = SetryTheme.typography.labelButtonS, color = c.textPrimary, maxLines = 1)
        if (trailingIcon != null) {
            SetryIconImage(trailingIcon, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        badge?.invoke()
    }
}

/**
 * Single-line field with a leading icon and no visible label, 56 dp: the expense name on
 * the Amount screen. [accessibilityLabel] names the field for TalkBack.
 */
@Composable
fun SetryIconField(
    value: String,
    onValueChange: (String) -> Unit,
    icon: SetryIcon,
    placeholder: String,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val c = SetryTheme.colors
    var focused by remember { mutableStateOf(false) }
    val shape = SetryTheme.shapes.input
    val border = when {
        error != null -> BorderStroke(1.5.dp, c.statusDanger)
        focused -> BorderStroke(2.dp, c.borderFocus)
        else -> BorderStroke(1.dp, c.borderSubtle)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            textStyle = SetryTheme.typography.bodyL.copy(color = c.textPrimary),
            cursorBrush = SolidColor(c.actionPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = accessibilityLabel
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(shape)
                        .background(c.bgSurface)
                        .border(border, shape)
                        .padding(horizontal = SetryTheme.spacing.space16),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                ) {
                    SetryIconImage(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(text = placeholder, style = SetryTheme.typography.bodyL, color = c.textDisabled, maxLines = 1)
                        }
                        inner()
                    }
                }
            },
        )
        if (error != null) {
            Text(text = error, style = SetryTheme.typography.captionRegular, color = c.statusDanger)
        }
    }
}

/**
 * The large amount on the Amount screen ("$84.00"). Shrinks to fit long amounts.
 * [placeholder] dims the text while nothing has been typed.
 */
@Composable
fun SetryAmountDisplay(
    text: String,
    modifier: Modifier = Modifier,
    placeholder: Boolean = false,
    accessibilityLabel: String? = null,
) {
    val style = SetryTheme.typography.displayAmount
    BasicText(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (accessibilityLabel != null) Modifier.semantics { contentDescription = accessibilityLabel } else Modifier,
            ),
        style = style.copy(
            color = if (placeholder) SetryTheme.colors.textDisabled else SetryTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        ),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = style.fontSize, stepSize = 2.sp),
    )
}

/**
 * Date picker dialog in Setry colors. Days after [latest] cannot be picked.
 * Returns the picked day through [onConfirm].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetryDatePickerDialog(
    initial: LocalDate,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    latest: LocalDate? = null,
) {
    val c = SetryTheme.colors
    val latestMillis = latest?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = 2000..(latest ?: LocalDate.now()).year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                latestMillis == null || utcTimeMillis <= latestMillis
        },
    )
    val colors = DatePickerDefaults.colors(
        containerColor = c.bgSurface,
        titleContentColor = c.textSecondary,
        headlineContentColor = c.textPrimary,
        weekdayContentColor = c.textSecondary,
        dayContentColor = c.textPrimary,
        disabledDayContentColor = c.textDisabled,
        selectedDayContainerColor = c.actionPrimary,
        selectedDayContentColor = c.textInverse,
        todayContentColor = c.actionPrimary,
        todayDateBorderColor = c.actionPrimary,
        selectedYearContainerColor = c.actionPrimary,
        selectedYearContentColor = c.textInverse,
        navigationContentColor = c.textPrimary,
        dividerColor = c.borderSubtle,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            SetryButton(
                text = confirmLabel,
                onClick = {
                    state.selectedDateMillis?.let { millis ->
                        onConfirm(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    } ?: onDismiss()
                },
                style = SetryButtonStyle.Text,
                size = SetryButtonSize.M,
            )
        },
        dismissButton = {
            SetryButton(
                text = dismissLabel,
                onClick = onDismiss,
                style = SetryButtonStyle.Text,
                size = SetryButtonSize.M,
            )
        },
        colors = colors,
    ) {
        DatePicker(state = state, colors = colors, showModeToggle = false)
    }
}
