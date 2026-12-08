package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.BrandConfig
import com.example.core.domain.FinoraDomainEngine
import com.example.core.localization.AppLanguage
import com.example.core.localization.LocalizationRegistry
import com.example.core.model.FinoraRoutes
import com.example.core.permissions.PermissionManager
import com.example.core.preferences.ThemeMode
import com.example.ui.screens.onboarding.FinoraSplashScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app name matches centralized FINORA BrandConfig`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(BrandConfig.APP_NAME, context.getString(R.string.app_name))
        assertEquals("FINORA", context.getString(R.string.app_name))
    }

    @Test
    fun `firestore named database resource is configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        assertTrue(dbId.isNotBlank())
        assertTrue(dbId.contains("ai-studio-android"))
    }

    @Test
    fun `localization resolves English Hindi Hinglish and falls back cleanly`() {
        assertEquals("Dashboard", LocalizationRegistry.resolve(AppLanguage.ENGLISH, "nav.dashboard"))
        assertEquals("डैशबोर्ड", LocalizationRegistry.resolve(AppLanguage.HINDI, "nav.dashboard"))
        assertEquals("Len-Den", LocalizationRegistry.resolve(AppLanguage.HINGLISH, "nav.transactions"))
        assertEquals("unknown.key", LocalizationRegistry.resolve(AppLanguage.HINDI, "unknown.key"))
    }

    @Test
    fun `permission manager explicitly prohibits SMS Call Logs Location and Microphone`() {
        assertTrue(PermissionManager.prohibitedIds.containsAll(setOf("sms", "call_logs", "location", "microphone")))
        assertTrue(FinoraRoutes.SETTINGS_APPEARANCE.isNotBlank())
    }

    @Test
    fun `splash screen renders FINORA wordmark and completes cleanly`() {
        var finished = false
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                FinoraSplashScreen(onFinished = { finished = true })
            }
        }
        composeRule.onNodeWithTag("finora_splash_screen").assertIsDisplayed()
        composeRule.onNodeWithText("FINORA").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertTrue(finished)
    }

    @Test
    fun `unauthenticated cold launch shows Welcome then gates financial routes behind Auth without header theme toggle`() {
        composeRule.setContent {
            FinoraRootApp(skipSplashForTesting = true)
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("finora_welcome_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // First-launch Screen 2: Welcome Intro
        composeRule.onNodeWithTag("finora_welcome_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("welcome_skip_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("finora_auth_screen").fetchSemanticsNodes().isNotEmpty()
        }

        // Screen 3: Auth Screen (Theme toggle intentionally removed from Auth & Dashboard; lives in Settings > Appearance)
        composeRule.onNodeWithTag("finora_auth_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_theme_toggle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("theme_toggle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("auth_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_privacy_policy_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `personal overview with zero user records shows honest empty states and no fabricated balances`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = null,
                    role = null,
                    accountsState = CloudUiState.Success(emptyList()),
                    transactionsState = CloudUiState.Success(emptyList()),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = FinoraDomainEngine.computeRealCashflow(emptyList()),
                    primaryCurrency = "INR",
                    onNavigate = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_overview_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_total_balance_text").assertTextEquals("Not set up")
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasText("No transactions yet", substring = true))
        composeRule.onNodeWithText("No transactions yet", substring = true).assertIsDisplayed()
    }
}
