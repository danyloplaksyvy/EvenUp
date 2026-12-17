package com.dps.setry.feature.account.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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

/** Onboarding (Figma 02–04): three scenes, Skip to Home, Get started to sign-in. */
@Composable
internal fun OnboardingScreen(onSkip: () -> Unit, onGetStarted: () -> Unit) {
    val pager = rememberPagerState { Pages.size }
    val scope = rememberCoroutineScope()
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val stages = listOf(c.stageYellow, c.stageBlue, c.stagePink)
    val page = Pages[pager.currentPage]
    val last = pager.currentPage == Pages.lastIndex

    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            Box(Modifier.fillMaxSize().background(stages[index])) {
                SetrySceneImage(
                    scene = Pages[index].scene,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(SCENE_HEIGHT),
                    contentScale = ContentScale.Crop,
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
                    .padding(spacing.space16),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(SetryTheme.shapes.bottomSheet)
                .background(c.bgCanvas)
                .navigationBarsPadding()
                .padding(horizontal = spacing.space20, vertical = spacing.space24),
            verticalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            PageDots(current = pager.currentPage, count = Pages.size)
            Text(
                stringResource(page.title),
                style = SetryTheme.typography.displayTitle,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(page.body), style = SetryTheme.typography.bodyL, color = c.textSecondary)
            SetryButton(
                text = stringResource(if (last) R.string.onboarding_get_started else R.string.onboarding_next),
                onClick = {
                    if (last) onGetStarted() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                modifier = Modifier.fillMaxWidth().padding(top = spacing.space16),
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
        horizontalArrangement = Arrangement.spacedBy(spacing.space4),
    ) {
        repeat(count) { index ->
            val active = index == current
            Box(
                Modifier
                    .width(if (active) spacing.space24 else spacing.space8)
                    .height(spacing.space8)
                    .clip(CircleShape)
                    .background(if (active) SetryTheme.colors.actionPrimary else SetryTheme.colors.borderStrong),
            )
        }
    }
}

/** The scene fills the top of the screen; the text sheet overlaps its bottom edge. */
private const val SCENE_HEIGHT = 0.66f

