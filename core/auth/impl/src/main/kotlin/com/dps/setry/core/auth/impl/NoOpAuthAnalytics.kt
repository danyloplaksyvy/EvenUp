package com.dps.setry.core.auth.impl

import com.dps.setry.core.auth.api.AuthAnalytics
import com.dps.setry.core.auth.api.AuthAnalyticsEvent

class NoOpAuthAnalytics : AuthAnalytics {
    override fun record(event: AuthAnalyticsEvent) = Unit
}
