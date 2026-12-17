package com.dps.setry.feature.expenseflow.impl.placeholder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryTopBar

@Composable
internal fun ExpenseFlowPlaceholderRoute(
    title: String,
    message: String,
    onBack: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = SetryTheme.colors.background,
        contentColor = SetryTheme.colors.textPrimary,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SetryTopBar(
                title = title,
                onNavigationClick = { onBack() },
                navigationContentDescription = "Navigate back",
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = SetryTheme.spacing.space20)
                    .padding(top = SetryTheme.spacing.space24),
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            ) {
                Text(
                    text = title,
                    style = SetryTheme.typography.screenTitle,
                    color = SetryTheme.colors.textPrimary,
                )
                Text(
                    text = message,
                    style = SetryTheme.typography.body,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
    }
}
