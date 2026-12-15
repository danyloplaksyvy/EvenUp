package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Figma: ui v2 › 11–14 Split. Pieces of the Split screen.

/** "Paid by / You … Change" card at the top of Split. */
@Composable
fun SetryPayerCard(
    label: String,
    name: String,
    character: SetryCharacter,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionContentDescription: String? = null,
) {
    SetrySurfaceCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SetryTheme.spacing.space16, vertical = SetryTheme.spacing.space16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            SetryCharacterAvatar(character)
            Column(
                Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(text = label, style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary)
                Text(
                    text = name,
                    style = SetryTheme.typography.bodyLStrong,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SetryButton(
                text = actionLabel,
                onClick = onAction,
                style = SetryButtonStyle.Text,
                size = SetryButtonSize.M,
                modifier = if (actionContentDescription != null) {
                    Modifier.semantics { contentDescription = actionContentDescription }
                } else {
                    Modifier
                },
            )
        }
    }
}

/**
 * Editable share pill for Amount and Percent splits ("40%", "$16.80"), 48 dp high.
 * [prefix] and [suffix] are shown around the typed value; [accessibilityLabel] names the field.
 */
@Composable
fun SetryShareField(
    value: String,
    onValueChange: (String) -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    placeholder: String = "0",
    error: Boolean = false,
) {
    val c = SetryTheme.colors
    var focused by remember { mutableStateOf(false) }
    val shape = SetryTheme.shapes.small
    val border = when {
        error -> BorderStroke(1.5.dp, c.statusDanger)
        focused -> BorderStroke(1.5.dp, c.borderFocus)
        else -> BorderStroke(0.dp, c.bgSubtle)
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        textStyle = SetryTheme.typography.amountM.copy(color = c.textPrimary, textAlign = TextAlign.End),
        cursorBrush = SolidColor(c.actionPrimary),
        modifier = modifier
            .widthIn(min = 72.dp, max = 112.dp)
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = accessibilityLabel },
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(c.bgSubtle)
                    .border(border, shape)
                    .padding(horizontal = SetryTheme.spacing.space16),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (prefix.isNotEmpty()) {
                    Text(text = prefix, style = SetryTheme.typography.amountM, color = c.textSecondary)
                }
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) {
                        Text(text = placeholder, style = SetryTheme.typography.amountM, color = c.textDisabled)
                    }
                    inner()
                }
                if (suffix.isNotEmpty()) {
                    Text(text = suffix, style = SetryTheme.typography.amountM, color = c.textPrimary)
                }
            }
        },
    )
}

/** A receipt line on the Items split: name, price, who shares it, and a + to change that. */
@Composable
fun SetryItemAssignRow(
    name: String,
    price: String,
    assignees: List<SetryCharacter>,
    assignContentDescription: String,
    onAssign: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(vertical = SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        Column(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
        ) {
            Text(
                text = name,
                style = SetryTheme.typography.bodyLStrong,
                color = SetryTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = price, style = SetryTheme.typography.amountM, color = SetryTheme.colors.textSecondary)
            if (detail != null) {
                Text(text = detail, style = SetryTheme.typography.captionRegular, color = SetryTheme.colors.statusDanger)
            }
        }
        if (assignees.isNotEmpty()) SetryAvatarStack(assignees, size = 36.dp)
        SetryIconButton(
            icon = SetryIcon.Plus,
            contentDescription = assignContentDescription,
            onClick = onAssign,
            style = SetryIconButtonStyle.Subtle,
        )
    }
}

/** A person's running total under the Items split: avatar over amount. */
@Composable
fun SetryPersonTotal(
    character: SetryCharacter,
    amount: String,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(min = 72.dp)
            .semantics(mergeDescendants = true) { contentDescription = accessibilityLabel },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
    ) {
        SetryCharacterAvatar(character, size = 32.dp)
        Text(text = amount, style = SetryTheme.typography.amountM, color = SetryTheme.colors.textPrimary, maxLines = 1)
    }
}
