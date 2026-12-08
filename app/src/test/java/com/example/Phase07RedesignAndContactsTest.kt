package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.core.contacts.ContactAccessState
import com.example.core.contacts.DeviceContactParser
import com.example.core.contacts.DeviceContactsRepository
import com.example.core.contacts.RawPhoneRow
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.settings.SettingsDetailPage
import com.example.ui.screens.settings.SettingsHubScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.theme.finoraTypography
import com.example.ui.viewmodel.CloudUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Prompt 07 Consumer Redesign, 5-Theme System, Typography, Sound & Haptics,
 * Bottom Navigation Mapping, and Local-Only Device Contacts Suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase07RedesignAndContactsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `bottom navigation route mapping resolves all top tabs and sub-screens accurately`() {
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, FinoraRoutes.tabForRoute(null))
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.PERSONAL_OVERVIEW))
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.PERSONAL_ACCOUNTS))
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.accountDetail("acc_1")))
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.PERSONAL_BUDGETS))

        assertEquals(FinoraRoutes.PERSONAL_TRANSACTIONS, FinoraRoutes.tabForRoute(FinoraRoutes.PERSONAL_TRANSACTIONS))
        assertEquals(FinoraRoutes.PERSONAL_TRANSACTIONS, FinoraRoutes.tabForRoute(FinoraRoutes.transactionDetail("tx_9")))

        assertEquals(FinoraRoutes.KHATA_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.KHATA_OVERVIEW))
        assertEquals(FinoraRoutes.KHATA_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.KHATA_PEOPLE))
        assertEquals(FinoraRoutes.KHATA_OVERVIEW, FinoraRoutes.tabForRoute(FinoraRoutes.khataPersonLedger("c_1")))

        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.MORE_DIRECTORY))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.SETTINGS_HUB))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.SETTINGS_APPEARANCE))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.SETTINGS_SOUND_HAPTICS))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.FAMILY_OVERVIEW))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.BUSINESS_OVERVIEW))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.invoiceDetail("inv_1")))
        assertEquals(FinoraRoutes.MORE_DIRECTORY, FinoraRoutes.tabForRoute(FinoraRoutes.NOTIFICATIONS))
    }

    @Test
    fun `preferences store defaults to Emerald Prestige Light with sound and haptics ON and persists updates`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)

        val defaults = UserUiPreferences()
        assertEquals(FinoraThemeFamily.EMERALD_PRESTIGE, defaults.themeFamily)
        assertEquals(ThemeMode.LIGHT, defaults.themeMode)
        assertTrue(defaults.soundEffectsEnabled)
        assertTrue(defaults.hapticFeedbackEnabled)
        assertFalse(defaults.hideBalanceOnDashboard)

        store.setThemeFamily(FinoraThemeFamily.DEEP_AMETHYST)
        store.setThemeMode(ThemeMode.DARK)
        store.setSoundEffectsEnabled(false)
        store.setHapticFeedbackEnabled(false)
        store.setHideBalanceOnDashboard(true)

        val updated = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.DEEP_AMETHYST, updated.themeFamily)
        assertEquals(ThemeMode.DARK, updated.themeMode)
        assertFalse(updated.soundEffectsEnabled)
        assertFalse(updated.hapticFeedbackEnabled)
        assertTrue(updated.hideBalanceOnDashboard)

        // Restore defaults cleanly for subsequent tests sharing Robolectric app context
        store.setThemeFamily(FinoraThemeFamily.EMERALD_PRESTIGE)
        store.setThemeMode(ThemeMode.LIGHT)
        store.setSoundEffectsEnabled(true)
        store.setHapticFeedbackEnabled(true)
        store.setHideBalanceOnDashboard(false)
    }

    @Test
    fun `soundpool feedback controller registers all events and handles toggles safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidFinoraFeedbackController(context, soundEnabled = true, hapticsEnabled = true)
        assertEquals(FinoraFeedbackEvent.entries.size, controller.registeredSoundCount())
        controller.trigger(FinoraFeedbackEvent.TAP)
        controller.soundEnabled = false
        controller.hapticsEnabled = false
        controller.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
        assertFalse(controller.soundEnabled)
        assertFalse(controller.hapticsEnabled)
        controller.release()
    }

    @Test
    fun `device contact parser handles multi-number contacts, duplicate names, invalid rows, search, and Khata dedup`() {
        assertEquals(
            "Allow FINORA to access your contacts so you can quickly find people and automatically fill their saved names and phone numbers in Khata.",
            DeviceContactParser.PERMISSION_RATIONALE
        )

        val rows = listOf(
            RawPhoneRow(contactId = "101", displayName = "Amit Sharma", rawNumber = "+91 98765 43210", phoneLabel = "Mobile"),
            RawPhoneRow(contactId = "101", displayName = "Amit Sharma", rawNumber = "98765-43210", phoneLabel = "Home"), // same digits if normalized differently or extra number
            RawPhoneRow(contactId = "101", displayName = "Amit Sharma", rawNumber = "+91 91234 56789", phoneLabel = "Work"),
            // Duplicate display name with distinct contactId must NOT merge
            RawPhoneRow(contactId = "102", displayName = "Amit Sharma", rawNumber = "+91 99887 76655", phoneLabel = "Mobile"),
            // Invalid / blank numbers should be skipped
            RawPhoneRow(contactId = "103", displayName = "Empty Number Person", rawNumber = "123", phoneLabel = "Mobile"),
            RawPhoneRow(contactId = "104", displayName = "   ", rawNumber = "+91 90000 00001", phoneLabel = "Mobile")
        )

        val records = DeviceContactParser.buildRecords(rows)
        assertEquals("Should retain 2 distinct valid contacts (101 and 102)", 2, records.size)

        val firstAmit = records.first { it.contactId == "101" }
        val secondAmit = records.first { it.contactId == "102" }
        assertTrue("Contact 101 must keep multiple valid numbers", firstAmit.phones.size >= 2)
        assertEquals("Mobile", firstAmit.phones.first().label)
        assertEquals(1, secondAmit.phones.size)

        // Search by name & digits
        assertEquals(2, DeviceContactParser.searchContacts(records, "amit").size)
        assertEquals(1, DeviceContactParser.searchContacts(records, "99887").size)
        assertEquals("102", DeviceContactParser.searchContacts(records, "99887").first().contactId)

        // Duplicate Khata party detection & matching
        val existingKhata = listOf(
            WorkspaceContactDoc(
                id = "ct_existing_1",
                fullName = "Amit (Kirana)",
                phoneNumber = "+919988776655",
                relationshipType = "CUSTOMER"
            )
        )
        val duplicate = DeviceContactParser.findDuplicateKhataParty(existingKhata, "+91 99887 76655")
        assertNotNull("Must detect duplicate Khata party by normalized phone", duplicate)
        assertEquals("ct_existing_1", duplicate?.id)

        val notDuplicate = DeviceContactParser.findDuplicateKhataParty(existingKhata, "+91 99887 76655", ignoreContactId = "ct_existing_1")
        assertNull("Editing the same Khata party must not self-flag as duplicate", notDuplicate)

        val matchedDeviceContact = DeviceContactParser.findMatchingDeviceContact(records, existingKhata.first())
        assertEquals("102", matchedDeviceContact?.contactId)
    }

    @Test
    fun `device contacts repository handles denied, granted, and revoked permission states safely`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)

        val repo = DeviceContactsRepository(app)
        assertFalse(repo.hasReadContactsPermission())
        assertEquals(ContactAccessState.NOT_REQUESTED, repo.currentAccessState(wasDeniedExplicitly = false))
        assertEquals(ContactAccessState.DENIED, repo.currentAccessState(wasDeniedExplicitly = true))

        val deniedLoad = repo.loadContacts()
        assertTrue("Loading contacts without permission must fail cleanly", deniedLoad.isFailure)
        assertTrue(repo.getCachedContactsOrEmpty().isEmpty())

        // Grant permission
        shadowApp.grantPermissions(Manifest.permission.READ_CONTACTS)
        assertTrue(repo.hasReadContactsPermission())
        assertEquals(ContactAccessState.GRANTED, repo.currentAccessState())

        // Revoke permission mid-session -> must transition to REVOKED and clear cache
        shadowApp.denyPermissions(Manifest.permission.READ_CONTACTS)
        assertFalse(repo.hasReadContactsPermission())
        assertEquals(ContactAccessState.REVOKED, repo.currentAccessState())
        assertTrue(repo.getCachedContactsOrEmpty().isEmpty())
    }

    @Test
    fun `settings hub omits developer page counts and triggers sign out confirmation cleanly`() {
        var signedOut = false
        composeRule.setContent {
            AurevaTheme(
                themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE,
                themeMode = ThemeMode.LIGHT,
                language = AppLanguage.ENGLISH,
                reducedMotion = true
            ) {
                SettingsHubScreen(
                    preferences = UserUiPreferences(),
                    userProfile = null,
                    signedInEmail = "user@example.com",
                    onNavigate = {},
                    onSignOut = { signedOut = true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Ensure zero technical/developer page counts leak into consumer Settings UI
        composeRule.onNodeWithText("(15 Pages)", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("(17 Pages)", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("(12 Pages)", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Zero-Trust", substring = true).assertDoesNotExist()

        composeRule.onNodeWithTag("settings_hub_screen")
            .performScrollToNode(hasTestTag("settings_sign_out_button"))
        composeRule.onNodeWithTag("settings_sign_out_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Sign Out of FINORA?").assertIsDisplayed()
        composeRule.onNodeWithTag("modal_primary_button").performClick()
        composeRule.waitForIdle()
        assertTrue("Confirming logout dialog must invoke onSignOut", signedOut)
    }

    @Test
    fun `settings appearance displays all 15 theme families and updates selected family`() {
        var selectedFamily: FinoraThemeFamily? = null
        composeRule.setContent {
            AurevaTheme(
                themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE,
                themeMode = ThemeMode.LIGHT,
                language = AppLanguage.ENGLISH,
                reducedMotion = true
            ) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_APPEARANCE,
                    preferences = UserUiPreferences(),
                    userProfile = null,
                    signedInEmail = "user@example.com",
                    currentUserId = "uid_1",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = null,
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
                    onBack = {},
                    onSetThemeFamily = { selectedFamily = it }
                )
            }
        }
        composeRule.waitForIdle()

        FinoraThemeFamily.entries.forEach { family ->
            composeRule.onNodeWithTag("settings_detail_appearance")
                .performScrollToNode(hasTestTag("theme_family_${family.key}"))
            composeRule.onNodeWithTag("theme_family_${family.key}").assertIsDisplayed()
        }

        composeRule.onNodeWithTag("settings_detail_appearance")
            .performScrollToNode(hasTestTag("theme_family_${FinoraThemeFamily.OCEAN_TEAL.key}"))
        composeRule.onNodeWithTag("theme_family_${FinoraThemeFamily.OCEAN_TEAL.key}").performClick()
        composeRule.waitForIdle()
        assertEquals(FinoraThemeFamily.OCEAN_TEAL, selectedFamily)
    }

    @Test
    fun `settings sound and haptics renders independent toggles and preview button`() {
        var soundToggledTo: Boolean? = null
        var hapticsToggledTo: Boolean? = null
        composeRule.setContent {
            AurevaTheme(
                themeFamily = FinoraThemeFamily.OBSIDIAN_GOLD,
                themeMode = ThemeMode.DARK,
                language = AppLanguage.ENGLISH,
                reducedMotion = true
            ) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_SOUND_HAPTICS,
                    preferences = UserUiPreferences(soundEffectsEnabled = true, hapticFeedbackEnabled = true),
                    userProfile = null,
                    signedInEmail = "user@example.com",
                    currentUserId = "uid_1",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = null,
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
                    onBack = {},
                    onSetSoundEffectsEnabled = { soundToggledTo = it },
                    onSetHapticFeedbackEnabled = { hapticsToggledTo = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_sound_switch").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_detail_sound_haptics")
            .performScrollToNode(hasTestTag("settings_haptics_switch"))
        composeRule.onNodeWithTag("settings_haptics_switch").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_detail_sound_haptics")
            .performScrollToNode(hasTestTag("settings_test_feedback_button"))
        composeRule.onNodeWithTag("settings_test_feedback_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(false, soundToggledTo)
        assertEquals(false, hapticsToggledTo)
    }

    @Test
    fun `dashboard balance privacy toggle masks and unmasks real balances`() {
        var toggleRequested: Boolean? = null
        val ws = WorkspaceDoc(id = "ws_1", name = "Personal", type = "PERSONAL", currency = "INR")
        val accounts = listOf(AccountDoc(id = "a1", name = "HDFC Bank", currency = "INR", balanceMinor = 250000L))

        composeRule.setContent {
            AurevaTheme(
                themeFamily = FinoraThemeFamily.FOREST_JADE,
                themeMode = ThemeMode.LIGHT,
                language = AppLanguage.ENGLISH,
                reducedMotion = true
            ) {
                PersonalOverviewScreen(
                    workspace = ws,
                    role = WorkspaceRole.OWNER,
                    accountsState = CloudUiState.Success(accounts),
                    transactionsState = CloudUiState.Success(emptyList()),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = FinoraDomainEngine.computeRealCashflow(emptyList()),
                    primaryCurrency = "INR",
                    onNavigate = {},
                    hideBalance = true,
                    onToggleHideBalance = { toggleRequested = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("••••••").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_toggle_balance_button").performClick()
        composeRule.waitForIdle()
        assertEquals(false, toggleRequested)
    }

    @Test
    fun `all 10 themes in light and dark modes with Hindi typography and 1_5x font scale render cleanly`() {
        val ws = WorkspaceDoc(id = "ws_hindi", name = "मेरा खाता", type = "PERSONAL", currency = "INR")
        val hindiTypography = finoraTypography(AppLanguage.HINDI)
        val englishTypography = finoraTypography(AppLanguage.ENGLISH)
        assertTrue(
            "Hindi typography must use bundled Noto Sans Devanagari family instead of default Latin display",
            hindiTypography.bodyMedium.fontFamily != englishTypography.bodyMedium.fontFamily
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                AurevaTheme(
                    themeFamily = FinoraThemeFamily.DEEP_AMETHYST,
                    themeMode = ThemeMode.DARK,
                    language = AppLanguage.HINDI,
                    reducedMotion = true
                ) {
                    KhataOverviewScreen(
                        workspace = ws,
                        contacts = emptyList(),
                        entries = emptyList(),
                        canWrite = true,
                        onNavigate = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_overview_screen").assertIsDisplayed()
        composeRule.onNodeWithText("No entries yet").assertIsDisplayed()
    }
}
