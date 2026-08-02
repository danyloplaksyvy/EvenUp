package com.dps.setry.feature.expenseflow.impl.receiptentry

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetryTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal val SupportedCurrencyCodes = listOf("EUR", "USD", "GBP")

@Composable
internal fun SmartStickyActionBar(
    primaryText: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabled: Boolean = true,
    helperText: String? = null,
    primaryContentDescription: String = primaryText,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SetryTheme.colors.background,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.divider),
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .animateContentSize()
                .padding(SetryTheme.spacing.space16),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            helperText?.let { text ->
                Text(
                    text = text,
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textSecondary,
                )
            }
            SetryPrimaryButton(
                text = primaryText,
                onClick = onPrimaryClick,
                enabled = primaryEnabled,
                modifier = Modifier.semantics {
                    contentDescription = primaryContentDescription
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReceiptDatePickerField(
    value: String,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerVisible by remember { mutableStateOf(false) }
    val todayMillis = remember {
        LocalDate.now()
            .atStartOfDay()
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = resolveDatePickerInitialSelectedMillis(value, todayMillis),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis

            override fun isSelectableYear(year: Int): Boolean = year <= LocalDate.now().year
        },
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { pickerVisible = true },
        shape = SetryTheme.shapes.input,
        color = SetryTheme.colors.surfaceElevated,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.border),
    ) {
        Row(
            modifier = Modifier.padding(SetryTheme.spacing.space16),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Date",
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            Text(
                text = value.ifBlank { "Choose date" },
                style = SetryTheme.typography.bodyStrong,
                color = if (value.isBlank()) SetryTheme.colors.textTertiary else SetryTheme.colors.textPrimary,
                textAlign = TextAlign.End,
            )
        }
    }

    if (pickerVisible) {
        DatePickerDialog(
            onDismissRequest = { pickerVisible = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDateSelected((datePickerState.selectedDateMillis ?: todayMillis).toIsoDate())
                        pickerVisible = false
                    },
                ) {
                    Text(text = "Choose")
                }
            },
            dismissButton = {
                TextButton(onClick = { pickerVisible = false }) {
                    Text(text = "Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
internal fun CurrencySelector(
    selectedCurrencyCode: String,
    onCurrencySelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    currencyCodes: List<String> = SupportedCurrencyCodes,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        currencyCodes.distinct().forEach { currencyCode ->
            val selected = selectedCurrencyCode.equals(currencyCode, ignoreCase = true)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onCurrencySelected(currencyCode) },
                shape = SetryTheme.shapes.chip,
                color = if (selected) SetryTheme.colors.primary else SetryTheme.colors.surfaceElevated,
                contentColor = if (selected) SetryTheme.colors.onPrimary else SetryTheme.colors.textPrimary,
                border = BorderStroke(1.dp, if (selected) SetryTheme.colors.primary else SetryTheme.colors.border),
            ) {
                Text(
                    text = currencyCode,
                    modifier = Modifier.padding(vertical = SetryTheme.spacing.space12),
                    style = SetryTheme.typography.button,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

internal fun resolveDatePickerInitialSelectedMillis(
    value: String,
    todayMillis: Long,
): Long = value.toEpochMillisOrNull()?.coerceAtMost(todayMillis) ?: todayMillis

private fun String.toEpochMillisOrNull(): Long? {
    return runCatching {
        LocalDate.parse(this.trim())
            .atStartOfDay()
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()
    }.getOrNull()
}

private fun Long.toIsoDate(): String {
    return Instant.ofEpochMilli(this)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .toString()
}
