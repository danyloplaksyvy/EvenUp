package com.dps.setry.data.sharing.api

import com.dps.setry.domain.expense.api.ExpenseId
import com.dps.setry.domain.sharing.api.ShareLink

data class SavedShareLink(
    val expenseId: ExpenseId,
    val shareLink: ShareLink,
)

interface ShareLinkResponseMapper {
    fun map(
        expenseId: String,
        shareId: String,
        shareUrl: String,
    ): SavedShareLink
}
