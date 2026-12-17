package com.dps.setry.feature.expenseflow.api

import androidx.navigation3.runtime.NavKey
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class NewExpenseDestination(
    val instanceId: String,
    val preselectedFriendId: String? = null,
    /** Started from a group: the expense goes into it (the chip can still change it). */
    val groupId: String? = null,
) : NavKey {
    companion object {
        fun fresh(preselectedFriendId: String? = null, groupId: String? = null): NewExpenseDestination = NewExpenseDestination(
            instanceId = UUID.randomUUID().toString(),
            preselectedFriendId = preselectedFriendId,
            groupId = groupId,
        )
    }
}

/** "Describe it": the AI text and voice input, opened from the Amount screen. */
@Serializable
data object DescribeExpenseDestination : NavKey

@Serializable
data object ReceiptScanDestination : NavKey

@Serializable
data object ManualEntryDestination : NavKey

@Serializable
data object ReceiptReviewDestination : NavKey

/** The v2 Split screen: who paid, how to split, and Save. */
@Serializable
data object SplitDestination : NavKey

@Serializable
data class AiExtractedDetailsDestination(
    val fromReview: Boolean = false,
) : NavKey

@Serializable
data class ExpenseSavedDestination(
    val shareUrl: String,
    val guestPasscode: String,
    /** The group the expense went into; Saved then offers "Back to the group". */
    val groupId: String? = null,
) : NavKey
