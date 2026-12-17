package com.dps.setry.feature.expenseflow.impl.group

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.dps.setry.core.designsystem.api.SetryActionChip
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryCategory
import com.dps.setry.core.designsystem.api.SetryCategoryTile
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryListRow
import com.dps.setry.core.designsystem.api.SetryRadio
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.feature.expenseflow.impl.R

/** The group chip on Amount (Figma ui v2 › 10) and its picker. Hidden without groups. */
@Composable
internal fun ExpenseGroupChip(
    state: ExpenseGroupState,
    onOpen: () -> Unit,
    onSelect: (GroupSummary?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.canChoose) return
    val selected = state.selected
    SetryActionChip(
        text = selected?.name ?: stringResource(R.string.amount_group_none),
        onClick = onOpen,
        leadingIcon = selected?.kind?.category?.icon ?: SetryIcon.Users,
        trailingIcon = SetryIcon.ChevronDown,
        clickLabel = stringResource(R.string.amount_group_click_label),
    )
    SetryBottomSheet(
        visible = state.pickerVisible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.amount_group_sheet_title),
    ) {
        LazyColumn {
            item(key = "none") {
                SetryListRow(
                    title = stringResource(R.string.amount_group_none),
                    detail = stringResource(R.string.amount_group_none_detail),
                    onClick = { onSelect(null) },
                    leading = { SetryCategoryTile(SetryCategory.Other) },
                    trailing = { SetryRadio(selected = selected == null, onClick = null) },
                )
            }
            items(state.available, key = { it.id.value }) { group ->
                SetryListRow(
                    title = group.name,
                    onClick = { onSelect(group) },
                    leading = { SetryCategoryTile(group.kind.category) },
                    trailing = { SetryRadio(selected = selected?.id == group.id, onClick = null) },
                )
            }
        }
    }
}

private val GroupKind.category: SetryCategory
    get() = when (this) {
        GroupKind.Trip -> SetryCategory.Trip
        GroupKind.Flat -> SetryCategory.Home
        GroupKind.Dinner -> SetryCategory.Food
        GroupKind.Gift -> SetryCategory.Gift
        GroupKind.Other -> SetryCategory.Other
    }
