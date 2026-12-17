package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable

@Preview(showBackground = true)
@Composable
private fun SetryButtonsPreview() {
    SetryTheme {
        Column(
            modifier = Modifier.padding(SetryTheme.spacing.space16),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            SetryPrimaryButton(text = "Continue", onClick = {})
            SetrySecondaryButton(text = "Enter manually", onClick = {})
            SetryTextButton(text = "Skip for now", onClick = {})
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SetryInputsAndStatesPreview() {
    SetryTheme {
        Column(
            modifier = Modifier.padding(SetryTheme.spacing.space16),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            SetryTextField(value = "Cafe Luna", onValueChange = {}, label = "Merchant")
            SetryMoneyField(value = "42.18", onValueChange = {}, label = "Total")
            SetryValidationMessage(message = "Assign every item before continuing.")
            SetryCard {
                Row(horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
                    SetryParticipantChip(name = "Ari", selected = true)
                    SetryParticipantChip(name = "Sam", colorIndex = 1, selected = true)
                    SetryParticipantChip(name = "Max", colorIndex = 2)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SetryReceiptAndSettlementPreview() {
    SetryTheme {
        Column(
            modifier = Modifier.padding(SetryTheme.spacing.space16),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            SetryReceiptItemsCard(
                title = "Bella Roma",
                subtitle = "Tue, May 14",
                items = listOf(
                    {
                        SetryReceiptItemRow(
                            itemName = "Margherita Pizza",
                            quantityLabel = "1x",
                            unitPriceLabel = "EUR 14.00 each",
                            totalLabel = "EUR 14.00",
                            state = SetryReceiptItemState.Assigned,
                            assignees = listOf(SetryReceiptAssignee(name = "You")),
                        )
                    },
                    {
                        SetryReceiptItemRow(
                            itemName = "Truffle Pasta",
                            quantityLabel = "2x",
                            unitPriceLabel = "EUR 22.00 each",
                            totalLabel = "EUR 44.00",
                            state = SetryReceiptItemState.Shared,
                            assignees = listOf(
                                SetryReceiptAssignee(name = "Anna", colorIndex = 1, detail = "Anna"),
                                SetryReceiptAssignee(name = "Ben", colorIndex = 2, detail = "Ben"),
                            ),
                        )
                    },
                    {
                        SetryReceiptItemRow(
                            itemName = "Tiramisu",
                            totalLabel = "EUR 9.50",
                            state = SetryReceiptItemState.Unassigned,
                        )
                    },
                ),
            )
            SetrySummaryCard(
                title = "Bella Roma",
                subtitle = "Total",
                totalLabel = "EUR 112.50",
                payerLabel = "Paid by",
                payerName = "You",
            ) {
                SetrySettlementRow(
                    participantName = "Anna",
                    relationLabel = "owes you",
                    amountLabel = "EUR 31.90",
                    colorIndex = 1,
                )
            }
            SetryExpandableDetailsCard(
                title = "Calculation details",
                leadingLabel = "Tax + tip",
                expanded = true,
                onExpandedChange = {},
            ) {
                SetrySettlementRow(
                    participantName = "Anna",
                    relationLabel = "total share",
                    amountLabel = "EUR 31.90",
                    colorIndex = 1,
                )
            }
        }
    }
}
