package com.dps.setry.domain.sharing.impl

import com.dps.setry.domain.sharing.api.GetStartupMessageUseCase

class DefaultGetStartupMessageUseCase : GetStartupMessageUseCase {
    override fun invoke(): String = "Split Pay"
}
