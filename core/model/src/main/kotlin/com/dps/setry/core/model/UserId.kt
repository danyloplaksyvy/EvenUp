package com.dps.setry.core.model

@JvmInline
value class UserId(val value: String) {
    init {
        require(value.isNotBlank()) { "User ID must not be blank." }
    }
}
