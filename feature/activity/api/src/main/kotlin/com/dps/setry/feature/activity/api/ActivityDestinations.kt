package com.dps.setry.feature.activity.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object ActivityDestination : NavKey
@Serializable data class ActivityExpenseDestination(val expenseId: String) : NavKey
