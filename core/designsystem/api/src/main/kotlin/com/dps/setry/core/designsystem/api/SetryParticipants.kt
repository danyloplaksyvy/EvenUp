package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SetryParticipantAvatar(
    name: String,
    modifier: Modifier = Modifier,
    colorIndex: Int = 0,
    selected: Boolean = false,
) {
    val palette = SetryTheme.colors.characterTints
    val avatarColor = palette[colorIndex.mod(palette.size)]
    val borderColor = if (selected) SetryTheme.colors.primary else Color.Transparent

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(SetryTheme.shapes.avatar)
            .background(avatarColor)
            .semantics { contentDescription = "$name participant avatar" },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.matchParentSize(),
            shape = SetryTheme.shapes.avatar,
            color = Color.Transparent,
            border = BorderStroke(2.dp, borderColor),
        ) {}
        Text(
            text = name.initials(),
            style = SetryTheme.typography.caption,
            color = SetryTheme.colors.textPrimary,
        )
    }
}

@Composable
fun SetryParticipantChip(
    name: String,
    modifier: Modifier = Modifier,
    colorIndex: Int = 0,
    selected: Boolean = false,
    showSelectedIndicator: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val background = if (selected) SetryTheme.colors.primary else SetryTheme.colors.surfaceElevated
    val contentColor = if (selected) SetryTheme.colors.onPrimary else SetryTheme.colors.textPrimary
    val borderColor = if (selected) SetryTheme.colors.primary else SetryTheme.colors.border

    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        ).semantics { this.selected = selected },
        shape = SetryTheme.shapes.chip,
        color = background,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SetryTheme.spacing.space12,
                vertical = SetryTheme.spacing.space8,
            ),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetryParticipantAvatar(
                name = name,
                colorIndex = colorIndex,
                selected = false,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = name,
                style = SetryTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected && showSelectedIndicator) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = contentColor,
                )
            }
        }
    }
}

private fun String.initials(): String {
    return trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .map { it.first().uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }
}

/** A person to pick: their character with a ring when selected, and their name below (Figma `Filter activity`). */
@Composable
fun SetryPersonPick(
    name: String,
    character: SetryCharacter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SetryTheme.colors
    Column(
        modifier = modifier
            .width(72.dp)
            .clip(SetryTheme.shapes.small)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onClick)
            .padding(vertical = SetryTheme.spacing.space4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
    ) {
        Box(
            Modifier
                .size(56.dp)
                .border(BorderStroke(3.dp, if (selected) c.actionPrimary else Color.Transparent), CircleShape)
                .padding(4.dp),
        ) {
            SetryCharacterAvatar(character, size = 48.dp)
        }
        Text(
            text = name,
            style = if (selected) SetryTheme.typography.captionStrong else SetryTheme.typography.captionRegular,
            color = if (selected) c.actionPrimary else c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A square character tile to pick from (Figma `Pick your character`); green ring when selected. */
@Composable
fun SetryCharacterTile(
    character: SetryCharacter,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SetryTheme.colors
    val shape = SetryTheme.shapes.medium
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(if (selected) c.bgBrandSoft else c.bgSurface)
            .border(BorderStroke(2.dp, if (selected) c.actionPrimary else c.borderSubtle), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SetryCharacterAvatar(character, contentDescription = character.name)
    }
}
