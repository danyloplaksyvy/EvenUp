package com.dps.setry.feature.activity.impl

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryChip
import com.dps.setry.core.designsystem.api.SetryDatePickerDialog
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryPersonPick
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.activity.api.ActivityActor
import com.dps.setry.domain.activity.api.ActivityFilter
import com.dps.setry.domain.activity.api.ActivityPeriod
import com.dps.setry.domain.activity.api.ExpenseCategory
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Filter activity (Figma 25). Changes stay in the sheet until "Show N results"; the count is of
 * the notes already on the device. The Receipt section waits for receipts on saved expenses.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivityFilterSheet(
    visible: Boolean,
    initial: ActivityFilter,
    people: List<ActivityActor>,
    countFor: (ActivityFilter) -> Int,
    onApply: (ActivityFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    var draft by remember(initial) { mutableStateOf(initial) }
    var pickingStart by rememberSaveable { mutableStateOf(false) }
    var pickedStart by remember { mutableStateOf<LocalDate?>(null) }
    val spacing = SetryTheme.spacing
    val today = remember { LocalDate.now() }

    SetryBottomSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.activity_filter_title),
        headerAction = {
            SetryIconButton(
                icon = SetryIcon.X,
                contentDescription = stringResource(R.string.activity_filter_close),
                onClick = onDismiss,
                style = SetryIconButtonStyle.Subtle,
            )
        },
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            SectionLabel(stringResource(R.string.activity_filter_when))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.space8),
                verticalArrangement = Arrangement.spacedBy(spacing.space8),
            ) {
                listOf(
                    ActivityPeriod.Today to R.string.activity_filter_today,
                    ActivityPeriod.Week to R.string.activity_filter_week,
                    ActivityPeriod.Month to R.string.activity_filter_month,
                ).forEach { (period, label) ->
                    SetryChip(
                        text = stringResource(label),
                        selected = draft.period == period,
                        onClick = { draft = draft.copy(period = period.takeUnless { draft.period == it }) },
                    )
                }
                val range = draft.period as? ActivityPeriod.Range
                SetryChip(
                    text = range?.let { rangeLabel(it) } ?: stringResource(R.string.activity_filter_pick_dates),
                    selected = range != null,
                    onClick = { pickingStart = true },
                )
            }

            if (people.isNotEmpty()) {
                SectionLabel(stringResource(R.string.activity_filter_who))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(spacing.space8),
                ) {
                    people.forEach { person ->
                        val selected = person.userId in draft.people
                        SetryPersonPick(
                            name = person.displayName.substringBefore(' '),
                            character = SetryCharacter.forPerson(person.characterKey, person.userId.value),
                            selected = selected,
                            onClick = {
                                draft = draft.copy(
                                    people = if (selected) draft.people - person.userId else draft.people + person.userId,
                                )
                            },
                        )
                    }
                }
            }

            SectionLabel(stringResource(R.string.activity_filter_category))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.space8),
                verticalArrangement = Arrangement.spacedBy(spacing.space8),
            ) {
                ExpenseCategory.entries.forEach { category ->
                    val selected = category in draft.categories
                    SetryChip(
                        text = stringResource(category.label),
                        selected = selected,
                        onClick = {
                            draft = draft.copy(
                                categories = if (selected) draft.categories - category else draft.categories + category,
                            )
                        },
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            SetryButton(
                text = stringResource(R.string.activity_filter_clear_all),
                onClick = { draft = ActivityFilter() },
                modifier = Modifier.weight(1f),
                style = SetryButtonStyle.Secondary,
            )
            val count = countFor(draft)
            SetryButton(
                text = pluralResults(count),
                onClick = { onApply(draft) },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (pickingStart) {
        SetryDatePickerDialog(
            initial = (draft.period as? ActivityPeriod.Range)?.start ?: today.minusDays(6),
            confirmLabel = stringResource(R.string.activity_filter_next),
            dismissLabel = stringResource(R.string.activity_filter_cancel),
            onConfirm = { start ->
                pickingStart = false
                pickedStart = start
            },
            onDismiss = { pickingStart = false },
            latest = today,
        )
    }
    pickedStart?.let { start ->
        SetryDatePickerDialog(
            initial = (draft.period as? ActivityPeriod.Range)?.endInclusive?.takeIf { !it.isBefore(start) } ?: today,
            confirmLabel = stringResource(R.string.activity_filter_done),
            dismissLabel = stringResource(R.string.activity_filter_cancel),
            onConfirm = { end ->
                pickedStart = null
                // Picking the end before the start still means the days between them.
                draft = draft.copy(period = ActivityPeriod.Range(minOf(start, end), maxOf(start, end)))
            },
            onDismiss = { pickedStart = null },
            latest = today,
        )
    }
}

@Composable
private fun SectionLabel(text: String) = Text(
    text = text,
    style = SetryTheme.typography.bodyLStrong,
    color = SetryTheme.colors.textPrimary,
    modifier = Modifier.semantics { heading() },
)

@Composable
private fun pluralResults(count: Int): String =
    pluralStringResource(R.plurals.activity_filter_show_results, count, count)

private fun rangeLabel(range: ActivityPeriod.Range): String {
    val format = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    return if (range.start == range.endInclusive) format.format(range.start)
    else "${format.format(range.start)} – ${format.format(range.endInclusive)}"
}

private val ExpenseCategory.label: Int
    get() = when (this) {
        ExpenseCategory.FOOD -> R.string.activity_category_food
        ExpenseCategory.TRANSPORT -> R.string.activity_category_transport
        ExpenseCategory.TICKETS -> R.string.activity_category_tickets
        ExpenseCategory.GROCERIES -> R.string.activity_category_groceries
        ExpenseCategory.GIFTS -> R.string.activity_category_gifts
        ExpenseCategory.OTHER -> R.string.activity_category_other
    }
