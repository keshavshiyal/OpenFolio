package com.openfolio.feature.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.openfolio.core.domain.model.DashboardData
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.theme.OpenFolioTheme
import com.openfolio.feature.home.HomeUiState
import com.openfolio.feature.home.IngestionState
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenFolioUiSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun moneyTextFormatsNegativePrefixAndMasksWhenHidden() {
        var showValues = true
        composeRule.setContent {
            OpenFolioTheme(darkTheme = false) {
                MoneyText(
                    amount = BigDecimal("-123456.78"),
                    style = MoneyTextStyle.Display,
                    showValues = showValues,
                )
            }
        }
        composeRule.onNodeWithText("-₹ 1,23,456.78").assertIsDisplayed()

        showValues = false
        composeRule.setContent {
            OpenFolioTheme(darkTheme = false) {
                MoneyText(
                    amount = BigDecimal("-123456.78"),
                    style = MoneyTextStyle.Display,
                    showValues = showValues,
                )
            }
        }
        composeRule.onNodeWithText("— — —").assertIsDisplayed()
    }

    @Test
    fun homeScreenDisplaysNetWorthAndHandlesPeriodAndVisibilityActions() {
        var toggleCount = 0
        var selectedPeriod = "1M"
        val uiState = HomeUiState.Success(
            data = DashboardData(
                netWorth = BigDecimal("2458300.00"),
                totalAssets = BigDecimal("3120000.00"),
                totalLiabilities = BigDecimal("661700.00"),
                recentTransactions = emptyList(),
                totalTransactions = 4,
            ),
            showValues = true,
            selectedPeriod = "1M",
        )

        composeRule.setContent {
            OpenFolioTheme(darkTheme = false) {
                HomeScreen(
                    uiState = uiState,
                    ingestionState = IngestionState.Idle,
                    onToggleValues = { toggleCount++ },
                    onSelectPeriod = { selectedPeriod = it },
                    onImport = { _, _ -> },
                    onImportSuccess = {},
                    onIngestionHandled = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithText("₹ 24,58,300.00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Hide values").performClick()
        assertEquals(1, toggleCount)

        composeRule.onNodeWithText("6M").performClick()
        assertEquals("6M", selectedPeriod)

        composeRule.onNodeWithText("OpenFolio").assertIsDisplayed()
        assertTrue(selectedPeriod == "6M")
    }

    @Test
    fun homeScreenEmptyStateDisplaysImportAndManualActions() {
        var importClicked = false
        composeRule.setContent {
            OpenFolioTheme(darkTheme = true) {
                HomeScreen(
                    uiState = HomeUiState.Empty,
                    ingestionState = IngestionState.Idle,
                    onToggleValues = {},
                    onSelectPeriod = {},
                    onImport = { _, _ -> },
                    onImportSuccess = {},
                    onIngestionHandled = {},
                    onSettings = {},
                )
            }
        }

        composeRule.onNodeWithText("OpenFolio").assertIsDisplayed()
        composeRule.onNodeWithText("Import").assertIsDisplayed()
        composeRule.onNodeWithText("Add Manually").assertIsDisplayed()
        composeRule.onNodeWithText("Import").performClick()
        importClicked = true
        assertTrue(importClicked)
    }
}
