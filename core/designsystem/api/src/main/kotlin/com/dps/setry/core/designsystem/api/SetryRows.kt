package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Figma: design system › Rows and cards (`docs/design/figma/design-system/rows_and_cards.png`).
// One row pattern carries friends, shares, expenses and activity, so lists feel the same everywhere.

/** Money direction. It picks the amount color; callers always pair it with a word. */
enum class SetryMoneyTone { Owed, Owe, Neutral }

@Composable
fun SetryMoneyTone.color(): Color = when (this) {
    SetryMoneyTone.Owed -> SetryTheme.colors.statusOwed
    SetryMoneyTone.Owe -> SetryTheme.colors.statusOwe
    SetryMoneyTone.Neutral -> SetryTheme.colors.textPrimary
}

/** Character avatar sizes used in Figma: [M] in headers (Home greeting), [L] in list rows. */
object SetryAvatarSize {
    val M: Dp = 44.dp
    val L: Dp = 48.dp
}

/** Circular character avatar; the asset includes its tint. Decorative by default. */
@Composable
fun SetryCharacterAvatar(
    character: SetryCharacter,
    modifier: Modifier = Modifier,
    size: Dp = SetryAvatarSize.L,
    contentDescription: String? = null,
) {
    Image(
        painter = painterResource(character.avatar),
        contentDescription = contentDescription,
        modifier = modifier.size(size).clip(CircleShape),
    )
}

/** Overlapping avatars with a white ring, 32 dp by default. */
@Composable
fun SetryAvatarStack(
    characters: List<SetryCharacter>,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    maxVisible: Int = 3,
) {
    // Negative spacing overlaps the avatars and keeps the measured width tight.
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(-(size / 4))) {
        characters.take(maxVisible).forEach { character ->
            SetryCharacterAvatar(
                character = character,
                size = size,
                modifier = Modifier.border(BorderStroke(2.dp, SetryTheme.colors.bgSurface), CircleShape),
            )
        }
    }
}

/**
 * The base list row: leading visual, title over detail, and a trailing slot. 72 dp minimum.
 * The whole row merges into one TalkBack announcement.
 */
@Composable
fun SetryListRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    titleStrong: Boolean = true,
    leading: @Composable () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = if (titleStrong) SetryTheme.typography.bodyLStrong else SetryTheme.typography.bodyL,
                color = SetryTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = SetryTheme.typography.bodyM,
                    color = SetryTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

/** Trailing "owes you $24.00": a caption over a colored amount. */
@Composable
fun SetryAmountTrailing(
    caption: String,
    amount: String,
    tone: SetryMoneyTone,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        Text(text = caption, style = SetryTheme.typography.captionRegular, color = SetryTheme.colors.textSecondary)
        Text(text = amount, style = SetryTheme.typography.amountM.copy(fontWeight = FontWeight.SemiBold), color = tone.color())
    }
}

/** Trailing amount chip, for a person's share in a split. */
@Composable
fun SetryShareTrailing(amount: String, modifier: Modifier = Modifier) {
    Text(
        text = amount,
        modifier = modifier
            .clip(SetryTheme.shapes.small)
            .background(SetryTheme.colors.bgSubtle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        style = SetryTheme.typography.amountM,
        color = SetryTheme.colors.textPrimary,
    )
}

/** Friend or participant row (Figma `Person row`). */
@Composable
fun SetryPersonRow(
    name: String,
    character: SetryCharacter,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    SetryListRow(
        title = name,
        detail = detail,
        modifier = modifier,
        onClick = onClick,
        leading = { SetryCharacterAvatar(character) },
        trailing = trailing,
    )
}

/** Expense row with a category tile (Figma `Expense row`). */
@Composable
fun SetryExpenseRow(
    title: String,
    category: SetryCategory,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    SetryListRow(
        title = title,
        detail = detail,
        modifier = modifier,
        onClick = onClick,
        leading = { SetryCategoryTile(category) },
        trailing = trailing,
    )
}

/** Activity timeline row (Figma `Activity row`). The sentence uses regular weight. */
@Composable
fun SetryActivityRow(
    text: String,
    character: SetryCharacter,
    modifier: Modifier = Modifier,
    detail: String? = null,
    amount: String? = null,
    tone: SetryMoneyTone = SetryMoneyTone.Neutral,
    onClick: (() -> Unit)? = null,
) {
    SetryListRow(
        title = text,
        detail = detail,
        modifier = modifier,
        onClick = onClick,
        titleStrong = false,
        leading = { SetryCharacterAvatar(character) },
        trailing = {
            if (amount != null) {
                Text(text = amount, style = SetryTheme.typography.amountM, color = tone.color())
            }
        },
    )
}

/** Settings row, 56 dp: icon, label, and a value with chevron or a custom trailing control. */
@Composable
fun SetrySettingRow(
    icon: SetryIcon,
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SetryIconImage(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = SetryTheme.typography.bodyL,
            color = SetryTheme.colors.textPrimary,
        )
        if (trailing != null) {
            trailing()
        } else {
            if (value != null) {
                Text(text = value, style = SetryTheme.typography.bodyL, color = SetryTheme.colors.textSecondary)
            }
            if (onClick != null) {
                SetryIconImage(
                    SetryIcon.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = SetryTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** White rounded card used by v2 lists and summaries, with the `Card` elevation. */
@Composable
fun SetrySurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = SetryTheme.shapes.large
    val c = SetryTheme.colors
    Box(
        modifier = modifier
            .setryShadow(SetryTheme.elevation.card, shape)
            .clip(shape)
            .background(if (selected) c.bgBrandSoft else c.bgSurface)
            .then(if (selected) Modifier.border(BorderStroke(2.dp, c.actionPrimary), shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    ) {
        content()
    }
}

/** Group card for horizontal carousels (Figma `Group card`), 168 dp wide. */
@Composable
fun SetryGroupCard(
    name: String,
    category: SetryCategory,
    members: List<SetryCharacter>,
    balance: String,
    tone: SetryMoneyTone,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    SetrySurfaceCard(modifier = modifier.width(168.dp), onClick = onClick) {
        Column(
            modifier = Modifier
                .semantics(mergeDescendants = true) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryCategoryTile(category)
                SetryAvatarStack(members, size = 32.dp)
            }
            Text(
                text = name,
                style = SetryTheme.typography.bodyLStrong,
                color = SetryTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = balance, style = SetryTheme.typography.amountM, color = tone.color())
        }
    }
}

/** Group row in the Groups list (Figma `Group row`), on a white card. */
@Composable
fun SetryGroupRow(
    name: String,
    detail: String,
    category: SetryCategory,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    SetrySurfaceCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Box(Modifier.padding(horizontal = 16.dp)) {
            SetryListRow(
                title = name,
                detail = detail,
                leading = { SetryCategoryTile(category) },
                trailing = trailing,
            )
        }
    }
}

/** Selectable plan option on the PRO screen (Figma `Plan card`). */
@Composable
fun SetryPlanCard(
    title: String,
    detail: String,
    price: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SetrySurfaceCard(modifier = modifier.fillMaxWidth(), onClick = onClick, selected = selected) {
        Row(
            modifier = Modifier
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = title, style = SetryTheme.typography.bodyLStrong, color = SetryTheme.colors.textPrimary)
                Text(text = detail, style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary)
            }
            Text(
                text = price,
                style = SetryTheme.typography.headingS,
                color = SetryTheme.colors.textPrimary,
                textAlign = TextAlign.End,
            )
            SetryRadio(selected = selected, onClick = null)
        }
    }
}

/** Yellow PRO banner on Profile (Figma ui v2 › 27 `PRO banner`): PRO avatar, title, detail, chevron. */
@Composable
fun SetryProBanner(
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(SetryTheme.shapes.large)
            .background(SetryTheme.colors.statusPro)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.setry_avatar_pro),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(text = title, style = SetryTheme.typography.bodyLStrong, color = SetryTheme.colors.textOnAccent)
            Text(text = detail, style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textOnAccent)
        }
        SetryIconImage(
            SetryIcon.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = SetryTheme.colors.textOnAccent,
        )
    }
}
