package com.dps.setry.feature.expenseflow.impl.navigation

import com.dps.setry.core.model.UserId
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.camera.api.ReceiptCaptureTargetFactory
import com.dps.setry.core.camera.api.ReceiptImageReader
import com.dps.setry.core.network.api.NetworkStatus
import com.dps.setry.core.speech.api.SpeechTranscriber
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.expenseinput.api.AiExpenseInterpreter
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.data.receipt.api.ReceiptRepository
import com.dps.setry.data.account.api.PendingAuthActionRepository
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import com.dps.setry.feature.expenseflow.impl.pro.ProGate
import com.dps.setry.feature.subscription.api.ProDestination
import com.dps.setry.feature.subscription.api.ProReason
import kotlinx.coroutines.launch
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.domain.account.api.RequireAuthenticationUseCase
import com.dps.setry.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.setry.feature.account.api.AccountDestination
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.domain.expense.api.AllocateFeesUseCase
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.CalculateExpenseSummaryUseCase
import com.dps.setry.domain.expense.api.ValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.expense.api.ValidateItemAssignmentsUseCase
import com.dps.setry.domain.expenseinput.api.PrepareAiExpenseUseCase
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.receipt.api.NormalizeReceiptUseCase
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import com.dps.setry.domain.sharing.api.GenerateGuestPasscodeUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.feature.expenseflow.api.AiExtractedDetailsDestination
import com.dps.setry.feature.expenseflow.api.DescribeExpenseDestination
import com.dps.setry.feature.expenseflow.api.ExpenseSavedDestination
import com.dps.setry.feature.expenseflow.api.ManualEntryDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.feature.expenseflow.api.ReceiptReviewDestination
import com.dps.setry.feature.expenseflow.api.ReceiptScanDestination
import com.dps.setry.feature.expenseflow.api.SplitDestination
import com.dps.setry.feature.expenseflow.impl.amount.AmountRoute
import com.dps.setry.feature.expenseflow.impl.aidetails.AiExtractedDetailsRoute
import com.dps.setry.feature.expenseflow.impl.expensesaved.ExpenseSavedRoute
import com.dps.setry.feature.expenseflow.impl.manualentry.ManualReceiptEntryRoute
import com.dps.setry.feature.expenseflow.impl.newexpense.NewExpenseRoute
import com.dps.setry.feature.expenseflow.impl.receiptscan.ReceiptScanRoute
import com.dps.setry.feature.expenseflow.impl.receiptreview.ReceiptReviewRoute
import com.dps.setry.feature.expenseflow.impl.split.SplitDependencies
import com.dps.setry.feature.expenseflow.impl.split.SplitRoute
import com.dps.setry.core.navigation.api.TopLevelDestination
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.feature.expenseflow.impl.group.ExpenseGroupSelection
import com.dps.setry.feature.groups.api.GroupDestination
import java.util.Locale
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(ActivityRetainedComponent::class)
object ExpenseFlowNavigationModule {
    @Provides
    @IntoSet
    fun provideExpenseFlowEntryProviderInstaller(
        navigator: SetryNavigator,
        draftRepository: ExpenseDraftRepository,
        expenseRepository: ExpenseRepository,
        receiptRepository: ReceiptRepository,
        receiptImageReader: ReceiptImageReader,
        receiptCaptureTargetFactory: ReceiptCaptureTargetFactory,
        savedParticipantRepository: SavedParticipantRepository,
        aiExpenseInterpreter: AiExpenseInterpreter,
        aiExpenseSessionRepository: AiExpenseSessionRepository,
        aiExpensePreferencesRepository: AiExpensePreferencesRepository,
        prepareAiExpense: PrepareAiExpenseUseCase,
        speechTranscriber: SpeechTranscriber,
        networkStatus: NetworkStatus,
        allocateFees: AllocateFeesUseCase,
        calculateSummary: CalculateExpenseSummaryUseCase,
        validateExpenseBeforeSave: ValidateExpenseBeforeSaveUseCase,
        validateItemAssignments: ValidateItemAssignmentsUseCase,
        validateParticipants: ValidateParticipantsUseCase,
        normalizeReceipt: NormalizeReceiptUseCase,
        validateReceipt: ValidateReceiptUseCase,
        generateGuestPasscode: GenerateGuestPasscodeUseCase,
        requireAuthentication: RequireAuthenticationUseCase,
        pendingActions: PendingAuthActionRepository,
        resumePendingAction: ResumePendingAuthActionUseCase,
        accountRepository: AccountRepository,
        profileRepository: ProfileRepository,
        observeFriends: ObserveFriendsUseCase,
        refreshFriends: RefreshFriendsUseCase,
        searchUserByUsername: SearchUserByUsernameUseCase,
        selectFriendForExpense: SelectFriendForExpenseUseCase,
        sendFriendRequest: SendFriendRequestUseCase,
        socialAnalytics: SocialAnalytics,
        convertLinkedParticipantsToGuests: ConvertLinkedParticipantsToGuestsUseCase,
        pendingExpenseFriend: PendingExpenseFriendSelection,
        buildSplit: BuildExpenseSplitUseCase,
        groupRepository: GroupRepository,
        groupRules: GroupRules,
        entitlements: EntitlementRepository,
        resolveFeatureAccess: ResolveFeatureAccessUseCase,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        val proGate = ProGate(accountRepository, entitlements, resolveFeatureAccess)
        // The confirmation is a secondary Add destination. Replacing the entire stack made it
        // look like a top-level root, which exposed the app bottom bar and gave it root Back.
        val groupSelection = ExpenseGroupSelection(accountRepository, groupRepository, groupRules) {
            resolveDisplayCurrency(aiExpensePreferencesRepository.getDefaultCurrency(), Locale.getDefault())
        }
        val openSaved: (String, String, String?) -> Unit = { shareUrl, guestPasscode, groupId ->
            navigator.resetExpenseFlow(NewExpenseDestination.fresh())
            navigator.navigate(ExpenseSavedDestination(shareUrl = shareUrl, guestPasscode = guestPasscode, groupId = groupId))
        }
        // "Back to the group": close the flow and show the group, opening it if the flow was
        // started elsewhere (Home, say).
        val backToGroup: (String) -> Unit = { groupId ->
            navigator.dismissExpenseFlow()
            val destination = GroupDestination(groupId)
            if (navigator.currentDestination != destination) {
                navigator.selectTopLevel(TopLevelDestination.GROUPS)
                if (navigator.currentDestination != destination) navigator.navigate(destination)
            }
        }
        val splitDependencies = SplitDependencies(
            draftRepository = draftRepository,
            expenseRepository = expenseRepository,
            savedParticipantRepository = savedParticipantRepository,
            aiSessionRepository = aiExpenseSessionRepository,
            accountRepository = accountRepository,
            buildSplit = buildSplit,
            validateExpenseBeforeSave = validateExpenseBeforeSave,
            validateParticipants = validateParticipants,
            generateGuestPasscode = generateGuestPasscode,
            observeFriends = observeFriends,
            refreshFriends = refreshFriends,
            searchUserByUsername = searchUserByUsername,
            selectFriendForExpense = selectFriendForExpense,
            sendFriendRequest = sendFriendRequest,
            socialAnalytics = socialAnalytics,
            convertLinkedParticipantsToGuests = convertLinkedParticipantsToGuests,
            pendingExpenseFriend = pendingExpenseFriend,
            groupSelection = groupSelection,
        )
        with(scope) {
            entry<SplitDestination> {
                SplitRoute(
                    dependencies = splitDependencies,
                    onBack = { navigator.navigateBack() },
                    onSaved = openSaved,
                )
            }
            entry<NewExpenseDestination> { destination ->
                androidx.compose.runtime.LaunchedEffect(destination.instanceId) {
                    destination.preselectedFriendId?.let { pendingExpenseFriend.select(UserId(it)) }
                        ?: pendingExpenseFriend.clear()
                    groupSelection.start(
                        instanceId = destination.instanceId,
                        explicitGroupId = destination.groupId,
                        forFriend = destination.preselectedFriendId != null,
                    )
                }
                AmountRoute(
                    draftRepository = draftRepository,
                    validateReceipt = validateReceipt,
                    preferencesRepository = aiExpensePreferencesRepository,
                    requireAuthentication = requireAuthentication,
                    onAuthenticationRequired = { navigator.navigate(ContextualGoogleSignInDestination(it)) },
                    onScanReceipt = { navigator.navigate(ReceiptScanDestination) },
                    onDescribe = { navigator.navigate(DescribeExpenseDestination) },
                    onContinue = { navigator.navigate(SplitDestination) },
                    groupSelection = groupSelection,
                    proGate = proGate,
                    onOpenPro = { reason -> navigator.navigate(ProDestination(reason)) },
                )
            }
            entry<DescribeExpenseDestination> {
                val describeScope = androidx.compose.runtime.rememberCoroutineScope()
                NewExpenseRoute(
                    interpreter = aiExpenseInterpreter,
                    sessionRepository = aiExpenseSessionRepository,
                    preferencesRepository = aiExpensePreferencesRepository,
                    savedParticipantRepository = savedParticipantRepository,
                    draftRepository = draftRepository,
                    prepareAiExpense = prepareAiExpense,
                    speechTranscriber = speechTranscriber,
                    networkStatus = networkStatus,
                    requireAuthentication = requireAuthentication,
                    pendingActions = pendingActions,
                    profileRepository = profileRepository,
                    resumePendingAction = resumePendingAction,
                    onAuthenticationRequired = {
                        navigator.navigate(ContextualGoogleSignInDestination(it))
                    },
                    onProfile = { navigator.navigate(AccountDestination) },
                    onScanReceipt = {
                        describeScope.launch {
                            if (proGate.check(PaidFeature.ReceiptScan) is FeatureAccess.NeedsPro) {
                                navigator.navigate(ProDestination(ProReason.ReceiptScan))
                            } else {
                                navigator.navigate(ReceiptScanDestination)
                            }
                        }
                    },
                    onEnterManually = { navigator.navigate(ManualEntryDestination) },
                    onReviewExpense = { navigator.navigate(SplitDestination) },
                    onReviewAllDetails = { navigator.navigate(AiExtractedDetailsDestination()) },
                    onClose = { navigator.navigateBack() },
                )
            }
            entry<AiExtractedDetailsDestination> { destination ->
                AiExtractedDetailsRoute(
                    sessionRepository = aiExpenseSessionRepository,
                    preferencesRepository = aiExpensePreferencesRepository,
                    savedParticipantRepository = savedParticipantRepository,
                    draftRepository = draftRepository,
                    prepareAiExpense = prepareAiExpense,
                    fromReview = destination.fromReview,
                    onBack = { navigator.navigateBack() },
                    onReady = {
                        navigator.navigateBack()
                        if (!destination.fromReview) navigator.navigate(SplitDestination)
                    },
                )
            }
            entry<ReceiptScanDestination> {
                ReceiptScanRoute(
                    draftRepository = draftRepository,
                    receiptRepository = receiptRepository,
                    receiptImageReader = receiptImageReader,
                    receiptCaptureTargetFactory = receiptCaptureTargetFactory,
                    normalizeReceipt = normalizeReceipt,
                    validateReceipt = validateReceipt,
                    onBack = navigator::navigateBack,
                    onManualEntry = { navigator.navigate(ManualEntryDestination) },
                    onContinue = { navigator.navigate(ReceiptReviewDestination) },
                    onProRequired = { navigator.navigate(ProDestination(ProReason.ReceiptScan)) },
                )
            }
            entry<ManualEntryDestination> {
                ManualReceiptEntryRoute(
                    draftRepository = draftRepository,
                    validateReceipt = validateReceipt,
                    onBack = navigator::navigateBack,
                    onContinue = { navigator.navigate(SplitDestination) },
                )
            }
            entry<ReceiptReviewDestination> {
                ReceiptReviewRoute(
                    draftRepository = draftRepository,
                    normalizeReceipt = normalizeReceipt,
                    validateReceipt = validateReceipt,
                    onBack = navigator::navigateBack,
                    onContinue = { navigator.navigate(SplitDestination) },
                )
            }
            entry<ExpenseSavedDestination> { destination ->
                ExpenseSavedRoute(
                    shareUrl = destination.shareUrl,
                    guestPasscode = destination.guestPasscode,
                    draftRepository = draftRepository,
                    aiSessionRepository = aiExpenseSessionRepository,
                    onAddAnother = { navigator.replaceAll(NewExpenseDestination.fresh()) },
                    onBackToGroup = destination.groupId?.let { id -> { backToGroup(id) } },
                )
            }
        }
    }
}
