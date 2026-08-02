package com.dps.setry.data.social.impl

import android.os.Bundle
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.domain.social.api.SocialAnalyticsEvent
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.FirebaseApp

class FirebaseSocialAnalytics(
    private val firebase: FirebaseAnalytics,
) : SocialAnalytics {
    override fun record(event: SocialAnalyticsEvent) {
        val record = event.toAnalyticsRecord()
        val parameters = Bundle().apply {
            record.parameters.forEach { (key, value) -> putString(key, value) }
        }
        firebase.logEvent(record.name, parameters)
    }

    companion object {
        fun create(context: android.content.Context): SocialAnalytics =
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                FirebaseSocialAnalytics(FirebaseAnalytics.getInstance(context))
            } else {
                SocialAnalytics { }
            }
    }
}

internal data class AnalyticsRecord(
    val name: String,
    val parameters: Map<String, String>,
)

internal fun SocialAnalyticsEvent.toAnalyticsRecord() = AnalyticsRecord(
    name = name.wireName,
    parameters = outcome?.let { mapOf("outcome" to it.name.lowercase()) }.orEmpty(),
)
