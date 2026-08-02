package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun SetryTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingContent: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        isError = isError,
        singleLine = singleLine,
        label = { Text(text = label) },
        placeholder = placeholder?.let { { Text(text = it) } },
        supportingText = supportingText?.let { { Text(text = it) } },
        leadingIcon = leadingContent,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = SetryTheme.shapes.input,
        textStyle = SetryTheme.typography.body,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = SetryTheme.colors.textPrimary,
            unfocusedTextColor = SetryTheme.colors.textPrimary,
            disabledTextColor = SetryTheme.colors.textTertiary,
            focusedContainerColor = SetryTheme.colors.surfaceElevated,
            unfocusedContainerColor = SetryTheme.colors.surfaceElevated,
            disabledContainerColor = SetryTheme.colors.surface,
            errorContainerColor = SetryTheme.colors.surfaceElevated,
            focusedBorderColor = SetryTheme.colors.primary,
            unfocusedBorderColor = SetryTheme.colors.border,
            disabledBorderColor = SetryTheme.colors.divider,
            errorBorderColor = SetryTheme.colors.error,
            focusedLabelColor = SetryTheme.colors.textSecondary,
            unfocusedLabelColor = SetryTheme.colors.textSecondary,
            errorLabelColor = SetryTheme.colors.error,
            focusedPlaceholderColor = SetryTheme.colors.textTertiary,
            unfocusedPlaceholderColor = SetryTheme.colors.textTertiary,
            focusedSupportingTextColor = SetryTheme.colors.textSecondary,
            unfocusedSupportingTextColor = SetryTheme.colors.textSecondary,
            errorSupportingTextColor = SetryTheme.colors.error,
        ),
    )
}

@Composable
fun SetryMoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    currencySymbol: String = "$",
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    SetryTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        enabled = enabled,
        isError = isError,
        supportingText = supportingText,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        leadingContent = {
            Text(
                text = currencySymbol,
                style = SetryTheme.typography.body,
                color = SetryTheme.colors.textSecondary,
            )
        },
    )
}
