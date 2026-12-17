package com.dps.setry.domain.receipt.api

interface NormalizeReceiptUseCase {
    fun normalize(receipt: Receipt): Receipt
}
