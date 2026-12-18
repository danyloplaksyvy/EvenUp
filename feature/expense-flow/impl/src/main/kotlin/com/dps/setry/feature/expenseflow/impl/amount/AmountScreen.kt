package com.dps.setry.feature.expenseflow.impl.amount

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.dps.setry.core.designsystem.api.LocalSetryExpenseFlowClose
import com.dps.setry.core.designsystem.api.SetryActionChip
import com.dps.setry.core.designsystem.api.SetryAmountDisplay
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryDatePickerDialog
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconField
import com.dps.setry.core.designsystem.api.SetryKeypad
import com.dps.setry.core.designsystem.api.SetryListRow
import com.dps.setry.core.designsystem.api.SetryNavBar
import com.dps.setry.core.designsystem.api.SetryNavBarType
import com.dps.setry.core.designsystem.api.SetryRadio
import com.dps.setry.core.designsystem.api.SetryStatus
import com.dps.setry.core.designsystem.api.SetryStatusPill
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.feature.expenseflow.impl.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

/** Figma: ui v2 › 10 New expense, amount, with the group chip on top. The PRO pill (Phase 7) waits. */
@Composable
fun AmountScreen(
    uiState: AmountUiState,
    onEvent: (AmountUiEvent) -> Unit,
    modifier: Modifier = Modifier,
    locale: Locale = Locale.getDefault(),
    groupChip: @Composable () -> Unit = {},
    /** Phase 7: free accounts see a PRO pill on Scan receipt (Figma 13). */
    scanNeedsPro: Boolean = false,
    describeNeedsPro: Boolean = false,
    /** Free Describe it uses left this month, or null when there is no limit. */
    describeUsesLeft: Int? = null,
) {
    val c = SetryTheme.colors
    val spacing = SetryTheme.spacing
    val focusManager = LocalFocusManager.current
    val close = LocalSetryExpenseFlowClose.current
    val amountText = AmountInput.display(uiState.amountText, uiState.currencyCode, locale)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        SetryNavBar(
            title = stringResource(R.string.amount_title),
            navigationContentDescription = stringResource(R.string.amount_close),
            onNavigate = close,
            type = SetryNavBarType.Modal,
        )
        // The group chip stays in view while the form below scrolls.
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            groupChip()
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                // Tapping outside the name field hides the system keyboard so the keypad shows.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { focusManager.clearFocus() }
                .padding(horizontal = spacing.space20, vertical = spacing.space8),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.space8),
            ) {
                SetryAmountDisplay(
                    text = amountText,
                    placeholder = !uiState.hasAmount,
                    accessibilityLabel = stringResource(R.string.amount_accessibility, amountText),
                )
                SetryActionChip(
                    text = uiState.currencyCode,
                    onClick = {
                        focusManager.clearFocus()
                        onEvent(AmountUiEvent.CurrencyClick)
                    },
                    trailingIcon = SetryIcon.ChevronDown,
                    clickLabel = stringResource(R.string.amount_currency_click_label),
                )
                if (uiState.amountError != null) {
                    Text(
                        text = stringResource(R.string.amount_missing),
                        style = SetryTheme.typography.captionRegular,
                        color = c.statusDanger,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            SetryIconField(
                value = uiState.name,
                onValueChange = { onEvent(AmountUiEvent.NameChanged(it)) },
                icon = SetryIcon.Receipt,
                placeholder = stringResource(R.string.amount_name_placeholder),
                accessibilityLabel = stringResource(R.string.amount_name_label),
                error = when (uiState.nameError) {
                    NameError.Missing -> stringResource(R.string.amount_name_missing)
                    NameError.TooLong -> stringResource(R.string.amount_name_too_long)
                    null -> null
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
            // Figma has Scan receipt and the date on one row; with Describe it added the chips
            // wrap on narrow screens and large text instead of clipping.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.space8),
                verticalArrangement = Arrangement.spacedBy(spacing.space8),
            ) {
                SetryActionChip(
                    text = stringResource(R.string.amount_scan_receipt),
                    onClick = { onEvent(AmountUiEvent.ScanReceiptClick) },
                    leadingIcon = SetryIcon.Scan,
                    badge = if (scanNeedsPro) {
                        { SetryStatusPill(stringResource(R.string.amount_pro_pill), SetryStatus.Pro) }
                    } else {
                        null
                    },
                )
                SetryActionChip(
                    text = stringResource(R.string.amount_describe),
                    onClick = { onEvent(AmountUiEvent.DescribeClick) },
                    leadingIcon = SetryIcon.Zap,
                    badge = when {
                        describeNeedsPro -> {
                            { SetryStatusPill(stringResource(R.string.amount_pro_pill), SetryStatus.Pro) }
                        }
                        describeUsesLeft != null -> {
                            {
                                SetryStatusPill(
                                    pluralStringResource(R.plurals.amount_describe_left, describeUsesLeft, describeUsesLeft),
                                    SetryStatus.Settled,
                                )
                            }
                        }
                        else -> null
                    },
                )
                SetryActionChip(
                    text = dateLabel(uiState.date, uiState.today, locale),
                    onClick = {
                        focusManager.clearFocus()
                        onEvent(AmountUiEvent.DateClick)
                    },
                    leadingIcon = SetryIcon.Calendar,
                    clickLabel = stringResource(R.string.amount_date_click_label),
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = spacing.space20),
            verticalArrangement = Arrangement.spacedBy(spacing.space8),
        ) {
            if (uiState.saveFailed) {
                Text(
                    text = stringResource(R.string.amount_save_failed),
                    style = SetryTheme.typography.captionRegular,
                    color = c.statusDanger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center,
                )
            }
            SetryButton(
                text = stringResource(R.string.amount_continue),
                onClick = {
                    focusManager.clearFocus()
                    onEvent(AmountUiEvent.ContinueClick)
                },
                enabled = !uiState.isSaving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SetryKeypad(
            onKey = { onEvent(AmountUiEvent.Key(it)) },
            backspaceContentDescription = stringResource(R.string.amount_backspace),
            showDecimal = uiState.fractionDigits > 0,
            decimalSymbol = AmountInput.decimalSymbol(locale),
            modifier = Modifier.padding(horizontal = spacing.space8, vertical = spacing.space8),
        )
    }

    CurrencySheet(
        visible = uiState.currencySheetVisible,
        current = uiState.currencyCode,
        locale = locale,
        onSelect = { onEvent(AmountUiEvent.CurrencySelected(it)) },
        onDismiss = { onEvent(AmountUiEvent.CurrencySheetDismissed) },
    )
    if (uiState.datePickerVisible) {
        SetryDatePickerDialog(
            initial = uiState.date,
            latest = uiState.today,
            confirmLabel = stringResource(R.string.amount_date_confirm),
            dismissLabel = stringResource(R.string.amount_date_cancel),
            onConfirm = { onEvent(AmountUiEvent.DateSelected(it)) },
            onDismiss = { onEvent(AmountUiEvent.DatePickerDismissed) },
        )
    }
}

@Composable
private fun CurrencySheet(
    visible: Boolean,
    current: String,
    locale: Locale,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    SetryBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.amount_currency_sheet_title),
    ) {
        LazyColumn {
            items(amountCurrencyOptions(current), key = { it }) { code ->
                SetryListRow(
                    title = code,
                    detail = runCatching { Currency.getInstance(code).getDisplayName(locale) }.getOrNull(),
                    onClick = { onSelect(code) },
                    leading = { SetryRadio(selected = code == current, onClick = null) },
                )
            }
        }
    }
}

@Composable
private fun dateLabel(date: LocalDate, today: LocalDate, locale: Locale): String = when (date) {
    today -> stringResource(R.string.amount_date_today)
    today.minusDays(1) -> stringResource(R.string.amount_date_yesterday)
    else -> {
        val pattern = if (date.year == today.year) "MMM d" else "MMM d, yyyy"
        date.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
}
