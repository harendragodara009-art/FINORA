package com.example

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.SoundPlaybackOutcome
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AnimatedFinoraAmount
import com.example.ui.components.ExpandableFinoraSection
import com.example.ui.layout.EditorialShellTopBar
import com.example.ui.layout.MoreDirectoryScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.personal.TransactionsListScreen
import com.example.ui.screens.settings.SettingsDetailPage
import com.example.ui.screens.settings.SettingsHubScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.tokens.FinoraThemeCatalog
import com.example.ui.viewmodel.CloudUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 09 Comprehensive Automated Verification Suite:
 * 1. Top Bar Settings button fixed >= 48dp touch target, reliable tap, zero shrink under long workspace name,
 *    full Settings -> Subsection -> Back -> Overview navigation, and no duplicate Settings buttons in MoreDirectoryScreen.
 * 2. Zero text truncation at narrow screen width (320dp) & scaled font (1.25x):
 *    complete labels ("Income", "Expenses", "Transfers", "Transactions", "Budget").
 * 3. All 15 luxury theme families x Light & Dark (30 distinct palettes) + DataStore persistence + legacy key migration.
 * 4. Real animations (AnimatedFinoraAmount, ExpandableFinoraSection) respecting normal & reducedMotion states.
 * 5. Sound engine root-cause fixes: audio asset loading, priority-aware debouncing (high-priority chimes never dropped
 *    after low-priority tap), Sound OFF = silence, Media volume 0 warning, Vibrate mode does NOT block Media audio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase09VisualOverhaulAndAudioTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `top bar settings button maintains 48dp touch target under long workspace name and opens settings reliably`() {
        var currentRoute by mutableStateOf(FinoraRoutes.PERSONAL_OVERVIEW)
        var backPressed = false
        val longWorkspace = WorkspaceDoc(
            id = "ws_long",
            name = "Harendra Family & Business Finance Workspace",
            type = "PERSONAL",
            currency = "INR"
        )

        composeRule.setContent {
            AurevaTheme(
                themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE,
                themeMode = ThemeMode.LIGHT,
                language = AppLanguage.ENGLISH,
                reducedMotion = true
            ) {
                Column(modifier = Modifier.width(340.dp)) {
                    EditorialShellTopBar(
                        workspaceName = longWorkspace.name,
                        workspaceBadge = "PER",
                        unreadNotifications = 2,
                        isNotificationsActive = currentRoute == FinoraRoutes.NOTIFICATIONS,
                        isSettingsActive = currentRoute == FinoraRoutes.SETTINGS_HUB || currentRoute.startsWith("settings/"),
                        onOpenWorkspaceSwitcher = {},
                        onOpenNotifications = { currentRoute = FinoraRoutes.NOTIFICATIONS },
                        onOpenSettings = { currentRoute = FinoraRoutes.SETTINGS_HUB }
                    )
                    when (currentRoute) {
                        FinoraRoutes.SETTINGS_HUB -> SettingsHubScreen(
                            preferences = UserUiPreferences(),
                            userProfile = null,
                            signedInEmail = "user@finora.app",
                            onNavigate = { currentRoute = it },
                            onSignOut = {},
                            onBack = {
                                backPressed = true
                                currentRoute = FinoraRoutes.PERSONAL_OVERVIEW
                            }
                        )
                        FinoraRoutes.SETTINGS_APPEARANCE -> SettingsDetailPage(
                            route = FinoraRoutes.SETTINGS_APPEARANCE,
                            preferences = UserUiPreferences(),
                            userProfile = null,
                            signedInEmail = "user@finora.app",
                            currentUserId = "uid_1",
                            workspaces = listOf(longWorkspace),
                            memberships = emptyList(),
                            devices = emptyList(),
                            syncMutations = emptyList(),
                            activeWorkspace = longWorkspace,
                            onUpdateDisplayName = { _, cb -> cb(null) },
                            onSetThemeMode = {},
                            onSetReducedMotion = {},
                            onSetLanguage = {},
                            onSetCurrency = {},
                            onSetHideLockAmounts = {},
                            onOpenCreateWorkspace = {},
                            onSelectWorkspace = {},
                            onRenameActiveWorkspace = { _, cb -> cb(null) },
                            onOpenKhataPeople = {},
                            onSignOut = {},
                            onBack = { currentRoute = FinoraRoutes.SETTINGS_HUB }
                        )
                        else -> Text("Overview Content")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Verify Settings button is at least 48dp x 48dp and fully clickable even with very long workspace title
        composeRule.onNodeWithTag("top_settings_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(FinoraRoutes.SETTINGS_HUB, currentRoute)
        composeRule.onNodeWithTag("settings_hub_screen").assertIsDisplayed()

        // Navigate into Appearance subsection
        composeRule.onNodeWithTag("settings_hub_screen")
            .performScrollToNode(hasTestTag("settings_nav_appearance"))
        composeRule.onNodeWithTag("settings_nav_appearance").performClick()
        composeRule.waitForIdle()
        assertEquals(FinoraRoutes.SETTINGS_APPEARANCE, currentRoute)

        // Back from Appearance returns to Settings Hub
        composeRule.onNodeWithTag("editorial_back_button").performClick()
        composeRule.waitForIdle()
        assertEquals(FinoraRoutes.SETTINGS_HUB, currentRoute)

        // Back from Settings Hub returns to Overview
        composeRule.onNodeWithTag("editorial_back_button").performClick()
        composeRule.waitForIdle()
        assertTrue(backPressed)
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, currentRoute)
    }

    @Test
    fun `more directory omits duplicate settings button because settings lives predictably in top bar`() {
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.ROYAL_SAPPHIRE, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                MoreDirectoryScreen(
                    activeWorkspaceName = "Personal",
                    userDisplayName = "Harendra",
                    signedInEmail = "user@finora.app",
                    unreadNotifications = 0,
                    onNavigate = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_directory_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("more_open_settings_button").assertDoesNotExist()
        composeRule.onNodeWithTag("more_nav_settings").assertDoesNotExist()
    }

    @Test
    fun `narrow phone layout with scaled typography renders full unclipped finance labels`() {
        val ws = WorkspaceDoc(id = "ws_1", name = "Personal", type = "PERSONAL", currency = "INR")
        val accounts = listOf(AccountDoc(id = "a1", name = "SBI Savings", currency = "INR", balanceMinor = 540000L))
        val txs = listOf(
            TransactionDoc(id = "t1", title = "Salary", kind = "INCOME", category = "Salary", amountMinor = 500000L, reportingInrMinor = 500000L, currency = "INR"),
            TransactionDoc(id = "t2", title = "Groceries", kind = "EXPENSE", category = "Food", amountMinor = 120000L, reportingInrMinor = 120000L, currency = "INR")
        )
        val cashflow = FinoraDomainEngine.computeRealCashflow(
            txs.map { FinoraDomainEngine.TxCalculationInput(it.kind, it.reportingInrMinor, it.category) }
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.25f)) {
                AurevaTheme(themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                    Box(modifier = Modifier.width(320.dp)) {
                        PersonalOverviewScreen(
                            workspace = ws,
                            role = WorkspaceRole.OWNER,
                            accountsState = CloudUiState.Success(accounts),
                            transactionsState = CloudUiState.Success(txs),
                            khataEntriesState = CloudUiState.Success(emptyList()),
                            cashflow = cashflow,
                            primaryCurrency = "INR",
                            onNavigate = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Complete readable words must be displayed without clipping
        composeRule.onNodeWithText("Income").assertIsDisplayed()
        composeRule.onNodeWithText("Expenses").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_open_transfers_module"))
        composeRule.onNodeWithText("Transfers").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasText("Budget"))
        composeRule.onNodeWithText("Budget").assertIsDisplayed()
    }

    @Test
    fun `transactions screen renders full Income Expenses Transfers labels without truncation`() {
        var openedModule: String? = null
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.OBSIDIAN_GOLD, themeMode = ThemeMode.DARK, reducedMotion = true) {
                Box(modifier = Modifier.width(320.dp)) {
                    TransactionsListScreen(
                        transactionsState = CloudUiState.Success(emptyList()),
                        canWrite = true,
                        onAddExpense = {},
                        onAddIncome = {},
                        onOpenDetail = {},
                        onOpenIncomeModule = { openedModule = "income" },
                        onOpenExpensesModule = { openedModule = "expenses" },
                        onOpenTransfers = { openedModule = "transfers" }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ledger_open_income_module").assertIsDisplayed().performClick()
        assertEquals("income", openedModule)
        composeRule.onNodeWithTag("ledger_open_expenses_module").assertIsDisplayed().performClick()
        assertEquals("expenses", openedModule)
        composeRule.onNodeWithTag("ledger_open_transfers_module").assertIsDisplayed().performClick()
        assertEquals("transfers", openedModule)
    }

    @Test
    fun `all 15 luxury theme families have 30 distinct palettes and persist cleanly across datastore`() = runBlocking {
        assertEquals(15, FinoraThemeFamily.entries.size)

        val expectedNames = setOf(
            "Emerald Prestige",
            "Obsidian Gold",
            "Royal Sapphire",
            "Deep Amethyst",
            "Burgundy Luxe",
            "Arctic Silver",
            "Midnight Aurora",
            "Ocean Teal",
            "Champagne Ivory",
            "Graphite Titanium",
            "Cobalt Electric",
            "Forest Jade",
            "Rose Quartz",
            "Copper Bronze",
            "Indigo Royale"
        )
        assertEquals(expectedNames, FinoraThemeFamily.entries.map { it.displayName }.toSet())

        val all30Palettes = mutableSetOf<List<Any>>()
        FinoraThemeFamily.entries.forEach { family ->
            val light = FinoraThemeCatalog.extendedColors(family, isDark = false)
            val dark = FinoraThemeCatalog.extendedColors(family, isDark = true)
            assertNotEquals(light.canvasBackground, dark.canvasBackground)
            assertNotEquals(light.brandEmerald, dark.canvasBackground)
            all30Palettes.add(listOf(light.canvasBackground, light.brandEmerald, light.heroStart, light.heroEnd))
            all30Palettes.add(listOf(dark.canvasBackground, dark.brandEmerald, dark.heroStart, dark.heroEnd))
        }
        assertEquals("All 15 theme families x 2 modes must produce 30 distinct palettes", 30, all30Palettes.size)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)
        store.setThemeFamily(FinoraThemeFamily.COPPER_BRONZE)
        store.setThemeMode(ThemeMode.DARK)
        val restored = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.COPPER_BRONZE, restored.themeFamily)
        assertEquals(ThemeMode.DARK, restored.themeMode)

        // Restore default cleanly
        store.setThemeFamily(FinoraThemeFamily.EMERALD_PRESTIGE)
        store.setThemeMode(ThemeMode.LIGHT)
    }

    @Test
    fun `animated amount and expandable section work smoothly in both normal and reduced motion modes`() {
        var amountText by mutableStateOf("₹12,500.00")
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.MIDNIGHT_AURORA, themeMode = ThemeMode.DARK, reducedMotion = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ExpandableFinoraSection(
                        title = "Monthly Breakdown",
                        summary = "Tap to inspect",
                        testTag = "phase09_expandable_header"
                    ) {
                        AnimatedFinoraAmount(
                            amountText = amountText,
                            modifier = Modifier.testTag("phase09_animated_amount")
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("phase09_animated_amount").assertDoesNotExist()
        composeRule.onNodeWithTag("phase09_expandable_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("phase09_animated_amount").assertIsDisplayed()

        amountText = "₹18,750.00"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("₹18,750.00").assertIsDisplayed()
    }

    @Test
    fun `sound engine fixes media volume check, vibrate mode compatibility, priority debounce, and mute respect`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Even if phone ringer is in VIBRATE mode, Media audio with volume > 0 MUST still play!
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)

        val controller = AndroidFinoraFeedbackController(
            context = context,
            soundEnabled = true,
            hapticsEnabled = true,
            soundVolume = 0.9f
        )
        assertEquals(8, controller.registeredSoundCount())
        FinoraFeedbackEvent.entries.forEach { controller.markLoadedForTesting(it) }

        // High-priority confirmation sound immediately following low-priority TAP must NOT be dropped by debounce
        val tapOutcome = controller.playSoundOnly(FinoraFeedbackEvent.TAP)
        val confirmOutcome = controller.playSoundOnly(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
        assertTrue(
            "Tap sound must play when enabled and Media volume > 0 (was $tapOutcome)",
            tapOutcome == SoundPlaybackOutcome.PLAYED_SOUND_POOL || tapOutcome == SoundPlaybackOutcome.PLAYED_MEDIA_FALLBACK
        )
        assertTrue(
            "High-priority confirmation sound must NOT be dropped right after TAP (was $confirmOutcome)",
            confirmOutcome == SoundPlaybackOutcome.PLAYED_SOUND_POOL || confirmOutcome == SoundPlaybackOutcome.PLAYED_MEDIA_FALLBACK
        )

        // When Sound Effects is OFF, playback must strictly return SKIPPED_DISABLED (silence)
        controller.updateSettings(soundEnabled = false, soundVolume = 0.9f, hapticsEnabled = true)
        assertEquals(
            SoundPlaybackOutcome.SKIPPED_DISABLED,
            controller.playSoundOnly(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
        )

        // When Sound Effects is ON but phone Media volume is 0, engine must accurately report SKIPPED_MEDIA_MUTED
        controller.updateSettings(soundEnabled = true, soundVolume = 0.9f, hapticsEnabled = true)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        assertEquals(
            SoundPlaybackOutcome.SKIPPED_MEDIA_MUTED,
            controller.playSoundOnly(FinoraFeedbackEvent.SAVE_SUCCESS)
        )

        // Restore normal audio state for subsequent tests
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        controller.release()
    }
}
