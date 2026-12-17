package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * Developer gallery of the v2 design system, for previews and the debug gallery screen.
 * Copy here is sample text, not product copy; never show this screen in release builds.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetryDesignSystemGallery(modifier: Modifier = Modifier) {
    val c = SetryTheme.colors
    var segment by remember { mutableIntStateOf(3) }
    var chip by remember { mutableIntStateOf(0) }
    var checked by remember { mutableStateOf(true) }
    var switch by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var plan by remember { mutableIntStateOf(1) }
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bgCanvas),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SetryNavBar(title = "Split $84.00", navigationContentDescription = "Back", onNavigate = {}, action = {
                SetryIconButton(SetryIcon.More, contentDescription = "More", onClick = {})
            })
            SetryLogoImage(SetryLogo.InlineGreen, contentDescription = "Split Pay", modifier = Modifier.height(32.dp))
            Text("Overall you get back", style = SetryTheme.typography.bodyLStrong, color = c.textPrimary)
            Text("$74.50", style = SetryTheme.typography.displayAmount, color = c.textPrimary)

            SetrySectionHeader("Buttons")
            SetryButton("Save expense", onClick = {}, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryButton("Secondary", onClick = {}, style = SetryButtonStyle.Secondary, size = SetryButtonSize.M)
                SetryButton("Inverse", onClick = {}, style = SetryButtonStyle.Inverse, size = SetryButtonSize.M)
                SetryButton("Text", onClick = {}, style = SetryButtonStyle.Text, size = SetryButtonSize.M)
                SetryButton("Disabled", onClick = {}, size = SetryButtonSize.M, enabled = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SetryIconButtonStyle.entries.forEach { SetryIconButton(SetryIcon.Bell, "Bell", onClick = {}, style = it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SetryCheckbox(checked, onCheckedChange = { checked = it })
                SetryRadio(selected = checked, onClick = { checked = !checked })
                SetrySwitch(switch, onCheckedChange = { switch = it })
            }

            SetrySectionHeader("Chips, segments, status")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("All", "Owe you", "You owe", "Settled").forEachIndexed { i, label ->
                    SetryChip(label, selected = chip == i, onClick = { chip = i })
                }
            }
            SetrySegmentedControl(listOf("Equally", "Amount", "Percent", "Items"), segment, { segment = it })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryActionChip("Scan receipt", onClick = {}, leadingIcon = SetryIcon.Scan)
                SetryActionChip("Today", onClick = {}, leadingIcon = SetryIcon.Calendar)
                SetryActionChip("USD", onClick = {}, trailingIcon = SetryIcon.ChevronDown)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryStatusPill("Owes you", SetryStatus.Owed)
                SetryStatusPill("You owe", SetryStatus.Owe)
                SetryStatusPill("Settled", SetryStatus.Settled)
                SetryStatusPill("PRO", SetryStatus.Pro)
                SetryStatusPill("Overdue", SetryStatus.Danger)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryCategory.entries.forEach { SetryCategoryTile(it) }
            }

            SetrySectionHeader("Fields")
            SetryAmountDisplay("$84.00")
            SetryIconField("", {}, icon = SetryIcon.Receipt, placeholder = "What was it for?", accessibilityLabel = "Expense name")
            SetryInput(input, { input = it }, label = "Name", placeholder = "Dinner at Bistro Paul", helper = "Shown to everyone in the split")
            SetryInput("12,4", {}, label = "Amount", error = "Use a dot for cents, like 12.40")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryCodeCell("4")
                SetryCodeCell("8")
                SetryCodeCell("", focused = true)
                SetryCodeCell("2", error = true)
            }
            SetrySearchField(value = "", onValueChange = {}, placeholder = "Search friends", clearContentDescription = "Clear")
            SetryKeypad(onKey = {}, backspaceContentDescription = "Delete")

            SetrySectionHeader("Split")
            SetryPayerCard("Paid by", "You", SetryCharacter.Clover, actionLabel = "Change", onAction = {})
            SetryItemAssignRow("Truffle pasta", "$22.00", listOf(SetryCharacter.Clover, SetryCharacter.Nova), "Choose who shares Truffle pasta", onAssign = {})
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SetryShareField("40", {}, accessibilityLabel = "Percent for You", suffix = "%")
                SetryShareField("", {}, accessibilityLabel = "Amount for Ana", prefix = "$")
                SetryPersonTotal(SetryCharacter.Clover, "$31.00", accessibilityLabel = "You, $31.00")
            }

            SetrySectionHeader("Scan")
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(SetryTheme.colors.bgInverse),
                contentAlignment = Alignment.Center,
            ) {
                SetryScanViewfinder(Modifier.size(width = 200.dp, height = 160.dp), showScanLine = true)
                SetryShutterButton(onClick = {}, contentDescription = "Take photo", modifier = Modifier.align(Alignment.BottomCenter))
            }

            SetrySectionHeader("Rows and cards", actionLabel = "See all", onAction = {})
            SetrySurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SetryPersonRow("Jaime Torphy", SetryCharacter.Tri, detail = "Taxi from airport") {
                        SetryAmountTrailing("you owe", "$24.00", SetryMoneyTone.Owe)
                    }
                    SetryPersonRow("Maryann Marquardt", SetryCharacter.Nova, detail = "Dinner") {
                        SetryAmountTrailing("owes you", "$62.00", SetryMoneyTone.Owed)
                    }
                    SetryPersonRow("Adrienne", SetryCharacter.Puff, detail = "Settled last week") {
                        SetryStatusPill("Settled", SetryStatus.Settled)
                    }
                    SetryPersonRow("You", SetryCharacter.Clover) { SetryShareTrailing("$21.00") }
                }
            }
            SetryExpenseRow("Dinner at Bistro Paul", SetryCategory.Food, detail = "Paid by you") {
                SetryAmountTrailing("you lent", "$48.50", SetryMoneyTone.Owed)
            }
            SetryActivityRow("Adrienne added Groceries", SetryCharacter.Puff, detail = "Trip to Paris · 2h", amount = "$48.50", tone = SetryMoneyTone.Owe)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                SetryGroupCard("Trip to Paris", SetryCategory.Trip, listOf(SetryCharacter.Puff, SetryCharacter.Nova, SetryCharacter.Tri), "+$86.50", SetryMoneyTone.Owed)
                SetryGroupCard("Gift for Helen", SetryCategory.Gift, listOf(SetryCharacter.Rosie, SetryCharacter.Puff, SetryCharacter.Boo), "−$12.00", SetryMoneyTone.Owe)
            }
            SetryGroupRow("Trip to Paris", "5 people", SetryCategory.Trip) {
                SetryAmountTrailing("you get back", "$86.50", SetryMoneyTone.Owed)
            }
            SetrySettingRow(SetryIcon.Bell, "Notifications", value = "On", onClick = {})
            SetrySettingRow(SetryIcon.Moon, "Appearance") { SetrySwitch(switch, onCheckedChange = { switch = it }) }
            SetryPlanCard("Yearly", "$1.54 a week", "$80", selected = plan == 1, onClick = { plan = 1 })
            SetryPlanCard("Monthly", "$2.50 a week", "$10", selected = plan == 0, onClick = { plan = 0 })

            SetrySectionHeader("Cast")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                SetryCharacter.entries.forEach { SetryCharacterArt(it, SetryPose.Wave, modifier = Modifier.size(72.dp)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                SetryCharacter.entries.forEach { SetryCharacterAvatar(it, size = 40.dp) }
            }
            SetrySceneImage(SetryScene.DebtFree, modifier = Modifier.fillMaxWidth().background(c.stagePink))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                SetryIcon.entries.forEach { SetryIconImage(it, contentDescription = it.name) }
            }
            SetrySheetHeader("Paid by", closeContentDescription = "Close", onClose = {})
            SetryToast("Expense saved", actionLabel = "Undo", onAction = {})
            Row(Modifier.width(1.dp).height(24.dp)) {}
        }
        SetryTabBar(
            tabs = listOf(
                SetryTab(SetryIcon.Home, "Home"),
                SetryTab(SetryIcon.Users, "Groups"),
                SetryTab(SetryIcon.Smile, "Friends"),
                SetryTab(SetryIcon.Clock, "Activity", badgeCount = 3),
            ),
            selectedIndex = tab,
            onSelect = { tab = it },
            addContentDescription = "Add expense",
            onAdd = {},
        )
    }
}

@Preview(widthDp = 390, heightDp = 2400)
@Composable
private fun SetryDesignSystemGalleryPreview() {
    SetryTheme { SetryDesignSystemGallery() }
}
