package com.dps.setry

import android.graphics.Color
import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.push.api.PushExtras
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.domain.account.api.AccountSessionState
import kotlinx.coroutines.flow.first
import com.dps.setry.core.designsystem.api.SetryTab
import com.dps.setry.core.designsystem.api.SetryTabBar
import com.dps.setry.core.designsystem.api.SetryDarkColorScheme
import com.dps.setry.core.designsystem.api.SetryLightColorScheme
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.feature.activity.api.ActivityDestination
import com.dps.setry.feature.groups.api.GroupsDestination
import com.dps.setry.feature.home.api.HomeDestination
import com.dps.setry.feature.subscription.api.ProDestination
import com.dps.setry.feature.account.api.OnboardingDestination
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.dps.setry.feature.account.api.AccountSetupDestination
import com.dps.setry.feature.account.api.EmailCodeDestination
import com.dps.setry.feature.account.api.SignUpDestination
import com.dps.setry.domain.account.api.StartScreen
import com.dps.setry.core.designsystem.api.SetrySplash
import com.dps.setry.core.designsystem.api.LocalPickedCharacters
import com.dps.setry.characters.ComposePickedCharacters
import com.dps.setry.core.designsystem.api.LocalSetryExpenseFlowClose
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.TopLevelDestination
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.dps.setry.data.social.api.FriendInviteInstallReferrer
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.feature.friends.api.FriendInvitationDestination
import com.dps.setry.feature.friends.api.FriendProfileDestination
import com.dps.setry.feature.friends.api.FriendsDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.feature.expenseflow.impl.navigation.ExpenseFlowCloseEffect
import com.dps.setry.feature.expenseflow.impl.navigation.ExpenseFlowCloseViewModel
import kotlinx.coroutines.launch
import com.dps.setry.domain.social.api.parseSetryInvitationUrl

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val shellViewModel: AppShellViewModel by viewModels()
    private val expenseFlowCloseViewModel: ExpenseFlowCloseViewModel by viewModels()
    private val appearanceViewModel: AppearanceViewModel by viewModels()

    @Inject
    lateinit var navigator: SetryNavigator

    @Inject
    lateinit var pickedCharacters: ComposePickedCharacters

    @Inject
    lateinit var accountRepository: AccountRepository

    @Inject
    lateinit var entryProviderInstallers: Set<@JvmSuppressWildcards SetryEntryProviderInstaller>

    @Inject
    lateinit var pendingFriendInvite: PendingFriendInviteRepository

    @Inject
    lateinit var friendInviteInstallReferrer: FriendInviteInstallReferrer

    override fun onCreate(savedInstanceState: Bundle?) {
        // The manifest theme only paints the green launch screen.
        setTheme(R.style.Theme_Setry)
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
            val dark by appearanceViewModel.dark.collectAsStateWithLifecycle()
            // Light status and navigation bar icons on the dark theme, dark ones on the light theme.
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(scrim = Color.TRANSPARENT, darkScrim = Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            SetryTheme(colors = if (dark) SetryDarkColorScheme else SetryLightColorScheme) {
                CompositionLocalProvider(LocalPickedCharacters provides pickedCharacters.characters) {
                    val shellState by shellViewModel.state.collectAsStateWithLifecycle()
                    val showDiscardConfirmation by
                        expenseFlowCloseViewModel.showConfirmation.collectAsStateWithLifecycle()
                    val homeBackStack = rememberNavBackStack(HomeDestination)
                    val groupsBackStack = rememberNavBackStack(GroupsDestination)
                    val friendsBackStack = rememberNavBackStack(FriendsDestination)
                    val activityBackStack = rememberNavBackStack(ActivityDestination)
                    val tabBackStacks = mapOf(
                        TopLevelDestination.HOME to homeBackStack,
                        TopLevelDestination.GROUPS to groupsBackStack,
                        TopLevelDestination.FRIENDS to friendsBackStack,
                        TopLevelDestination.ACTIVITY to activityBackStack,
                    )
                    val expenseBackStack = rememberNavBackStack(NewExpenseDestination.fresh())
                    var restoredTopLevel by rememberSaveable {
                        mutableStateOf(navigator.selectedTopLevel)
                    }
                    var restoredExpenseActive by rememberSaveable {
                        mutableStateOf(navigator.isExpenseFlowActive)
                    }
                    LaunchedEffect(tabBackStacks, expenseBackStack) {
                        navigator.attachTopLevelStacks(
                            stacks = tabBackStacks,
                            selected = restoredTopLevel,
                        )
                        navigator.attachExpenseFlowStack(expenseBackStack, restoredExpenseActive)
                        if (!BuildConfig.FRIENDS_ENABLED || !BuildConfig.ACTIVITY_ENABLED) {
                            navigator.startExpenseFlow(NewExpenseDestination.fresh())
                        }
                    }
                    val start by shellViewModel.start.collectAsStateWithLifecycle()
                    var onboardingOpened by rememberSaveable { mutableStateOf(false) }
                    var onboardingDrawn by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(start) {
                        if (start == StartScreen.ONBOARDING && !onboardingOpened) {
                            onboardingOpened = true
                            navigator.navigate(OnboardingDestination)
                            // Its first frame is slow (large scenes): keep the splash on top until it is drawn.
                            repeat(SPLASH_HANDOFF_FRAMES) { withFrameNanos { } }
                        }
                        onboardingDrawn = onboardingOpened
                    }
                    val selected by rememberUpdatedState(navigator.selectedTopLevel)
                    LaunchedEffect(selected) { restoredTopLevel = selected }
                    val expenseActive by rememberUpdatedState(navigator.isExpenseFlowActive)
                    LaunchedEffect(expenseActive) { restoredExpenseActive = expenseActive }
                    LaunchedEffect(Unit) {
                        expenseFlowCloseViewModel.effects.collect { effect ->
                            if (effect == ExpenseFlowCloseEffect.DISMISS) navigator.dismissExpenseFlow()
                        }
                    }
                    val entryProvider = remember(entryProviderInstallers) {
                        entryProvider {
                            entryProviderInstallers.forEach { installer -> installer.install(this) }
                        }
                    }
                    val tabEntries = tabBackStacks.mapValues { (_, stack) ->
                        rememberDecoratedNavEntries(
                            backStack = stack,
                            entryDecorators = listOf(
                                rememberSaveableStateHolderNavEntryDecorator(),
                                rememberViewModelStoreNavEntryDecorator(),
                            ),
                            entryProvider = entryProvider,
                        )
                    }
                    val expenseEntries = rememberDecoratedNavEntries(
                        backStack = expenseBackStack,
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(),
                        ),
                        entryProvider = entryProvider,
                    )
                    val renderedEntries = buildList {
                        addAll(tabEntries.getValue(TopLevelDestination.HOME))
                        if (selected != TopLevelDestination.HOME) addAll(tabEntries.getValue(selected))
                        if (expenseActive) addAll(expenseEntries)
                    }
                    val showBottomBar = BuildConfig.FRIENDS_ENABLED && BuildConfig.ACTIVITY_ENABLED &&
                        navigator.isAtTopLevelRoot
                    Scaffold(
                        bottomBar = {
                            if (showBottomBar) {
                                SetryBottomBar(
                                    selected = selected,
                                    incomingRequestCount = shellState.incomingRequestCount,
                                    activityUnreadCount = shellState.activityUnreadCount,
                                    onSelect = navigator::selectTopLevel,
                                    onAdd = { navigator.startExpenseFlow(NewExpenseDestination.fresh()) },
                                )
                            }
                        },
                    ) { padding ->
                        CompositionLocalProvider(
                            LocalSetryExpenseFlowClose provides if (
                                navigator.isExpenseFlowActive && BuildConfig.ACTIVITY_ENABLED
                            ) expenseFlowCloseViewModel::requestClose else null,
                        ) {
                            NavDisplay(
                                entries = renderedEntries,
                                modifier = Modifier.fillMaxSize().padding(
                                    // First-run screens draw to the bottom edge and pad for the navigation bar themselves.
                                    bottom = if (navigator.currentDestination.isFirstRunScreen()) 0.dp
                                    else padding.calculateBottomPadding(),
                                ),
                                onBack = {
                                    if (!navigator.navigateBack()) {
                                        if (navigator.isExpenseFlowActive && BuildConfig.ACTIVITY_ENABLED) {
                                            expenseFlowCloseViewModel.requestClose()
                                        } else {
                                            finishAfterTransition()
                                        }
                                    }
                                },
                            )
                        }
                    }
                    // The splash stays until onboarding is drawn over Home, so Home never shows first.
                    if (start == null || (start == StartScreen.ONBOARDING && !onboardingDrawn)) SetrySplash()
                    if (showDiscardConfirmation) {
                        AlertDialog(
                            onDismissRequest = expenseFlowCloseViewModel::cancelClose,
                            title = { Text(stringResource(R.string.discard_expense_title)) },
                            text = { Text(stringResource(R.string.discard_expense_body)) },
                            confirmButton = {
                                TextButton(onClick = expenseFlowCloseViewModel::confirmClose) {
                                    Text(stringResource(R.string.discard_expense_confirm))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = expenseFlowCloseViewModel::cancelClose) {
                                    Text(stringResource(R.string.discard_expense_cancel))
                                }
                            },
                        )
                    }
                }
            }
        }
        restoreFriendInvitation(intent)
        openNotificationTarget(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        restoreFriendInvitation(intent)
        openNotificationTarget(intent)
    }

    /** A payment or reminder notification opens that friend's balance. */
    private fun openNotificationTarget(sourceIntent: Intent?) {
        if (!BuildConfig.FRIENDS_ENABLED) return
        val friendUserId = sourceIntent?.getStringExtra(PushExtras.FRIEND_USER_ID)
            ?.takeIf { NOTIFICATION_USER_ID.matches(it) } ?: return
        // Consume it so a rotation or a recreated activity doesn't open it again.
        sourceIntent.removeExtra(PushExtras.FRIEND_USER_ID)
        lifecycleScope.launch {
            val session = accountRepository.observeSession().first { it !is AccountSessionState.Resolving }
            val signedIn = session is AccountSessionState.Ready || session is AccountSessionState.Offline
            // Signed out (a notification from before sign-out): Friends asks to sign in first.
            navigator.openDeepLink(
                TopLevelDestination.FRIENDS,
                if (signedIn) {
                    listOf(FriendsDestination, FriendProfileDestination(friendUserId.lowercase()))
                } else {
                    listOf(FriendsDestination)
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        shellViewModel.onForeground()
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
            if (token != null && navigator.currentDestination !is FriendInvitationDestination) {
                navigator.openDeepLink(
                    TopLevelDestination.FRIENDS,
                    listOf(
                        FriendsDestination,
                        FriendInvitationDestination(launchId = System.nanoTime()),
                    ),
                )
            }
        }
    }

}

private val NOTIFICATION_USER_ID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

/** Tab bar order: Home, Groups, (+), Friends, Activity. Matches [TopLevelDestination]. */
private val TabOrder = listOf(
    TopLevelDestination.HOME,
    TopLevelDestination.GROUPS,
    TopLevelDestination.FRIENDS,
    TopLevelDestination.ACTIVITY,
)

@androidx.compose.runtime.Composable
private fun SetryBottomBar(
    selected: TopLevelDestination,
    incomingRequestCount: Int,
    activityUnreadCount: Int,
    onSelect: (TopLevelDestination) -> Unit,
    onAdd: () -> Unit,
) {
    val tabs = TabOrder.map { destination ->
        when (destination) {
            TopLevelDestination.HOME -> SetryTab(SetryIcon.Home, stringResource(R.string.navigation_home))
            TopLevelDestination.GROUPS -> SetryTab(SetryIcon.Users, stringResource(R.string.navigation_groups))
            TopLevelDestination.FRIENDS -> SetryTab(
                icon = SetryIcon.Smile,
                label = stringResource(R.string.navigation_friends),
                accessibilityLabel = if (incomingRequestCount > 0) {
                    stringResource(R.string.navigation_friends_badge, incomingRequestCount)
                } else {
                    stringResource(R.string.navigation_friends)
                },
                badgeCount = incomingRequestCount,
            )
            TopLevelDestination.ACTIVITY -> SetryTab(
                icon = SetryIcon.Clock,
                label = stringResource(R.string.navigation_activity),
                accessibilityLabel = if (activityUnreadCount > 0) {
                    stringResource(R.string.navigation_activity_badge, activityUnreadCount)
                } else {
                    stringResource(R.string.navigation_activity)
                },
                badgeCount = activityUnreadCount,
            )
        }
    }
    SetryTabBar(
        tabs = tabs,
        selectedIndex = TabOrder.indexOf(selected),
        onSelect = { index -> onSelect(TabOrder[index]) },
        addContentDescription = stringResource(R.string.navigation_add_expense),
        onAdd = onAdd,
    )
}

/** Frames to wait after opening onboarding before the splash is removed. */
private const val SPLASH_HANDOFF_FRAMES = 3

private fun NavKey.isFirstRunScreen(): Boolean =
    this is OnboardingDestination || this is SignUpDestination || this is EmailCodeDestination ||
        this is AccountSetupDestination || this is ProDestination
