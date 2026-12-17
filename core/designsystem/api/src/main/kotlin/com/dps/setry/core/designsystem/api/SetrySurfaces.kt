package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Figma: design system › Navigation and surfaces
// (`docs/design/figma/design-system/navigation_and_surfaces.png`).
// The Figma status bar and home indicator are iOS canvas chrome; Android uses system bars.

/** Leading action of [SetryNavBar]: Back for pushed screens, Close for modal flows. */
enum class SetryNavBarType(val icon: SetryIcon) { Back(SetryIcon.ArrowLeft), Modal(SetryIcon.X) }

/**
 * Top nav bar, 60 dp: subtle circular leading button, centered title, optional trailing action.
 * Pass a null [onNavigate] to hide the leading button.
 */
@Composable
fun SetryNavBar(
    title: String,
    navigationContentDescription: String,
    onNavigate: (() -> Unit)?,
    modifier: Modifier = Modifier,
    type: SetryNavBarType = SetryNavBarType.Back,
    action: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (onNavigate != null) {
            Box(Modifier.align(Alignment.CenterStart)) {
                SetryIconButton(
                    icon = type.icon,
                    contentDescription = navigationContentDescription,
                    onClick = onNavigate,
                )
            }
        }
        Text(
            text = title,
            modifier = Modifier
                .padding(horizontal = 56.dp)
                .semantics { heading() },
            style = SetryTheme.typography.bodyLStrong,
            color = SetryTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (action != null) {
            Box(Modifier.align(Alignment.CenterEnd)) { action() }
        }
    }
}

/** One destination of [SetryTabBar]. */
data class SetryTab(
    val icon: SetryIcon,
    val label: String,
    val accessibilityLabel: String = label,
    /** Unread or pending count shown on the icon; 0 hides the badge. */
    val badgeCount: Int = 0,
)

/**
 * Count badge for icons (tab bar, notification bell). Figma has no badge component yet,
 * so it uses the danger status color with inverse text. Hidden when [count] is 0.
 */
@Composable
fun SetryCountBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Box(
        modifier = modifier
            .heightIn(min = 18.dp)
            .widthIn(min = 18.dp)
            .clip(CircleShape)
            .background(SetryTheme.colors.statusDanger)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            style = SetryTheme.typography.labelTab,
            color = SetryTheme.colors.textInverse,
            maxLines = 1,
        )
    }
}

/**
 * Bottom tab bar: two tabs, the center add button, two tabs (Figma `Tab bar`).
 * [selectedIndex] is null when no tab is active. Add is a button, never a selected tab.
 */
@Composable
fun SetryTabBar(
    tabs: List<SetryTab>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    addContentDescription: String,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    require(tabs.size == 4) { "SetryTabBar has four tabs around the add button" }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(SetryTheme.colors.bgSurface)
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.take(2).forEachIndexed { index, tab -> TabItem(tab, selectedIndex == index) { onSelect(index) } }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .setryShadow(SetryTheme.elevation.float, CircleShape)
                        .clip(CircleShape)
                        .background(SetryTheme.colors.actionPrimary)
                        .clickable(role = Role.Button, onClick = onAdd)
                        .semantics { contentDescription = addContentDescription },
                    contentAlignment = Alignment.Center,
                ) {
                    SetryIconImage(
                        SetryIcon.Plus,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = SetryTheme.colors.textInverse,
                    )
                }
            }
            tabs.drop(2).forEachIndexed { offset, tab ->
                val index = offset + 2
                TabItem(tab, selectedIndex == index) { onSelect(index) }
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(tab: SetryTab, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) SetryTheme.colors.actionPrimary else SetryTheme.colors.textSecondary
    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = tab.accessibilityLabel
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            SetryIconImage(tab.icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = color)
            SetryCountBadge(
                count = tab.badgeCount,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 10.dp, y = (-6).dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(text = tab.label, style = SetryTheme.typography.labelTab, color = color, maxLines = 1)
    }
}

/** Bottom sheet header: drag handle, title, and a close button (Figma `Sheet header`). */
@Composable
fun SetrySheetHeader(
    title: String,
    closeContentDescription: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(SetryTheme.colors.borderStrong),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                style = SetryTheme.typography.headingS,
                color = SetryTheme.colors.textPrimary,
            )
            SetryIconButton(icon = SetryIcon.X, contentDescription = closeContentDescription, onClick = onClose)
        }
    }
}

/** Dark toast with an optional yellow action such as Undo (Figma `Toast`). */
@Composable
fun SetryToast(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val shape = SetryTheme.shapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .setryShadow(SetryTheme.elevation.float, shape)
            .clip(shape)
            .background(SetryTheme.colors.bgInverse)
            .heightIn(min = 54.dp)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp),
            style = SetryTheme.typography.bodyMStrong,
            color = SetryTheme.colors.textInverse,
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                style = SetryTheme.typography.bodyMStrong,
                color = SetryTheme.colors.statusPro,
            )
        }
    }
}

/** Section title with an optional "See all" link (Figma `Section header`). */
@Composable
fun SetrySectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            style = SetryTheme.typography.headingS,
            color = SetryTheme.colors.textPrimary,
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                style = SetryTheme.typography.bodyMStrong,
                color = SetryTheme.colors.textLink,
            )
        }
    }
}

/**
 * Centered empty state: scene, title, body, and one action (Figma Home first open and the
 * other first-open screens). Scrolls when the screen is short.
 */
@Composable
fun SetryEmptyState(
    scene: SetryScene,
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionIcon: SetryIcon? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val spacing = SetryTheme.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.space32, vertical = spacing.space24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SetrySceneImage(
            scene = scene,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .fillMaxWidth(),
        )
        Spacer(Modifier.height(spacing.space24))
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = SetryTheme.typography.headingM,
            color = SetryTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.space8))
        Text(
            text = body,
            style = SetryTheme.typography.bodyL,
            color = SetryTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.space32))
        SetryButton(
            text = actionLabel,
            onClick = onAction,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = actionIcon,
        )
        if (secondaryLabel != null && onSecondary != null) {
            Spacer(Modifier.height(spacing.space8))
            SetryTextButton(text = secondaryLabel, onClick = onSecondary)
        }
    }
}
