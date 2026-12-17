package com.dps.setry.di

import com.dps.setry.BuildConfig
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import android.content.Context
import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.data.social.api.FriendInviteInstallReferrer
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.data.social.api.BlockedUsersRepository
import com.dps.setry.data.social.api.FriendInvitesRepository
import com.dps.setry.data.social.api.FriendRequestsRepository
import com.dps.setry.data.social.api.FriendsRepository
import com.dps.setry.data.social.api.UserDiscoveryRepository
import com.dps.setry.data.social.api.PublicSocialAvatarRepository
import com.dps.setry.data.social.impl.RoomSocialStore
import com.dps.setry.data.social.impl.WorkerSocialRepository
import com.dps.setry.data.social.impl.DataStorePendingFriendInviteRepository
import com.dps.setry.data.social.impl.FirebaseSocialAnalytics
import com.dps.setry.data.social.impl.PlayFriendInviteInstallReferrer
import com.dps.setry.data.social.impl.InMemoryPendingExpenseFriendSelection
import com.dps.setry.domain.social.api.AcceptFriendInviteUseCase
import com.dps.setry.domain.social.api.AcceptFriendRequestUseCase
import com.dps.setry.domain.social.api.BlockUserUseCase
import com.dps.setry.domain.social.api.CancelFriendRequestUseCase
import com.dps.setry.domain.social.api.CreateFriendInviteUseCase
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.DeclineFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendRequestUseCase
import com.dps.setry.domain.social.api.ObserveBlockedUsersUseCase
import com.dps.setry.domain.social.api.ObserveFriendRequestsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.RemoveFriendUseCase
import com.dps.setry.domain.social.api.ResolveFriendInviteUseCase
import com.dps.setry.domain.social.api.SearchFriendsLocallyUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SelectFriendForExpenseUseCase
import com.dps.setry.domain.social.api.LoadNextFriendsUseCase
import com.dps.setry.domain.social.api.LoadNextFriendRequestsUseCase
import com.dps.setry.domain.social.api.LoadNextBlockedUsersUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.UnblockUserUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import dagger.hilt.android.qualifiers.ApplicationContext
import com.dps.setry.domain.social.impl.DefaultAcceptFriendInviteUseCase
import com.dps.setry.domain.social.impl.DefaultAcceptFriendRequestUseCase
import com.dps.setry.domain.social.impl.DefaultBlockUserUseCase
import com.dps.setry.domain.social.impl.DefaultCancelFriendRequestUseCase
import com.dps.setry.domain.social.impl.DefaultCreateFriendInviteUseCase
import com.dps.setry.domain.social.impl.DefaultConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.impl.DefaultDeclineFriendInviteUseCase
import com.dps.setry.domain.social.impl.DefaultDeclineFriendRequestUseCase
import com.dps.setry.domain.social.impl.DefaultObserveBlockedUsersUseCase
import com.dps.setry.domain.social.impl.DefaultObserveFriendRequestsUseCase
import com.dps.setry.domain.social.impl.DefaultObserveFriendsUseCase
import com.dps.setry.domain.social.impl.DefaultRefreshFriendsUseCase
import com.dps.setry.domain.social.impl.DefaultRemoveFriendUseCase
import com.dps.setry.domain.social.impl.DefaultResolveFriendInviteUseCase
import com.dps.setry.domain.social.impl.DefaultSearchFriendsLocallyUseCase
import com.dps.setry.domain.social.impl.DefaultSearchUserByUsernameUseCase
import com.dps.setry.domain.social.impl.DefaultSelectFriendForExpenseUseCase
import com.dps.setry.domain.social.impl.DefaultLoadNextFriendsUseCase
import com.dps.setry.domain.social.impl.DefaultLoadNextFriendRequestsUseCase
import com.dps.setry.domain.social.impl.DefaultLoadNextBlockedUsersUseCase
import com.dps.setry.domain.social.impl.DefaultSendFriendRequestUseCase
import com.dps.setry.domain.social.impl.DefaultUnblockUserUseCase
import com.dps.setry.core.model.PickedCharacterDirectory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SocialModule {
    @Provides
    @Singleton
    fun providePendingExpenseFriendSelection(): PendingExpenseFriendSelection =
        InMemoryPendingExpenseFriendSelection()

    @Provides
    @Singleton
    fun providePendingFriendInviteRepository(
        store: StringDataStore,
    ): PendingFriendInviteRepository = DataStorePendingFriendInviteRepository(store)

    @Provides
    @Singleton
    fun provideFriendInviteInstallReferrer(
        @ApplicationContext context: Context,
        pending: PendingFriendInviteRepository,
    ): FriendInviteInstallReferrer = PlayFriendInviteInstallReferrer(context, pending)

    @Provides
    @Singleton
    fun provideSocialAnalytics(
        @ApplicationContext context: Context,
    ): SocialAnalytics = FirebaseSocialAnalytics.create(context)

    @Provides
    @Singleton
    fun provideWorkerSocialRepository(
        client: AuthenticatedWorkerApiClient,
        store: RoomSocialStore,
        characters: PickedCharacterDirectory,
    ): WorkerSocialRepository = WorkerSocialRepository(
        client = client,
        store = store,
        enabled = BuildConfig.FRIENDS_ENABLED,
        characters = characters,
    )

    @Provides fun provideFriendsRepository(value: WorkerSocialRepository): FriendsRepository = value
    @Provides fun provideFriendRequestsRepository(value: WorkerSocialRepository): FriendRequestsRepository = value
    @Provides fun provideUserDiscoveryRepository(value: WorkerSocialRepository): UserDiscoveryRepository = value
    @Provides fun providePublicSocialAvatarRepository(value: WorkerSocialRepository): PublicSocialAvatarRepository = value
    @Provides fun provideFriendInvitesRepository(value: WorkerSocialRepository): FriendInvitesRepository = value
    @Provides fun provideBlockedUsersRepository(value: WorkerSocialRepository): BlockedUsersRepository = value

    @Provides fun provideObserveFriends(value: DefaultObserveFriendsUseCase): ObserveFriendsUseCase = value
    @Provides fun provideSearchFriendsLocally(value: DefaultSearchFriendsLocallyUseCase): SearchFriendsLocallyUseCase = value
    @Provides fun provideSearchUserByUsername(value: DefaultSearchUserByUsernameUseCase): SearchUserByUsernameUseCase = value
    @Provides fun provideObserveFriendRequests(value: DefaultObserveFriendRequestsUseCase): ObserveFriendRequestsUseCase = value
    @Provides fun provideSendFriendRequest(value: DefaultSendFriendRequestUseCase): SendFriendRequestUseCase = value
    @Provides fun provideAcceptFriendRequest(value: DefaultAcceptFriendRequestUseCase): AcceptFriendRequestUseCase = value
    @Provides fun provideDeclineFriendRequest(value: DefaultDeclineFriendRequestUseCase): DeclineFriendRequestUseCase = value
    @Provides fun provideCancelFriendRequest(value: DefaultCancelFriendRequestUseCase): CancelFriendRequestUseCase = value
    @Provides fun provideRemoveFriend(value: DefaultRemoveFriendUseCase): RemoveFriendUseCase = value
    @Provides fun provideObserveBlockedUsers(value: DefaultObserveBlockedUsersUseCase): ObserveBlockedUsersUseCase = value
    @Provides fun provideBlockUser(value: DefaultBlockUserUseCase): BlockUserUseCase = value
    @Provides fun provideUnblockUser(value: DefaultUnblockUserUseCase): UnblockUserUseCase = value
    @Provides fun provideCreateFriendInvite(value: DefaultCreateFriendInviteUseCase): CreateFriendInviteUseCase = value
    @Provides fun provideResolveFriendInvite(value: DefaultResolveFriendInviteUseCase): ResolveFriendInviteUseCase = value
    @Provides fun provideAcceptFriendInvite(value: DefaultAcceptFriendInviteUseCase): AcceptFriendInviteUseCase = value
    @Provides fun provideDeclineFriendInvite(value: DefaultDeclineFriendInviteUseCase): DeclineFriendInviteUseCase = value
    @Provides fun provideRefreshFriends(value: DefaultRefreshFriendsUseCase): RefreshFriendsUseCase = value
    @Provides fun provideLoadNextFriends(value: DefaultLoadNextFriendsUseCase): LoadNextFriendsUseCase = value
    @Provides fun provideLoadNextRequests(value: DefaultLoadNextFriendRequestsUseCase): LoadNextFriendRequestsUseCase = value
    @Provides fun provideLoadNextBlocked(value: DefaultLoadNextBlockedUsersUseCase): LoadNextBlockedUsersUseCase = value
    @Provides fun provideSelectFriendForExpense(value: DefaultSelectFriendForExpenseUseCase): SelectFriendForExpenseUseCase = value
    @Provides
    fun provideConvertLinkedParticipantsToGuests(
        value: DefaultConvertLinkedParticipantsToGuestsUseCase,
    ): ConvertLinkedParticipantsToGuestsUseCase = value
}
