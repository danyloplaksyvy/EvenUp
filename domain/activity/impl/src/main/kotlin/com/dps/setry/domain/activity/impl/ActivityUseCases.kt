package com.dps.setry.domain.activity.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.data.activity.api.ActivityRepository
import javax.inject.Inject

class RefreshActivityUseCase @Inject constructor(private val repository: ActivityRepository) {
    suspend operator fun invoke(owner: UserId) = repository.refresh(owner)
}

class LoadNextActivityPageUseCase @Inject constructor(private val repository: ActivityRepository) {
    suspend operator fun invoke(owner: UserId) = repository.loadNextPage(owner)
}

class MarkActivitySeenUseCase @Inject constructor(private val repository: ActivityRepository) {
    suspend operator fun invoke(owner: UserId) = repository.markSeen(owner)
}
