package com.dps.setry.di

import android.content.Context
import android.content.ContentResolver
import com.dps.setry.BuildConfig
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.core.DataStore
import com.dps.setry.core.camera.api.ReceiptCaptureTargetFactory
import com.dps.setry.core.camera.api.ReceiptImageReader
import com.dps.setry.core.camera.impl.DefaultReceiptCaptureTargetFactory
import com.dps.setry.core.camera.impl.DefaultReceiptImageReader
import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.core.datastore.impl.PreferencesStringDataStore
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.expense.impl.DataStoreExpenseDraftRepository
import com.dps.setry.data.expense.impl.WorkerExpenseRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.data.participant.impl.DataStoreSavedParticipantRepository
import com.dps.setry.data.receipt.api.ReceiptRepository
import com.dps.setry.data.receipt.impl.WorkerReceiptRepository
import com.dps.setry.data.sharing.api.ShareLinkResponseMapper
import com.dps.setry.data.sharing.impl.DefaultShareLinkResponseMapper
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.NetworkStatus
import com.dps.setry.core.network.api.WorkerApiConfig
import com.dps.setry.core.network.impl.DefaultWorkerApiClient
import com.dps.setry.core.network.impl.DefaultNetworkStatus
import com.dps.setry.core.speech.api.SpeechTranscriber
import com.dps.setry.core.speech.impl.DefaultSpeechTranscriber
import com.dps.setry.data.expenseinput.api.AiExpenseInterpreter
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.expenseinput.impl.DataStoreAiExpensePreferencesRepository
import com.dps.setry.data.expenseinput.impl.DataStoreAiExpenseSessionRepository
import com.dps.setry.data.expenseinput.impl.WorkerAiExpenseInterpreter
import com.dps.setry.domain.expenseinput.api.ParticipantNameMatcher
import com.dps.setry.domain.expenseinput.api.PrepareAiExpenseUseCase
import com.dps.setry.domain.expenseinput.impl.DefaultParticipantNameMatcher
import com.dps.setry.domain.expenseinput.impl.DefaultPrepareAiExpenseUseCase
import com.dps.setry.domain.expense.api.AllocateFeesUseCase
import com.dps.setry.domain.expense.api.BuildExpenseSplitUseCase
import com.dps.setry.domain.expense.api.CalculateExpenseSummaryUseCase
import com.dps.setry.domain.expense.api.SplitTotalUseCase
import com.dps.setry.domain.expense.api.ValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.expense.api.ValidateItemAssignmentsUseCase
import com.dps.setry.domain.expense.impl.DefaultAllocateFeesUseCase
import com.dps.setry.domain.expense.impl.DefaultBuildExpenseSplitUseCase
import com.dps.setry.domain.expense.impl.DefaultCalculateExpenseSummaryUseCase
import com.dps.setry.domain.expense.impl.DefaultSplitTotalUseCase
import com.dps.setry.domain.expense.impl.DefaultValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.expense.impl.DefaultValidateItemAssignmentsUseCase
import com.dps.setry.domain.participant.api.ValidateParticipantsUseCase
import com.dps.setry.domain.participant.impl.DefaultValidateParticipantsUseCase
import com.dps.setry.domain.receipt.api.NormalizeReceiptUseCase
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import com.dps.setry.domain.receipt.impl.DefaultNormalizeReceiptUseCase
import com.dps.setry.domain.receipt.impl.DefaultValidateReceiptUseCase
import com.dps.setry.domain.sharing.api.GenerateGuestPasscodeUseCase
import com.dps.setry.domain.sharing.impl.DefaultGenerateGuestPasscodeUseCase
import com.dps.setry.core.datastore.api.AppearanceSettings
import com.dps.setry.core.datastore.impl.PreferencesAppearanceSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.setryPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "setry_preferences",
)

@Module
@InstallIn(SingletonComponent::class)
object ReceiptDraftModule {
    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.setryPreferencesDataStore

    @Provides
    @Singleton
    fun provideStringDataStore(
        preferencesDataStore: DataStore<Preferences>,
    ): StringDataStore = PreferencesStringDataStore(preferencesDataStore)

    /** The theme choice (Phase 7f), next to the other device preferences. */
    @Provides
    @Singleton
    fun provideAppearanceSettings(
        preferencesDataStore: DataStore<Preferences>,
    ): AppearanceSettings = PreferencesAppearanceSettings(preferencesDataStore)

    @Provides
    @Singleton
    fun provideExpenseDraftRepository(
        stringDataStore: StringDataStore,
    ): ExpenseDraftRepository = DataStoreExpenseDraftRepository(stringDataStore)

    @Provides
    @Singleton
    fun provideWorkerApiConfig(): WorkerApiConfig = WorkerApiConfig(BuildConfig.WORKER_BASE_URL)

    @Provides
    @Singleton
    fun provideWorkerApiClient(
        config: WorkerApiConfig,
    ): WorkerApiClient = DefaultWorkerApiClient(config)

    @Provides
    @Singleton
    fun provideNetworkStatus(
        @ApplicationContext context: Context,
    ): NetworkStatus = DefaultNetworkStatus(context)

    @Provides
    @Singleton
    fun provideSpeechTranscriber(
        @ApplicationContext context: Context,
    ): SpeechTranscriber = DefaultSpeechTranscriber(context)

    @Provides
    @Singleton
    fun provideAiExpenseSessionRepository(
        stringDataStore: StringDataStore,
    ): AiExpenseSessionRepository = DataStoreAiExpenseSessionRepository(stringDataStore)

    @Provides
    @Singleton
    fun provideAiExpensePreferencesRepository(
        stringDataStore: StringDataStore,
    ): AiExpensePreferencesRepository = DataStoreAiExpensePreferencesRepository(stringDataStore)

    @Provides
    @Singleton
    fun provideAiExpenseInterpreter(
        @ProtectedWorkerClient
        workerApiClient: WorkerApiClient,
    ): AiExpenseInterpreter = WorkerAiExpenseInterpreter(workerApiClient)

    @Provides
    fun provideParticipantNameMatcher(): ParticipantNameMatcher = DefaultParticipantNameMatcher()

    @Provides
    fun providePrepareAiExpenseUseCase(
        allocateFees: AllocateFeesUseCase,
        participantNameMatcher: ParticipantNameMatcher,
    ): PrepareAiExpenseUseCase = DefaultPrepareAiExpenseUseCase(allocateFees, participantNameMatcher)

    @Provides
    @Singleton
    fun provideContentResolver(
        @ApplicationContext context: Context,
    ): ContentResolver = context.contentResolver

    @Provides
    @Singleton
    fun provideReceiptImageReader(
        contentResolver: ContentResolver,
    ): ReceiptImageReader = DefaultReceiptImageReader(contentResolver)

    @Provides
    @Singleton
    fun provideReceiptCaptureTargetFactory(
        @ApplicationContext context: Context,
    ): ReceiptCaptureTargetFactory = DefaultReceiptCaptureTargetFactory(context)

    @Provides
    @Singleton
    fun provideReceiptRepository(
        @ProtectedWorkerClient
        workerApiClient: WorkerApiClient,
    ): ReceiptRepository = WorkerReceiptRepository(workerApiClient)

    @Provides
    fun provideShareLinkResponseMapper(): ShareLinkResponseMapper = DefaultShareLinkResponseMapper()

    @Provides
    @Singleton
    fun provideExpenseRepository(
        workerApiClient: WorkerApiClient,
        shareLinkResponseMapper: ShareLinkResponseMapper,
        draftRepository: ExpenseDraftRepository,
        aiSessionRepository: AiExpenseSessionRepository,
        authenticatedWorkerApiClient: AuthenticatedWorkerApiClient,
    ): ExpenseRepository = WorkerExpenseRepository(
        workerApiClient = workerApiClient,
        shareLinkResponseMapper = shareLinkResponseMapper,
        draftRepository = draftRepository,
        aiSessionRepository = aiSessionRepository,
        authenticatedWorkerApiClient = authenticatedWorkerApiClient,
        v2Enabled = BuildConfig.V2_EXPENSES_ENABLED,
    )

    @Provides
    @Singleton
    fun provideSavedParticipantRepository(
        stringDataStore: StringDataStore,
    ): SavedParticipantRepository = DataStoreSavedParticipantRepository(stringDataStore)

    @Provides
    fun provideValidateParticipantsUseCase(): ValidateParticipantsUseCase = DefaultValidateParticipantsUseCase()

    @Provides
    fun provideValidateItemAssignmentsUseCase(): ValidateItemAssignmentsUseCase = DefaultValidateItemAssignmentsUseCase()

    @Provides
    fun provideSplitTotalUseCase(): SplitTotalUseCase = DefaultSplitTotalUseCase()

    @Provides
    fun provideBuildExpenseSplitUseCase(
        splitTotal: SplitTotalUseCase,
        allocateFees: AllocateFeesUseCase,
    ): BuildExpenseSplitUseCase = DefaultBuildExpenseSplitUseCase(splitTotal, allocateFees)

    @Provides
    fun provideAllocateFeesUseCase(): AllocateFeesUseCase = DefaultAllocateFeesUseCase()

    @Provides
    fun provideCalculateExpenseSummaryUseCase(): CalculateExpenseSummaryUseCase = DefaultCalculateExpenseSummaryUseCase()

    @Provides
    fun provideValidateExpenseBeforeSaveUseCase(
        validateReceipt: ValidateReceiptUseCase,
        validateParticipants: ValidateParticipantsUseCase,
    ): ValidateExpenseBeforeSaveUseCase = DefaultValidateExpenseBeforeSaveUseCase(
        validateReceipt = validateReceipt,
        validateParticipants = validateParticipants,
        validateItemAssignments = DefaultValidateItemAssignmentsUseCase(),
        allocateFees = DefaultAllocateFeesUseCase(),
        calculateSummary = DefaultCalculateExpenseSummaryUseCase(),
    )

    @Provides
    fun provideValidateReceiptUseCase(): ValidateReceiptUseCase = DefaultValidateReceiptUseCase()

    @Provides
    fun provideNormalizeReceiptUseCase(): NormalizeReceiptUseCase = DefaultNormalizeReceiptUseCase()

    @Provides
    fun provideGenerateGuestPasscodeUseCase(): GenerateGuestPasscodeUseCase = DefaultGenerateGuestPasscodeUseCase()
}
