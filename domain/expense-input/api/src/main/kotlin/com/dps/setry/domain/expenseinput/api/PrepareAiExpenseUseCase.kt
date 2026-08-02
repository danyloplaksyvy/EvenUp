package com.dps.setry.domain.expenseinput.api

interface PrepareAiExpenseUseCase {
    fun prepare(command: PrepareAiExpenseCommand): PrepareAiExpenseResult
}
