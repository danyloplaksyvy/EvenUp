package com.dps.setry.feature.expenseflow.api

import androidx.navigation3.runtime.NavKey
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class NewExpenseDestination(
    val instanceId: String,
    val preselectedFriendId: String? = null,
) : NavKey {
    companion object {
        fun fresh(preselectedFriendId: String? = null): NewExpenseDestination = NewExpenseDestination(
            instanceId = UUID.randomUUID().toString(),
            preselectedFriendId = preselectedFriendId,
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
data object ChoosePeopleDestination : NavKey

@Serializable
data object AssignItemsDestination : NavKey

@Serializable
data object FeesAllocationDestination : NavKey

@Serializable
data object ReviewExpenseDestination : NavKey

@Serializable
data object EditAiDescriptionDestination : NavKey

@Serializable
data class AiExtractedDetailsDestination(
    val fromReview: Boolean = false,
) : NavKey

@Serializable
data object EditPeopleDestination : NavKey

@Serializable
data object EditAssignmentsDestination : NavKey

@Serializable
data object EditFeesDestination : NavKey

@Serializable
data class ExpenseSavedDestination(
    val shareUrl: String,
    val guestPasscode: String,
) : NavKey
