package com.dps.setry

import android.app.Application
import com.dps.setry.core.push.api.PushTokenSink
import com.dps.setry.core.push.impl.createPushChannels
import com.dps.setry.push.PushRegistrationCoordinator
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SetryApplication : Application(), PushTokenSink {
    @Inject
    lateinit var pushRegistration: PushRegistrationCoordinator

    override fun onCreate() {
        super.onCreate()
        // Push only matters for signed-in friends; with Friends off nothing is registered.
        if (BuildConfig.FRIENDS_ENABLED) {
            createPushChannels(this)
            pushRegistration.start()
        }
    }

    override fun onNewPushToken(token: String) {
        if (BuildConfig.FRIENDS_ENABLED) pushRegistration.onNewToken(token)
    }
}
