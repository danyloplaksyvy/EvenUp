package com.dps.setry.feature.subscription.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dps.setry.core.billing.api.ProOffer
import com.dps.setry.core.billing.api.ProPlan
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryLightStatusBarIcons
import com.dps.setry.core.designsystem.api.SetryPlanCard
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetrySceneImage
import com.dps.setry.core.designsystem.api.SetryStatus
import com.dps.setry.core.designsystem.api.SetryStatusPill
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.entitlement.api.ProSource
import com.dps.setry.feature.subscription.api.ProReason
import java.text.DateFormat
import java.util.Date

/** Figma ui v2 › 26 PRO: a 430 × 330 scene on the dark top, then the offer card. */
@Composable
internal fun ProScreen(
    state: ProUiState,
    onClose: () -> Unit,
    onSelect: (ProPlan) -> Unit,
    onBuy: () -> Unit,
    onRestore: () -> Unit,
) {
    SetryLightStatusBarIcons()
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize().background(c.bgSurface)) {
        val sceneHeight = maxWidth / SCENE_ASPECT
        val cardMinHeight = maxHeight - sceneHeight + spacing.space20
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().background(c.bgInverse).statusBarsPadding()) {
                SetrySceneImage(
                    scene = SetryScene.Pro,
                    modifier = Modifier.fillMaxWidth().height(sceneHeight),
                    contentScale = ContentScale.FillWidth,
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = cardMinHeight)
                    .offset(y = -spacing.space20)
                    .clip(SetryTheme.shapes.bottomSheet)
                    .background(c.bgSurface)
                    .navigationBarsPadding()
                    .padding(start = spacing.space20, end = spacing.space20, top = spacing.space24, bottom = spacing.space24),
                verticalArrangement = Arrangement.spacedBy(spacing.space16),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space8)) {
                    Text(
                        stringResource(R.string.pro_title),
                        style = SetryTheme.typography.headingL,
                        color = c.textPrimary,
                        modifier = Modifier.semantics { heading() },
                    )
                    SetryStatusPill(stringResource(R.string.pro_pill), SetryStatus.Pro)
                }
                ReasonNote(state)
                Benefits()
                when {
                    state.proActive -> ActivePro(state)
                    state.onSale -> Plans(state, onSelect)
                }
                state.message?.let { message ->
                    Text(
                        stringResource(message.text()),
                        style = SetryTheme.typography.bodyM,
                        color = if (message == ProMessage.Welcome) c.statusOwed else c.textSecondary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                PrimaryAction(state, onBuy, onClose)
                Terms(state)
                if (state.onSale && !state.proActive) {
                    SetryButton(
                        text = stringResource(R.string.pro_restore),
                        onClick = onRestore,
                        style = SetryButtonStyle.Text,
                        enabled = !state.busy,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
        SetryIconButton(
            icon = SetryIcon.X,
            contentDescription = stringResource(R.string.pro_close),
            onClick = onClose,
            style = SetryIconButtonStyle.Surface,
            modifier = Modifier.statusBarsPadding().padding(start = spacing.space20, top = spacing.space4),
        )
    }
}

@Composable
private fun ReasonNote(state: ProUiState) {
    val text = when (state.reason) {
        ProReason.DescribeLimit -> state.freeDescribesPerMonth?.let { stringResource(R.string.pro_reason_describe_limit, it) }
        ProReason.DarkTheme -> stringResource(R.string.pro_reason_dark_theme)
        else -> null
    } ?: return
    Text(text, style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary)
}

@Composable
private fun Benefits() {
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        Benefit(SetryIcon.Scan, R.string.pro_benefit_scan)
        Benefit(SetryIcon.Users, R.string.pro_benefit_friends)
        Benefit(SetryIcon.Moon, R.string.pro_benefit_dark)
        Benefit(SetryIcon.Zap, R.string.pro_benefit_ai)
    }
}

@Composable
private fun Benefit(icon: SetryIcon, text: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
        Box(
            Modifier.size(36.dp).clip(SetryTheme.shapes.small).background(SetryTheme.colors.tintYellow),
            contentAlignment = Alignment.Center,
        ) {
            SetryIconImage(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Text(stringResource(text), style = SetryTheme.typography.bodyL, color = SetryTheme.colors.textPrimary)
    }
}

@Composable
private fun Plans(state: ProUiState, onSelect: (ProPlan) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        state.offers.forEach { offer ->
            SetryPlanCard(
                title = stringResource(offer.plan.title()),
                detail = planDetail(offer),
                price = offer.formattedPrice,
                selected = offer.plan == state.selected,
                onClick = { onSelect(offer.plan) },
            )
        }
    }
}

@Composable
private fun ActivePro(state: ProUiState) {
    val c = SetryTheme.colors
    Column(
        Modifier.fillMaxWidth().clip(SetryTheme.shapes.medium).background(c.tintYellow).padding(SetryTheme.spacing.space16),
    ) {
        Text(stringResource(R.string.pro_active_title), style = SetryTheme.typography.bodyLStrong, color = c.textPrimary)
        val date = state.proExpiresAtEpochMillis?.let { DateFormat.getDateInstance(DateFormat.LONG).format(Date(it)) }
        Text(
            when {
                date == null -> stringResource(R.string.pro_active_no_end)
                state.proSource == ProSource.RevenueCat && state.selectedOffer?.plan != ProPlan.TripPass ->
                    stringResource(R.string.pro_active_renews, date)
                else -> stringResource(R.string.pro_active_until, date)
            },
            style = SetryTheme.typography.bodyM,
            color = c.textSecondary,
        )
    }
}

@Composable
private fun PrimaryAction(state: ProUiState, onBuy: () -> Unit, onClose: () -> Unit) {
    val offer = state.selectedOffer
    val text = when {
        state.proActive -> stringResource(R.string.pro_done)
        offer == null -> stringResource(R.string.pro_not_on_sale)
        offer.plan == ProPlan.Yearly && offer.freeTrialDays != null -> stringResource(R.string.pro_buy_trial, offer.freeTrialDays!!)
        offer.plan == ProPlan.Yearly -> stringResource(R.string.pro_buy_yearly, offer.formattedPrice)
        offer.plan == ProPlan.Monthly -> stringResource(R.string.pro_buy_monthly, offer.formattedPrice)
        else -> stringResource(R.string.pro_buy_trip, offer.formattedPrice)
    }
    SetryButton(
        text = text,
        onClick = if (state.proActive) onClose else onBuy,
        enabled = !state.loading && !state.busy && (state.proActive || offer != null),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Terms(state: ProUiState) {
    if (state.proActive) return
    val offer = state.selectedOffer ?: return
    val text = when {
        offer.plan == ProPlan.Yearly && offer.freeTrialDays != null -> stringResource(R.string.pro_terms_trial, offer.formattedPrice)
        offer.plan == ProPlan.Yearly -> stringResource(R.string.pro_terms_yearly)
        offer.plan == ProPlan.Monthly -> stringResource(R.string.pro_terms_monthly)
        else -> stringResource(R.string.pro_terms_trip)
    }
    Text(
        text,
        style = SetryTheme.typography.caption,
        color = SetryTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun planDetail(offer: ProOffer): String = when (offer.plan) {
    ProPlan.Yearly -> {
        val perWeek = weeklyPrice(offer)
        when {
            perWeek == null -> stringResource(R.string.pro_plan_yearly_plain_detail)
            offer.freeTrialDays != null -> stringResource(R.string.pro_plan_yearly_trial_detail, offer.freeTrialDays!!, perWeek)
            else -> stringResource(R.string.pro_plan_yearly_detail, perWeek)
        }
    }
    ProPlan.Monthly -> stringResource(R.string.pro_plan_monthly_detail)
    ProPlan.TripPass -> stringResource(R.string.pro_plan_trip_detail)
}

private fun ProPlan.title(): Int = when (this) {
    ProPlan.Yearly -> R.string.pro_plan_yearly
    ProPlan.Monthly -> R.string.pro_plan_monthly
    ProPlan.TripPass -> R.string.pro_plan_trip
}

private fun ProMessage.text(): Int = when (this) {
    ProMessage.SignInFirst -> R.string.pro_message_sign_in
    ProMessage.NotOnSale -> R.string.pro_message_not_on_sale
    ProMessage.Offline -> R.string.pro_message_offline
    ProMessage.Failed -> R.string.pro_message_failed
    ProMessage.Pending -> R.string.pro_message_pending
    ProMessage.Processing -> R.string.pro_message_processing
    ProMessage.NothingToRestore -> R.string.pro_message_nothing_to_restore
    ProMessage.Welcome -> R.string.pro_message_welcome
}

/** Figma's scene is 430 × 330. */
private const val SCENE_ASPECT = 430f / 330f
