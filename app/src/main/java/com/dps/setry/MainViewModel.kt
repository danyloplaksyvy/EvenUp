package com.dps.setry

import androidx.lifecycle.ViewModel
import com.dps.setry.domain.sharing.api.GetStartupMessageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    getStartupMessage: GetStartupMessageUseCase
) : ViewModel() {
    val startupMessage: String = getStartupMessage()
}
