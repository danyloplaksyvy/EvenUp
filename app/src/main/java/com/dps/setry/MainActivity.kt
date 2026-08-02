package com.dps.setry

import android.graphics.Color
import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.social.api.FriendInviteInstallReferrer
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.feature.friends.api.FriendInvitationDestination
import com.dps.setry.core.model.UserId
import kotlinx.coroutines.launch
import com.dps.setry.domain.social.api.parseSetryInvitationUrl

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var navigator: SetryNavigator

    @Inject
    lateinit var entryProviderInstallers: Set<@JvmSuppressWildcards SetryEntryProviderInstaller>

    @Inject
    lateinit var pendingFriendInvite: PendingFriendInviteRepository

    @Inject
    lateinit var friendInviteInstallReferrer: FriendInviteInstallReferrer

    @Inject
    lateinit var accountRepository: AccountRepository

    @Inject
    lateinit var refreshFriends: RefreshFriendsUseCase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                scrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            ),
        )
        setContent {
            SetryTheme {
                NavDisplay(
                    backStack = navigator.backStack,
                    modifier = Modifier.fillMaxSize(),
                    onBack = { navigator.navigateBack() },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                    entryProvider = entryProvider {
                        entryProviderInstallers.forEach { installer ->
                            installer.install(this)
                        }
                    },
                )
            }
        }
        restoreFriendInvitation(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        restoreFriendInvitation(intent)
    }

    override fun onStart() {
        super.onStart()
        if (!BuildConfig.FRIENDS_ENABLED) return
        lifecycleScope.launch {
            val owner = when (val session = accountRepository.resolve(forceRefresh = false)) {
                is AccountSessionState.Ready -> UserId(session.account.id.value)
                is AccountSessionState.Offline -> UserId(session.account.id.value)
                else -> null
            }
            if (owner != null) refreshFriends(owner)
        }
    }

    private fun restoreFriendInvitation(sourceIntent: Intent?) {
        if (!BuildConfig.FRIENDS_ENABLED) return
        lifecycleScope.launch {
            val direct = parseSetryInvitationUrl(sourceIntent?.dataString)
            val token = when {
                direct != null -> direct.also { pendingFriendInvite.save(it) }
                else -> pendingFriendInvite.get()
                    ?: friendInviteInstallReferrer.restoreToken()?.also { pendingFriendInvite.save(it) }
            }
            if (token != null && navigator.backStack.lastOrNull() != FriendInvitationDestination) {
                navigator.navigate(FriendInvitationDestination)
            }
        }
    }

}
