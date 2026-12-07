package com.dps.setry.core.designsystem.api

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Use for expense-flow screens with a pinned, layout-aware navigation bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetryPinnedTopBarScaffold(
    title: String,
    onNavigationClick: () -> Unit,
    modifier: Modifier = Modifier,
    navigationContentDescription: String = "Navigate back",
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val expenseFlowClose = LocalSetryExpenseFlowClose.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val isTopBarScrolled by remember(scrollBehavior) {
        derivedStateOf { scrollBehavior.state.overlappedFraction > 0.01f }
    }
    val dividerColor by animateColorAsState(
        targetValue = if (isTopBarScrolled) {
            SetryTheme.colors.divider
        } else {
            SetryTheme.colors.divider.copy(alpha = 0f)
        },
        label = "PinnedTopBarDividerColor",
    )

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = SetryTheme.colors.background,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = title,
                            style = SetryTheme.typography.sectionTitle,
                            color = SetryTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        SetryIconButton(
                            contentDescription = navigationContentDescription,
                            onClick = onNavigationClick,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = SetryTheme.colors.textPrimary,
                            )
                        }
                    },
                    actions = {
                        if (expenseFlowClose != null) {
                            SetryIconButton(
                                contentDescription = "Close expense",
                                onClick = expenseFlowClose,
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null)
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = SetryTheme.colors.background.copy(alpha = 0.92f),
                        scrolledContainerColor = SetryTheme.colors.background,
                        navigationIconContentColor = SetryTheme.colors.textPrimary,
                        titleContentColor = SetryTheme.colors.textPrimary,
                    ),
                )
                HorizontalDivider(
                    thickness = 1.dp,
                    color = dividerColor,
                )
            }
        },
        bottomBar = bottomBar,
    ) { innerPadding ->
        content(innerPadding)
    }
}
