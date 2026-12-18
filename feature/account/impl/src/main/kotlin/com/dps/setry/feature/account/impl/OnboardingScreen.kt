package com.dps.setry.feature.account.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryChip
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetrySceneImage
import com.dps.setry.core.designsystem.api.SetryTheme
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val scene: SetryScene,
    @StringRes val title: Int,
    @StringRes val body: Int,
)

private val Pages = listOf(
    OnboardingPage(SetryScene.SplitTheBill, R.string.onboarding_split_title, R.string.onboarding_split_body),
    OnboardingPage(SetryScene.GroupHug, R.string.onboarding_friends_title, R.string.onboarding_friends_body),
    OnboardingPage(SetryScene.DebtFree, R.string.onboarding_settle_title, R.string.onboarding_settle_body),
)

/** Onboarding (Figma 02–04): three scenes; Skip and Get started both go to Log in or sign up. */
@Composable
internal fun OnboardingScreen(onSkip: () -> Unit, onGetStarted: () -> Unit) {
    val pager = rememberPagerState { Pages.size }
    val scope = rememberCoroutineScope()
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val density = LocalDensity.current
    val stages = listOf(c.stageYellow, c.stageBlue, c.stagePink)
    val page = Pages[pager.currentPage]
    val last = pager.currentPage == Pages.lastIndex
    var cardHeight by remember { mutableStateOf(0.dp) }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.bgSurface)) {
        // Figma: the scene (620) ends 60 under the top of the white card (560), rounded over it.
        val sceneHeight = (maxHeight - cardHeight + spacing.space48 + spacing.space12).coerceAtMost(maxHeight)
        HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            Box(Modifier.fillMaxSize().background(stages[index])) {
                SetrySceneImage(
                    scene = Pages[index].scene,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(sceneHeight),
                    contentScale = ContentScale.Crop,
                    // On shorter screens the sky is cropped, never the characters' feet.
                    alignment = Alignment.BottomCenter,
                )
            }
        }
        if (!last) {
            SetryChip(
                text = stringResource(R.string.onboarding_skip),
                selected = false,
                onClick = onSkip,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = spacing.space8, end = spacing.space20),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { cardHeight = with(density) { it.height.toDp() } }
                .clip(SetryTheme.shapes.bottomSheet)
                .background(c.bgSurface)
                .navigationBarsPadding()
                .padding(start = spacing.space24, end = spacing.space24, top = spacing.space32, bottom = spacing.space16),
        ) {
            PageDots(current = pager.currentPage, count = Pages.size)
            Spacer(Modifier.height(spacing.space16))
            Text(
                stringResource(page.title),
                style = SetryTheme.typography.displayTitle,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(spacing.space16))
            Text(stringResource(page.body), style = SetryTheme.typography.bodyL, color = c.textSecondary)
            // Figma: 16 + a 30 spacer + 16 between the text and the button.
            Spacer(Modifier.height(spacing.space16 + spacing.space48))
            SetryButton(
                text = stringResource(if (last) R.string.onboarding_get_started else R.string.onboarding_next),
                onClick = {
                    if (last) onGetStarted() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PageDots(current: Int, count: Int) {
    val spacing = SetryTheme.spacing
    val description = stringResource(R.string.onboarding_page, current + 1, count)
    Row(
        Modifier.semantics { stateDescription = description },
        horizontalArrangement = Arrangement.spacedBy(spacing.space8),
    ) {
        repeat(count) { index ->
            val active = index == current
            Box(
                Modifier
                    .width(if (active) spacing.space24 + spacing.space4 else spacing.space8)
                    .height(spacing.space8)
                    .clip(CircleShape)
                    .background(if (active) SetryTheme.colors.actionPrimary else SetryTheme.colors.borderStrong),
            )
        }
    }
}

